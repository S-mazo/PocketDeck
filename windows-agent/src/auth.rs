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
            let list: Vec<PairedDevice> = serde_json::from_str(&raw).unwrap_or_default();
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

        // One-time use: invalidate immediately upon successful match.
        *pending_guard = None;
        drop(pending_guard);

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
            devs.insert(device_id.clone(), device);
            persist_devices(&self.storage_path, &devs)?;
        }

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
        let removed = devs.remove(device_id).is_some();
        if removed {
            persist_devices(&self.storage_path, &devs)?;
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
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)?;
    }
    let list: Vec<&PairedDevice> = map.values().collect();
    let json = serde_json::to_string_pretty(&list)?;
    std::fs::write(path, json)?;
    Ok(())
}
