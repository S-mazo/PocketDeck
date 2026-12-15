use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct MediaTimeline {
    pub position_ms: i64,
    pub duration_ms: i64,
    pub updated_at_ms: Option<i64>,
    pub rate_milli: u32,
    pub can_seek: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct MediaSessionInfo {
    pub id: String,
    pub app_name: String,
    pub title: String,
    pub artist: String,
    pub status: String, // "playing", "paused", "stopped"
    pub thumbnail_base64: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub timeline: Option<MediaTimeline>,
    pub is_selected: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct AudioOutputDevice {
    pub id: String,
    pub name: String,
    pub is_default: bool,
    pub device_type: String, // "speakers", "headphones", "hdmi", "bluetooth"
    pub available: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum SonarChannel {
    Gaming,
    Media,
    Aux,
    Chat,
}

impl SonarChannel {
    pub fn parse(id: &str) -> Option<Self> {
        match id {
            "gaming" => Some(Self::Gaming),
            "media" => Some(Self::Media),
            "aux" => Some(Self::Aux),
            "chat" => Some(Self::Chat),
            _ => None,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SonarChannelState {
    pub channel: SonarChannel,
    pub volume_percent: u8,
    pub muted: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct AppAudioSession {
    pub process_id: u32,
    pub app_name: String,
    pub volume_percent: u8,
    pub muted: bool,
    pub has_custom_output: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct AllowlistedAppInfo {
    pub id: String,
    pub name: String,
    pub icon_hint: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct DeckPadInfo {
    pub id: String,
    pub name: String,
    pub icon_revision: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct WindowsCapabilities {
    pub windows_build: u32,
    pub windows_display_version: String,
    pub core_audio_available: bool,
    pub media_controls_available: bool,
    pub output_switching_available: bool,
    pub per_app_mixer_available: bool,
    pub warnings: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SonarRoutingDevice {
    pub id: String,
    pub name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SonarRoutingSnapshot {
    pub devices: Vec<SonarRoutingDevice>,
    pub outputs: std::collections::BTreeMap<String, String>,
    pub allow_all: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct WindowsStateSnapshot {
    pub pc_name: String,
    pub master_volume: u8,
    pub master_muted: bool,
    pub media_sessions: Vec<MediaSessionInfo>,
    pub selected_media_session_id: Option<String>,
    pub audio_outputs: Vec<AudioOutputDevice>,
    pub app_sessions: Vec<AppAudioSession>,
    #[serde(default)]
    pub sonar_channels: Vec<SonarChannelState>,
    pub allowlisted_apps: Vec<AllowlistedAppInfo>,
    #[serde(default)]
    pub deck_pads: Vec<DeckPadInfo>,
    #[serde(default)]
    pub phone_deck_sync: bool,
    pub phone_deck_edit: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub sonar_routing: Option<SonarRoutingSnapshot>,
    pub capabilities: WindowsCapabilities,
    pub timestamp_ms: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CommandRequest {
    pub request_id: String,
    pub action: String,
    pub session_id: Option<String>,
    pub volume_percent: Option<u8>,
    pub muted: Option<bool>,
    pub output_id: Option<String>,
    pub process_id: Option<u32>,
    pub app_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub phone_deck: Option<Vec<crate::phone_deck::PhoneDeckButton>>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub phone_edit_ack: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub position_ms: Option<i64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CommandAck {
    pub request_id: String,
    pub ok: bool,
    pub message: Option<String>,
    pub confirmed_output_id: Option<String>,
    pub state: Option<WindowsStateSnapshot>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WsEnvelope {
    #[serde(rename = "type")]
    pub kind: String, // "state", "ack", "error", "pong"
    #[serde(skip_serializing_if = "Option::is_none")]
    pub state: Option<WindowsStateSnapshot>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub ack: Option<CommandAck>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PairDeviceRequest {
    pub pairing_code: String,
    pub device_name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PairDeviceResponse {
    pub device_id: String,
    pub auth_token: String,
    pub pc_name: String,
    pub fingerprint_sha256: String,
}

impl WsEnvelope {
    pub fn state(snapshot: WindowsStateSnapshot) -> Self {
        Self {
            kind: "state".to_string(),
            state: Some(snapshot),
            ack: None,
            error: None,
        }
    }

    pub fn ack(ack: CommandAck) -> Self {
        Self {
            kind: "ack".to_string(),
            state: None,
            ack: Some(ack),
            error: None,
        }
    }

    pub fn error(msg: impl Into<String>) -> Self {
        Self {
            kind: "error".to_string(),
            state: None,
            ack: None,
            error: Some(msg.into()),
        }
    }
}
