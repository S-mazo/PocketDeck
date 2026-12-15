//! Windows 10 WinRT GlobalSystemMediaTransportControls (GSMTC) media session manager.
//!
//! Minimum Windows 10 requirement: Build 17763 (Windows 10 version 1809).
//! If running on an older Windows 10 build, media controls gracefully report unavailability
//! while Core Audio volume and output switching continue working normally.

use crate::protocol::MediaSessionInfo;
use anyhow::Result;

#[derive(Debug, Clone)]
pub struct MediaSnapshot {
    pub sessions: Vec<MediaSessionInfo>,
    pub selected_session_id: Option<String>,
    pub available: bool,
    pub warning: Option<String>,
}

#[cfg(windows)]
mod imp {
    use super::*;
    use base64::Engine;
    use crate::protocol::MediaTimeline;
    const TICKS_PER_MS: i64 = 10_000;
    const FILETIME_UNIX_DELTA_MS: i64 = 11_644_473_600_000;
    const MAX_DURATION_MS: i64 = 7 * 24 * 60 * 60 * 1_000;

    fn timeline_range(session: &GlobalSystemMediaTransportControlsSession)
        -> Option<(windows::Media::Control::GlobalSystemMediaTransportControlsSessionTimelineProperties, i64, i64)>
    {
        let raw = session.GetTimelineProperties().ok()?;
        let start = raw.StartTime().ok()?.Duration;
        let end = raw.EndTime().ok()?.Duration;
        let overall = end.checked_sub(start)? / TICKS_PER_MS;
        if start < 0 || !(1..=MAX_DURATION_MS).contains(&overall) { return None; }
        Some((raw, start, overall))
    }

    fn read_timeline(
        session: &GlobalSystemMediaTransportControlsSession,
        info: Option<&windows::Media::Control::GlobalSystemMediaTransportControlsSessionPlaybackInfo>,
    ) -> Option<MediaTimeline> {
        let (raw, start, duration_ms) = timeline_range(session)?;
        let position_ms = (raw.Position().ok()?.Duration.saturating_sub(start) / TICKS_PER_MS).clamp(0, duration_ms);
        let updated_at_ms = raw.LastUpdatedTime().ok()
            .map(|d| d.UniversalTime / TICKS_PER_MS - FILETIME_UNIX_DELTA_MS).filter(|&t| t > 0);
        let controls = info.and_then(|p| p.Controls().ok());
        let rate_milli = info.and_then(|p| p.PlaybackRate().ok())
            .and_then(|p| p.Value().ok()).filter(|r| r.is_finite() && *r > 0.0 && *r <= 8.0)
            .map(|r| (r * 1000.0).round() as u32).unwrap_or(1_000);
        let can_seek = controls.and_then(|c| c.IsPlaybackPositionEnabled().ok()).unwrap_or(false);
        Some(MediaTimeline { position_ms, duration_ms, updated_at_ms, rate_milli, can_seek })
    }

    pub fn seek_to_position(session_id: &str, position_ms: i64) -> Result<()> {
        let manager = GlobalSystemMediaTransportControlsSessionManager::RequestAsync()?.get()?;
        let sessions = manager.GetSessions()?;
        let session = (0..sessions.Size()?).filter_map(|i| sessions.GetAt(i).ok())
            .find(|session| session.SourceAppUserModelId().ok().is_some_and(|id| id.to_string() == session_id))
            .ok_or_else(|| anyhow::anyhow!("Esa sesión multimedia ya no está disponible."))?;
        if !session.GetPlaybackInfo()?.Controls()?.IsPlaybackPositionEnabled()? {
            anyhow::bail!("Este reproductor no permite adelantar o retroceder.");
        }
        let (raw, start, duration) = timeline_range(&session).ok_or_else(|| anyhow::anyhow!("Duración no disponible para este medio."))?;
        if !(0..=duration).contains(&position_ms) { anyhow::bail!("Posición inválida para esta pista."); }
        let mut target = start + position_ms * TICKS_PER_MS;
        if let (Ok(lo), Ok(hi)) = (raw.MinSeekTime(), raw.MaxSeekTime()) {
            if hi.Duration > lo.Duration && lo.Duration >= start && (hi.Duration - start) / TICKS_PER_MS <= duration {
                target = target.clamp(lo.Duration, hi.Duration);
            }
        }
        if !session.TryChangePlaybackPositionAsync(target)?.get()? {
            anyhow::bail!("El reproductor no aceptó la nueva posición.");
        }
        Ok(())
    }
    use windows::Media::Control::{
        GlobalSystemMediaTransportControlsSession,
        GlobalSystemMediaTransportControlsSessionManager,
        GlobalSystemMediaTransportControlsSessionPlaybackStatus,
    };
    use windows::Storage::Streams::{Buffer, InputStreamOptions};

    fn status_to_str(
        status: GlobalSystemMediaTransportControlsSessionPlaybackStatus,
    ) -> &'static str {
        match status {
            GlobalSystemMediaTransportControlsSessionPlaybackStatus::Playing => "playing",
            GlobalSystemMediaTransportControlsSessionPlaybackStatus::Paused => "paused",
            GlobalSystemMediaTransportControlsSessionPlaybackStatus::Stopped => "stopped",
            _ => "stopped",
        }
    }

    fn clean_app_label(aumid: &str) -> String {
        let lower = aumid.to_lowercase();
        if lower.contains("spotify") {
            "Spotify".into()
        } else if lower.contains("msedge") || lower.contains("edge") {
            "Microsoft Edge".into()
        } else if lower.contains("brave") {
            "Brave".into()
        } else if lower.contains("chrome") {
            "Google Chrome".into()
        } else if lower.contains("firefox") {
            "Firefox".into()
        } else if lower.contains("vlc") {
            "VLC".into()
        } else {
            aumid
                .rsplit(['\\', '!', '.'])
                .find(|seg| !seg.is_empty() && !seg.eq_ignore_ascii_case("exe"))
                .unwrap_or("Reproductor")
                .to_string()
        }
    }

    fn read_thumbnail_base64(
        session: &GlobalSystemMediaTransportControlsSession,
    ) -> Option<String> {
        let props = session.TryGetMediaPropertiesAsync().ok()?.get().ok()?;
        let thumb_ref = props.Thumbnail().ok()?;
        let stream = thumb_ref.OpenReadAsync().ok()?.get().ok()?;
        let size = stream.Size().ok()?.min(256 * 1024) as u32;
        if size == 0 {
            return None;
        }
        let buffer = Buffer::Create(size).ok()?;
        let read_buf = stream
            .ReadAsync(&buffer, size, InputStreamOptions::ReadAhead)
            .ok()?
            .get()
            .ok()?;
        let len = read_buf.Length().ok()? as usize;
        if len == 0 {
            return None;
        }
        let reader = windows::Storage::Streams::DataReader::FromBuffer(&read_buf).ok()?;
        let mut bytes = vec![0u8; len];
        reader.ReadBytes(&mut bytes).ok()?;
        Some(base64::engine::general_purpose::STANDARD.encode(bytes))
    }

    pub fn read_media_snapshot(selected_id: Option<&str>, windows_build: u32) -> MediaSnapshot {
        if windows_build > 0 && windows_build < 17763 {
            return MediaSnapshot {
                sessions: vec![],
                selected_session_id: None,
                available: false,
                warning: Some(format!(
                    "Control multimedia GSMTC requiere Windows 10 1809 (Build 17763+). Build actual: {}.",
                    windows_build
                )),
            };
        }

        let Ok(manager) = GlobalSystemMediaTransportControlsSessionManager::RequestAsync()
            .and_then(|op| op.get())
        else {
            return MediaSnapshot {
                sessions: vec![],
                selected_session_id: None,
                available: false,
                warning: Some("No se pudo inicializar GlobalSystemMediaTransportControls.".into()),
            };
        };

        let Ok(list) = manager.GetSessions() else {
            return MediaSnapshot {
                sessions: vec![],
                selected_session_id: None,
                available: true,
                warning: None,
            };
        };

        let current_aumid = manager
            .GetCurrentSession()
            .ok()
            .and_then(|s| s.SourceAppUserModelId().ok())
            .map(|h| h.to_string());

        let mut sessions = Vec::new();
        let count = list.Size().unwrap_or(0);
        for i in 0..count {
            let Ok(sess) = list.GetAt(i) else { continue };
            let aumid = sess
                .SourceAppUserModelId()
                .map(|s| s.to_string())
                .unwrap_or_else(|_| format!("session_{}", i));
            let props = sess
                .TryGetMediaPropertiesAsync()
                .ok()
                .and_then(|op| op.get().ok());
            let title = props
                .as_ref()
                .and_then(|p| p.Title().ok())
                .map(|h| h.to_string())
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| "Sin título".into());
            let artist = props
                .as_ref()
                .and_then(|p| p.Artist().ok())
                .map(|h| h.to_string())
                .unwrap_or_default();
            let playback_info = sess.GetPlaybackInfo().ok();
            let status = playback_info
                .as_ref()
                .and_then(|info| info.PlaybackStatus().ok())
                .map(status_to_str)
                .unwrap_or("stopped")
                .to_string();

            let is_selected = selected_id
                .map(|sel| sel == aumid)
                .unwrap_or_else(|| current_aumid.as_deref() == Some(aumid.as_str()));

            let thumbnail_base64 = if is_selected {
                read_thumbnail_base64(&sess)
            } else {
                None
            };

            sessions.push(MediaSessionInfo {
                id: aumid.clone(),
                app_name: clean_app_label(&aumid),
                title,
                artist,
                status,
                thumbnail_base64,
                timeline: read_timeline(&sess, playback_info.as_ref()),
                is_selected,
            });
        }

        let effective_selected = selected_id
            .filter(|id| sessions.iter().any(|s| s.id == *id))
            .map(|s| s.to_string())
            .or_else(|| {
                sessions
                    .iter()
                    .find(|s| s.is_selected)
                    .map(|s| s.id.clone())
            })
            .or_else(|| sessions.first().map(|s| s.id.clone()));

        MediaSnapshot {
            sessions,
            selected_session_id: effective_selected,
            available: true,
            warning: None,
        }
    }

    pub fn execute_media_command(action: &str, session_id: Option<&str>) -> Result<()> {
        let manager = GlobalSystemMediaTransportControlsSessionManager::RequestAsync()?.get()?;
        let sessions = manager.GetSessions()?;
        let count = sessions.Size()?;

        let mut target = None;
        if let Some(wanted) = session_id {
            for i in 0..count {
                if let Ok(sess) = sessions.GetAt(i) {
                    if sess
                        .SourceAppUserModelId()
                        .map(|h| h.to_string())
                        .ok()
                        .as_deref()
                        == Some(wanted)
                    {
                        target = Some(sess);
                        break;
                    }
                }
            }
        }
        let session = match target.or_else(|| manager.GetCurrentSession().ok()) {
            Some(s) => s,
            None => anyhow::bail!("No hay ninguna sesión multimedia activa en Windows."),
        };

        let ok = match action {
            "media_play_pause" => session.TryTogglePlayPauseAsync()?.get()?,
            "media_play" => session.TryPlayAsync()?.get()?,
            "media_pause" => session.TryPauseAsync()?.get()?,
            "media_next" => session.TrySkipNextAsync()?.get()?,
            "media_previous" => session.TrySkipPreviousAsync()?.get()?,
            _ => anyhow::bail!("Comando multimedia desconocido: {}", action),
        };
        if !ok {
            anyhow::bail!("La aplicación multimedia no aceptó la orden '{}'.", action);
        }
        Ok(())
    }
}

#[cfg(not(windows))]
mod imp {
    use super::*;

    pub fn read_media_snapshot(_selected_id: Option<&str>, _windows_build: u32) -> MediaSnapshot {
        MediaSnapshot {
            sessions: vec![],
            selected_session_id: None,
            available: false,
            warning: Some("GSMTC solo está disponible en Windows 10 build 17763+.".into()),
        }
    }

    pub fn seek_to_position(_session_id: &str, _position_ms: i64) -> Result<()> {
        anyhow::bail!("GSMTC solo está disponible en Windows.")
    }

    pub fn execute_media_command(_action: &str, _session_id: Option<&str>) -> Result<()> {
        anyhow::bail!("GSMTC solo está disponible en Windows 10.")
    }
}

pub use imp::*;
