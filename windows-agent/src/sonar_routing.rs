//! Restrained client for the loopback interfaces shipped with SteelSeries GG.
//! PocketDeck doesn't change Windows defaults, Sonar volume settings or capture devices here.
use crate::protocol::SonarRoutingSnapshot;
use anyhow::Result;

#[cfg(not(windows))]
pub fn read_sonar_routing() -> Option<SonarRoutingSnapshot> {
    None
}

#[cfg(not(windows))]
pub fn set_sonar_route(_selector: &str, _device_id: &str) -> Result<()> {
    anyhow::bail!("Las salidas de SteelSeries Sonar solo están disponibles en Windows.")
}

#[cfg(windows)]
mod windows_only {
    use super::*;
    use crate::protocol::SonarRoutingDevice;
    use anyhow::{anyhow, bail, ensure, Context};
    use serde_json::Value;
    use std::collections::BTreeMap;
    use std::ffi::c_void;
    use std::io::Read;
    use std::path::Path;
    use std::sync::{Mutex, TryLockError};
    use std::time::{Duration, Instant};
    use windows::core::{w, PCWSTR, PWSTR};
    use windows::Win32::Foundation::{CloseHandle, ERROR_INSUFFICIENT_BUFFER, HANDLE};
    use windows::Win32::NetworkManagement::IpHelper::{
        GetExtendedTcpTable, TCP_TABLE_OWNER_PID_LISTENER,
    };
    use windows::Win32::Networking::WinHttp::*;
    use windows::Win32::Networking::WinSock::AF_INET;
    use windows::Win32::System::Diagnostics::ToolHelp::{
        CreateToolhelp32Snapshot, Process32FirstW, Process32NextW, PROCESSENTRY32W,
        TH32CS_SNAPPROCESS,
    };
    use windows::Win32::System::Threading::{
        OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32,
        PROCESS_QUERY_LIMITED_INFORMATION,
    };

    const GG_DISCOVERY: &str = "/subApps";
    const DEVICES: &str = "/audioDevices";
    const ROUTES: &str = "/classicRedirections";
    const CACHE_INTERVAL: Duration = Duration::from_secs(4);
    const HTTP_LIMIT: usize = 256 * 1024;
    const CORE_PROPS_LIMIT: usize = 16 * 1024;

    #[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
    enum Playback {
        Gaming,
        Chat,
        Media,
        Aux,
    }

    impl Playback {
        const ALL: [Self; 4] = [Self::Gaming, Self::Chat, Self::Media, Self::Aux];

        fn parse_select(s: &str) -> Option<Self> {
            Some(match s {
                "gaming" => Self::Gaming,
                "chat" => Self::Chat,
                "media" => Self::Media,
                "aux" => Self::Aux,
                _ => return None,
            })
        }
        fn api(self) -> &'static str {
            match self {
                Self::Gaming => "game",
                Self::Chat => "chat",
                Self::Media => "media",
                Self::Aux => "aux",
            }
        }
        fn key(self) -> &'static str {
            match self {
                Self::Gaming => "gaming",
                _ => self.api(),
            }
        }
    }

    #[derive(Debug, Clone)]
    struct Route {
        id: String,
        api_id: &'static str,
    }

    type Routes = BTreeMap<Playback, Route>;

    #[derive(Default)]
    struct Cache {
        port: Option<u16>,
        snapshot: Option<SonarRoutingSnapshot>,
        last_attempt: Option<Instant>,
        fetching: bool,
        writing: bool,
        generation: u64,
    }
    static CACHE: std::sync::LazyLock<Mutex<Cache>> =
        std::sync::LazyLock::new(|| Mutex::new(Cache::default()));
    static WRITE_GATE: Mutex<()> = Mutex::new(());

    pub fn read_sonar_routing() -> Option<SonarRoutingSnapshot> {
        let mut cache = CACHE.lock().ok()?;
        let saved = cache.snapshot.clone();
        if cache.writing
            || cache.fetching
            || cache
                .last_attempt
                .is_some_and(|attempt| attempt.elapsed() < CACHE_INTERVAL)
        {
            return saved;
        }
        cache.fetching = true;
        cache.last_attempt = Some(Instant::now());
        let port = cache.port;
        let generation = cache.generation;
        if std::thread::Builder::new()
            .name("pocketdeck-sonar".into())
            .spawn(move || {
                let update = connect(port).and_then(|client| {
                    Ok((client.port, snapshot(&client.devices()?, &client.routes()?)))
                });
                if let Ok(mut cache) = CACHE.lock() {
                    if cache.generation != generation {
                        return;
                    }
                    cache.fetching = false;
                    match update {
                        Ok((port, snapshot)) => {
                            cache.port = Some(port);
                            cache.snapshot = Some(snapshot);
                        }
                        Err(_) => {
                            cache.port = None;
                            cache.snapshot = None;
                        }
                    }
                }
            })
            .is_err()
        {
            cache.fetching = false;
        }
        saved
    }

    pub fn set_sonar_route(selector: &str, device_id: &str) -> Result<()> {
        let selection = if selector == "all" {
            Playback::ALL.to_vec()
        } else {
            vec![Playback::parse_select(selector).context("Canal de salida Sonar no válido.")?]
        };
        ensure!(
            valid_render_id(device_id),
            "Identificador de salida Sonar no válido."
        );
        let _guard = match WRITE_GATE.try_lock() {
            Ok(guard) => guard,
            Err(TryLockError::WouldBlock) => {
                bail!("Ya se está cambiando la salida Sonar; inténtalo de nuevo.")
            }
            Err(TryLockError::Poisoned(_)) => {
                bail!("No se pudo iniciar el control de salida Sonar.")
            }
        };
        let cached_port = {
            let mut cache = CACHE
                .lock()
                .map_err(|_| anyhow!("No se pudo iniciar el control de salida Sonar."))?;
            cache.generation = cache.generation.wrapping_add(1);
            cache.writing = true;
            cache.fetching = false;
            cache.port
        };
        let mut final_snapshot = None;
        let mut final_port = None;
        let result = (|| {
            let client = connect(cached_port).context("No se pudo acceder a SteelSeries Sonar. Comprueba que GG esté abierto y Sonar esté activo.")?;
            final_port = Some(client.port);
            let devices = client
                .devices()
                .context("No se pudo leer la lista de salidas de Sonar.")?;
            let initial = client
                .routes()
                .context("No se pudieron leer las salidas activas en el modo actual de Sonar.")?;
            final_snapshot = Some(snapshot(&devices, &initial));
            ensure!(
                devices.iter().any(|entry| entry.id == device_id),
                "Esa salida ya no está disponible en Sonar."
            );
            ensure!(
                selection
                    .iter()
                    .all(|channel| initial.contains_key(channel)),
                "Ese canal no está disponible en el modo actual de Sonar."
            );
            let result = update_routes(&client, &selection, device_id, &initial, &devices);
            final_snapshot = client
                .routes()
                .ok()
                .map(|routes| snapshot(&devices, &routes));
            result
        })();
        if let Ok(mut cache) = CACHE.lock() {
            cache.writing = false;
            cache.last_attempt = Some(Instant::now());
            cache.port = final_port;
            cache.snapshot = final_snapshot;
        }
        result
    }

    fn valid_render_id(id: &str) -> bool {
        let Some(guid) = id
            .strip_prefix("{0.0.0.00000000}.{")
            .and_then(|s| s.strip_suffix('}'))
        else {
            return false;
        };
        guid.len() == 36
            && uuid::Uuid::parse_str(guid)
                .is_ok_and(|u| u.hyphenated().to_string().eq_ignore_ascii_case(guid))
    }

    fn device_segment(id: &str) -> Option<String> {
        valid_render_id(id).then(|| id.replace('{', "%7B").replace('}', "%7D"))
    }

    fn snapshot(devices: &[SonarRoutingDevice], routes: &Routes) -> SonarRoutingSnapshot {
        SonarRoutingSnapshot {
            devices: devices.to_vec(),
            outputs: routes
                .iter()
                .map(|(channel, route)| (channel.key().into(), route.id.clone()))
                .collect(),
            allow_all: Playback::ALL
                .iter()
                .all(|channel| routes.contains_key(channel)),
        }
    }

    fn loopback_port(address: &str, prefix: &str) -> Option<u16> {
        let stripped = address.strip_prefix(prefix).unwrap_or(address);
        let stripped = stripped.strip_suffix('/').unwrap_or(stripped);
        let port = stripped.strip_prefix("127.0.0.1:")?;
        if port.is_empty() || port.len() > 5 || !port.as_bytes().iter().all(u8::is_ascii_digit) {
            return None;
        }
        port.parse::<u16>().ok().filter(|port| *port > 0)
    }

    fn discover() -> Result<u16> {
        let path = std::env::var_os("ProgramData").context("No se encontró ProgramData.")?;
        let gg_props = std::fs::File::open(Path::new(&path).join("SteelSeries/GG/coreProps.json"))?;
        let mut bytes = Vec::new();
        gg_props
            .take((CORE_PROPS_LIMIT + 1) as u64)
            .read_to_end(&mut bytes)?;
        ensure!(
            bytes.len() <= CORE_PROPS_LIMIT,
            "Configuración de GG fuera de límite."
        );
        let props: Value = serde_json::from_slice(&bytes)?;
        let gg_port = props["ggEncryptedAddress"]
            .as_str()
            .and_then(|address| loopback_port(address, "https://"))
            .context("GG no publicó una dirección local compatible.")?;
        ensure!(
            owns_loopback(gg_port, Endpoint::Gg),
            "El puerto publicado no pertenece a SteelSeries GG."
        );
        let apps =
            serde_json::from_slice::<Value>(&http(Endpoint::Gg, gg_port, GG_DISCOVERY, false)?)?;
        let sonar = apps
            .get("subApps")
            .unwrap_or(&apps)
            .get("sonar")
            .context("Sonar no está disponible.")?;
        ensure!(
            ["isEnabled", "isRunning", "isReady"]
                .iter()
                .all(|key| sonar[*key].as_bool() == Some(true)),
            "Sonar no está listo."
        );
        let address = ["webServerAddress", "webServerAdress"]
            .iter()
            .find_map(|key| sonar["metadata"][*key].as_str())
            .context("Sonar no publicó su servidor local.")?;
        let port = loopback_port(address, "http://")
            .context("Sonar no publicó una dirección local compatible.")?;
        ensure!(
            port != gg_port && owns_loopback(port, Endpoint::Sonar),
            "El puerto publicado no pertenece a SteelSeries Sonar."
        );
        Ok(port)
    }

    #[derive(Clone, Copy)]
    enum Endpoint {
        Gg,
        Sonar,
    }

    struct SonarClient {
        port: u16,
    }

    fn connect(cached: Option<u16>) -> Result<SonarClient> {
        if let Some(port) = cached.filter(|port| owns_loopback(*port, Endpoint::Sonar)) {
            return Ok(SonarClient { port });
        }
        Ok(SonarClient { port: discover()? })
    }

    impl SonarClient {
        fn devices(&self) -> Result<Vec<SonarRoutingDevice>> {
            let value = serde_json::from_slice(&http(Endpoint::Sonar, self.port, DEVICES, false)?)?;
            parse_devices(value)
        }
        fn routes(&self) -> Result<Routes> {
            let value = serde_json::from_slice(&http(Endpoint::Sonar, self.port, ROUTES, false)?)?;
            parse_routes(value)
        }
        fn update(&self, api_id: &'static str, device_id: &str) -> Result<()> {
            ensure!(
                ["game", "gaming", "chat", "media", "aux"].contains(&api_id),
                "Canal Sonar no válido."
            );
            let id =
                device_segment(device_id).context("Identificador de salida Sonar no válido.")?;
            let path = format!("{ROUTES}/{api_id}/deviceId/{id}");
            ensure!(
                owns_loopback(self.port, Endpoint::Sonar),
                "Sonar dejó de atender su puerto local."
            );
            http(Endpoint::Sonar, self.port, &path, true)?;
            Ok(())
        }
    }

    fn parse_devices(value: Value) -> Result<Vec<SonarRoutingDevice>> {
        let items = value
            .as_array()
            .context("Sonar no devolvió una lista de dispositivos.")?;
        let mut devices = BTreeMap::new();
        for entry in items {
            if entry["dataFlow"].as_str() != Some("render")
                || entry["state"].as_str() != Some("active")
                || entry["isVad"].as_bool() != Some(false)
                || entry["role"].as_str() != Some("none")
            {
                continue;
            }
            let Some(id) = entry["id"].as_str().filter(|id| valid_render_id(id)) else {
                continue;
            };
            let Some(name) = entry["friendlyName"].as_str() else {
                continue;
            };
            let name: String = name
                .chars()
                .filter(|ch| !ch.is_control())
                .take(160)
                .collect();
            if !name.trim().is_empty() {
                devices.entry(id.to_owned()).or_insert(SonarRoutingDevice {
                    id: id.to_owned(),
                    name,
                });
            }
        }
        let mut devices = devices.into_values().collect::<Vec<_>>();
        devices.sort_by_key(|d| (d.name.to_lowercase(), d.id.clone()));
        ensure!(devices.len() <= 128, "Sonar devolvió demasiadas salidas.");
        Ok(devices)
    }

    fn parse_routes(value: Value) -> Result<Routes> {
        let items = value
            .as_array()
            .context("La lista de rutas del modo clásico no está disponible.")?;
        let mut routes = Routes::new();
        for entry in items {
            let (channel, api_id) = match entry["id"].as_str() {
                Some("game") => (Playback::Gaming, "game"),
                Some("gaming") => (Playback::Gaming, "gaming"),
                Some("chat") => (Playback::Chat, "chat"),
                Some("media") => (Playback::Media, "media"),
                Some("aux") => (Playback::Aux, "aux"),
                _ => continue,
            };
            let Some(id) = entry["deviceId"].as_str().filter(|id| valid_render_id(id)) else {
                continue;
            };
            ensure!(
                routes
                    .insert(
                        channel,
                        Route {
                            id: id.into(),
                            api_id
                        }
                    )
                    .is_none(),
                "Sonar devolvió rutas duplicadas."
            );
        }
        ensure!(
            !routes.is_empty(),
            "No hay rutas de reproducción en el modo actual de Sonar."
        );
        Ok(routes)
    }

    fn matching(routes: &Routes, selection: &[Playback], target: &str) -> bool {
        selection
            .iter()
            .all(|channel| routes.get(channel).is_some_and(|r| r.id == target))
    }

    fn update_routes(
        client: &SonarClient,
        selection: &[Playback],
        target: &str,
        initial: &Routes,
        devices: &[SonarRoutingDevice],
    ) -> Result<()> {
        if matching(initial, selection, target) {
            return Ok(());
        }
        let mut current = initial.clone();
        let mut attempted = false;
        let change = (|| {
            for channel in selection {
                let route = current
                    .get(channel)
                    .context("Un canal dejó de estar disponible.")?;
                if route.id == target {
                    continue;
                } // An earlier request may already have updated linked channels.
                ensure!(
                    route.id == initial[channel].id,
                    "La salida cambió mientras Sonar aplicaba el ajuste."
                );
                attempted = true;
                client.update(route.api_id, target)?;
                for wait in [0, 55, 120] {
                    if wait > 0 {
                        std::thread::sleep(Duration::from_millis(wait));
                    }
                    current = client.routes()?;
                    if matching(&current, &[*channel], target) {
                        break;
                    }
                }
                ensure!(
                    matching(&current, &[*channel], target),
                    "Sonar no confirmó la nueva salida."
                );
            }
            ensure!(
                matching(&current, selection, target),
                "Sonar solo cambió parte de las salidas."
            );
            Ok(())
        })();
        if change.is_ok() || !attempted {
            return change;
        }

        // The vendor interface only offers per-channel writes. Try to undo changes we can still
        // attribute to this operation, never overwrite an unrelated new routing choice.
        let rollback =
            (|| {
                let mut current = client.routes()?;
                for (channel, original) in initial.iter().rev() {
                    if original.id == target || !devices.iter().any(|d| d.id == original.id) {
                        continue;
                    }
                    if current.get(channel).is_some_and(|r| r.id == target) {
                        client.update(original.api_id, &original.id)?;
                        current = client.routes()?;
                    }
                }
                Ok::<_, anyhow::Error>(initial.iter().all(|(channel, before)| {
                    current.get(channel).is_some_and(|r| r.id == before.id)
                }))
            })();
        if matches!(rollback, Ok(true)) {
            bail!("Sonar no confirmó el cambio; se conservó la salida anterior.");
        }
        bail!("Sonar no confirmó todas las salidas. Revisa qué canal cambió antes de volver a intentar.")
    }

    struct Handle(HANDLE);
    impl Drop for Handle {
        fn drop(&mut self) {
            unsafe {
                let _ = CloseHandle(self.0);
            }
        }
    }
    struct Internet(*mut c_void);
    impl Internet {
        fn new(handle: *mut c_void) -> Result<Self> {
            if handle.is_null() {
                return Err(std::io::Error::last_os_error().into());
            }
            Ok(Self(handle))
        }
    }
    impl Drop for Internet {
        fn drop(&mut self) {
            unsafe {
                let _ = WinHttpCloseHandle(self.0);
            }
        }
    }

    fn owns_loopback(port: u16, endpoint: Endpoint) -> bool {
        let Some(pid) = tcp_owner(port) else {
            return false;
        };
        match endpoint {
            Endpoint::Gg => process_name(pid).is_some_and(|name| {
                name.eq_ignore_ascii_case("SteelSeriesGG.exe")
                    || name.eq_ignore_ascii_case("SteelSeriesGGEZ.exe")
            }),
            Endpoint::Sonar => {
                let Ok(raw) =
                    (unsafe { OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) })
                else {
                    return false;
                };
                let handle = Handle(raw);
                let mut path = vec![0u16; 32768];
                let mut len = path.len() as u32;
                if unsafe {
                    QueryFullProcessImageNameW(
                        handle.0,
                        PROCESS_NAME_WIN32,
                        PWSTR(path.as_mut_ptr()),
                        &mut len,
                    )
                }
                .is_err()
                {
                    return false;
                }
                let path = String::from_utf16_lossy(&path[..len as usize]);
                ["ProgramFiles", "ProgramW6432", "ProgramFiles(x86)"]
                    .into_iter()
                    .filter_map(std::env::var_os)
                    .any(|program_files| {
                        Path::new(&program_files)
                            .join("SteelSeries/GG/apps/sonar/SteelSeriesSonar.exe")
                            .to_string_lossy()
                            .replace('/', "\\")
                            .eq_ignore_ascii_case(&path)
                    })
            }
        }
    }

    fn tcp_owner(port: u16) -> Option<u32> {
        // MIB_TCPTABLE_OWNER_PID is a u32 count followed by fixed 6-u32 rows.
        unsafe {
            let mut bytes = 0;
            let error = GetExtendedTcpTable(
                None,
                &mut bytes,
                false,
                u32::from(AF_INET.0),
                TCP_TABLE_OWNER_PID_LISTENER,
                0,
            );
            if error != ERROR_INSUFFICIENT_BUFFER.0 || !(4..=2 * 1024 * 1024).contains(&bytes) {
                return None;
            }
            let mut storage = vec![0u32; (bytes as usize).div_ceil(4)];
            let error = GetExtendedTcpTable(
                Some(storage.as_mut_ptr().cast()),
                &mut bytes,
                false,
                u32::from(AF_INET.0),
                TCP_TABLE_OWNER_PID_LISTENER,
                0,
            );
            if error != 0 || bytes < 4 {
                return None;
            }
            let used = (bytes as usize / 4).min(storage.len());
            let mut owners = storage[1..used]
                .chunks_exact(6)
                .take(storage[0] as usize)
                .filter(|row| {
                    row[1].to_ne_bytes() == [127, 0, 0, 1] && u16::from_be(row[2] as u16) == port
                })
                .map(|row| row[5]);
            let pid = owners.next()?;
            if owners.next().is_some() {
                return None;
            }
            Some(pid)
        }
    }

    fn process_name(pid: u32) -> Option<String> {
        let handle = Handle(unsafe { CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0).ok()? });
        let mut entry = PROCESSENTRY32W {
            dwSize: std::mem::size_of::<PROCESSENTRY32W>() as u32,
            ..Default::default()
        };
        unsafe {
            Process32FirstW(handle.0, &mut entry).ok()?;
            loop {
                if entry.th32ProcessID == pid {
                    let end = entry
                        .szExeFile
                        .iter()
                        .position(|&unit| unit == 0)
                        .unwrap_or(entry.szExeFile.len());
                    return Some(String::from_utf16_lossy(&entry.szExeFile[..end]));
                }
                Process32NextW(handle.0, &mut entry).ok()?;
            }
        }
    }

    fn http(endpoint: Endpoint, port: u16, path: &str, put: bool) -> Result<Vec<u8>> {
        let secure = matches!(endpoint, Endpoint::Gg);
        ensure!(
            !secure || (!put && path == GG_DISCOVERY),
            "Ruta de descubrimiento de GG fuera de alcance."
        );
        let wide = path.encode_utf16().chain(Some(0)).collect::<Vec<_>>();
        unsafe {
            let session = Internet::new(WinHttpOpen(
                w!("PocketDeck"),
                WINHTTP_ACCESS_TYPE_NO_PROXY,
                PCWSTR::null(),
                PCWSTR::null(),
                0,
            ))?;
            WinHttpSetTimeouts(session.0, 500, 450, 600, 900)?;
            let connect = Internet::new(WinHttpConnect(session.0, w!("127.0.0.1"), port, 0))?;
            let flags = WINHTTP_FLAG_ESCAPE_DISABLE
                | if secure {
                    WINHTTP_FLAG_SECURE
                } else {
                    WINHTTP_OPEN_REQUEST_FLAGS(0)
                };
            let request = Internet::new(WinHttpOpenRequest(
                connect.0,
                if put { w!("PUT") } else { w!("GET") },
                PCWSTR(wide.as_ptr()),
                PCWSTR::null(),
                PCWSTR::null(),
                std::ptr::null(),
                flags,
            ))?;
            let disable = WINHTTP_DISABLE_REDIRECTS
                | WINHTTP_DISABLE_AUTHENTICATION
                | WINHTTP_DISABLE_COOKIES;
            WinHttpSetOption(
                Some(request.0),
                WINHTTP_OPTION_DISABLE_FEATURE,
                Some(&disable.to_le_bytes()),
            )?;
            if secure {
                // GG ships a self-signed discovery certificate. Only this credential-free,
                // non-redirectable, GET-only request to GG's owned IPv4 loopback gets the exception.
                let flags = SECURITY_FLAG_IGNORE_UNKNOWN_CA | SECURITY_FLAG_IGNORE_CERT_CN_INVALID;
                WinHttpSetOption(
                    Some(request.0),
                    WINHTTP_OPTION_SECURITY_FLAGS,
                    Some(&flags.to_le_bytes()),
                )?;
            }
            WinHttpSendRequest(request.0, None, None, 0, 0, 0)?;
            WinHttpReceiveResponse(request.0, std::ptr::null_mut())?;
            let mut status = 0u32;
            let mut status_size = 4u32;
            let mut index = 0u32;
            WinHttpQueryHeaders(
                request.0,
                WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER,
                PCWSTR::null(),
                Some((&mut status as *mut u32).cast()),
                &mut status_size,
                &mut index,
            )?;
            ensure!(
                (200..300).contains(&status),
                "La API local de Sonar devolvió HTTP {status}."
            );
            if put {
                return Ok(Vec::new());
            }
            let started = Instant::now();
            let mut body = Vec::new();
            let mut buffer = [0u8; 8192];
            loop {
                ensure!(
                    started.elapsed() <= Duration::from_secs(2),
                    "La API local de Sonar tardó demasiado."
                );
                let mut read = 0u32;
                WinHttpReadData(
                    request.0,
                    buffer.as_mut_ptr().cast(),
                    buffer.len() as u32,
                    &mut read,
                )?;
                if read == 0 {
                    break;
                }
                ensure!(
                    body.len() + read as usize <= HTTP_LIMIT,
                    "La respuesta local de Sonar supera el límite."
                );
                body.extend_from_slice(&buffer[..read as usize]);
            }
            Ok(body)
        }
    }

    #[cfg(test)]
    mod tests {
        use super::*;
        use serde_json::json;
        const GOOD: &str = "{0.0.0.00000000}.{f8f5ee8f-908e-4896-97e7-ded255338f45}";

        #[test]
        fn only_exact_loopback_and_valid_render_ids_are_accepted() {
            assert_eq!(
                loopback_port("http://127.0.0.1:48191", "http://"),
                Some(48191)
            );
            for bad in [
                "http://localhost:1",
                "http://127.0.0.1:80/oops",
                "https://127.0.0.1:1000",
                "127.0.0.1:0",
                "127.0.0.2:7000",
                "127.0.0.1:80?x",
                "127.0.0.1:80@192.168.1.1",
                "127.0.0.1:+100",
            ] {
                assert_eq!(loopback_port(bad, "http://"), None, "{bad}");
            }
            assert!(valid_render_id(GOOD));
            assert!(!valid_render_id(&GOOD.replace("0.0.0", "0.0.1")));
            assert!(!valid_render_id(&(GOOD.to_owned() + "/../../mic")));
            assert_eq!(
                device_segment(GOOD).as_deref(),
                Some("%7B0.0.0.00000000%7D.%7Bf8f5ee8f-908e-4896-97e7-ded255338f45%7D")
            );
        }

        #[test]
        fn parses_only_active_non_sonar_render_devices_and_known_routes() {
            let devices = parse_devices(json!([
                {"id":GOOD,"friendlyName":"Realtek","dataFlow":"render","role":"none","state":"active","isVad":false},
                {"id":GOOD,"friendlyName":"skipVad","dataFlow":"render","role":"none","state":"active","isVad":true},
                {"id":GOOD,"friendlyName":"skipCapture","dataFlow":"capture","role":"none","state":"active","isVad":false},
                {"id":GOOD,"friendlyName":"skipInactive","dataFlow":"render","role":"none","state":"disabled","isVad":false}
            ])).unwrap();
            assert_eq!(devices.len(), 1);
            assert_eq!(devices[0].name, "Realtek");
            let routes =
                parse_routes(json!([{"id":"game","deviceId":GOOD},{"id":"mic","deviceId":GOOD}]))
                    .unwrap();
            assert_eq!(routes.len(), 1);
            let state = snapshot(&devices, &routes);
            assert!(!state.allow_all);
            assert_eq!(state.outputs.get("gaming").unwrap(), GOOD);
            assert!(parse_routes(
                json!([{"id":"game","deviceId":GOOD},{"id":"gaming","deviceId":GOOD}])
            )
            .is_err());
        }

        #[test]
        #[ignore = "requires SteelSeries GG and Sonar running in classic mode on the local PC"]
        fn reads_installed_sonar_routes_without_changing_anything() {
            let client = connect(None).unwrap();
            let devices = client.devices().unwrap();
            let routes = client.routes().unwrap();
            println!(
                "Sonar reported {} eligible playback devices and {} output channels",
                devices.len(),
                routes.len()
            );
            for device in &devices {
                println!("{}", device.name);
            }
            assert!(!devices.is_empty());
            assert!(!routes.is_empty());
        }
    }
}

#[cfg(windows)]
pub use windows_only::{read_sonar_routing, set_sonar_route};
