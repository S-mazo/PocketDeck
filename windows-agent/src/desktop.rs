//! Local desktop settings. The GUI uses Windows Forms and talks only to its parent over stdio.
use crate::config::{app_data_dir, save_config, AppLaunchEntry};
use crate::deck_pads::{self, DeckPad, DeckStep};
use crate::server::AgentState;
use anyhow::{bail, Context, Result};
use base64::Engine;
use serde::Deserialize;
use serde_json::{json, Value};
use std::io::{BufRead, BufReader, Write};
use std::os::windows::process::CommandExt;
use std::path::Path;
use std::process::{Command, Stdio};
use std::sync::{
    atomic::{AtomicU32, Ordering},
    Arc,
};

#[derive(Deserialize)]
struct Request {
    op: String,
    #[serde(default)]
    device_id: String,
    #[serde(default)]
    phone_button_id: u64,
    #[serde(default)]
    phone_expected_token: String,
    #[serde(default)]
    phone_title: Option<String>,
    #[serde(default)]
    phone_subtitle: Option<String>,
    #[serde(default)]
    phone_move: i32,
    #[serde(default)]
    id: String,
    #[serde(default)]
    name: String,
    #[serde(default)]
    target: String,
    #[serde(default)]
    installed: bool,
    #[serde(default)]
    launch_preset: Option<String>,
    #[serde(default)]
    steps: Vec<DeckStep>,
    #[serde(default)]
    icon_path: Option<String>,
    #[serde(default = "deck_pads::once")]
    repeat_count: u8,
    #[serde(default)]
    schedule: Option<String>,
}

#[derive(Default)]
struct OpenStudioSchedule {
    active: Arc<std::sync::atomic::AtomicBool>,
    clock: crate::studio_schedule::MinuteTicker,
}

impl OpenStudioSchedule {
    fn tick(&mut self, state: &AgentState) {
        use std::time::Instant;
        let now = chrono::Local::now();
        self.active.store(true, Ordering::Release);
        if !self.clock.tick(&now, Instant::now()) { return; }
        let Ok(config) = state.config.read() else { return; };
        let due = config.deck_pads.iter().find(|pad| {
            pad.schedule.as_deref()
                .and_then(|raw| crate::studio_schedule::Cron::parse(raw).ok())
                .is_some_and(|entry| entry.matches(&now))
        });
        let Some(pad) = due else { return; };
        let id = pad.id.clone();
        let cfg = config.clone();
        drop(config);
        let active = self.active.clone();
        let wake = Instant::now();
        let _ = std::thread::Builder::new().name("pocketdeck-scheduled-macro".into()).spawn(move || {
            if wake.elapsed() > std::time::Duration::from_secs(2) { return; }
            if let Err(error) = deck_pads::execute_while(&cfg, &id, || active.load(Ordering::Acquire)) {
                tracing::debug!(%error, "El macro programado no se ejecutó o se detuvo");
            }
        });
    }

    fn stop(&mut self) {
        self.active.store(false, Ordering::Release);
        self.clock = crate::studio_schedule::MinuteTicker::default();
    }
}

impl Drop for OpenStudioSchedule {
    fn drop(&mut self) {
        self.stop();
    }
}

pub fn run(state: Arc<AgentState>, show_qr: bool, helper_pid: &AtomicU32) -> Result<()> {
    // Keep the Windows command line short. The trusted embedded source is the first stdin line;
    // subsequent lines remain ordinary IPC, never interpreted as PowerShell.
    let bootstrap = r#"$ErrorActionPreference = 'Stop'; $ProgressPreference = 'SilentlyContinue'; $source = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String([Console]::ReadLine())); & ([ScriptBlock]::Create($source))"#;
    let utf16: Vec<u8> = bootstrap
        .encode_utf16()
        .flat_map(u16::to_le_bytes)
        .collect();
    let encoded = base64::engine::general_purpose::STANDARD.encode(utf16);
    let mut child = Command::new(
        std::env::var_os("SystemRoot")
            .map(std::path::PathBuf::from)
            .context("SystemRoot no disponible")?
            .join(r"System32\WindowsPowerShell\v1.0\powershell.exe"),
    )
    .args([
        "-NoLogo",
        "-NoProfile",
        "-NonInteractive",
        "-STA",
        "-EncodedCommand",
        &encoded,
    ])
    .env("POCKETDECK_QR", if show_qr { "1" } else { "0" })
    .env("POCKETDECK_AGENT_PID", std::process::id().to_string())
    .env(
        "POCKETDECK_ICON_B64",
        base64::engine::general_purpose::STANDARD
            .encode(include_bytes!("../assets/pocketdeck.ico")),
    )
    .creation_flags(0x08000000) // CREATE_NO_WINDOW; the Forms window has its own handle
    .stdin(Stdio::piped())
    .stdout(Stdio::piped())
    .stderr(Stdio::inherit())
    .spawn()
    .context("No se pudo abrir la configuración de PocketDeck")?;
    helper_pid.store(child.id(), Ordering::Release);
    tracing::debug!(pid = child.id(), "PocketDeck helper created");
    let mut out = child.stdin.take().context("Sin entrada de la ventana")?;
    let source = base64::engine::general_purpose::STANDARD.encode(include_bytes!("desktop.ps1"));
    writeln!(out, "{source}")?;
    out.flush()?;
    tracing::debug!("PocketDeck sent desktop script");
    let input = BufReader::new(child.stdout.take().context("Sin salida de la ventana")?);
    let mut schedule = OpenStudioSchedule::default();
    for line in input.lines() {
        let line = line?;
        tracing::debug!(bytes = line.len(), "PocketDeck received local IPC");
        if line.len() > 32_768 {
            continue;
        }
        let response = match serde_json::from_str::<Request>(&line)
            .map_err(anyhow::Error::from)
            .and_then(|req| {
                if req.op == "status" {
                    apply_dark_title(child.id());
                }
                match req.op.as_str() {
                    "studio_schedule_tick" => { schedule.tick(&state); Ok(Value::Null) }
                    "studio_schedule_stop" => { schedule.stop(); Ok(Value::Null) }
                    _ => dispatch(&state, req),
                }
            }) {
            Ok(data) => json!({"ok": true, "data": data}),
            Err(err) => json!({"ok": false, "error": err.to_string()}),
        };
        if writeln!(out, "{response}")
            .and_then(|_| out.flush())
            .is_err()
        {
            break;
        }
    }
    schedule.stop();
    drop(out);
    let status = child.wait()?;
    if !status.success() {
        bail!("La ventana de PocketDeck se cerró con un error ({status})");
    }
    Ok(())
}

fn find_panel(pid: u32) -> windows::Win32::Foundation::HWND {
    use windows::Win32::Foundation::{BOOL, HWND, LPARAM};
    use windows::Win32::UI::WindowsAndMessaging::{
        EnumWindows, GetWindowThreadProcessId, IsWindowVisible,
    };
    if pid == 0 {
        return HWND::default();
    }
    let mut search = (pid, HWND::default());
    unsafe extern "system" fn match_process(hwnd: HWND, data: LPARAM) -> BOOL {
        let search = &mut *(data.0 as *mut (u32, HWND));
        let mut pid = 0;
        GetWindowThreadProcessId(hwnd, Some(&mut pid));
        if pid == search.0 && IsWindowVisible(hwnd).as_bool() {
            search.1 = hwnd;
            return BOOL(0);
        }
        BOOL(1)
    }
    unsafe {
        let _ = EnumWindows(
            Some(match_process),
            LPARAM((&mut search as *mut (u32, HWND)) as isize),
        );
    }
    search.1
}

fn apply_dark_title(pid: u32) {
    use windows::Win32::Foundation::HWND;
    #[link(name = "dwmapi")]
    extern "system" {
        fn DwmSetWindowAttribute(window: HWND, attribute: u32, value: *const u32, size: u32)
            -> i32;
    }
    let window = find_panel(pid);
    if window == HWND::default() {
        return;
    }
    // This touches the caption of our own window, not the Windows theme.
    // Older Windows versions can ignore the unsupported attributes.
    unsafe {
        if DwmSetWindowAttribute(window, 20, &1, 4) < 0 {
            let _ = DwmSetWindowAttribute(window, 19, &1, 4);
        }
        let _ = DwmSetWindowAttribute(window, 35, &0x0024_1615, 4);
        let _ = DwmSetWindowAttribute(window, 36, &0x00ff_f3f5, 4);
    }
}

pub fn raise_settings(pid: u32) {
    use windows::Win32::Foundation::HWND;
    use windows::Win32::UI::WindowsAndMessaging::{
        IsIconic, SetForegroundWindow, ShowWindowAsync, SW_RESTORE,
    };
    let window = find_panel(pid);
    if window == HWND::default() {
        return;
    }
    unsafe {
        if IsIconic(window).as_bool() {
            let _ = ShowWindowAsync(window, SW_RESTORE);
        }
        let _ = SetForegroundWindow(window);
    }
}

fn config_view(state: &AgentState) -> Result<Value> {
    let cfg = state
        .config
        .read()
        .map_err(|_| anyhow::anyhow!("Configuración no disponible"))?;
    let mut devices = state.auth.list_devices();
    devices.sort_by_key(|d| d.paired_at);
    Ok(json!({
        "pc": cfg.pc_name, "endpoint": format!("{}:{}", state.lan_ip, cfg.port),
        "apps": cfg.allowlisted_apps.iter().map(|a| json!({"id":a.id,"name":a.name,"start_id":a.start_app_id,"macro_allowed":deck_pads::approved_launch(a).is_ok()})).collect::<Vec<_>>(),
        "pads": cfg.deck_pads,
        "devices": devices.iter().map(|d| json!({"id":d.device_id,"name":d.device_name})).collect::<Vec<_>>(),
    }))
}

fn app_name(raw: &str) -> Result<String> {
    let name = raw.trim();
    if name.is_empty() || name.chars().count() > 64 || name.chars().any(char::is_control) {
        bail!("Escribe un nombre de 1 a 64 caracteres.");
    }
    Ok(name.to_owned())
}

fn dispatch(state: &AgentState, req: Request) -> Result<Value> {
    match req.op.as_str() {
        "status" => config_view(state),
        "phone_decks" => {
            let cfg = state
                .config
                .read()
                .map_err(|_| anyhow::anyhow!("Deck no disponible"))?;
            let mut devices = state.auth.list_devices();
            devices.sort_by_key(|d| d.paired_at);
            Ok(json!({
                "phones": devices.iter().map(|d| {
                    let deck = cfg.phone_decks.get(&d.device_id);
                    json!({
                        "id": d.device_id,
                        "name": d.device_name,
                        "synced": deck.is_some(),
                        "online": state.active_clients.lock().map(|g| g.contains_key(&d.device_id)).unwrap_or(false),
                        "editable": cfg.editable_phone_decks.contains(&d.device_id),
                        "edit_token": deck.map(|b| crate::phone_deck::edit_token(b)),
                        "pending": cfg.phone_edits.contains_key(&d.device_id),
                        "edit_result": cfg.phone_edit_results.get(&d.device_id),
                        "buttons": deck.into_iter().flatten().map(|b| json!({
                            "id": b.id,
                            "title": b.title,
                            "subtitle": b.subtitle,
                            "kind": b.kind.label(),
                        })).collect::<Vec<_>>(),
                    })
                }).collect::<Vec<_>>()
            }))
        }
        "phone_deck_edit" => {
            let mut cfg = state.config.write().map_err(|_| anyhow::anyhow!("Deck no disponible"))?;
            if !state.auth.list_devices().iter().any(|d| d.device_id == req.device_id) {
                bail!("El teléfono ya no está emparejado.");
            }
            if !cfg.editable_phone_decks.contains(&req.device_id) {
                bail!("Abre la versión nueva de PocketDeck en ese teléfono.");
            }
            if cfg.phone_edits.contains_key(&req.device_id) {
                bail!("Hay un cambio pendiente de confirmación en el teléfono.");
            }
            let buttons = cfg.phone_decks.get(&req.device_id).context("El teléfono aún no sincronizó su deck.")?;
            let edit = crate::phone_deck::prepare_edit(buttons, &req.phone_expected_token, req.phone_button_id,
                req.phone_title.as_deref(), req.phone_subtitle.as_deref(), req.phone_move)?;
            let mut next = cfg.clone();
            next.phone_edit_results.remove(&req.device_id);
            next.phone_edits.insert(req.device_id, edit);
            save_config(&next)?;
            *cfg = next;
            Ok(json!({"pending": true}))
        }
        "qr" => {
            let cfg = state
                .config
                .read()
                .map_err(|_| anyhow::anyhow!("Configuración no disponible"))?;
            let pending = state.auth.generate_one_time_pairing_code(120);
            let url = crate::windows_system::pairing_uri(
                &state.lan_ip.to_string(),
                cfg.port,
                &pending.code,
                &state.tls_fingerprint,
                &cfg.pc_name,
            )?;
            let qr = qrcode::QrCode::new(url.as_bytes())?;
            let side = qr.width();
            let flat: String = qr
                .to_colors()
                .iter()
                .map(|c| if *c == qrcode::Color::Dark { '1' } else { '0' })
                .collect();
            Ok(json!({"width":side,"pixels":flat,"ttl":120}))
        }
        "revoke" => {
            if !state.revoke_and_disconnect(&req.id)? {
                bail!("Ese teléfono ya no está emparejado.");
            }
            config_view(state)
        }
        "pad_save" | "pad_remove" => {
            let mut old = state
                .config
                .write()
                .map_err(|_| anyhow::anyhow!("Configuracion no disponible"))?;
            let mut cfg = old.clone();
            let dir = app_data_dir();
            let existing = if req.id.is_empty() && req.op == "pad_save" {
                None
            } else {
                Some(
                    cfg.deck_pads
                        .iter()
                        .position(|pad| pad.id == req.id)
                        .context("Ese acceso ya no existe.")?,
                )
            };
            let prev_icon = existing.and_then(|i| cfg.deck_pads[i].icon_revision.clone());
            let mut new_icon = None;
            if req.op == "pad_remove" {
                cfg.deck_pads
                    .remove(existing.context("Falta seleccionar un acceso.")?);
            } else {
                let name = app_name(&req.name)?;
                let schedule = req.schedule.as_deref().map(str::trim).filter(|s| !s.is_empty());
                deck_pads::validate_program(&cfg, &req.steps, req.repeat_count, schedule)?;
                if existing.is_none() && cfg.deck_pads.len() >= deck_pads::MAX_PADS {
                    bail!("Se alcanzo el limite de {} accesos.", deck_pads::MAX_PADS);
                }
                let id = existing
                    .map(|i| cfg.deck_pads[i].id.clone())
                    .unwrap_or_else(|| uuid::Uuid::new_v4().to_string());
                new_icon = match req.icon_path.as_deref() {
                    None => prev_icon.clone(),
                    Some("") => None,
                    Some(path) => Some(deck_pads::import_icon(&dir, path)?),
                };
                let pad = DeckPad {
                    id,
                    name,
                    steps: req.steps,
                    icon_revision: new_icon.clone(),
                    repeat_count: req.repeat_count,
                    schedule: schedule.map(str::to_owned),
                };
                if let Some(i) = existing {
                    cfg.deck_pads[i] = pad;
                } else {
                    cfg.deck_pads.push(pad);
                }
            }
            if let Err(error) = save_config(&cfg) {
                deck_pads::remove_unreferenced_icon(&dir, &old, new_icon.as_deref());
                return Err(error);
            }
            deck_pads::remove_unreferenced_icon(&dir, &cfg, prev_icon.as_deref());
            *old = cfg;
            drop(old);
            state.publish_snapshot();
            config_view(state)
        }
        "add" | "pad_approve" | "rename" | "remove" | "pc_name" => {
            let mut old = state
                .config
                .write()
                .map_err(|_| anyhow::anyhow!("Configuración no disponible"))?;
            let mut cfg = old.clone();
            match req.op.as_str() {
                "add" | "pad_approve" => {
                    let name = app_name(&req.name)?;
                    let target = req.target.trim();
                    let preset_args = match req.launch_preset.as_deref() {
                        None => vec![],
                        Some("riot_lol_live")
                            if !req.installed
                                && Path::new(target)
                                    .file_name()
                                    .and_then(|s| s.to_str())
                                    .is_some_and(|s| {
                                        s.eq_ignore_ascii_case("RiotClientServices.exe")
                                    }) =>
                        {
                            vec![
                                "--launch-product=league_of_legends".into(),
                                "--launch-patchline=live".into(),
                            ]
                        }
                        _ => bail!("Este acceso de inicio no es compatible."),
                    };
                    let entry = if req.installed {
                        if !crate::windows_system::valid_start_app_id(target) {
                            bail!("Este acceso directo no es compatible. Usa «Elegir .exe».");
                        }
                        AppLaunchEntry {
                            id: uuid::Uuid::new_v4().to_string(),
                            name,
                            executable: String::new(),
                            args: vec![],
                            icon_hint: "app".into(),
                            start_app_id: Some(target.into()),
                        }
                    } else {
                        let path = Path::new(target);
                        if !path.is_absolute()
                            || target.starts_with(r"\\")
                            || !path.is_file()
                            || !path
                                .extension()
                                .and_then(|v| v.to_str())
                                .is_some_and(|v| v.eq_ignore_ascii_case("exe"))
                        {
                            bail!("Selecciona un archivo .exe local.");
                        }
                        AppLaunchEntry {
                            id: uuid::Uuid::new_v4().to_string(),
                            name,
                            executable: target.into(),
                            args: preset_args,
                            icon_hint: "app".into(),
                            start_app_id: None,
                        }
                    };
                    if cfg.allowlisted_apps.iter().any(|a| {
                        (entry.start_app_id.is_some() && a.start_app_id == entry.start_app_id)
                            || (entry.start_app_id.is_none()
                                && a.executable.eq_ignore_ascii_case(&entry.executable)
                                && a.args == entry.args)
                    }) {
                        bail!("Esa aplicación ya está autorizada.");
                    }
                    if req.op == "pad_approve" {
                        deck_pads::approved_launch(&entry)?;
                    }
                    cfg.allowlisted_apps.push(entry);
                }
                "rename" => {
                    cfg.allowlisted_apps
                        .iter_mut()
                        .find(|a| a.id == req.id)
                        .context("Esa aplicación ya no existe")?
                        .name = app_name(&req.name)?
                }
                "pc_name" => cfg.pc_name = app_name(&req.name)?,
                _ => {
                    if cfg.deck_pads.iter().any(|pad| {
                        pad.steps
                            .iter()
                            .any(|step| matches!(step, DeckStep::Launch(id) if id == &req.id))
                    }) {
                        bail!("Quita esta aplicacion de los accesos tactiles antes de retirarla.");
                    }
                    let before = cfg.allowlisted_apps.len();
                    cfg.allowlisted_apps.retain(|a| a.id != req.id);
                    if cfg.allowlisted_apps.len() == before {
                        bail!("Esa aplicación ya no existe.");
                    }
                }
            }
            save_config(&cfg)?;
            *old = cfg;
            drop(old);
            state.publish_snapshot();
            config_view(state)
        }
        _ => bail!("Operación inválida."),
    }
}
