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
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt};
use tokio::net::TcpListener;
use tokio::sync::{broadcast, mpsc};
use tokio_rustls::TlsAcceptor;
use tokio_tungstenite::tungstenite::protocol::frame::coding::CloseCode;
use tokio_tungstenite::tungstenite::protocol::CloseFrame;
use tokio_tungstenite::tungstenite::Message;

pub struct AgentState {
    pub config: RwLock<AgentConfig>,
    pub lan_ip: Ipv4Addr,
    pub tls_fingerprint: String,
    pub auth: Arc<AuthStore>,
    pub selected_media_session: RwLock<Option<String>>,
    pub state_tx: broadcast::Sender<String>,
    /// Active WebSocket disconnect channels keyed by `device_id` for immediate revocation.
    pub active_clients: Mutex<HashMap<String, mpsc::UnboundedSender<()>>>,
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
            if let Some(tx) = clients.remove(device_id) {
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
        let acceptor = acceptor.clone();
        let state = Arc::clone(&state);
        tokio::spawn(async move {
            match acceptor.accept(tcp_stream).await {
                Ok(tls_stream) => {
                    if let Err(err) = handle_connection(tls_stream, state).await {
                        tracing::debug!(%peer_addr, error = %err, "Connection ended");
                    }
                }
                Err(err) => {
                    tracing::debug!(%peer_addr, error = %err, "TLS handshake failed");
                }
            }
        });
    }
}

async fn handle_connection<S>(mut stream: S, state: Arc<AgentState>) -> Result<()>
where
    S: AsyncRead + AsyncWrite + Unpin + Send + 'static,
{
    let mut header_buf = vec![0u8; 8192];
    let n = stream.read(&mut header_buf).await?;
    if n == 0 {
        return Ok(());
    }
    let raw = String::from_utf8_lossy(&header_buf[..n]);
    let mut lines = raw.lines();
    let request_line = lines.next().unwrap_or_default();
    let mut parts = request_line.split_whitespace();
    let method = parts.next().unwrap_or("");
    let path = parts.next().unwrap_or("");

    if method == "POST" && path == "/api/pair" {
        handle_pair_http(stream, &header_buf[..n], state).await
    } else if method == "GET" && path == "/ws" {
        handle_ws_upgrade(stream, &header_buf[..n], state).await
    } else if method == "GET" && path.starts_with("/api/deck-icon/") {
        handle_deck_icon(stream, &raw, path, state, &crate::config::app_data_dir()).await
    } else {
        write_http_json(
            &mut stream,
            "404 Not Found",
            r#"{"error":"Ruta no permitida"}"#,
        )
        .await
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
    initial_bytes: &[u8],
    state: Arc<AgentState>,
) -> Result<()>
where
    S: AsyncRead + AsyncWrite + Unpin,
{
    let raw = String::from_utf8_lossy(initial_bytes);
    let body_str = raw.split("\r\n\r\n").nth(1).unwrap_or("").trim();
    let req: PairDeviceRequest = match serde_json::from_str(body_str) {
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
    initial_bytes: &[u8],
    state: Arc<AgentState>,
) -> Result<()>
where
    S: AsyncRead + AsyncWrite + Unpin + Send + 'static,
{
    let raw = String::from_utf8_lossy(initial_bytes);
    let mut auth_header: Option<String> = None;
    let mut ws_key: Option<String> = None;

    for line in raw.lines().skip(1) {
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
    stream.write_all(handshake_resp.as_bytes()).await?;
    stream.flush().await?;

    let ws_stream = tokio_tungstenite::WebSocketStream::from_raw_socket(
        stream,
        tokio_tungstenite::tungstenite::protocol::Role::Server,
        None,
    )
    .await;

    let (mut ws_write, mut ws_read) = ws_stream.split();
    let (revoke_tx, mut revoke_rx) = mpsc::unbounded_channel::<()>();
    if let Ok(mut clients) = state.active_clients.lock() {
        clients.insert(device_id.clone(), revoke_tx);
    }

    // Send immediate initial Windows state snapshot upon authenticated connection.
    let initial = serde_json::to_string(&WsEnvelope::state(state.build_snapshot()))?;
    ws_write.send(Message::Text(initial)).await?;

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
                        if text.len() > 192 * 1024 {
                            break;
                        }
                        match serde_json::from_str::<CommandRequest>(&text) {
                            Ok(cmd) => {
                                if matches!(cmd.action.as_str(), "media_seek" | "sonar_route_output") &&
                                    token.and_then(|t| state.auth.verify_bearer_token(t)).as_deref() != Some(device_id.as_str()) {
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
                    Some(Ok(Message::Close(_))) | None => break,
                    _ => {}
                }
            }
        }
    }

    if let Ok(mut clients) = state.active_clients.lock() {
        clients.remove(&device_id);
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
