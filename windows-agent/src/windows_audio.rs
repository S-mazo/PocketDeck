//! Windows 10 Core Audio COM control + encapsulated `IPolicyConfig` default output switching.
//!
//! Compatibility notes (Windows 10):
//! - Master volume, mute, output enumeration, and per-app audio sessions use documented
//!   Core Audio COM APIs (`IMMDeviceEnumerator`, `IAudioEndpointVolume`, `IAudioSessionManager2`)
//!   available since Windows 10 build 10240 (1507) and earlier.
//! - Programmatically changing the system default playback device has no public Win32 API on
//!   Windows 10; it relies on the widely used undocumented COM interface `IPolicyConfig`
//!   (`CLSID_PolicyConfigClient = {870af99c-171d-4f9e-af0d-e63df40c2bc9}`,
//!   `IID_IPolicyConfig = {f8679f50-850a-41cf-9c72-430f290290c8}`).
//! - This module isolates `IPolicyConfig` behind a narrow `policy_config::set_default_endpoint`
//!   wrapper and ALWAYS re-queries `IMMDeviceEnumerator::GetDefaultAudioEndpoint` afterward to
//!   confirm the switch actually took effect.
//! - Per-app custom outputs (Windows 10 build 17134 / 1803+ "App volume and device preferences"):
//!   apps explicitly pinned to a specific device in Windows Sound Settings keep their pinned
//!   device until reset to "Default" in Windows; they are unaffected by system default changes.

use crate::protocol::{AppAudioSession, AudioOutputDevice, SonarChannel, SonarChannelState};
use anyhow::Result;

#[derive(Debug, Clone)]
pub struct AudioSnapshot {
    pub master_volume: u8,
    pub master_muted: bool,
    pub outputs: Vec<AudioOutputDevice>,
    pub app_sessions: Vec<AppAudioSession>,
    pub sonar_channels: Vec<SonarChannelState>,
    pub core_audio_ok: bool,
    pub output_switching_ok: bool,
    pub warnings: Vec<String>,
}

#[cfg(windows)]
mod imp {
    use super::*;
    use anyhow::Context;
    use std::ffi::OsString;
    use std::os::windows::ffi::{OsStrExt, OsStringExt};
    use windows::core::{IUnknown, Interface, GUID, HRESULT, PCWSTR, PWSTR};
    use windows::Win32::Devices::FunctionDiscovery::{PKEY_Device_DeviceDesc, PKEY_Device_FriendlyName};
    use windows::Win32::Foundation::CloseHandle;
    use windows::Win32::Media::Audio::Endpoints::IAudioEndpointVolume;
    use windows::Win32::Media::Audio::{
        eCommunications, eConsole, eMultimedia, eRender, ERole, IAudioSessionControl2,
        IAudioSessionManager2, IMMDevice, IMMDeviceEnumerator, ISimpleAudioVolume,
        MMDeviceEnumerator, DEVICE_STATE_ACTIVE,
    };
    use windows::Win32::System::Com::StructuredStorage::PropVariantToStringAlloc;
    use windows::Win32::System::Com::{
        CoCreateInstance, CoInitializeEx, CoTaskMemFree, CLSCTX_ALL, COINIT_MULTITHREADED,
        STGM_READ,
    };
    use windows::Win32::System::Threading::{
        OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32,
        PROCESS_QUERY_LIMITED_INFORMATION,
    };

    /// Encapsulated undocumented `IPolicyConfig` COM wrapper for Windows 10.
    /// Verified on Windows 10 builds 10240 through 19045 (22H2) and Windows 11.
    mod policy_config {
        use super::*;

        // CLSID_CPolicyConfigClient: {870af99c-171d-4f9e-af0d-e63df40c2bc9}
        const CLSID_POLICY_CONFIG_CLIENT: GUID =
            GUID::from_u128(0x870af99c_171d_4f9e_af0d_e63df40c2bc9);

        // IID_IPolicyConfig (Windows 7 / 8 / 10 / 11): {f8679f50-850a-41cf-9c72-430f290290c8}
        const IID_POLICY_CONFIG: GUID = GUID::from_u128(0xf8679f50_850a_41cf_9c72_430f290290c8);

        #[repr(C)]
        struct IPolicyConfigVtbl {
            // IUnknown (3 methods)
            query_interface: unsafe extern "system" fn(
                *mut std::ffi::c_void,
                *const GUID,
                *mut *mut std::ffi::c_void,
            ) -> HRESULT,
            add_ref: unsafe extern "system" fn(*mut std::ffi::c_void) -> u32,
            release: unsafe extern "system" fn(*mut std::ffi::c_void) -> u32,
            // Unused slots 3..12 before SetDefaultEndpoint (slot 13)
            _reserved: [*const std::ffi::c_void; 10],
            set_default_endpoint:
                unsafe extern "system" fn(*mut std::ffi::c_void, PCWSTR, ERole) -> HRESULT,
        }

        #[repr(C)]
        struct RawPolicyConfig {
            vtbl: *const IPolicyConfigVtbl,
        }

        pub fn is_supported() -> bool {
            unsafe {
                let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
                let res: windows::core::Result<IUnknown> =
                    CoCreateInstance(&CLSID_POLICY_CONFIG_CLIENT, None, CLSCTX_ALL);
                if let Ok(unk) = res {
                    let mut ptr: *mut std::ffi::c_void = std::ptr::null_mut();
                    let hr = (Interface::vtable(&unk).QueryInterface)(
                        unk.as_raw(),
                        &IID_POLICY_CONFIG,
                        &mut ptr,
                    );
                    if hr.is_ok() && !ptr.is_null() {
                        let raw = ptr as *mut RawPolicyConfig;
                        ((*(*raw).vtbl).release)(ptr);
                        return true;
                    }
                }
                false
            }
        }

        pub fn set_default_endpoint(device_id: &str) -> Result<()> {
            unsafe {
                let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
                let unk: IUnknown = CoCreateInstance(&CLSID_POLICY_CONFIG_CLIENT, None, CLSCTX_ALL)
                    .context("No se pudo instanciar CPolicyConfigClient en este sistema Windows")?;

                let mut ptr: *mut std::ffi::c_void = std::ptr::null_mut();
                let hr = (Interface::vtable(&unk).QueryInterface)(
                    unk.as_raw(),
                    &IID_POLICY_CONFIG,
                    &mut ptr,
                );
                if hr.is_err() || ptr.is_null() {
                    anyhow::bail!(
                        "La interfaz IPolicyConfig no está disponible en esta compilación de Windows (HRESULT: {:?})",
                        hr
                    );
                }

                let wide: Vec<u16> = OsString::from(device_id)
                    .encode_wide()
                    .chain(std::iter::once(0))
                    .collect();

                let raw = ptr as *mut RawPolicyConfig;
                let mut last_err = None;
                for role in [eConsole, eMultimedia, eCommunications] {
                    let r = ((*(*raw).vtbl).set_default_endpoint)(ptr, PCWSTR(wide.as_ptr()), role);
                    if r.is_err() {
                        last_err = Some(r);
                    }
                }
                ((*(*raw).vtbl).release)(ptr);

                if let Some(err) = last_err {
                    anyhow::bail!("IPolicyConfig::SetDefaultEndpoint falló ({:?})", err);
                }
                Ok(())
            }
        }
    }

    fn enumerator() -> Result<IMMDeviceEnumerator> {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
            CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL)
                .context("Core Audio IMMDeviceEnumerator no disponible")
        }
    }

    fn device_id_string(device: &IMMDevice) -> Result<String> {
        unsafe {
            let pwstr: PWSTR = device.GetId()?;
            let s = pwstr.to_string().unwrap_or_default();
            CoTaskMemFree(Some(pwstr.as_ptr() as *const _));
            Ok(s)
        }
    }

    fn device_friendly_name(device: &IMMDevice) -> String {
        unsafe {
            let Ok(store) = device.OpenPropertyStore(STGM_READ) else {
                return "Dispositivo de audio".to_string();
            };
            let Ok(prop) = store.GetValue(&PKEY_Device_FriendlyName) else {
                return "Dispositivo de audio".to_string();
            };
            if let Ok(pwstr) = PropVariantToStringAlloc(&prop) {
                let s = pwstr
                    .to_string()
                    .unwrap_or_else(|_| "Dispositivo de audio".into());
                CoTaskMemFree(Some(pwstr.as_ptr() as *const _));
                return s;
            }
            "Dispositivo de audio".to_string()
        }
    }

    // DeviceDesc is supplied by the driver, unlike the user-editable friendly name.
    // Accept only the SteelSeries virtual playback channels, never Mic or Stream.
    fn sonar_channel(device: &IMMDevice) -> Option<SonarChannel> {
        unsafe {
            let store = device.OpenPropertyStore(STGM_READ).ok()?;
            let prop = store.GetValue(&PKEY_Device_DeviceDesc).ok()?;
            let value = PropVariantToStringAlloc(&prop).ok()?;
            let result = value.to_string().ok();
            CoTaskMemFree(Some(value.as_ptr() as *const _));
            match result?.trim().to_ascii_lowercase().as_str() {
                "steelseries sonar - gaming" | "steelseries sonar - game" => Some(SonarChannel::Gaming),
                "steelseries sonar - media" => Some(SonarChannel::Media),
                "steelseries sonar - aux" => Some(SonarChannel::Aux),
                "steelseries sonar - chat" => Some(SonarChannel::Chat),
                _ => None,
            }
        }
    }

    fn read_sonar_channel(device: &IMMDevice, channel: SonarChannel) -> Result<SonarChannelState> {
        unsafe {
            let ep: IAudioEndpointVolume = device.Activate(CLSCTX_ALL, None)?;
            let volume_percent = (ep.GetMasterVolumeLevelScalar()? * 100.0).round().clamp(0.0, 100.0) as u8;
            Ok(SonarChannelState { channel, volume_percent, muted: ep.GetMute()?.as_bool() })
        }
    }

    pub fn set_sonar_channel(channel: SonarChannel, volume: Option<u8>, muted: Option<bool>) -> Result<()> {
        anyhow::ensure!(volume.is_some() || muted.is_some(), "No se indicó volumen ni silencio.");
        anyhow::ensure!(volume.is_none_or(|v| v <= 100), "El volumen debe estar entre 0 y 100.");
        let enum_dev = enumerator()?;
        unsafe {
            let collection = enum_dev.EnumAudioEndpoints(eRender, DEVICE_STATE_ACTIVE)?;
            let mut match_device = None;
            for i in 0..collection.GetCount()? {
                if let Ok(device) = collection.Item(i) {
                    if sonar_channel(&device).as_ref() == Some(&channel) {
                        anyhow::ensure!(match_device.is_none(), "Hay más de una salida Sonar activa para ese canal.");
                        match_device = Some(device);
                    }
                }
            }
            let device = match_device.context("El canal Sonar no está disponible en Windows.")?;
            let ep: IAudioEndpointVolume = device.Activate(CLSCTX_ALL, None)?;
            if let Some(value) = volume {
                ep.SetMasterVolumeLevelScalar(value as f32 / 100.0, std::ptr::null())?;
            }
            if let Some(value) = muted {
                ep.SetMute(value, std::ptr::null())?;
            }
        }
        Ok(())
    }

    fn infer_device_type(name: &str) -> String {
        let lower = name.to_lowercase();
        if lower.contains("headphone")
            || lower.contains("headset")
            || lower.contains("audífono")
            || lower.contains("auricular")
            || lower.contains("earphone")
        {
            "headphones".to_string()
        } else if lower.contains("hdmi")
            || lower.contains("displayport")
            || lower.contains("monitor")
            || lower.contains("tv")
        {
            "hdmi".to_string()
        } else if lower.contains("bluetooth")
            || lower.contains("hands-free")
            || lower.contains("airpods")
        {
            "bluetooth".to_string()
        } else {
            "speakers".to_string()
        }
    }

    fn process_name_from_pid(pid: u32) -> String {
        if pid == 0 {
            return "Sonidos del sistema".to_string();
        }
        unsafe {
            let Ok(handle) = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) else {
                return format!("Proceso {}", pid);
            };
            let mut buf = vec![0u16; 512];
            let mut size = buf.len() as u32;
            let ok = QueryFullProcessImageNameW(
                handle,
                PROCESS_NAME_WIN32,
                PWSTR(buf.as_mut_ptr()),
                &mut size,
            )
            .is_ok();
            let _ = CloseHandle(handle);
            if ok && size > 0 {
                let full = OsString::from_wide(&buf[..size as usize])
                    .to_string_lossy()
                    .to_string();
                let file_name = std::path::Path::new(&full)
                    .file_stem()
                    .and_then(|s| s.to_str())
                    .unwrap_or("Aplicación");
                return file_name.to_string();
            }
            format!("Proceso {}", pid)
        }
    }

    pub fn read_audio_snapshot() -> AudioSnapshot {
        let mut warnings = Vec::new();
        let Ok(enum_dev) = enumerator() else {
            return AudioSnapshot {
                master_volume: 0,
                master_muted: false,
                outputs: vec![],
                app_sessions: vec![],
                sonar_channels: vec![],
                core_audio_ok: false,
                output_switching_ok: false,
                warnings: vec!["No se pudo inicializar Core Audio COM en Windows.".into()],
            };
        };

        let default_device = unsafe { enum_dev.GetDefaultAudioEndpoint(eRender, eConsole).ok() };
        let default_id = default_device
            .as_ref()
            .and_then(|d| device_id_string(d).ok())
            .unwrap_or_default();

        let (master_volume, master_muted) = default_device
            .as_ref()
            .and_then(|dev| unsafe {
                let ep: IAudioEndpointVolume = dev.Activate(CLSCTX_ALL, None).ok()?;
                let scalar = ep.GetMasterVolumeLevelScalar().ok()?;
                let muted = ep.GetMute().ok()?.as_bool();
                Some(((scalar * 100.0).round().clamp(0.0, 100.0) as u8, muted))
            })
            .unwrap_or_else(|| {
                warnings.push("No se detectó una salida de audio predeterminada activa.".into());
                (0, false)
            });

        // Enumerate active playback devices
        let mut outputs = Vec::new();
        let mut sonar_candidates = Vec::new();
        if let Ok(collection) = unsafe { enum_dev.EnumAudioEndpoints(eRender, DEVICE_STATE_ACTIVE) }
        {
            let count = unsafe { collection.GetCount().unwrap_or(0) };
            for i in 0..count {
                if let Ok(dev) = unsafe { collection.Item(i) } {
                    if let Some(channel) = sonar_channel(&dev) {
                        sonar_candidates.push((channel, dev.clone()));
                    }
                    if let Ok(id) = device_id_string(&dev) {
                        let name = device_friendly_name(&dev);
                        let device_type = infer_device_type(&name);
                        outputs.push(AudioOutputDevice {
                            is_default: id == default_id,
                            id,
                            name,
                            device_type,
                            available: true,
                        });
                    }
                }
            }
        }

        let sonar_channels = [SonarChannel::Gaming, SonarChannel::Media, SonarChannel::Aux, SonarChannel::Chat]
            .into_iter()
            .filter_map(|channel| {
                let mut devices = sonar_candidates.iter().filter(|(kind, _)| kind == &channel);
                let (_, device) = devices.next()?;
                if devices.next().is_some() { return None; }
                read_sonar_channel(device, channel).ok()
            })
            .collect();

        // Enumerate per-app sessions on default output
        let mut app_sessions = Vec::new();
        if let Some(dev) = &default_device {
            if let Ok(mgr) = unsafe { dev.Activate::<IAudioSessionManager2>(CLSCTX_ALL, None) } {
                if let Ok(session_enum) = unsafe { mgr.GetSessionEnumerator() } {
                    let count = unsafe { session_enum.GetCount().unwrap_or(0) };
                    for i in 0..count {
                        if let Ok(ctrl) = unsafe { session_enum.GetSession(i) } {
                            let Ok(ctrl2) = ctrl.cast::<IAudioSessionControl2>() else {
                                continue;
                            };
                            let Ok(vol) = ctrl.cast::<ISimpleAudioVolume>() else {
                                continue;
                            };
                            let pid = unsafe { ctrl2.GetProcessId().unwrap_or(0) };
                            if pid == 0 {
                                continue;
                            }
                            let level = unsafe { vol.GetMasterVolume().unwrap_or(1.0) };
                            let muted =
                                unsafe { vol.GetMute().map(|b| b.as_bool()).unwrap_or(false) };
                            let app_name = process_name_from_pid(pid);
                            if !app_sessions
                                .iter()
                                .any(|s: &AppAudioSession| s.process_id == pid)
                            {
                                app_sessions.push(AppAudioSession {
                                    process_id: pid,
                                    app_name,
                                    volume_percent: (level * 100.0).round().clamp(0.0, 100.0) as u8,
                                    muted,
                                    has_custom_output: false,
                                });
                            }
                        }
                    }
                }
            }
        }

        AudioSnapshot {
            master_volume,
            master_muted,
            outputs,
            app_sessions,
            sonar_channels,
            core_audio_ok: true,
            output_switching_ok: policy_config::is_supported(),
            warnings,
        }
    }

    pub fn set_master_volume(volume_percent: u8) -> Result<()> {
        let enum_dev = enumerator()?;
        let dev = unsafe { enum_dev.GetDefaultAudioEndpoint(eRender, eConsole)? };
        let ep: IAudioEndpointVolume = unsafe { dev.Activate(CLSCTX_ALL, None)? };
        let scalar = (volume_percent.min(100) as f32) / 100.0;
        unsafe { ep.SetMasterVolumeLevelScalar(scalar, std::ptr::null())? };
        Ok(())
    }

    pub fn set_master_mute(muted: bool) -> Result<()> {
        let enum_dev = enumerator()?;
        let dev = unsafe { enum_dev.GetDefaultAudioEndpoint(eRender, eConsole)? };
        let ep: IAudioEndpointVolume = unsafe { dev.Activate(CLSCTX_ALL, None)? };
        unsafe { ep.SetMute(muted, std::ptr::null())? };
        Ok(())
    }

    pub fn set_app_volume(
        process_id: u32,
        volume_percent: Option<u8>,
        muted: Option<bool>,
    ) -> Result<()> {
        let enum_dev = enumerator()?;
        let dev = unsafe { enum_dev.GetDefaultAudioEndpoint(eRender, eConsole)? };
        let mgr: IAudioSessionManager2 = unsafe { dev.Activate(CLSCTX_ALL, None)? };
        let session_enum = unsafe { mgr.GetSessionEnumerator()? };
        let count = unsafe { session_enum.GetCount()? };

        let mut matched = false;
        for i in 0..count {
            if let Ok(ctrl) = unsafe { session_enum.GetSession(i) } {
                if let (Ok(ctrl2), Ok(vol)) = (
                    ctrl.cast::<IAudioSessionControl2>(),
                    ctrl.cast::<ISimpleAudioVolume>(),
                ) {
                    if unsafe { ctrl2.GetProcessId().unwrap_or(0) } == process_id {
                        if let Some(v) = volume_percent {
                            let scalar = (v.min(100) as f32) / 100.0;
                            unsafe { vol.SetMasterVolume(scalar, std::ptr::null())? };
                        }
                        if let Some(m) = muted {
                            unsafe { vol.SetMute(m, std::ptr::null())? };
                        }
                        matched = true;
                    }
                }
            }
        }
        if !matched {
            anyhow::bail!(
                "La sesión de audio del proceso {} ya no está activa.",
                process_id
            );
        }
        Ok(())
    }

    /// Switches default playback endpoint via encapsulated `IPolicyConfig` and confirms
    /// the switch by re-querying `IMMDeviceEnumerator::GetDefaultAudioEndpoint`.
    pub fn switch_default_output_verified(target_device_id: &str) -> Result<String> {
        policy_config::set_default_endpoint(target_device_id)?;

        // Confirm directly against Windows Core Audio
        let enum_dev = enumerator()?;
        let confirmed_dev = unsafe { enum_dev.GetDefaultAudioEndpoint(eRender, eConsole)? };
        let confirmed_id = device_id_string(&confirmed_dev)?;
        if confirmed_id != target_device_id {
            anyhow::bail!(
                "Windows no confirmó el cambio de salida predeterminada (sigue activa: {}).",
                device_friendly_name(&confirmed_dev)
            );
        }
        Ok(confirmed_id)
    }
}

#[cfg(not(windows))]
mod imp {
    use super::*;

    pub fn read_audio_snapshot() -> AudioSnapshot {
        AudioSnapshot {
            master_volume: 50,
            master_muted: false,
            outputs: vec![],
            app_sessions: vec![],
            sonar_channels: vec![],
            core_audio_ok: false,
            output_switching_ok: false,
            warnings: vec![
                "Compilado fuera de Windows: Core Audio solo opera en Windows 10/11.".into(),
            ],
        }
    }

    pub fn set_sonar_channel(_channel: SonarChannel, _volume: Option<u8>, _muted: Option<bool>) -> Result<()> {
        anyhow::bail!("Mini Sonar solo está disponible en Windows.")
    }

    pub fn set_master_volume(_volume_percent: u8) -> Result<()> {
        anyhow::bail!("Core Audio solo está disponible en Windows 10.")
    }

    pub fn set_master_mute(_muted: bool) -> Result<()> {
        anyhow::bail!("Core Audio solo está disponible en Windows 10.")
    }

    pub fn set_app_volume(
        _process_id: u32,
        _volume_percent: Option<u8>,
        _muted: Option<bool>,
    ) -> Result<()> {
        anyhow::bail!("Mezclador por aplicación solo disponible en Windows 10.")
    }

    pub fn switch_default_output_verified(_target_device_id: &str) -> Result<String> {
        anyhow::bail!("IPolicyConfig solo está disponible en Windows 10.")
    }
}

pub use imp::*;
