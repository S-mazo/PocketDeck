use crate::auth::{is_private_lan_ip, AuthStore};
use crate::config::{AgentConfig, TlsIdentity};
use crate::protocol::{
    CommandAck, CommandRequest, PairDeviceRequest, PairDeviceResponse, WindowsCapabilities,
    WindowsStateSnapshot, WsEnvelope,
};
use crate::{windows_audio, windows_media, windows_system};
use anyhow::{Context, Result};
use chrono::Utc;
use futures_util::{SinkExt, StreamExt};
use std::collections::HashMap;
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::sync::{Arc, Mutex, RwLock};
use std::time::Duration;
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt};
use tokio::net::TcpListener;
use tokio::sync::{broadcast, mpsc, Semaphore};
use tokio::time::timeout;
use tokio_rustls::TlsAcceptor;
use tokio_tungstenite::tungstenite::protocol::frame::coding::CloseCode;
use tokio_tungstenite::tungstenite::protocol::{CloseFrame, WebSocketConfig};
use tokio_tungstenite::tungstenite::Message;

const MAX_CONNECTIONS: usize = 32;
const MAX_HTTP_HEADER_BYTES: usize = 8 * 1024;
const MAX_PAIR_BODY_BYTES: usize = 8 * 1024;
const MAX_WS_MESSAGE_BYTES: usize = 192 * 1024;
const TLS_HANDSHAKE_TIMEOUT: Duration = Duration::from_secs(5);
const HTTP_READ_TIMEOUT: Duration = Duration::from_secs(5);
const HTTP_WRITE_TIMEOUT: Duration = Duration::from_secs(5);

pub struct AgentState {
    pub config: RwLock<AgentConfig>,
    pub lan_ip: Ipv4Addr,
    pub tls_fingerprint: String,
    pub auth: Arc<AuthStore>,
    pub selected_media_session: RwLock<Option<String>>,
    pub state_tx: broadcast::Sender<String>,
    /// Active WebSocket disconnect channels keyed by `device_id` for immediate revocation.
    pub active_clients: Mutex<HashMap<String, (uuid::Uuid, mpsc::UnboundedSender<()>)>>,
}

impl AgentState {
    pub fn publish_snapshot(&self) {
        if let Ok(json) = serde_json::to_string(&WsEnvelope::state(self.build_snapshot())) {
            let _ = self.state_tx.send(json);
        }
    }

    pub fn build_snapshot(&self) -> WindowsStateSnapshot {
        let win_ver = windows_system::detect_windows_version();
        let audio = windows_audio::read_audio_snapshot();
        let selected = self
            .selected_media_session
            .read()
            .ok()
            .and_then(|g| g.clone());
        let media = windows_media::read_media_snapshot(selected.as_deref(), win_ver.build);

        let mut warnings = audio.warnings;
        if let Some(mw) = media.warning {
            warnings.push(mw);
        }

        let config = self.config.read().unwrap_or_else(|err| err.into_inner());
        WindowsStateSnapshot {
            pc_name: config.pc_name.clone(),
            master_volume: audio.master_volume,
            master_muted: audio.master_muted,
            media_sessions: media.sessions,
            selected_media_session_id: media.selected_session_id,
            audio_outputs: audio.outputs,
            app_sessions: audio.app_sessions,
            sonar_channels: audio.sonar_channels,
            allowlisted_apps: config.allowlisted_info(),
            deck_pads: crate::deck_pads::list(&config),
            phone_deck_sync: true,
            phone_deck_edit: true,
            sonar_routing: crate::sonar_routing::read_sonar_routing(),
            capabilities: WindowsCapabilities {
                windows_build: win_ver.build,
                windows_display_version: win_ver.display_version,
                core_audio_available: audio.core_audio_ok,
                media_controls_available: media.available,
                output_switching_available: audio.output_switching_ok,
                per_app_mixer_available: audio.core_audio_ok,
                warnings,
            },
            timestamp_ms: Utc::now().timestamp_millis(),
        }
    }

    pub fn execute_command(&self, cmd: CommandRequest) -> CommandAck {
        let mut confirmed_output_id = None;
        let res: Result<Option<String>> = match cmd.action.as_str() {
            "media_play_pause" | "media_play" | "media_pause" | "media_next" | "media_previous" => {
                if let Some(sid) = &cmd.session_id {
                    if let Ok(mut guard) = self.selected_media_session.write() {
                        *guard = Some(sid.clone());
                    }
                }
                windows_media::execute_media_command(&cmd.action, cmd.session_id.as_deref())
                    .map(|_| None)
            }
            "sonar_route_output" => match (cmd.app_id.as_deref(), cmd.output_id.as_deref()) {
                (Some(selector @ ("gaming" | "chat" | "media" | "aux" | "all")), Some(id)) if id.len() <= 128 => {
                    crate::sonar_routing::set_sonar_route(selector, id).map(|_| Some("Salida de Sonar actualizada.".into()))
                }
                _ => Err(anyhow::anyhow!("Canal o salida de Sonar inválidos.")),
            },
            "media_seek" => match (cmd.session_id.as_deref(), cmd.position_ms) {
                (Some(id), Some(ms)) if !id.is_empty() && id.len() <= 512 && ms >= 0 => {
                    windows_media::seek_to_position(id, ms).map(|_| None)
                }
                _ => Err(anyhow::anyhow!("Falta la sesión multimedia o la posición.")),
            },
            "media_select_session" => {
                if let Ok(mut guard) = self.selected_media_session.write() {
                    *guard = cmd.session_id.clone();
                }
                Ok(None)
            }
            "volume_set_master" => {
                let vol = cmd.volume_percent.unwrap_or(50).min(100);
                windows_audio::set_master_volume(vol).map(|_| {
                    if let Some(m) = cmd.muted {
                        let _ = windows_audio::set_master_mute(m);
                    }
                    None
                })
            }
            "volume_toggle_mute" => {
                let target_mute = match cmd.muted {
                    Some(m) => m,
                    None => !windows_audio::read_audio_snapshot().master_muted,
                };
                windows_audio::set_master_mute(target_mute).map(|_| None)
            }
            "sonar_set_channel" => {
                match cmd.output_id.as_deref().and_then(crate::protocol::SonarChannel::parse) {
                    Some(channel) => windows_audio::set_sonar_channel(channel, cmd.volume_percent, cmd.muted).map(|_| None),
                    None => Err(anyhow::anyhow!("Canal de Mini Sonar no válido.")),
                }
            }
            "volume_set_app" => {
                let pid = cmd.process_id.unwrap_or(0);
                windows_audio::set_app_volume(pid, cmd.volume_percent, cmd.muted).map(|_| None)
            }
            "audio_switch_output" => {
                let Some(out_id) = cmd.output_id.as_deref() else {
                    return CommandAck {
                        request_id: cmd.request_id,
                        ok: false,
                        message: Some("Falta output_id para cambiar la salida.".into()),
                        confirmed_output_id: None,
                        state: Some(self.build_snapshot()),
                    };
                };
                match windows_audio::switch_default_output_verified(out_id) {
                    Ok(confirmed) => {
                        confirmed_output_id = Some(confirmed);
                        Ok(Some(
                            "Salida de audio cambiada y confirmada por Windows.".into(),
                        ))
                    }
                    Err(e) => Err(e),
                }
            }
            "deck_run" => (|| {
                let id = cmd.app_id.as_deref().ok_or_else(|| anyhow::anyhow!("Falta el acceso de Windows."))?;
                let cfg = self.config.read().map_err(|_| anyhow::anyhow!("Configuracion no disponible"))?.clone();
                crate::deck_pads::execute(&cfg, id).map(Some)
            })(),
            "app_launch" => {
                let Some(app_id) = cmd.app_id.as_deref() else {
                    return CommandAck {
                        request_id: cmd.request_id,
                        ok: false,
                        message: Some("Falta app_id.".into()),
                        confirmed_output_id: None,
                        state: None,
                    };
                };
                let entry = self
                    .config
                    .read()
                    .ok()
                    .and_then(|cfg| cfg.find_allowlisted_app(app_id).cloned());
                match entry.as_ref() {
                    Some(entry) => windows_system::launch_allowlisted_app(entry)
                        .map(|_| Some(format!("Aplicación '{}' iniciada en Windows.", entry.name))),
                    None => Err(anyhow::anyhow!(
                        "Aplicación '{}' no autorizada en config.json.",
                        app_id
                    )),
                }
            }
            other => Err(anyhow::anyhow!(
                "Acción no permitida por el mando: {}",
                other
            )),
        };

        let snapshot = self.build_snapshot();
        if let Ok(json) = serde_json::to_string(&WsEnvelope::state(snapshot.clone())) {
            let _ = self.state_tx.send(json);
        }

        match res {
            Ok(msg) => CommandAck {
                request_id: cmd.request_id,
                ok: true,
                message: msg,
                confirmed_output_id,
                state: Some(snapshot),
            },
            Err(err) => CommandAck {
                request_id: cmd.request_id,
                ok: false,
                message: Some(err.to_string()),
                confirmed_output_id,
                state: Some(snapshot),
            },
        }
    }

    fn sync_phone_deck(&self, token: Option<&str>, device_id: &str, cmd: CommandRequest) -> CommandAck {
        let result = (|| -> Result<()> {
            let mut current = self.config.write().map_err(|_| anyhow::anyhow!("Deck no disponible"))?;
            if token.and_then(|t| self.auth.verify_bearer_token(t)).as_deref() != Some(device_id) {
                anyhow::bail!("Teléfono no autorizado.");
            }
            let buttons = cmd.phone_deck.context("No recibí los botones del teléfono")?;
            let mut next = current.clone();
            let mut changed = crate::phone_deck::merge(&mut next.phone_decks, device_id, buttons)?;
            if cmd.action == "phone_deck_sync_v2" {
                changed |= next.editable_phone_decks.insert(device_id.to_owned());
                if let Some(edit) = next.phone_edits.get(device_id) {
                    if cmd.phone_edit_ack.as_deref() == Some(edit.id.as_str()) {
                        let synced = next.phone_decks.get(device_id) == Some(&edit.desired);
                        next.phone_edits.remove(device_id);
                        next.phone_edit_results.insert(device_id.to_owned(), if synced {
                            "Cambio sincronizado con el teléfono.".into()
                        } else {
                            "El deck cambió en el teléfono. Revisa la versión actual y vuelve a editar.".into()
                        });
                        changed = true;
                    }
                }
            }
            if changed {
                crate::config::save_config(&next)?;
                *current = next;
            }
            Ok(())
        })();
        CommandAck {
            request_id: cmd.request_id,
            ok: result.is_ok(),
            message: result.err().map(|err| err.to_string()),
            confirmed_output_id: None,
            state: None,
        }
    }

    pub fn revoke_and_disconnect(&self, device_id: &str) -> Result<bool> {
        let removed = self.auth.revoke_device(device_id)?;
        if removed {
            if let Ok(mut current) = self.config.write() {
                let mut next = current.clone();
                let mut changed = next.phone_decks.remove(device_id).is_some();
                changed |= next.phone_edits.remove(device_id).is_some();
                changed |= next.editable_phone_decks.remove(device_id);
                changed |= next.phone_edit_results.remove(device_id).is_some();
                if changed {
                    if let Err(err) = crate::config::save_config(&next) {
                        tracing::warn!(error = %err, "Could not purge revoked phone deck from disk");
                    }
                    *current = next;
                }
            }
        }
        if let Ok(mut clients) = self.active_clients.lock() {
            if let Some((_, tx)) = clients.remove(device_id) {
                let _ = tx.send(());
            }
        }
        Ok(removed)
    }

    pub fn connected_client_count(&self) -> usize {
        self.active_clients.lock().map(|m| m.len()).unwrap_or(0)
    }
}

/// Runs the local TLS HTTPS (`/api/pair`) + WebSocket (`/ws`) server bound exclusively
/// to the detected private LAN IPv4 address.
pub async fn run_tls_server(state: Arc<AgentState>, tls: TlsIdentity) -> Result<()> {
    let bind_addr = SocketAddr::new(
        IpAddr::V4(state.lan_ip),
        state
            .config
            .read()
            .unwrap_or_else(|err| err.into_inner())
            .port,
    );
    let listener = TcpListener::bind(bind_addr).await?;
    let acceptor = TlsAcceptor::from(tls.server_config);
    let connections = Arc::new(Semaphore::new(MAX_CONNECTIONS));

    tracing::info!(%bind_addr, "PocketDeck TLS server listening on private LAN");

    // Low-overhead state watcher: stays completely idle (0% CPU) when no phones are connected.
    let watcher_state = Arc::clone(&state);
    tokio::spawn(async move {
        let mut last_serialized = String::new();
        let mut interval = tokio::time::interval(std::time::Duration::from_millis(1200));
        loop {
            interval.tick().await;
            if watcher_state.connected_client_count() == 0 {
                continue;
            }
            let snap = watcher_state.build_snapshot();
            let fingerprint_key = format!(
                "{}:{}:{}:{:?}",
                snap.master_volume,
                snap.master_muted,
                snap.selected_media_session_id.as_deref().unwrap_or(""),
                snap.audio_outputs
                    .iter()
                    .find(|o| o.is_default)
                    .map(|o| &o.id)
            );
            let fingerprint_key = format!("{fingerprint_key}:{:?}:{:?}", snap.sonar_channels, snap.sonar_routing);
            // A new song or playback state can keep the same session ID (e.g. Brave).
            let tracks: Vec<_> = snap.media_sessions.iter()
                .map(|m| (&m.id, &m.title, &m.artist, &m.status, &m.timeline))
                .collect();
            let fingerprint_key = format!("{fingerprint_key}:{tracks:?}");
            if fingerprint_key != last_serialized {
                last_serialized = fingerprint_key;
                if let Ok(json) = serde_json::to_string(&WsEnvelope::state(snap)) {
                    let _ = watcher_state.state_tx.send(json);
                }
            }
        }
    });

    loop {
        let (tcp_stream, peer_addr) = listener.accept().await?;
        if !is_private_lan_ip(peer_addr.ip(), true) {
            tracing::warn!(%peer_addr, "Rejected non-private network connection");
            continue;
        }
        let Ok(permit) = Arc::clone(&connections).try_acquire_owned() else {
            continue;
        };
        let acceptor = acceptor.clone();
        let state = Arc::clone(&state);
        tokio::spawn(async move {
            let _permit = permit;
            match timeout(TLS_HANDSHAKE_TIMEOUT, acceptor.accept(tcp_stream)).await {
                Ok(Ok(tls_stream)) => {
                    if let Err(err) = handle_connection(tls_stream, state).await {
                        tracing::debug!(%peer_addr, error = %err, "Connection ended");
                    }
                }
                Ok(Err(err)) => {
                    tracing::debug!(%peer_addr, error = %err, "TLS handshake failed");
                }
                Err(_) => {
                    tracing::debug!(%peer_addr, "TLS handshake timed out");
                }
            }
        });
    }
}

async fn handle_connection<S>(mut stream: S, state: Arc<AgentState>) -> Result<()>
where
    S: AsyncRead + AsyncWrite + Unpin + Send + 'static,
{
    let mut pending = Vec::new();
    let read_deadline = tokio::time::Instant::now() + HTTP_READ_TIMEOUT;
    let header = match tokio::time::timeout_at(
        read_deadline,
        read_http_header(&mut stream, &mut pending),
    )
    .await
    {
        Ok(Ok(Some(header))) => header,
        Ok(Ok(None)) => return Ok(()),
        Ok(Err(err)) => return reject_http(&mut stream, err).await,
        Err(_) => return reject_http(&mut stream, HttpReadError::Timeout).await,
    };

    let (method, path, content_length) = match parse_http_header(&header) {
        Ok(parsed) => parsed,
        Err(err) => return reject_http(&mut stream, err).await,
    };
    match (method, path) {
        ("POST", "/api/pair") => {
            let Some(content_length) = content_length else {
                return reject_http(&mut stream, HttpReadError::BadRequest).await;
            };
            match tokio::time::timeout_at(
                read_deadline,
                read_http_body(&mut stream, &mut pending, content_length),
            )
            .await
            {
                Ok(Ok(())) => {}
                Ok(Err(err)) => return reject_http(&mut stream, err).await,
                Err(_) => return reject_http(&mut stream, HttpReadError::Timeout).await,
            }
            timeout(HTTP_WRITE_TIMEOUT, handle_pair_http(stream, &pending, state)).await?
        }
        ("GET", _) if content_length.unwrap_or_default() != 0 => {
            reject_http(&mut stream, HttpReadError::BadRequest).await
        }
        ("GET", "/ws") => handle_ws_upgrade(stream, &header, pending, state).await,
        ("GET", path) if path.starts_with("/api/deck-icon/") => timeout(
            HTTP_WRITE_TIMEOUT,
            handle_deck_icon(stream, &header, path, state, &crate::config::app_data_dir()),
        )
        .await?,
        _ => timeout(
            HTTP_WRITE_TIMEOUT,
            write_http_json(&mut stream, "404 Not Found", r#"{"error":"Ruta no permitida"}"#),
        )
        .await?,
    }
}

#[derive(Debug)]
enum HttpReadError {
    BadRequest,
    HeaderTooLarge,
    BodyTooLarge,
    Timeout,
    Io(std::io::Error),
}

async fn reject_http<S: AsyncWrite + Unpin>(stream: &mut S, err: HttpReadError) -> Result<()> {
    let (status, body) = match err {
        HttpReadError::BadRequest => ("400 Bad Request", r#"{"error":"Solicitud HTTP inválida"}"#),
        HttpReadError::HeaderTooLarge => (
            "431 Request Header Fields Too Large",
            r#"{"error":"Encabezado HTTP demasiado grande"}"#,
        ),
        HttpReadError::BodyTooLarge => (
            "413 Payload Too Large",
            r#"{"error":"Solicitud de emparejamiento demasiado grande"}"#,
        ),
        HttpReadError::Timeout => ("408 Request Timeout", r#"{"error":"Solicitud HTTP incompleta"}"#),
        HttpReadError::Io(err) => return Err(err.into()),
    };
    timeout(HTTP_WRITE_TIMEOUT, write_http_json(stream, status, body)).await?
}

async fn read_http_header<S: AsyncRead + Unpin>(
    stream: &mut S,
    pending: &mut Vec<u8>,
) -> std::result::Result<Option<String>, HttpReadError> {
    let mut buffer = [0u8; 2048];
    loop {
        let remaining = (MAX_HTTP_HEADER_BYTES - pending.len()).min(buffer.len());
        if remaining == 0 {
            return Err(HttpReadError::HeaderTooLarge);
        }
        let n = stream.read(&mut buffer[..remaining]).await.map_err(HttpReadError::Io)?;
        if n == 0 {
            return if pending.is_empty() { Ok(None) } else { Err(HttpReadError::BadRequest) };
        }
        let search_start = pending.len().saturating_sub(3);
        pending.extend_from_slice(&buffer[..n]);
        if let Some(position) = pending[search_start..].windows(4).position(|w| w == b"\r\n\r\n") {
            let body_start = search_start + position + 4;
            let rest = pending.split_off(body_start);
            let header = String::from_utf8(std::mem::replace(pending, rest))
                .map_err(|_| HttpReadError::BadRequest)?;
            return Ok(Some(header));
        }
    }
}

fn parse_http_header(header: &str) -> std::result::Result<(&str, &str, Option<usize>), HttpReadError> {
    let mut lines = header.split("\r\n");
    let mut request = lines.next().unwrap_or_default().split(' ');
    let (Some(method), Some(path), Some("HTTP/1.0" | "HTTP/1.1"), None) =
        (request.next(), request.next(), request.next(), request.next())
    else {
        return Err(HttpReadError::BadRequest);
    };
    if http::Method::from_bytes(method.as_bytes()).is_err()
        || !path.starts_with('/')
        || path.bytes().any(|byte| byte.is_ascii_control())
    {
        return Err(HttpReadError::BadRequest);
    }

    let mut content_length = None;
    for line in lines.take_while(|line| !line.is_empty()) {
        let (name, value) = line.split_once(':').ok_or(HttpReadError::BadRequest)?;
        let name = http::HeaderName::from_bytes(name.as_bytes()).map_err(|_| HttpReadError::BadRequest)?;
        let value = value.trim_matches([' ', '\t']);
        http::HeaderValue::from_str(value).map_err(|_| HttpReadError::BadRequest)?;
        if name == http::header::TRANSFER_ENCODING {
            return Err(HttpReadError::BadRequest);
        }
        if name == http::header::CONTENT_LENGTH {
            if content_length.is_some() || value.is_empty() || !value.bytes().all(|byte| byte.is_ascii_digit()) {
                return Err(HttpReadError::BadRequest);
            }
            content_length = Some(value.parse().map_err(|_| HttpReadError::BodyTooLarge)?);
        }
    }
    Ok((method, path, content_length))
}

async fn read_http_body<S: AsyncRead + Unpin>(
    stream: &mut S,
    pending: &mut Vec<u8>,
    length: usize,
) -> std::result::Result<(), HttpReadError> {
    if length > MAX_PAIR_BODY_BYTES {
        return Err(HttpReadError::BodyTooLarge);
    }
    let buffered = pending.len().min(length);
    pending.resize(length, 0);
    match stream.read_exact(&mut pending[buffered..]).await {
        Ok(_) => Ok(()),
        Err(err) if err.kind() == std::io::ErrorKind::UnexpectedEof => Err(HttpReadError::BadRequest),
        Err(err) => Err(HttpReadError::Io(err)),
    }
}

async fn handle_deck_icon<S: AsyncWrite + Unpin>(
    mut stream: S,
    raw: &str,
    path: &str,
    state: Arc<AgentState>,
    data_dir: &std::path::Path,
) -> Result<()> {
    let mut auth_headers = raw.lines().skip(1).take_while(|line| !line.is_empty())
        .filter_map(|line| line.split_once(':'))
        .filter(|(name, _)| name.eq_ignore_ascii_case("authorization"));
    let token = auth_headers.next().and_then(|(_, value)| {
        let (scheme, token) = value.trim().split_once(' ')?;
        scheme.eq_ignore_ascii_case("bearer").then_some(token)
    });
    if auth_headers.next().is_some() || token.and_then(|t| state.auth.verify_bearer_token(t)).is_none() {
        return write_http_json(&mut stream, "401 Unauthorized", r#"{"error":"Dispositivo no autorizado"}"#).await;
    }

    let icon = path.strip_prefix("/api/deck-icon/").and_then(|suffix| suffix.split_once('/'))
        .and_then(|(id, revision)| {
            let cfg = state.config.read().ok()?;
            crate::deck_pads::load_icon(data_dir, &cfg, id, revision).ok()
        });
    let Some(icon) = icon else {
        return write_http_json(&mut stream, "404 Not Found", r#"{"error":"Icono no encontrado"}"#).await;
    };
    let header = format!("HTTP/1.1 200 OK\r\nContent-Type: image/gif\r\nContent-Length: {}\r\nX-Content-Type-Options: nosniff\r\nCache-Control: private, no-store\r\nConnection: close\r\n\r\n", icon.len());
    stream.write_all(header.as_bytes()).await?;
    stream.write_all(&icon).await?;
    stream.flush().await?;
    Ok(())
}

async fn handle_pair_http<S>(
    mut stream: S,
    body: &[u8],
    state: Arc<AgentState>,
) -> Result<()>
where
    S: AsyncWrite + Unpin,
{
    let req: PairDeviceRequest = match serde_json::from_slice(body) {
        Ok(r) => r,
        Err(_) => {
            return write_http_json(
                &mut stream,
                "400 Bad Request",
                r#"{"error":"Solicitud de emparejamiento inválida"}"#,
            )
            .await;
        }
    };

    match state
        .auth
        .redeem_pairing_code(&req.pairing_code, &req.device_name)
    {
        Ok((device_id, auth_token)) => {
            windows_system::show_system_notification(
                "PocketDeck: dispositivo emparejado",
                &format!("{} se vinculó a este PC por TLS.", req.device_name),
            );
            let resp = PairDeviceResponse {
                device_id,
                auth_token,
                pc_name: state
                    .config
                    .read()
                    .unwrap_or_else(|err| err.into_inner())
                    .pc_name
                    .clone(),
                fingerprint_sha256: state.tls_fingerprint.clone(),
            };
            let json = serde_json::to_string(&resp)?;
            write_http_json(&mut stream, "200 OK", &json).await
        }
        Err(err) => {
            let err_json = serde_json::json!({ "error": err.to_string() }).to_string();
            write_http_json(&mut stream, "401 Unauthorized", &err_json).await
        }
    }
}

async fn handle_ws_upgrade<S>(
    mut stream: S,
    header: &str,
    pending: Vec<u8>,
    state: Arc<AgentState>,
) -> Result<()>
where
    S: AsyncRead + AsyncWrite + Unpin + Send + 'static,
{
    let mut auth_header: Option<String> = None;
    let mut ws_key: Option<String> = None;

    for line in header.lines().skip(1).take_while(|line| !line.is_empty()) {
        if let Some((k, v)) = line.split_once(':') {
            let key_lower = k.trim().to_ascii_lowercase();
            if key_lower == "authorization" {
                auth_header = Some(v.trim().to_string());
            } else if key_lower == "sec-websocket-key" {
                ws_key = Some(v.trim().to_string());
            }
        }
    }

    let token = auth_header.as_deref().and_then(|h| {
        h.strip_prefix("Bearer ")
            .or_else(|| h.strip_prefix("bearer "))
    });

    let Some(device_id) = token.and_then(|t| state.auth.verify_bearer_token(t)) else {
        tracing::warn!("Rejected unpaired or revoked phone attempting WebSocket connection");
        return write_http_json(
            &mut stream,
            "401 Unauthorized",
            r#"{"error":"Dispositivo no emparejado o revocado"}"#,
        )
        .await;
    };

    let Some(ws_key) = ws_key else {
        return write_http_json(
            &mut stream,
            "400 Bad Request",
            r#"{"error":"Falta Sec-WebSocket-Key"}"#,
        )
        .await;
    };

    let accept_key =
        tokio_tungstenite::tungstenite::handshake::derive_accept_key(ws_key.as_bytes());
    let handshake_resp = format!(
        "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: {accept_key}\r\n\r\n"
    );
    timeout(HTTP_WRITE_TIMEOUT, async {
        stream.write_all(handshake_resp.as_bytes()).await?;
        stream.flush().await
    })
    .await??;

    let ws_stream = tokio_tungstenite::WebSocketStream::from_partially_read(
        stream,
        pending,
        tokio_tungstenite::tungstenite::protocol::Role::Server,
        Some(WebSocketConfig {
            max_message_size: Some(MAX_WS_MESSAGE_BYTES),
            max_frame_size: Some(MAX_WS_MESSAGE_BYTES),
            ..WebSocketConfig::default()
        }),
    )
    .await;

    let (mut ws_write, mut ws_read) = ws_stream.split();
    let (revoke_tx, mut revoke_rx) = mpsc::unbounded_channel::<()>();
    let connection_id = uuid::Uuid::new_v4();
    if let Ok(mut clients) = state.active_clients.lock() {
        clients.insert(device_id.clone(), (connection_id, revoke_tx));
    } else {
        anyhow::bail!("No se pudo registrar la conexión");
    }
    // Registration and revocation can race; verify again after registration.
    if token.and_then(|t| state.auth.verify_bearer_token(t)).as_deref() != Some(device_id.as_str()) {
        if let Ok(mut clients) = state.active_clients.lock() {
            if clients.get(&device_id).is_some_and(|(id, _)| *id == connection_id) {
                clients.remove(&device_id);
            }
        }
        return Ok(());
    }

    // Send immediate initial Windows state snapshot upon authenticated connection.
    let initial = serde_json::to_string(&WsEnvelope::state(state.build_snapshot()));
    let sent = match initial {
        Ok(json) => ws_write.send(Message::Text(json)).await.map_err(anyhow::Error::from),
        Err(err) => Err(err.into()),
    };
    if let Err(err) = sent {
        if let Ok(mut clients) = state.active_clients.lock() {
            if clients.get(&device_id).is_some_and(|(id, _)| *id == connection_id) {
                clients.remove(&device_id);
            }
        }
        return Err(err);
    }

    let mut state_rx = state.state_tx.subscribe();
    let mut phone_edit_interval = tokio::time::interval(std::time::Duration::from_secs(3));
    phone_edit_interval.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);
    let mut supports_phone_edit = false;
    let mut pending_macro: Option<tokio::task::JoinHandle<CommandAck>> = None;
    struct SocketGuard(std::sync::Arc<std::sync::atomic::AtomicBool>);
    impl Drop for SocketGuard {
        fn drop(&mut self) { self.0.store(false, std::sync::atomic::Ordering::Release); }
    }
    let socket_active = SocketGuard(Arc::new(std::sync::atomic::AtomicBool::new(true)));

    loop {
        tokio::select! {
            _ = revoke_rx.recv() => {
                let _ = ws_write.send(Message::Close(Some(CloseFrame {
                    code: CloseCode::Library(4401),
                    reason: "Dispositivo revocado desde Windows".into(),
                }))).await;
                break;
            }
            Ok(broadcast_json) = state_rx.recv() => {
                if ws_write.send(Message::Text(broadcast_json)).await.is_err() {
                    break;
                }
            }
            _ = phone_edit_interval.tick(), if supports_phone_edit => {
                if token.and_then(|t| state.auth.verify_bearer_token(t)).as_deref() != Some(device_id.as_str()) {
                    break;
                }
                let message = state.config.read().ok().and_then(|cfg| {
                    cfg.phone_edits.get(&device_id).and_then(|edit| {
                        serde_json::to_string(&serde_json::json!({"type": "phone_deck_edit", "phone_edit": edit})).ok()
                    })
                });
                if let Some(message) = message {
                    if ws_write.send(Message::Text(message)).await.is_err() { break; }
                }
            }
            reply = async { pending_macro.as_mut().expect("macro pendiente").await }, if pending_macro.is_some() => {
                pending_macro = None;
                if let Ok(ack) = reply {
                    if let Ok(json) = serde_json::to_string(&WsEnvelope::ack(ack)) {
                        if ws_write.send(Message::Text(json)).await.is_err() { break; }
                    }
                }
            }
            incoming = ws_read.next() => {
                match incoming {
                    Some(Ok(Message::Text(text))) => {
                        match serde_json::from_str::<CommandRequest>(&text) {
                            Ok(cmd) => {
                                if token.and_then(|t| state.auth.verify_bearer_token(t)).as_deref() != Some(device_id.as_str()) {
                                    break;
                                }
                                if cmd.action == "deck_run" {
                                    let Some(paired_token) = token.filter(|t| state.auth.verify_bearer_token(t).is_some()) else { break; };
                                    if pending_macro.is_some() {
                                        let ack = CommandAck {
                                            request_id: cmd.request_id, ok: false,
                                            message: Some("Ya hay un macro ejecutándose.".into()),
                                            confirmed_output_id: None, state: None,
                                        };
                                        if ws_write.send(Message::Text(serde_json::to_string(&WsEnvelope::ack(ack))?)).await.is_err() { break; }
                                        continue;
                                    }
                                    let worker_state = state.clone();
                                    let active = socket_active.0.clone();
                                    let paired_token = paired_token.to_owned();
                                    pending_macro = Some(tokio::task::spawn_blocking(move || {
                                        let result = (|| {
                                            let id = cmd.app_id.as_deref().ok_or_else(|| anyhow::anyhow!("Falta el acceso de Windows."))?;
                                            let cfg = worker_state.config.read().map_err(|_| anyhow::anyhow!("Configuración no disponible"))?.clone();
                                            crate::deck_pads::execute_while(&cfg, id, || {
                                                active.load(std::sync::atomic::Ordering::Acquire)
                                                    && worker_state.auth.verify_bearer_token(&paired_token).is_some()
                                            })
                                        })();
                                        let ok = result.is_ok();
                                        CommandAck {
                                            request_id: cmd.request_id, ok,
                                            message: Some(match result { Ok(value) => value, Err(error) => error.to_string() }),
                                            confirmed_output_id: None, state: None,
                                        }
                                    }));
                                    continue;
                                }
                                let ack = if matches!(cmd.action.as_str(), "phone_deck_sync" | "phone_deck_sync_v2") {
                                    supports_phone_edit |= cmd.action == "phone_deck_sync_v2";
                                    state.sync_phone_deck(token, &device_id, cmd)
                                } else {
                                    state.execute_command(cmd)
                                };
                                if let Ok(ack_json) = serde_json::to_string(&WsEnvelope::ack(ack)) {
                                    if ws_write.send(Message::Text(ack_json)).await.is_err() {
                                        break;
                                    }
                                }
                            }
                            Err(_) => {
                                let err_json = serde_json::to_string(&WsEnvelope::error("Formato de comando inválido"))?;
                                let _ = ws_write.send(Message::Text(err_json)).await;
                            }
                        }
                    }
                    Some(Ok(Message::Ping(p))) => {
                        let _ = ws_write.send(Message::Pong(p)).await;
                    }
                    Some(Ok(Message::Close(_))) | Some(Err(_)) | None => break,
                    _ => {}
                }
            }
        }
    }

    if let Ok(mut clients) = state.active_clients.lock() {
        if clients.get(&device_id).is_some_and(|(id, _)| *id == connection_id) {
            clients.remove(&device_id);
        }
    }
    Ok(())
}

async fn write_http_json<S: AsyncWrite + Unpin>(
    stream: &mut S,
    status: &str,
    body: &str,
) -> Result<()> {
    let resp = format!(
        "HTTP/1.1 {status}\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
        body.len()
    );
    stream.write_all(resp.as_bytes()).await?;
    stream.flush().await?;
    Ok(())
}


#[cfg(test)]
mod deck_icon_tests {
    use super::*;

    fn paired_websocket_fixture() -> (Arc<AgentState>, String, String, std::path::PathBuf) {
        let storage = std::env::temp_dir().join(format!("pocketdeck-ws-test-{}.json", uuid::Uuid::new_v4()));
        let auth = Arc::new(AuthStore::load_or_create(storage.clone()).unwrap());
        let pending = auth.generate_one_time_pairing_code(120);
        let (device, token) = auth.redeem_pairing_code(&pending.code, "fixture").unwrap();
        let state = Arc::new(AgentState {
            config: RwLock::new(AgentConfig::default()),
            lan_ip: Ipv4Addr::LOCALHOST,
            tls_fingerprint: String::new(),
            auth,
            selected_media_session: RwLock::new(None),
            state_tx: broadcast::channel(1).0,
            active_clients: Mutex::new(HashMap::new()),
        });
        (state, device, token, storage)
    }

    async fn read_upgrade_response(stream: &mut tokio::io::DuplexStream) {
        let mut response = Vec::new();
        while !response.ends_with(b"\r\n\r\n") {
            response.push(stream.read_u8().await.unwrap());
        }
        assert!(response.starts_with(b"HTTP/1.1 101 "));
    }

    #[tokio::test]
    async fn superseded_websocket_cleanup_preserves_current_connection_for_revocation() {
        let (state, device, token, storage) = paired_websocket_fixture();
        timeout(Duration::from_secs(10), async {
            async fn connect(
                state: Arc<AgentState>,
                token: &str,
            ) -> (
                tokio_tungstenite::WebSocketStream<tokio::io::DuplexStream>,
                tokio::task::JoinHandle<Result<()>>,
            ) {
                let (mut client, server) = tokio::io::duplex(64 * 1024);
                let header = format!(
                    "GET /ws HTTP/1.1\r\nAuthorization: Bearer {token}\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n"
                );
                let task = tokio::spawn(async move {
                    handle_ws_upgrade(server, &header, Vec::new(), state).await
                });
                read_upgrade_response(&mut client).await;
                let mut client = tokio_tungstenite::WebSocketStream::from_raw_socket(
                    client,
                    tokio_tungstenite::tungstenite::protocol::Role::Client,
                    None,
                )
                .await;
                assert!(matches!(client.next().await, Some(Ok(Message::Text(_)))));
                (client, task)
            }

            let (_first_client, first_task) = connect(state.clone(), &token).await;
            let (mut current_client, current_task) = connect(state.clone(), &token).await;
            first_task.await.unwrap().unwrap();
            assert_eq!(state.connected_client_count(), 1);

            assert!(state.revoke_and_disconnect(&device).unwrap());
            assert!(matches!(
                current_client.next().await,
                Some(Ok(Message::Close(Some(CloseFrame { code: CloseCode::Library(4401), .. }))))
            ));
            current_task.await.unwrap().unwrap();
            assert_eq!(state.connected_client_count(), 0);
        })
        .await
        .unwrap();
        std::fs::remove_file(storage).unwrap();
    }

    #[tokio::test]
    async fn revoked_during_upgrade_cannot_register_an_authenticated_websocket() {
        let (state, device, token, storage) = paired_websocket_fixture();
        timeout(Duration::from_secs(10), async {
            // One byte of capacity keeps the server inside the HTTP response write.
            let (mut client, server) = tokio::io::duplex(1);
            let header = format!(
                "GET /ws HTTP/1.1\r\nAuthorization: Bearer {token}\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n"
            );
            let server_state = state.clone();
            let task = tokio::spawn(async move {
                handle_ws_upgrade(server, &header, Vec::new(), server_state).await
            });
            let first_byte = client.read_u8().await.unwrap();
            assert_eq!(first_byte, b'H');
            assert_eq!(state.connected_client_count(), 0);
            assert!(state.revoke_and_disconnect(&device).unwrap());

            let mut response = vec![first_byte];
            client.read_to_end(&mut response).await.unwrap();
            task.await.unwrap().unwrap();
            assert!(response.starts_with(b"HTTP/1.1 101 "));
            assert!(response.ends_with(b"\r\n\r\n"));
            assert_eq!(state.connected_client_count(), 0);
        })
        .await
        .unwrap();
        std::fs::remove_file(storage).unwrap();
    }

    #[tokio::test]
    async fn reads_fragmented_pair_headers_and_body() {
        let (mut client, mut server) = tokio::io::duplex(7);
        tokio::join!(
            async {
                client.write_all(b"POST /api/pair HTTP/1.1\r\nContent-Length: 7\r\n\r\n{\"a\":1}").await.unwrap();
            },
            async {
                let mut pending = Vec::new();
                let header = read_http_header(&mut server, &mut pending).await.unwrap().unwrap();
                assert_eq!(parse_http_header(&header).unwrap(), ("POST", "/api/pair", Some(7)));
                read_http_body(&mut server, &mut pending, 7).await.unwrap();
                assert_eq!(pending, br#"{"a":1}"#);
            },
        );
    }

    #[tokio::test]
    async fn caps_http_header_bytes_and_retains_upgrade_tail() {
        let oversized = vec![b'a'; MAX_HTTP_HEADER_BYTES];
        let mut source = oversized.as_slice();
        let mut pending = Vec::new();
        assert!(matches!(
            read_http_header(&mut source, &mut pending).await,
            Err(HttpReadError::HeaderTooLarge)
        ));
        assert_eq!(pending.len(), MAX_HTTP_HEADER_BYTES);

        let mut source = &b"GET /ws HTTP/1.1\r\n\r\n\x81\x80frame"[..];
        let mut pending = Vec::new();
        let header = read_http_header(&mut source, &mut pending).await.unwrap().unwrap();
        assert_eq!(parse_http_header(&header).unwrap(), ("GET", "/ws", None));
        assert_eq!(pending, b"\x81\x80frame");
    }

    #[tokio::test]
    async fn rejects_conflicting_lengths_and_incomplete_body() {
        for fields in [
            "Content-Length: 7\r\ncontent-length: 7",
            "Transfer-Encoding: chunked\r\nContent-Length: 7",
            "Content-Length: +7",
        ] {
            let header = format!("POST /api/pair HTTP/1.1\r\n{fields}\r\n\r\n");
            assert!(matches!(parse_http_header(&header), Err(HttpReadError::BadRequest)));
        }

        let mut source = &b"short"[..];
        let mut pending = Vec::new();
        assert!(matches!(
            read_http_body(&mut source, &mut pending, MAX_PAIR_BODY_BYTES + 1).await,
            Err(HttpReadError::BodyTooLarge)
        ));
        assert!(pending.is_empty());
        assert!(matches!(
            read_http_body(&mut source, &mut Vec::new(), 7).await,
            Err(HttpReadError::BadRequest)
        ));
    }

    #[tokio::test]
    async fn deck_icon_requires_a_live_paired_device_and_exact_revision() {
        use crate::deck_pads::DeckPad;
        const GIF: &[u8] = b"GIF89a\x01\x00\x01\x00\x80\x00\x00\x00\x00\x00\xff\xff\xff\x2c\x00\x00\x00\x00\x01\x00\x01\x00\x00\x02\x02\x44\x01\x00\x3b";
        let id = uuid::Uuid::new_v4().to_string();
        let dir = std::env::temp_dir().join(format!("pocketdeck-route-test-{id}"));
        let revision = crate::auth::sha256_hex(GIF).to_ascii_lowercase();
        let asset_dir = dir.join("deck-icons");
        let asset = asset_dir.join(format!("{revision}.gif"));
        std::fs::create_dir_all(&asset_dir).unwrap();
        std::fs::write(&asset, GIF).unwrap();

        let storage = dir.join("paired_devices.json");
        let auth = Arc::new(AuthStore::load_or_create(storage.clone()).unwrap());
        let pending = auth.generate_one_time_pairing_code(120);
        let (device, token) = auth.redeem_pairing_code(&pending.code, "fixture").unwrap();
        let mut cfg = AgentConfig::default();
        cfg.deck_pads.push(DeckPad { id: id.clone(), name: "GIF fixture".into(), steps: vec![], icon_revision: Some(revision.clone()), repeat_count: 1, schedule: None });
        let state = Arc::new(AgentState {
            config: RwLock::new(cfg),
            lan_ip: Ipv4Addr::LOCALHOST,
            tls_fingerprint: String::new(),
            auth,
            selected_media_session: RwLock::new(None),
            state_tx: broadcast::channel(1).0,
            active_clients: Mutex::new(HashMap::new()),
        });
        let path = format!("/api/deck-icon/{id}/{revision}");
        async fn fetch(state: Arc<AgentState>, dir: &std::path::Path, path: &str, auth: &str) -> Vec<u8> {
            let (mut client, server) = tokio::io::duplex(2048);
            let request = format!("GET {path} HTTP/1.1\r\nHost: localhost\r\n{auth}\r\n");
            let (server_result, received) = tokio::join!(
                handle_deck_icon(server, &request, path, state, dir),
                async {
                    let mut bytes = Vec::new();
                    client.read_to_end(&mut bytes).await.unwrap();
                    bytes
                }
            );
            server_result.unwrap();
            received
        }

        let header = format!("Authorization: Bearer {token}\r\n");
        assert!(fetch(state.clone(), &dir, &path, "").await.starts_with(b"HTTP/1.1 401"));
        let response = fetch(state.clone(), &dir, &path, &header).await;
        assert!(response.starts_with(b"HTTP/1.1 200") && response.ends_with(GIF));
        assert!(fetch(state.clone(), &dir, &path, &format!("{header}{header}")).await.starts_with(b"HTTP/1.1 401"));
        assert!(fetch(state.clone(), &dir, &format!("/api/deck-icon/{id}/{}", "0".repeat(64)), &header).await.starts_with(b"HTTP/1.1 404"));
        state.revoke_and_disconnect(&device).unwrap();
        assert!(fetch(state, &dir, &path, &header).await.starts_with(b"HTTP/1.1 401"));
        std::fs::remove_file(asset).unwrap();
        std::fs::remove_file(storage).unwrap();
        std::fs::remove_dir(asset_dir).unwrap();
        std::fs::remove_dir(dir).unwrap();
    }
}
