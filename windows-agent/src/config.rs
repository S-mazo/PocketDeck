#[cfg(windows)]
#[path = "tls_windows.rs"]
mod tls_windows;
use crate::auth::{is_private_ipv4, sha256_hex};
use crate::protocol::AllowlistedAppInfo;
use anyhow::{Context, Result};
use rcgen::{CertificateParams, DistinguishedName, DnType, KeyPair, SanType};
use rustls::pki_types::{CertificateDer, PrivateKeyDer};
use serde::{Deserialize, Serialize};
use std::net::Ipv4Addr;
use std::path::{Path, PathBuf};
use std::sync::Arc;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppLaunchEntry {
    pub id: String,
    pub name: String,
    pub executable: String,
    pub args: Vec<String>,
    pub icon_hint: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub start_app_id: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AgentConfig {
    #[serde(default)]
    pub lan_interface: Option<String>,
    pub port: u16,
    pub pc_name: String,
    pub allowlisted_apps: Vec<AppLaunchEntry>,
    #[serde(default)]
    pub deck_pads: Vec<crate::deck_pads::DeckPad>,
    #[serde(default)]
    pub phone_decks: std::collections::BTreeMap<String, Vec<crate::phone_deck::PhoneDeckButton>>,
    #[serde(default)]
    pub phone_edits: std::collections::BTreeMap<String, crate::phone_deck::PhoneDeckEdit>,
    #[serde(default)]
    pub editable_phone_decks: std::collections::BTreeSet<String>,
    #[serde(default)]
    pub phone_edit_results: std::collections::BTreeMap<String, String>,
}

impl Default for AgentConfig {
    fn default() -> Self {
        let host = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "Windows-10-PC".to_string());
        Self {
            lan_interface: None,
            port: 8443,
            pc_name: host,
            allowlisted_apps: default_windows_allowlist(),
            deck_pads: Vec::new(),
            phone_decks: Default::default(),
            phone_edits: Default::default(),
            editable_phone_decks: Default::default(),
            phone_edit_results: Default::default(),
        }
    }
}

pub fn default_windows_allowlist() -> Vec<AppLaunchEntry> {
    let local_app_data = std::env::var("LOCALAPPDATA").unwrap_or_default();
    let app_data = std::env::var("APPDATA").unwrap_or_default();
    vec![
        AppLaunchEntry {
            id: "spotify".into(),
            name: "Spotify".into(),
            executable: format!(r"{}\Spotify\Spotify.exe", app_data),
            args: vec![],
            icon_hint: "music".into(),
            start_app_id: None,
        },
        AppLaunchEntry {
            id: "discord".into(),
            name: "Discord".into(),
            executable: format!(r"{}\Discord\Update.exe", local_app_data),
            args: vec!["--processStart".into(), "Discord.exe".into()],
            icon_hint: "chat".into(),
            start_app_id: None,
        },
        AppLaunchEntry {
            id: "browser".into(),
            name: "Microsoft Edge".into(),
            executable: r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe".into(),
            args: vec![],
            icon_hint: "browser".into(),
            start_app_id: None,
        },
        AppLaunchEntry {
            id: "obs".into(),
            name: "OBS Studio".into(),
            executable: r"C:\Program Files\obs-studio\bin\64bit\obs64.exe".into(),
            args: vec![],
            icon_hint: "video".into(),
            start_app_id: None,
        },
        AppLaunchEntry {
            id: "vlc".into(),
            name: "VLC Media Player".into(),
            executable: r"C:\Program Files\VideoLAN\VLC\vlc.exe".into(),
            args: vec![],
            icon_hint: "play".into(),
            start_app_id: None,
        },
        AppLaunchEntry {
            id: "terminal".into(),
            name: "Windows Terminal".into(),
            executable: "wt.exe".into(),
            args: vec![],
            icon_hint: "terminal".into(),
            start_app_id: None,
        },
        AppLaunchEntry {
            id: "calculator".into(),
            name: "Calculadora".into(),
            executable: "calc.exe".into(),
            args: vec![],
            icon_hint: "apps".into(),
            start_app_id: None,
        },
    ]
}

impl AgentConfig {
    pub fn load_or_create(data_dir: &Path) -> Result<Self> {
        let cfg_path = data_dir.join("config.json");
        if cfg_path.exists() {
            let raw = std::fs::read_to_string(&cfg_path)?;
            if let Ok(parsed) = serde_json::from_str::<AgentConfig>(&raw) {
                return Ok(parsed);
            }
        }
        std::fs::create_dir_all(data_dir)?;
        let default_cfg = Self::default();
        std::fs::write(&cfg_path, serde_json::to_string_pretty(&default_cfg)?)?;
        Ok(default_cfg)
    }

    pub fn allowlisted_info(&self) -> Vec<AllowlistedAppInfo> {
        self.allowlisted_apps
            .iter()
            .map(|a| AllowlistedAppInfo {
                id: a.id.clone(),
                name: a.name.clone(),
                icon_hint: a.icon_hint.clone(),
            })
            .collect()
    }

    pub fn find_allowlisted_app(&self, app_id: &str) -> Option<&AppLaunchEntry> {
        self.allowlisted_apps.iter().find(|a| a.id == app_id)
    }
}

pub fn app_data_dir() -> PathBuf {
    if let Ok(appdata) = std::env::var("APPDATA") {
        PathBuf::from(appdata).join("PocketDeck")
    } else {
        PathBuf::from(".pocketdeck")
    }
}

fn is_likely_virtual_interface(name: &str) -> bool {
    let lower = name.to_ascii_lowercase();
    const VIRTUAL_MARKERS: &[&str] = &[
        "vethernet",
        "vmware",
        "virtualbox",
        "vbox",
        "host-only",
        "hyper-v",
        "wsl",
        "docker",
        "tailscale",
        "radmin",
        "hamachi",
        "zerotier",
        "wireguard",
        "nordlynx",
        "proton",
        "bluetooth",
        "loopback",
        "teredo",
        "isatap",
        "gameloop",
        "npcap",
        "conexión de área local*",
        "local area connection*",
    ];
    VIRTUAL_MARKERS.iter().any(|m| lower.contains(m))
}

fn is_virtualbox_host_only_subnet(ip: Ipv4Addr) -> bool {
    let o = ip.octets();
    o[0] == 192 && o[1] == 168 && o[2] == 56
}

fn is_wifi_interface(name: &str) -> bool {
    let lower = name.to_ascii_lowercase();
    lower.contains("wi-fi") || lower.contains("wifi") || lower.contains("wlan") || lower.contains("wireless")
}

/// Selects the best private LAN IPv4 interface from a list of `(name, ip)` pairs,
/// deprioritizing virtual/VPN/host-only adapters so auto-detection picks the real LAN/Wi-Fi.
pub fn select_best_private_lan_ipv4(
    interfaces: &[(String, std::net::IpAddr)],
    default_ip: Option<std::net::IpAddr>,
) -> Option<Ipv4Addr> {
    let default_v4 = match default_ip {
        Some(std::net::IpAddr::V4(v4)) if is_private_ipv4(v4, false) => Some(v4),
        _ => None,
    };

    interfaces
        .iter()
        .filter_map(|(name, ip)| {
            let std::net::IpAddr::V4(v4) = *ip else {
                return None;
            };
            if !is_private_ipv4(v4, false) {
                return None;
            }
            let virtual_iface = is_likely_virtual_interface(name);
            let vbox_subnet = is_virtualbox_host_only_subnet(v4);
            let is_default = default_v4 == Some(v4);
            let mut score: i32 = 0;
            if !virtual_iface {
                score += 100;
            }
            if !vbox_subnet {
                score += 50;
            }
            if is_default {
                score += 25;
            }
            if is_wifi_interface(name) {
                score += 15;
            }
            if v4.octets()[0] == 192 && v4.octets()[1] == 168 && !vbox_subnet {
                score += 10;
            }
            Some((score, v4))
        })
        .max_by_key(|(score, _)| *score)
        .map(|(_, v4)| v4)
}

/// Selects the active private LAN IPv4 interface so the server never binds publicly.
pub fn detect_private_lan_ipv4() -> Result<Ipv4Addr> {
    let default_ip = local_ip_address::local_ip().ok();
    if let Ok(ifaces) = local_ip_address::list_afinet_netifas() {
        if let Some(best) = select_best_private_lan_ipv4(&ifaces, default_ip) {
            return Ok(best);
        }
    }
    if let Some(std::net::IpAddr::V4(v4)) = default_ip {
        if is_private_ipv4(v4, false) {
            return Ok(v4);
        }
    }
    anyhow::bail!(
        "No se detectó ninguna interfaz de red Wi-Fi/LAN privada (192.168.x.x, 10.x.x.x o 172.16-31.x.x)."
    )
}

pub struct TlsIdentity {
    pub server_config: Arc<rustls::ServerConfig>,
    pub fingerprint_sha256: String,
}

/// Loads or generates a self-signed TLS certificate scoped strictly to the PC's private LAN IP.
pub fn load_or_generate_tls_identity(data_dir: &Path, lan_ip: Ipv4Addr) -> Result<TlsIdentity> {
    #[cfg(windows)]
    let (cert_pem, key_pem) = {
        let dir = tls_windows::TlsDir::open(data_dir).context("No se pudo proteger el directorio TLS")?;
        let ip_changed = if dir.exists("server_ip.txt")? {
            String::from_utf8(dir.read("server_ip.txt")?)?.trim() != lan_ip.to_string()
        } else { true };
        if !dir.exists("server_cert.pem")? || !dir.exists("server_key.pem")? || ip_changed {
            let mut params = CertificateParams::default();
            let mut dn = DistinguishedName::new();
            dn.push(DnType::CommonName, "PocketDeck Local Windows Agent");
            params.distinguished_name = dn;
            params.subject_alt_names = vec![SanType::IpAddress(std::net::IpAddr::V4(lan_ip))];
            let key_pair = KeyPair::generate()?;
            let cert = params.self_signed(&key_pair)?;
            dir.write("server_key.pem", key_pair.serialize_pem().as_bytes())?;
            dir.write("server_cert.pem", cert.pem().as_bytes())?;
            dir.write("server_ip.txt", lan_ip.to_string().as_bytes())?;
        }
        (dir.read("server_cert.pem")?, dir.read("server_key.pem")?)
    };
    #[cfg(not(windows))]
    let (cert_pem, key_pem) = {
    std::fs::create_dir_all(data_dir)?;
    let cert_path = data_dir.join("server_cert.pem");
    let key_path = data_dir.join("server_key.pem");
    let ip_marker_path = data_dir.join("server_ip.txt");

    let ip_changed = std::fs::read_to_string(&ip_marker_path)
        .map(|s| s.trim() != lan_ip.to_string())
        .unwrap_or(true);

    if !cert_path.exists() || !key_path.exists() || ip_changed {
        let mut params = CertificateParams::default();
        let mut dn = DistinguishedName::new();
        dn.push(DnType::CommonName, "PocketDeck Local Windows Agent");
        params.distinguished_name = dn;
        params.subject_alt_names = vec![SanType::IpAddress(std::net::IpAddr::V4(lan_ip))];

        let key_pair = KeyPair::generate()?;
        let cert = params.self_signed(&key_pair)?;
        std::fs::write(&cert_path, cert.pem())?;
        std::fs::write(&key_path, key_pair.serialize_pem())?;
        std::fs::write(&ip_marker_path, lan_ip.to_string())?;
    }

    let cert_pem = std::fs::read(&cert_path)?;
    let key_pem = std::fs::read(&key_path)?;


    (cert_pem, key_pem)
    };

    let mut cert_reader = std::io::BufReader::new(cert_pem.as_slice());
    let certs: Vec<CertificateDer<'static>> = rustls_pemfile::certs(&mut cert_reader)
        .collect::<std::result::Result<Vec<_>, _>>()
        .context("Certificado PEM inválido")?;

    let leaf = certs
        .first()
        .context("No se encontró certificado hoja TLS")?;
    let fingerprint_sha256 = sha256_hex(leaf.as_ref());

    let mut key_reader = std::io::BufReader::new(key_pem.as_slice());
    let private_key: PrivateKeyDer<'static> =
        rustls_pemfile::private_key(&mut key_reader)?.context("Clave privada TLS faltante")?;

    let server_config = rustls::ServerConfig::builder()
        .with_no_client_auth()
        .with_single_cert(certs, private_key)?;

    Ok(TlsIdentity {
        server_config: Arc::new(server_config),
        fingerprint_sha256,
    })
}

impl AgentConfig {
    /// Resolve an explicitly selected interface by name, without falling back to another NIC.
    pub fn lan_ipv4(&self) -> Result<Ipv4Addr> {
        let Some(selected) = self.lan_interface.as_deref() else {
            return detect_private_lan_ipv4();
        };
        let interfaces =
            local_ip_address::list_afinet_netifas().context("Could not list network interfaces")?;
        if let Some(ip) = interfaces.iter().find_map(|(name, ip)| match ip {
            std::net::IpAddr::V4(v4)
                if name.eq_ignore_ascii_case(selected) && is_private_ipv4(*v4, false) =>
            {
                Some(*v4)
            }
            _ => None,
        }) {
            return Ok(ip);
        }
        let available: Vec<String> = interfaces
            .into_iter()
            .filter_map(|(name, ip)| match ip {
                std::net::IpAddr::V4(v4) if is_private_ipv4(v4, false) => {
                    Some(format!("{name} ({v4})"))
                }
                _ => None,
            })
            .collect();
        let avail_text = if available.is_empty() {
            "ninguna".to_string()
        } else {
            available.join(", ")
        };
        anyhow::bail!(
            "No se encontró la interfaz '{selected}' con IPv4 privada.\nInterfaces disponibles: {avail_text}.\nEdita %APPDATA%\\PocketDeck\\config.json y cambia \"lan_interface\" al nombre correcto o a null para autodetección."
        )
    }
}

pub fn save_config(cfg: &AgentConfig) -> Result<()> {
    let dir = app_data_dir();
    let tmp = dir.join(format!("config.{}.tmp", uuid::Uuid::new_v4()));
    std::fs::write(&tmp, serde_json::to_vec_pretty(cfg)?)?;
    if let Err(err) = std::fs::rename(&tmp, dir.join("config.json")) {
        let _ = std::fs::remove_file(tmp);
        return Err(err.into());
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::IpAddr;

    #[test]
    fn prefers_wifi_over_virtual_and_host_only_adapters() {
        let interfaces = vec![
            ("vEthernet (GameLoop vSwitc)".to_string(), IpAddr::V4(Ipv4Addr::new(172, 21, 160, 1))),
            ("Ethernet 2".to_string(), IpAddr::V4(Ipv4Addr::new(192, 168, 56, 1))),
            ("Tailscale".to_string(), IpAddr::V4(Ipv4Addr::new(100, 95, 7, 36))),
            ("Wi-Fi".to_string(), IpAddr::V4(Ipv4Addr::new(192, 168, 1, 60))),
        ];
        let picked = select_best_private_lan_ipv4(
            &interfaces,
            Some(IpAddr::V4(Ipv4Addr::new(192, 168, 56, 1))),
        );
        assert_eq!(picked, Some(Ipv4Addr::new(192, 168, 1, 60)));
    }

    #[test]
    fn falls_back_to_virtual_adapter_only_if_no_physical_exists() {
        let interfaces = vec![
            ("vEthernet (Default Switch)".to_string(), IpAddr::V4(Ipv4Addr::new(172, 21, 160, 1))),
        ];
        let picked = select_best_private_lan_ipv4(&interfaces, None);
        assert_eq!(picked, Some(Ipv4Addr::new(172, 21, 160, 1)));
    }
}



#[cfg(all(test, windows))]
mod tls_windows_tests {
    use super::*;
    #[test]
    fn tls_identity_reuses_existing_certificate_and_rejects_hardlinks() -> Result<()> {
        let dir = std::env::temp_dir().join(format!("pocketdeck-tls-test-{}", uuid::Uuid::new_v4()));
        let result = (|| -> Result<()> {
            let ip = Ipv4Addr::new(192, 168, 1, 25);
            let first = load_or_generate_tls_identity(&dir, ip)?;
            let cert = std::fs::read(dir.join("server_cert.pem"))?;
            let key = std::fs::read(dir.join("server_key.pem"))?;
            let second = load_or_generate_tls_identity(&dir, ip)?;
            assert_eq!(first.fingerprint_sha256, second.fingerprint_sha256);
            assert_eq!(cert, std::fs::read(dir.join("server_cert.pem"))?);
            assert_eq!(key, std::fs::read(dir.join("server_key.pem"))?);
            let status = std::process::Command::new("powershell.exe")
                .args(["-NoProfile", "-NonInteractive", "-Command", r#"
                    $ErrorActionPreference = 'Stop'
                    $sid = [System.Security.Principal.WindowsIdentity]::GetCurrent().User.Value
                    foreach ($p in @($env:PD_TEST_DIR, (Join-Path $env:PD_TEST_DIR 'server_key.pem'))) {
                        if ($p -eq $env:PD_TEST_DIR) { $acl = [System.IO.Directory]::GetAccessControl($p) } else { $acl = [System.IO.File]::GetAccessControl($p) }
                        if (!$acl.AreAccessRulesProtected) { exit 1 }
                        $rules = $acl.GetAccessRules($true, $true, [System.Security.Principal.SecurityIdentifier])
                        if ($rules.Count -ne 2) { exit 2 }
                        foreach ($rule in $rules) {
                            if ($rule.IdentityReference.Value -notin @($sid, 'S-1-5-18')) { exit 3 }
                        }
                    }
                "#])
                .env("PD_TEST_DIR", &dir)
                .status()?;
            assert!(status.success(), "ACL TLS inesperada");
            std::fs::hard_link(dir.join("server_key.pem"), dir.join("linked-key.pem"))?;
            assert!(load_or_generate_tls_identity(&dir, ip).is_err());
            Ok(())
        })();
        let _ = std::fs::remove_dir_all(&dir);
        result
    }
}



#[cfg(all(test, windows))]
mod tls_reparse_tests {
    #[test]
    fn rejects_directory_junction() -> anyhow::Result<()> {
        let root = std::env::temp_dir().join(format!("pocketdeck-junction-test-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir(&root)?;
        let target = root.join("target");
        let junction = root.join("junction");
        let result = (|| -> anyhow::Result<()> {
            std::fs::create_dir(&target)?;
            let status = std::process::Command::new("cmd.exe")
                .args(["/d", "/c", "mklink", "/J"])
                .arg(&junction).arg(&target).output()?;
            anyhow::ensure!(status.status.success(), "No se pudo crear la unión de prueba");
            assert!(super::tls_windows::TlsDir::open(&junction).is_err());
            Ok(())
        })();
        let _ = std::fs::remove_dir(&junction);
        let _ = std::fs::remove_dir_all(&root);
        result
    }
}
