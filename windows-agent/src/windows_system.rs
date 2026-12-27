use crate::config::AppLaunchEntry;
use anyhow::Result;

use std::process::Command;

#[derive(Debug, Clone)]
pub struct WindowsVersionInfo {
    pub build: u32,
    pub display_version: String,
}

#[cfg(windows)]
pub fn detect_windows_version() -> WindowsVersionInfo {
    use windows::core::PCWSTR;
    use windows::Win32::System::Registry::{
        RegCloseKey, RegOpenKeyExW, RegQueryValueExW, HKEY, HKEY_LOCAL_MACHINE, KEY_READ, REG_SZ,
    };

    fn read_reg_string(subkey: &str, value_name: &str) -> Option<String> {
        use std::ffi::OsStr;
        use std::os::windows::ffi::OsStrExt;

        let wide_sub: Vec<u16> = OsStr::new(subkey).encode_wide().chain(Some(0)).collect();
        let wide_val: Vec<u16> = OsStr::new(value_name)
            .encode_wide()
            .chain(Some(0))
            .collect();
        let mut hkey = HKEY::default();
        unsafe {
            if RegOpenKeyExW(
                HKEY_LOCAL_MACHINE,
                PCWSTR(wide_sub.as_ptr()),
                0,
                KEY_READ,
                &mut hkey,
            )
            .is_err()
            {
                return None;
            }
            let mut buf = vec![0u16; 128];
            let mut size = (buf.len() * 2) as u32;
            let mut kind = REG_SZ;
            let ok = RegQueryValueExW(
                hkey,
                PCWSTR(wide_val.as_ptr()),
                None,
                Some(&mut kind),
                Some(buf.as_mut_ptr() as *mut u8),
                Some(&mut size),
            )
            .is_ok();
            let _ = RegCloseKey(hkey);
            if ok && size >= 2 {
                let len = (size as usize / 2).saturating_sub(1);
                return Some(String::from_utf16_lossy(&buf[..len]));
            }
        }
        None
    }

    let key = r"SOFTWARE\Microsoft\Windows NT\CurrentVersion";
    let build = read_reg_string(key, "CurrentBuildNumber")
        .and_then(|s| s.parse::<u32>().ok())
        .unwrap_or(19045);
    let display = read_reg_string(key, "DisplayVersion")
        .or_else(|| read_reg_string(key, "ReleaseId"))
        .unwrap_or_else(|| "Windows 10".to_string());

    WindowsVersionInfo {
        build,
        display_version: display,
    }
}

#[cfg(not(windows))]
pub fn detect_windows_version() -> WindowsVersionInfo {
    WindowsVersionInfo {
        build: 19045,
        display_version: "22H2 (non-Windows build)".to_string(),
    }
}

/// Launches ONLY an explicitly allowlisted application directly via `Command::new`,
/// never through `cmd /c` or PowerShell, preventing command injection.
pub fn launch_allowlisted_app(entry: &AppLaunchEntry) -> Result<()> {
    #[cfg(windows)]
    if let Some(id) = &entry.start_app_id {
        if !valid_start_app_id(id) || !entry.args.is_empty() {
            anyhow::bail!("Identificador de aplicación no válido");
        }
        let windows = std::env::var_os("SystemRoot")
            .ok_or_else(|| anyhow::anyhow!("SystemRoot no disponible"))?;
        Command::new(std::path::PathBuf::from(windows).join("explorer.exe"))
            .arg(format!(r"shell:AppsFolder\{id}"))
            .spawn()?;
        return Ok(());
    }
    let exe = entry.executable.trim();
    if exe.is_empty() {
        anyhow::bail!("Ruta de aplicación vacía para '{}'.", entry.name);
    }
    Command::new(exe)
        .args(&entry.args)
        .spawn()
        .map_err(|e| {
            anyhow::anyhow!(
                "No se pudo abrir '{}' ({}): {}. Edita config.json en %APPDATA%\\PocketDeck si la ruta es distinta.",
                entry.name,
                exe,
                e
            )
        })?;
    Ok(())
}

pub fn valid_start_app_id(id: &str) -> bool {
    !id.is_empty()
        && id.len() <= 260
        && id
            .bytes()
            .all(|c| c.is_ascii_alphanumeric() || b"._!{}() -".contains(&c))
}

pub fn pairing_uri(
    host: &str,
    port: u16,
    code: &str,
    fingerprint_sha256: &str,
    pc_name: &str,
) -> Result<String> {
    let mut uri = url::Url::parse("pocketdeck://pair")?;
    uri.query_pairs_mut()
        .append_pair("host", host)
        .append_pair("port", &port.to_string())
        .append_pair("code", code)
        .append_pair("fp", fingerprint_sha256)
        .append_pair("pc", pc_name);
    Ok(uri.to_string())
}
#[cfg(windows)]
pub fn show_system_notification(title: &str, body: &str) {
    let _ = winrt_notification::Toast::new(winrt_notification::Toast::POWERSHELL_APP_ID)
        .title(title)
        .text1(body)
        .show();
}

#[cfg(not(windows))]
pub fn show_system_notification(title: &str, body: &str) {
    tracing::info!(title, body, "System notification");
}

#[cfg(windows)]
pub fn show_error_dialog(title: &str, body: &str) {
    use std::ffi::OsStr;
    use std::os::windows::ffi::OsStrExt;
    use windows::core::PCWSTR;
    use windows::Win32::UI::WindowsAndMessaging::{MessageBoxW, MB_ICONERROR, MB_OK};

    let wide_title: Vec<u16> = OsStr::new(title).encode_wide().chain(Some(0)).collect();
    let wide_body: Vec<u16> = OsStr::new(body).encode_wide().chain(Some(0)).collect();
    unsafe {
        let _ = MessageBoxW(
            None,
            PCWSTR(wide_body.as_ptr()),
            PCWSTR(wide_title.as_ptr()),
            MB_OK | MB_ICONERROR,
        );
    }
}

#[cfg(not(windows))]
pub fn show_error_dialog(title: &str, body: &str) {
    eprintln!("{title}: {body}");
}
