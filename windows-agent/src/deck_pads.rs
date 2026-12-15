use crate::auth::sha256_hex;
use crate::config::{AgentConfig, AppLaunchEntry};
use crate::deck_gif::{import_file, read_deck_file, valid_gif};
use crate::protocol::DeckPadInfo;
use anyhow::{bail, Context, Result};
use serde::{Deserialize, Serialize};
use std::path::{Path, PathBuf};

pub const MAX_PADS: usize = 24;
const MAX_STEPS: usize = 8;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeckPad {
    pub id: String,
    pub name: String,
    pub steps: Vec<DeckStep>,
    pub icon_revision: Option<String>,
    #[serde(default = "once")]
    pub repeat_count: u8,
    #[serde(default)]
    pub schedule: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "kind", content = "target", rename_all = "snake_case")]
pub enum DeckStep {
    Launch(String),
    Kill(String),
    Wait(String),
}

pub fn valid_id(s: &str) -> bool {
    uuid::Uuid::parse_str(s).is_ok_and(|id| id.hyphenated().to_string() == s)
}

pub fn valid_revision(s: &str) -> bool {
    s.len() == 64
        && s.bytes()
            .all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
}

pub fn list(cfg: &AgentConfig) -> Vec<DeckPadInfo> {
    cfg.deck_pads
        .iter()
        .take(MAX_PADS)
        .filter(|pad| valid_id(&pad.id))
        .map(|pad| DeckPadInfo {
            id: pad.id.clone(),
            name: pad.name.clone(),
            icon_revision: pad
                .icon_revision
                .as_ref()
                .filter(|s| valid_revision(s))
                .cloned(),
        })
        .collect()
}

fn asset(dir: &Path, revision: &str) -> PathBuf {
    dir.join("deck-icons").join(format!("{revision}.gif"))
}

pub fn load_icon(dir: &Path, cfg: &AgentConfig, id: &str, revision: &str) -> Result<Vec<u8>> {
    if !valid_id(id)
        || !valid_revision(revision)
        || !cfg
            .deck_pads
            .iter()
            .any(|pad| pad.id == id && pad.icon_revision.as_deref() == Some(revision))
    {
        bail!("Icono no encontrado");
    }
    let bytes = read_deck_file(&asset(dir, revision))?;
    if valid_gif(&bytes).is_none() || !sha256_hex(&bytes).eq_ignore_ascii_case(revision) {
        bail!("Icono no encontrado");
    }
    Ok(bytes)
}

pub fn import_icon(dir: &Path, raw: &str) -> Result<String> {
    let path = Path::new(raw);
    if !local_path(path)
        || !path
            .extension()
            .and_then(|s| s.to_str())
            .is_some_and(|s| s.eq_ignore_ascii_case("gif"))
    {
        bail!("Selecciona un archivo GIF local.");
    }
    let bytes = import_file(path)?;
    let revision = sha256_hex(&bytes).to_ascii_lowercase();
    let target = asset(dir, &revision);
    let parent = target
        .parent()
        .context("Directorio de iconos no disponible")?;
    std::fs::create_dir_all(parent)?;
    let tmp = parent.join(format!("{}.tmp", uuid::Uuid::new_v4()));
    std::fs::write(&tmp, &bytes)?;
    if let Err(error) = std::fs::rename(&tmp, &target) {
        let _ = std::fs::remove_file(&tmp);
        return Err(error.into());
    }
    Ok(revision)
}

pub fn remove_unreferenced_icon(dir: &Path, cfg: &AgentConfig, revision: Option<&str>) {
    if let Some(rev) = revision.filter(|s| valid_revision(s)) {
        if !cfg
            .deck_pads
            .iter()
            .any(|pad| pad.icon_revision.as_deref() == Some(rev))
        {
            let _ = std::fs::remove_file(asset(dir, rev));
        }
    }
}

fn local_path(path: &Path) -> bool {
    let s = path.to_string_lossy();
    let b = s.as_bytes();
    if b.len() < 4 || !b[0].is_ascii_alphabetic() || b[1] != b':' || b[2] != b'\\' {
        return false;
    }
    !s[3..]
        .chars()
        .any(|c| c.is_control() || matches!(c, ':' | '*' | '?' | '"' | '<' | '>' | '|' | '/'))
        && s[3..]
            .split('\\')
            .all(|part| !part.is_empty() && !part.ends_with(['.', ' ']))
}

fn shell_name(name: &str) -> bool {
    matches!(
        name.to_ascii_lowercase().as_str(),
        "cmd.exe"
            | "powershell.exe"
            | "pwsh.exe"
            | "powershell_ise.exe"
            | "wt.exe"
            | "windowsterminal.exe"
            | "wscript.exe"
            | "cscript.exe"
            | "mshta.exe"
            | "rundll32.exe"
            | "regsvr32.exe"
            | "wmic.exe"
            | "bash.exe"
            | "wsl.exe"
            | "python.exe"
            | "pythonw.exe"
            | "node.exe"
    )
}

pub(crate) fn approved_launch(entry: &AppLaunchEntry) -> Result<()> {
    if let Some(id) = &entry.start_app_id {
        let id = id.to_ascii_lowercase();
        if !entry.args.is_empty()
            || [
                "powershell",
                "windowsterminal",
                "commandprompt",
                "cmd.exe",
                "wsl.exe",
            ]
            .iter()
            .any(|s| id.contains(*s))
        {
            bail!("Este acceso no admite aplicaciones de terminal o scripts.");
        }
    } else if shell_name(entry.executable.rsplit(['\\', '/']).next().unwrap_or("")) {
        bail!("Este acceso no admite aplicaciones de terminal o scripts.");
    }
    Ok(())
}

fn validated_close_path(raw: &str) -> Result<PathBuf> {
    let path = Path::new(raw);
    if !local_path(path)
        || !path
            .extension()
            .and_then(|p| p.to_str())
            .is_some_and(|ext| ext.eq_ignore_ascii_case("exe"))
    {
        bail!("Para cierre forzado, selecciona la ruta exacta de un .exe local.");
    }
    let file = path
        .file_name()
        .and_then(|p| p.to_str())
        .context("Archivo invalido")?;
    if shell_name(file)
        || file.eq_ignore_ascii_case("pocketdeck-agent.exe")
        || file.eq_ignore_ascii_case("explorer.exe")
    {
        bail!("No se puede cerrar una terminal o un componente de Windows/PocketDeck.");
    }
    // Require a real existing executable, and reject symlinks/reparse aliases into other paths.
    // WindowsApps may deny metadata; an exact process-image path can still be verified at execution.
    let canonical = match path.canonicalize() {
        Ok(p) => {
            if !p.is_file() {
                bail!("Selecciona un archivo .exe, no una carpeta.");
            }
            let canonical = p.to_string_lossy();
            let canonical = canonical.strip_prefix(r"\\?\").unwrap_or(&canonical);
            if !canonical.eq_ignore_ascii_case(raw) {
                bail!("Selecciona el ejecutable real, no un alias o enlace.");
            }
            PathBuf::from(canonical)
        }
        Err(_) => {
            let root = std::env::var("ProgramFiles").unwrap_or_else(|_| r"C:\Program Files".into());
            let windows_apps = Path::new(&root).join("WindowsApps");
            let parent = path.parent().context("Falta la carpeta de la aplicacion")?;
            let package = parent
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or("")
                .to_ascii_lowercase();
            let directly_under_store = parent.parent().is_some_and(|p| {
                p.to_string_lossy()
                    .eq_ignore_ascii_case(&windows_apps.to_string_lossy())
            });
            if !directly_under_store
                || ![
                    "5319275a.whatsappdesktop_",
                    "38833ff26ba1d.whatsappdesktop_",
                ]
                .iter()
                .any(|prefix| package.starts_with(*prefix))
                || !["whatsapp.exe", "whatsapp.root.exe"]
                    .iter()
                    .any(|name| file.eq_ignore_ascii_case(name))
            {
                bail!("No se encontro el .exe. Para WhatsApp, elige la ruta del proceso en ejecucion.");
            }
            path.to_owned()
        }
    };
    let system = std::env::var("SystemRoot").context("SystemRoot no disponible")?;
    let system_prefix = format!("{}\\", system.to_ascii_lowercase().trim_end_matches('\\'));
    if canonical
        .to_string_lossy()
        .to_ascii_lowercase()
        .starts_with(&system_prefix)
    {
        bail!("No se permite cerrar archivos del sistema Windows.");
    }
    if std::env::current_exe()
        .ok()
        .is_some_and(|exe| exe.to_string_lossy().eq_ignore_ascii_case(raw))
    {
        bail!("PocketDeck no se puede cerrar desde un macro.");
    }
    Ok(canonical)
}

fn checked_steps(cfg: &AgentConfig, steps: &[DeckStep]) -> Result<()> {
    if steps.is_empty() || steps.len() > MAX_STEPS {
        bail!("Agrega entre 1 y {MAX_STEPS} pasos.");
    }
    for step in steps {
        match step {
            DeckStep::Launch(id) => approved_launch(
                cfg.find_allowlisted_app(id)
                    .context("Una aplicacion ya no esta autorizada; elige otra.")?,
            )?,
            DeckStep::Kill(path) => {
                validated_close_path(path)?;
            }
            DeckStep::Wait(target) => {
                wait_ms(target)?;
            }
        }
    }
    Ok(())
}

pub fn validate_steps(cfg: &AgentConfig, steps: &[DeckStep]) -> Result<()> {
    checked_steps(cfg, steps)
}

pub fn execute(cfg: &AgentConfig, id: &str) -> Result<String> {
    execute_while(cfg, id, || true)
}

pub fn execute_while(cfg: &AgentConfig, id: &str, active: impl Fn() -> bool) -> Result<String> {
    static RUNNING: std::sync::Mutex<()> = std::sync::Mutex::new(());
    if !active() {
        bail!("PocketDeck Studio está cerrado.");
    }
    let _run = RUNNING
        .try_lock()
        .map_err(|_| anyhow::anyhow!("Ya hay un macro ejecutándose."))?;
    if !valid_id(id) {
        bail!("Acceso de Windows no disponible.");
    }
    let pad = cfg
        .deck_pads
        .iter()
        .find(|p| p.id == id)
        .context("Acceso de Windows no disponible.")?;
    validate_program(cfg, &pad.steps, pad.repeat_count, pad.schedule.as_deref())?;
    for pass in 0..pad.repeat_count {
        for (index, step) in pad.steps.iter().enumerate() {
            if !active() {
                bail!("Macro detenido porque PocketDeck Studio se cerró.");
            }
            let result = match step {
                DeckStep::Launch(id) => cfg
                    .find_allowlisted_app(id)
                    .context("Aplicacion no autorizada")
                    .and_then(crate::windows_system::launch_allowlisted_app),
                DeckStep::Kill(path) => close_exact(path),
                DeckStep::Wait(target) => {
                    let until = std::time::Instant::now()
                        + std::time::Duration::from_millis(wait_ms(target)? as u64);
                    loop {
                        if !active() {
                            bail!("Macro detenido porque PocketDeck Studio se cerró.");
                        }
                        let remaining = until.saturating_duration_since(std::time::Instant::now());
                        if remaining.is_zero() {
                            break;
                        }
                        std::thread::sleep(remaining.min(std::time::Duration::from_millis(100)));
                    }
                    Ok(())
                }
            };
            result.map_err(|_| anyhow::anyhow!(
                "No se pudo completar el paso {} (vuelta {}) de '{}'. Los pasos anteriores no se deshacen.",
                index + 1, pass + 1, pad.name
            ))?;
        }
    }
    Ok(format!("Acceso '{}' completado.", pad.name))
}

pub const fn once() -> u8 {
    1
}

fn wait_ms(raw: &str) -> Result<u32> {
    let millis: u32 = raw.parse().context("Espera inválida")?;
    if raw.len() > 5
        || !raw.bytes().all(|c| c.is_ascii_digit())
        || !(100..=15_000).contains(&millis)
    {
        bail!("Cada espera debe durar de 0.1 a 15 segundos.");
    }
    Ok(millis)
}

pub fn validate_program(
    cfg: &AgentConfig,
    steps: &[DeckStep],
    repeat: u8,
    schedule: Option<&str>,
) -> Result<()> {
    validate_steps(cfg, steps)?;
    if !(1..=5).contains(&repeat) {
        bail!("Un macro admite de 1 a 5 vueltas.");
    }
    let mut total = 0;
    for step in steps {
        if let DeckStep::Wait(target) = step {
            total += wait_ms(target)?;
        }
    }
    if total * u32::from(repeat) > 30_000 {
        bail!("Las esperas sumadas entre todas las vueltas no pueden superar 30 segundos.");
    }
    if let Some(expr) = schedule {
        crate::studio_schedule::Cron::parse(expr)?;
    }
    Ok(())
}

#[cfg(windows)]
fn close_exact(path: &str) -> Result<()> {
    use windows::core::PWSTR;
    use windows::Win32::Foundation::{CloseHandle, HANDLE};
    use windows::Win32::System::Diagnostics::ToolHelp::*;
    use windows::Win32::System::RemoteDesktop::ProcessIdToSessionId;
    use windows::Win32::System::Threading::*;
    struct Handle(HANDLE);
    impl Drop for Handle {
        fn drop(&mut self) {
            unsafe {
                let _ = CloseHandle(self.0);
            }
        }
    }
    let path = validated_close_path(path)?;
    let self_pid = std::process::id();
    let mut self_session = 0;
    unsafe {
        ProcessIdToSessionId(self_pid, &mut self_session)?;
    }
    let snapshot = Handle(unsafe { CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0)? });
    let mut entry = PROCESSENTRY32W {
        dwSize: std::mem::size_of::<PROCESSENTRY32W>() as u32,
        ..Default::default()
    };
    let mut more = unsafe { Process32FirstW(snapshot.0, &mut entry).is_ok() };
    // Handle-based matching avoids acting on a recycled PID between the check and the call.
    let mut buf = vec![0u16; 32768];
    let mut failures = 0;
    let mut opened = 0;
    while more {
        let pid = entry.th32ProcessID;
        let basename = String::from_utf16_lossy(
            &entry.szExeFile[..entry
                .szExeFile
                .iter()
                .position(|&c| c == 0)
                .unwrap_or(entry.szExeFile.len())],
        );
        let mut session = 0;
        if pid != 0
            && pid != self_pid
            && path
                .file_name()
                .is_some_and(|name| name.to_string_lossy().eq_ignore_ascii_case(&basename))
            && unsafe { ProcessIdToSessionId(pid, &mut session).is_ok() }
            && session == self_session
        {
            let Ok(h) = (unsafe {
                OpenProcess(
                    PROCESS_QUERY_LIMITED_INFORMATION | PROCESS_TERMINATE,
                    false,
                    pid,
                )
            }) else {
                failures += 1;
                more = unsafe { Process32NextW(snapshot.0, &mut entry).is_ok() };
                continue;
            };
            let process = Handle(h);
            let mut n = buf.len() as u32;
            if unsafe {
                QueryFullProcessImageNameW(
                    process.0,
                    PROCESS_NAME_WIN32,
                    PWSTR(buf.as_mut_ptr()),
                    &mut n,
                )
                .is_ok()
            } {
                let actual = String::from_utf16_lossy(&buf[..n as usize]);
                if path.to_string_lossy().eq_ignore_ascii_case(&actual) {
                    if unsafe { TerminateProcess(process.0, 1).is_ok() } {
                        opened += 1;
                    } else {
                        failures += 1;
                    }
                }
            }
        }
        more = unsafe { Process32NextW(snapshot.0, &mut entry).is_ok() };
    }
    if failures > 0 {
        bail!("Windows no permitio confirmar todos los cierres.")
    }
    if opened == 0 {
        bail!("La aplicacion no esta abierta con esa ruta.")
    }
    Ok(())
}

#[cfg(not(windows))]
fn close_exact(_path: &str) -> Result<()> {
    bail!("Solo disponible en Windows")
}

#[cfg(test)]
mod tests {
    use super::*;

    const GIF: &[u8] = b"GIF89a\x01\x00\x01\x00\x80\x00\x00\x00\x00\x00\xff\xff\xff\x2c\x00\x00\x00\x00\x01\x00\x01\x00\x00\x02\x02\x44\x01\x00\x3b";
    #[test]
    fn rejects_large_truncated_and_malformed_gifs() {
        assert!(valid_gif(GIF).is_some());
        assert!(valid_gif(&GIF[..GIF.len() - 1]).is_none());
        let mut bad = GIF.to_vec();
        bad[7] = 2;
        assert!(valid_gif(&bad).is_none());
        let mut bad = GIF.to_vec();
        bad[26] = 2;
        assert!(valid_gif(&bad).is_none());
    }

    #[test]
    fn deck_ids_and_assets_are_not_paths() {
        assert!(valid_id("76afc6fb-5b10-46e4-bc5a-8ef59a267f61"));
        assert!(!valid_id("../../outside"));
        assert!(valid_revision(&sha256_hex(GIF).to_ascii_lowercase()));
        assert!(!valid_revision(&format!("../{}", "a".repeat(61))));
        assert!(!local_path(Path::new(r"C:\Users\Sam\..\outside.exe")));
        assert!(!local_path(Path::new(r"\\server\share\app.exe")));
        assert!(!local_path(Path::new(r"C:\App\tool.exe:stream")));
        assert!(local_path(Path::new(r"C:\App\WhatsApp.exe")));
    }

    #[test]
    fn only_metadata_referenced_gif_bytes_are_served() {
        let dir =
            std::env::temp_dir().join(format!("pocketdeck-gif-test-{}", uuid::Uuid::new_v4()));
        let revision = sha256_hex(GIF).to_ascii_lowercase();
        let path = asset(&dir, &revision);
        std::fs::create_dir_all(path.parent().unwrap()).unwrap();
        std::fs::write(&path, GIF).unwrap();
        let id = "76afc6fb-5b10-46e4-bc5a-8ef59a267f61";
        let mut cfg = AgentConfig::default();
        assert!(load_icon(&dir, &cfg, id, &revision).is_err());
        cfg.deck_pads.push(DeckPad {
            id: id.into(),
            name: "Test pad".into(),
            steps: vec![],
            icon_revision: Some(revision.clone()),
            repeat_count: once(),
            schedule: None,
        });
        assert_eq!(load_icon(&dir, &cfg, id, &revision).unwrap(), GIF);
        assert!(load_icon(&dir, &cfg, id, &"0".repeat(64)).is_err());
        let mut altered = GIF.to_vec();
        altered[13] = 17; // Structure still valid, digest must fail.
        std::fs::write(&path, &altered).unwrap();
        assert!(load_icon(&dir, &cfg, id, &revision).is_err());
        std::fs::remove_file(path).unwrap();
        std::fs::remove_dir(dir.join("deck-icons")).unwrap();
        std::fs::remove_dir(dir).unwrap();
    }
    #[test]
    fn missing_or_shell_app_cannot_be_in_macro() {
        let cfg = AgentConfig::default();
        assert!(validate_steps(&cfg, &[DeckStep::Launch("browser".into())]).is_ok());
        assert!(validate_steps(&cfg, &[DeckStep::Launch("terminal".into())]).is_err());
        assert!(validate_steps(&cfg, &[DeckStep::Launch("no-such-app".into())]).is_err());
        assert!(validate_steps(&cfg, &[DeckStep::Kill("WhatsApp.exe".into())]).is_err());
    }

    #[test]
    fn wait_budget_and_legacy_defaults_are_bounded() {
        let cfg = AgentConfig::default();
        let waits = |millis: &str| vec![DeckStep::Wait(millis.into())];
        assert!(validate_program(&cfg, &waits("15000"), 2, Some("0 18 * * 1-5")).is_ok());
        assert!(validate_program(&cfg, &waits("15000"), 3, None).is_err());
        assert!(validate_program(&cfg, &waits("15001"), 1, None).is_err());
        assert!(validate_program(&cfg, &waits("99"), 1, None).is_err());
        assert!(validate_program(&cfg, &waits("100"), 0, None).is_err());
        assert!(validate_program(&cfg, &waits("100"), 6, None).is_err());
        assert!(validate_program(&cfg, &waits("100"), 1, Some("@daily")).is_err());
        let pad: DeckPad =
            serde_json::from_str(r#"{"id":"old","name":"Old","steps":[],"icon_revision":null}"#)
                .unwrap();
        assert_eq!(pad.repeat_count, 1);
        assert!(pad.schedule.is_none());
    }

    #[test]
    fn wait_only_macro_never_overlaps_and_can_cancel_mid_wait() {
        use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
        use std::sync::Arc;
        use std::time::{Duration, Instant};
        let id = uuid::Uuid::new_v4().to_string();
        let mut config = AgentConfig::default();
        config.deck_pads.push(DeckPad {
            id: id.clone(),
            name: "Wait only".into(),
            steps: vec![DeckStep::Wait("2000".into())],
            icon_revision: None,
            repeat_count: 1,
            schedule: None,
        });
        let worker_config = config.clone();
        let worker_id = id.clone();
        let (ready_tx, ready_rx) = std::sync::mpsc::channel();
        let active = Arc::new(AtomicBool::new(true));
        let worker_active = active.clone();
        let worker = std::thread::spawn(move || {
            let calls = AtomicUsize::new(0);
            execute_while(&worker_config, &worker_id, || {
                if calls.fetch_add(1, Ordering::Relaxed) == 1 {
                    let _ = ready_tx.send(());
                }
                worker_active.load(Ordering::Acquire)
            })
        });
        ready_rx.recv_timeout(Duration::from_secs(1)).unwrap();
        assert!(execute(&config, &id)
            .unwrap_err()
            .to_string()
            .contains("Ya hay un macro"));
        let requested = Instant::now();
        active.store(false, Ordering::Release);
        assert!(worker.join().unwrap().is_err());
        assert!(requested.elapsed() < Duration::from_secs(1));
    }
}
