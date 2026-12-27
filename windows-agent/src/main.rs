#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]

use pocketdeck_agent::auth::AuthStore;
use pocketdeck_agent::config::{app_data_dir, load_or_generate_tls_identity, AgentConfig};
use pocketdeck_agent::server::{run_tls_server, AgentState};
use pocketdeck_agent::tray::run_tray_loop;
use pocketdeck_agent::windows_system;
use std::collections::HashMap;
use std::sync::{Arc, Mutex, RwLock};
use tokio::sync::broadcast;

fn main() {
    if let Err(err) = run() {
        let message = format!("{err:#}");
        let data_dir = app_data_dir();
        let _ = std::fs::create_dir_all(&data_dir);
        let log_line = format!(
            "[{}] ERROR: {message}\n",
            chrono::Local::now().format("%Y-%m-%d %H:%M:%S")
        );
        let _ = std::fs::OpenOptions::new()
            .create(true)
            .append(true)
            .open(data_dir.join("agent.log"))
            .and_then(|mut f| std::io::Write::write_all(&mut f, log_line.as_bytes()));
        windows_system::show_error_dialog(
            "PocketDeck — Error al iniciar",
            &format!(
                "{message}\n\nSe guardó el detalle en:\n{}",
                data_dir.join("agent.log").display()
            ),
        );
        std::process::exit(1);
    }
}

fn run() -> anyhow::Result<()> {
    #[cfg(windows)]
    let Some(open_settings_event) = pocketdeck_agent::tray::open_settings_event()? else {
        return Ok(());
    };
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| "pocketdeck_agent=info".into()),
        )
        .init();

    let data_dir = app_data_dir();
    let config = AgentConfig::load_or_create(&data_dir)?;
    let from_logon = std::env::args().any(|arg| arg == "--logon");
    let mut remaining_retries = if from_logon { 30 } else { 0 };
    let lan_ip = loop {
        match config.lan_ipv4() {
            Ok(ip) => break ip,
            Err(_) if remaining_retries > 0 => {
                remaining_retries -= 1;
                std::thread::sleep(std::time::Duration::from_secs(2));
            }
            Err(err) => return Err(err),
        }
    };
    let tls_identity = load_or_generate_tls_identity(&data_dir, lan_ip)?;
    let auth = Arc::new(AuthStore::load_or_create(
        data_dir.join("paired_devices.json"),
    )?);
    let (state_tx, _) = broadcast::channel(16);

    let state = Arc::new(AgentState {
        config: RwLock::new(config.clone()),
        lan_ip,
        tls_fingerprint: tls_identity.fingerprint_sha256.clone(),
        auth,
        selected_media_session: RwLock::new(None),
        state_tx,
        active_clients: Mutex::new(HashMap::new()),
    });

    // Dedicated lightweight Tokio runtime (2 worker threads -> minimal idle RAM/CPU)
    let server_state = Arc::clone(&state);
    std::thread::spawn(move || {
        let rt = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .expect("No se pudo iniciar Tokio");
        rt.block_on(async move {
            if let Err(err) = run_tls_server(server_state, tls_identity).await {
                tracing::error!(error = %err, "Error en servidor TLS local");
            }
        });
    });

    windows_system::show_system_notification(
        "PocketDeck activo en bandeja",
        &format!(
            "Escuchando en red privada {}:{} (TLS). Haz clic derecho en el icono para mostrar el QR.",
            lan_ip, config.port
        ),
    );

    #[cfg(windows)]
    return run_tray_loop(state, open_settings_event);
    #[cfg(not(windows))]
    run_tray_loop(state)
}
