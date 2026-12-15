//! Safe display metadata for the Deck stored on a paired phone.
use anyhow::{bail, Result};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashSet};

pub const MAX_BUTTONS: usize = 256;

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct PhoneDeckEdit {
    pub id: String,
    pub expected: Vec<PhoneDeckButton>,
    pub desired: Vec<PhoneDeckButton>,
}

pub fn edit_token(buttons: &[PhoneDeckButton]) -> String {
    crate::auth::sha256_hex(&serde_json::to_vec(buttons).unwrap_or_default())
}

pub fn prepare_edit(
    old: &[PhoneDeckButton], token: &str, id: u64,
    title: Option<&str>, subtitle: Option<&str>, movement: i32,
) -> Result<PhoneDeckEdit> {
    if edit_token(old) != token {
        bail!("El deck cambió. Actualiza la vista y vuelve a intentarlo.");
    }
    if !(-1..=1).contains(&movement) {
        bail!("La dirección no es válida.");
    }
    let at = old.iter().position(|b| b.id == id)
        .ok_or_else(|| anyhow::anyhow!("El botón ya no existe."))?;
    let mut desired = old.to_vec();
    if let Some(title) = title {
        let title = clean(title, 80);
        if title.is_empty() { bail!("Escribe un nombre para el botón."); }
        desired[at].title = title;
    }
    if let Some(subtitle) = subtitle {
        desired[at].subtitle = clean(subtitle, 100);
    }
    let dest = at as i32 + movement;
    if dest < 0 || dest as usize >= old.len() { bail!("El botón ya está en ese extremo."); }
    if at != dest as usize { desired.swap(at, dest as usize); }
    if desired == old { bail!("No hay cambios para guardar."); }
    Ok(PhoneDeckEdit { id: uuid::Uuid::new_v4().to_string(), expected: old.to_vec(), desired })
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct PhoneDeckButton {
    pub id: u64,
    pub title: String,
    pub subtitle: String,
    pub kind: PhoneDeckKind,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum PhoneDeckKind {
    LaunchApp,
    ApplyProfile,
    SwitchOutput,
    PlayPause,
    NextTrack,
    PrevTrack,
    ToggleMute,
    VolumeStepUp,
    VolumeStepDown,
}

impl PhoneDeckKind {
    pub fn label(self) -> &'static str {
        use PhoneDeckKind::*;
        match self {
            LaunchApp => "Abrir aplicación",
            ApplyProfile => "Perfil del teléfono",
            SwitchOutput => "Cambiar salida",
            PlayPause => "Reproducir / pausar",
            NextTrack => "Siguiente canción",
            PrevTrack => "Canción anterior",
            ToggleMute => "Silenciar / activar",
            VolumeStepUp => "Subir volumen",
            VolumeStepDown => "Bajar volumen",
        }
    }
}

/// A full, ordered snapshot belongs to one authenticated phone, never to the Windows macro list.
pub fn merge(
    decks: &mut BTreeMap<String, Vec<PhoneDeckButton>>,
    device_id: &str,
    mut buttons: Vec<PhoneDeckButton>,
) -> Result<bool> {
    if buttons.len() > MAX_BUTTONS {
        bail!("El Deck supera el límite de 256 botones sincronizables.");
    }
    let mut ids = HashSet::new();
    for button in &mut buttons {
        if button.id == 0 || !ids.insert(button.id) {
            bail!("Hay IDs de botón inválidos o duplicados.");
        }
        button.title = clean(&button.title, 80);
        button.subtitle = clean(&button.subtitle, 100);
        if button.title.is_empty() {
            bail!("Un botón no tiene nombre.");
        }
    }
    if decks.get(device_id) == Some(&buttons) {
        return Ok(false);
    }
    decks.insert(device_id.to_string(), buttons);
    Ok(true)
}

fn clean(raw: &str, max: usize) -> String {
    raw.chars()
        .filter(|ch| !ch.is_control())
        .collect::<String>()
        .trim()
        .chars()
        .take(max)
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn button(id: u64) -> PhoneDeckButton {
        PhoneDeckButton {
            id,
            title: "Spotify".into(),
            subtitle: "Abrir app".into(),
            kind: PhoneDeckKind::LaunchApp,
        }
    }

    #[test]
    fn optimistic_local_edit_preserves_button_kind_and_detects_stale_view() {
        let old = [button(1), button(2)];
        let result = prepare_edit(&old, &edit_token(&old), 1, Some("Nuevo"), Some(""), 1).unwrap();
        assert_eq!(result.expected, old);
        assert_eq!(result.desired[1].id, 1);
        assert_eq!(result.desired[1].title, "Nuevo");
        assert_eq!(result.desired[1].kind, old[0].kind);
        assert!(prepare_edit(&old, &edit_token(&[button(2)]), 1, Some("No"), None, 0).is_err());
        assert!(prepare_edit(&old, &edit_token(&old), 1, None, None, -1).is_err());
    }

    #[test]
    fn ordered_snapshots_update_only_their_own_device() {
        let mut decks = BTreeMap::new();
        assert!(merge(&mut decks, "a", vec![button(2), button(1)]).unwrap());
        assert!(merge(&mut decks, "b", vec![button(1)]).unwrap());
        assert!(!merge(&mut decks, "a", vec![button(2), button(1)]).unwrap());
        assert_eq!(decks["a"].iter().map(|b| b.id).collect::<Vec<_>>(), [2, 1]);
        assert!(merge(&mut decks, "a", vec![]).unwrap());
        assert!(decks["a"].is_empty());
        assert_eq!(decks["b"], [button(1)]);
    }

    #[test]
    fn invalid_snapshot_does_not_remove_previous_buttons() {
        let mut decks = BTreeMap::new();
        merge(&mut decks, "phone", vec![button(1)]).unwrap();
        assert!(merge(&mut decks, "phone", vec![button(2), button(2)]).is_err());
        assert_eq!(decks["phone"], [button(1)]);
        assert!(serde_json::from_str::<PhoneDeckButton>(
            r#"{"id":1,"title":"a","subtitle":"","kind":"LAUNCH_APP","target":"cmd.exe"}"#
        ).is_err());
    }
}
