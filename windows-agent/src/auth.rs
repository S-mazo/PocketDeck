use anyhow::{Context, Result};
use chrono::{DateTime, Duration, Utc};
use rand::RngCore;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::net::{IpAddr, Ipv4Addr};
use std::path::{Path, PathBuf};
use std::sync::RwLock;
use subtle::ConstantTimeEq;
use uuid::Uuid;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PairedDevice {
    pub device_id: String,
    pub device_name: String,
    /// SHA-256 hex digest of the bearer token (plaintext token is never stored on disk).
    pub token_sha256: String,
    pub paired_at: DateTime<Utc>,
}

#[derive(Debug, Clone)]
pub struct PendingPairingCode {
    pub code: String,
    pub expires_at: DateTime<Utc>,
}

#[derive(Debug)]
pub struct AuthStore {
    storage_path: PathBuf,
    devices: RwLock<HashMap<String, PairedDevice>>,
    pending_pairing: RwLock<Option<PendingPairingCode>>,
}

impl AuthStore {
    pub fn load_or_create(storage_path: PathBuf) -> Result<Self> {
        let devices = if storage_path.exists() {
            let raw = std::fs::read_to_string(&storage_path)
                .with_context(|| format!("No se pudo leer {}", storage_path.display()))?;
            let list: Vec<PairedDevice> = serde_json::from_str(&raw)
                .with_context(|| format!("Almacén de dispositivos inválido: {}", storage_path.display()))?;
            list.into_iter().map(|d| (d.device_id.clone(), d)).collect()
        } else {
            HashMap::new()
        };

        Ok(Self {
            storage_path,
            devices: RwLock::new(devices),
            pending_pairing: RwLock::new(None),
        })
    }

    /// Generates a cryptographically random one-time pairing code valid for `ttl_seconds`.
    pub fn generate_one_time_pairing_code(&self, ttl_seconds: i64) -> PendingPairingCode {
        let mut raw = [0u8; 16];
        rand::rngs::OsRng.fill_bytes(&mut raw);
        let code = hex::encode(raw).to_uppercase();
        let entry = PendingPairingCode {
            code,
            expires_at: Utc::now() + Duration::seconds(ttl_seconds),
        };
        if let Ok(mut guard) = self.pending_pairing.write() {
            *guard = Some(entry.clone());
        }
        entry
    }

    /// Atomically verifies and consumes the single-use pairing code.
    /// Returns `(device_id, plaintext_auth_token)` on success.
    pub fn redeem_pairing_code(
        &self,
        submitted_code: &str,
        device_name: &str,
    ) -> Result<(String, String)> {
        let mut pending_guard = self
            .pending_pairing
            .write()
            .map_err(|_| anyhow::anyhow!("Bloqueo interno de emparejamiento"))?;

        let Some(pending) = pending_guard.as_ref() else {
            anyhow::bail!(
                "No hay ningún código QR activo. Genera uno desde la bandeja de Windows."
            );
        };

        if Utc::now() > pending.expires_at {
            *pending_guard = None;
            anyhow::bail!("El código QR expiró. Genera un nuevo código en Windows.");
        }

        let clean = submitted_code.trim().to_uppercase();
        let matches = bool::from(clean.as_bytes().ct_eq(pending.code.as_bytes()));
        if !matches {
            anyhow::bail!("Código de emparejamiento inválido.");
        }


        let mut token_bytes = [0u8; 32];
        rand::rngs::OsRng.fill_bytes(&mut token_bytes);
        let auth_token = hex::encode(token_bytes);
        let token_sha256 = sha256_hex(auth_token.as_bytes());
        let device_id = Uuid::new_v4().to_string();

        let sanitized_name = device_name.trim().chars().take(64).collect::<String>();
        let device = PairedDevice {
            device_id: device_id.clone(),
            device_name: if sanitized_name.is_empty() {
                "Teléfono Android".to_string()
            } else {
                sanitized_name
            },
            token_sha256,
            paired_at: Utc::now(),
        };

        {
            let mut devs = self
                .devices
                .write()
                .map_err(|_| anyhow::anyhow!("Error al guardar dispositivo"))?;
            let mut updated = devs.clone();
            updated.insert(device_id.clone(), device);
            persist_devices(&self.storage_path, &updated)?;
            *devs = updated;
        }

        // Consume only after the device has been durably stored.
        *pending_guard = None;
        Ok((device_id, auth_token))
    }

    /// Constant-time verification of a Bearer token against paired devices.
    /// Returns `Some(device_id)` if authorized, `None` if unpaired or revoked.
    pub fn verify_bearer_token(&self, bearer_token: &str) -> Option<String> {
        let trimmed = bearer_token.trim();
        if trimmed.len() < 32 {
            return None;
        }
        let candidate_hash = sha256_hex(trimmed.as_bytes());
        let guard = self.devices.read().ok()?;
        for (id, dev) in guard.iter() {
            if bool::from(candidate_hash.as_bytes().ct_eq(dev.token_sha256.as_bytes())) {
                return Some(id.clone());
            }
        }
        None
    }

    pub fn list_devices(&self) -> Vec<PairedDevice> {
        self.devices
            .read()
            .map(|m| m.values().cloned().collect())
            .unwrap_or_default()
    }

    pub fn revoke_device(&self, device_id: &str) -> Result<bool> {
        let mut devs = self
            .devices
            .write()
            .map_err(|_| anyhow::anyhow!("Error al revocar dispositivo"))?;
        let mut updated = devs.clone();
        let removed = updated.remove(device_id).is_some();
        if removed {
            persist_devices(&self.storage_path, &updated)?;
            *devs = updated;
        }
        Ok(removed)
    }
}

pub fn sha256_hex(bytes: &[u8]) -> String {
    let mut hasher = Sha256::new();
    hasher.update(bytes);
    hex::encode_upper(hasher.finalize())
}

/// Strictly permits RFC1918 private Wi-Fi LAN IPv4 addresses (plus loopback for local testing).
pub fn is_private_lan_ip(ip: IpAddr, allow_loopback: bool) -> bool {
    match ip {
        IpAddr::V4(v4) => is_private_ipv4(v4, allow_loopback),
        IpAddr::V6(_) => false,
    }
}

pub fn is_private_ipv4(ip: Ipv4Addr, allow_loopback: bool) -> bool {
    let [a, b, _, _] = ip.octets();
    let rfc1918 = a == 10 || (a == 172 && (16..=31).contains(&b)) || (a == 192 && b == 168);
    let loopback = allow_loopback && ip.is_loopback();
    (rfc1918 || loopback) && !ip.is_link_local() && !ip.is_multicast()
}

fn persist_devices(path: &Path, map: &HashMap<String, PairedDevice>) -> Result<()> {
    use std::io::Write;
    let parent = path.parent().filter(|p| !p.as_os_str().is_empty()).unwrap_or_else(|| Path::new("."));
    std::fs::create_dir_all(parent)?;
    let list: Vec<&PairedDevice> = map.values().collect();
    let json = serde_json::to_vec_pretty(&list)?;
    let temporary = parent.join(format!(".devices-{}.tmp", Uuid::new_v4()));
    let mut file = std::fs::OpenOptions::new().write(true).create_new(true).open(&temporary)?;
    let result = (|| -> Result<()> {
        file.write_all(&json)?;
        file.sync_all()?;
        drop(file);
        // std::fs::rename replaces an existing destination on Windows.
        std::fs::rename(&temporary, path)?;
        Ok(())
    })();
    if result.is_err() {
        let _ = std::fs::remove_file(&temporary);
    }
    result.with_context(|| format!("No se pudo guardar {}", path.display()))
}
#[cfg(test)]
mod tests {
    use super::*;

    struct TestDir(PathBuf);
    impl TestDir {
        fn new() -> Self {
            let path = std::env::temp_dir().join(format!("pocketdeck-auth-test-{}", Uuid::new_v4()));
            std::fs::create_dir_all(&path).unwrap();
            Self(path)
        }
    }
    impl Drop for TestDir {
        fn drop(&mut self) {
            let _ = std::fs::remove_dir_all(&self.0);
        }
    }

    #[test]
    fn pairing_failure_preserves_code_and_retry_survives_reload() {
        let dir = TestDir::new();
        let path = dir.0.join("devices.json");
        let store = AuthStore::load_or_create(path.clone()).unwrap();
        let code = store.generate_one_time_pairing_code(300).code;
        std::fs::create_dir(&path).unwrap();
        assert!(store.redeem_pairing_code(&code, "Phone").is_err());
        assert!(store.list_devices().is_empty());
        std::fs::remove_dir(&path).unwrap();
        let (id, token) = store.redeem_pairing_code(&code, "Phone").unwrap();
        assert!(store.redeem_pairing_code(&code, "Phone").is_err());
        let reloaded = AuthStore::load_or_create(path).unwrap();
        assert_eq!(reloaded.verify_bearer_token(&token), Some(id));
    }

    #[test]
    fn revoke_failure_preserves_authorization_and_success_survives_reload() {
        let dir = TestDir::new();
        let path = dir.0.join("devices.json");
        let backup = dir.0.join("backup.json");
        let store = AuthStore::load_or_create(path.clone()).unwrap();
        let code = store.generate_one_time_pairing_code(300).code;
        let (id, token) = store.redeem_pairing_code(&code, "Phone").unwrap();
        std::fs::rename(&path, &backup).unwrap();
        std::fs::create_dir(&path).unwrap();
        assert!(store.revoke_device(&id).is_err());
        assert_eq!(store.verify_bearer_token(&token), Some(id.clone()));
        std::fs::remove_dir(&path).unwrap();
        std::fs::rename(&backup, &path).unwrap();
        assert!(store.revoke_device(&id).unwrap());
        assert!(!store.revoke_device(&id).unwrap());
        assert!(AuthStore::load_or_create(path).unwrap().verify_bearer_token(&token).is_none());
    }

    #[test]
    fn malformed_store_is_rejected() {
        let dir = TestDir::new();
        let path = dir.0.join("devices.json");
        std::fs::write(&path, b"{").unwrap();
        assert!(AuthStore::load_or_create(path).is_err());
    }
}
