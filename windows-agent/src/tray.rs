//! PocketDeck's tray menu; the local settings and QR use native Windows controls.
#[cfg(windows)]
pub struct OpenSettingsEvent(windows::Win32::Foundation::HANDLE);

#[cfg(windows)]
impl Drop for OpenSettingsEvent {
    fn drop(&mut self) {
        let _ = unsafe { windows::Win32::Foundation::CloseHandle(self.0) };
    }
}

#[cfg(windows)]
pub fn open_settings_event() -> anyhow::Result<Option<OpenSettingsEvent>> {
    use windows::core::w;
    use windows::Win32::Foundation::{GetLastError, ERROR_ALREADY_EXISTS};
    use windows::Win32::System::Threading::{CreateEventW, SetEvent};

    // This session-local event can only ask the tray to display its own panel.
    // Keep its handle alive for the lifetime of the first instance.
    let handle = unsafe { CreateEventW(None, false, false, w!(r"Local\PocketDeck.Agent.OpenSettings.1"))? };
    let already_running = unsafe { GetLastError() } == ERROR_ALREADY_EXISTS;
    let event = OpenSettingsEvent(handle);
    if already_running {
        if std::env::args().any(|arg| arg == "--settings") {
            unsafe { SetEvent(event.0)? };
        }
        return Ok(None);
    }
    Ok(Some(event))
}

#[cfg(windows)]
pub fn run_tray_loop(
    state: std::sync::Arc<crate::server::AgentState>,
    open_settings_event: OpenSettingsEvent,
) -> anyhow::Result<()> {
    use std::sync::{
        atomic::{AtomicBool, AtomicU32, Ordering},
        Arc,
    };
    use tao::event_loop::{ControlFlow, EventLoopBuilder};
    use tray_icon::menu::{Menu, MenuEvent, MenuItem, PredefinedMenuItem};
    use tray_icon::TrayIconBuilder;

    let event_loop = EventLoopBuilder::new().build();
    let settings = MenuItem::new("Abrir configuración de PocketDeck", true, None);
    let qr = MenuItem::new("Mostrar QR de emparejamiento", true, None);
    let quit = MenuItem::new("Salir de PocketDeck", true, None);
    let menu = Menu::new();
    menu.append(&settings)?;
    menu.append(&qr)?;
    menu.append(&PredefinedMenuItem::separator())?;
    menu.append(&quit)?;
    let _tray = TrayIconBuilder::new()
        .with_menu(Box::new(menu))
        .with_tooltip("PocketDeck")
        .with_icon(build_tray_icon()?)
        .build()?;
    let settings_id = settings.id().clone();
    let qr_id = qr.id().clone();
    let quit_id = quit.id().clone();
    let rx = MenuEvent::receiver();
    let opened = Arc::new(AtomicBool::new(false));
    let helper_pid = Arc::new(AtomicU32::new(0));
    let settings_event = move || {
        use windows::Win32::Foundation::WAIT_OBJECT_0;
        use windows::Win32::System::Threading::WaitForSingleObject;
        let handle = &open_settings_event;
        unsafe { WaitForSingleObject(handle.0, 0) == WAIT_OBJECT_0 }
    };
    let mut open_on_start = std::env::args().any(|arg| arg == "--settings");

    let open = move |show_qr| {
        if opened.swap(true, Ordering::AcqRel) {
            crate::desktop::raise_settings(helper_pid.load(Ordering::Acquire));
            return;
        }
        let opened = Arc::clone(&opened);
        let state = Arc::clone(&state);
        let helper_pid = Arc::clone(&helper_pid);
        std::thread::spawn(move || {
            if let Err(err) = crate::desktop::run(state, show_qr, &helper_pid) {
                tracing::error!(error = %err, "PocketDeck settings could not open");
                crate::windows_system::show_system_notification(
                    "No se pudo abrir PocketDeck",
                    &err.to_string(),
                );
            }
            helper_pid.store(0, Ordering::Release);
            opened.store(false, Ordering::Release);
        });
    };
    event_loop.run(move |_, _, control_flow| {
        *control_flow = ControlFlow::WaitUntil(
            std::time::Instant::now() + std::time::Duration::from_millis(250),
        );
        if settings_event() || open_on_start {
            open_on_start = false;
            open(false);
        }
        while let Ok(ev) = rx.try_recv() {
            if ev.id == settings_id {
                open(false);
            }
            if ev.id == qr_id {
                open(true);
            }
            if ev.id == quit_id {
                *control_flow = ControlFlow::Exit;
            }
        }
    });
}
#[cfg(windows)]
fn build_tray_icon() -> anyhow::Result<tray_icon::Icon> {
    // Let Windows select the closest embedded resolution for the taskbar's DPI.
    tray_icon::Icon::from_resource(101, None)
        .or_else(|_| {
            tray_icon::Icon::from_rgba(
                include_bytes!("../assets/pocketdeck-tray.rgba").to_vec(),
                32,
                32,
            )
        })
        .map_err(Into::into)
}

#[cfg(not(windows))]
pub fn run_tray_loop(_state: std::sync::Arc<crate::server::AgentState>) -> anyhow::Result<()> {
    tracing::info!("Tray icon runs natively on Windows 10. Press Ctrl+C to exit.");
    loop {
        std::thread::sleep(std::time::Duration::from_secs(60));
    }
}
