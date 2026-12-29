<div align="center">

[English](README.md) · **Español**

<img src="docs/icon.svg" alt="PocketDeck" width="76" height="76" />

# PocketDeck

**Stream Deck local de bolsillo para Windows 10 y Android: control multimedia, mezclador de audio, salidas y accesos vía Wi‑Fi cifrado (TLS).**

**[Sitio web: pocketdeck.s-mazo.tech](https://pocketdeck.s-mazo.tech)** · **[Última Release](https://github.com/S-mazo/PocketDeck/releases/latest)** · **[Seguridad](SECURITY.md)**

[![Pages](https://github.com/S-mazo/PocketDeck/actions/workflows/pages.yml/badge.svg)](https://pocketdeck.s-mazo.tech)
[![Release](https://img.shields.io/github/v/release/S-mazo/PocketDeck?include_prereleases&style=flat-square&label=Release&color=2563EB)](https://github.com/S-mazo/PocketDeck/releases/latest)
[![Descargas](https://img.shields.io/github/downloads/S-mazo/PocketDeck/total?style=flat-square&label=Descargas&color=10B981)](https://github.com/S-mazo/PocketDeck/releases)
![Windows Agent](https://img.shields.io/badge/Windows_Agent-Rust_1.7.1-000000?style=flat-square&logo=rust&logoColor=white)
![Kotlin](https://img.shields.io/badge/Android-Kotlin_+_Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Android SDK](https://img.shields.io/badge/Android-7.0_a_16_(API_24--36)-3DDC84?style=flat-square&logo=android&logoColor=white)
![Local TLS](https://img.shields.io/badge/Red-100%25_Local_·_TLS_+_QR-0EA5E9?style=flat-square)
[![Licencia](https://img.shields.io/badge/Licencia-GPL--3.0--only-F59E0B?style=flat-square)](LICENSE)

</div>

---

## Descargar

Obtén la última versión directamente desde **[GitHub Releases](https://github.com/S-mazo/PocketDeck/releases/latest)**:

- **Android (`v1.8.4`):** `PocketDeck-v1.8.4.apk` para **Android 7.0 – 16** (API 24–36). Ábrelo en tu teléfono y habilita *"Instalar apps desconocidas"* para tu navegador o gestor de archivos.
- **Agente Windows 10 (`v1.7.1`):** instalador por usuario `PocketDeck-Windows-Setup-v1.7.1.exe` (`~3.0 MB`) o ejecutable portable `PocketDeck-Windows-Portable-v1.7.1.exe` (`x64`, `~2.8 MB`).
- **Integridad:** verifica las descargas usando `SHA256SUMS.txt` adjunto en la release.

El contador de **Descargas** en la parte superior se actualiza automáticamente con cada descarga realizada desde GitHub Releases.

**PocketDeck** conecta un teléfono Android con un agente de Windows para controlar el audio, la reproducción y accesos configurados en el PC desde una red local. La conexión con el agente usa TLS y emparejamiento mediante QR. No se necesita una cuenta en la nube para esta comunicación.

1. **App Android (`app/`)** — Escrita en **Kotlin + Jetpack Compose + Material 3**, diseñada para uso cómodo con una mano: controles multimedia con carátula y selector de sesiones, volumen maestro y mezclador por aplicación, salidas de audio activas con accesos rápidos favoritos (`A`, `B`, `C`), perfiles configurables («Música», «Noche», «Reunión»), botones personalizables del Deck y 9 temas.
2. **Agente Windows 10 (`windows-agent/`)** — Escrito en **Rust**, se ejecuta en segundo plano desde la **bandeja del sistema** con consumo mínimo de RAM y CPU en reposo. Controla sesiones multimedia (WinRT GSMTC), volumen maestro y por aplicación (Core Audio COM), cambio verificado de salida predeterminada (`IPolicyConfig`) e integración opcional con SteelSeries Sonar.

> **Nota:** Cuando no hay un PC conectado, la app de Android ofrece un modo de vista previa con datos simulados. Las funciones dependen del dispositivo, de la configuración de Windows y de las aplicaciones multimedia instaladas.

> **Seguridad:** empareja únicamente dispositivos de confianza, utiliza una red privada y no expongas el puerto del agente a Internet. El agente puede controlar el PC y ejecutar acciones que configures. Consulta [SECURITY.md](SECURITY.md) para reportar problemas.

| Componente | Código | Compilación documentada |
|---|---|---|
| Android | [`app/`](app/) | Gradle / Android Studio |
| Agente de Windows | [`windows-agent/`](windows-agent/) | Rust / Cargo |

Consulta [THIRD_PARTY.md](THIRD_PARTY.md) para los avisos de recursos de terceros y licencias.

---

## Capturas reales

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/deck-home.png" alt="Mando — Control multimedia y Mini Sonar" width="100%" />
      <br /><sub><b>Mando · Multimedia y Deck</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/audio-mixer.png" alt="Audio — Salidas de Windows y accesos favoritos" width="100%" />
      <br /><sub><b>Audio · Salidas y Mezclador</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/profiles.png" alt="Perfiles — Escenas rápidas de audio" width="100%" />
      <br /><sub><b>Perfiles · Escenas rápidas</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/customize-themes.png" alt="Estilo — Temas y colores de acento" width="100%" />
      <br /><sub><b>Estilo · Temas y Diseño</b></sub>
    </td>
  </tr>
</table>

<sub>Capturas tomadas en un dispositivo real Android 16 (API 36, <code>arm64-v8a</code>) conectado por TLS local al agente de Windows. La barra de estado superior y la barra de navegación del sistema fueron recortadas por privacidad.</sub>

---

## Funcionalidades

- **Control multimedia y selector de sesiones** — Reproducir/pausar, siguiente/anterior, carátula y cambio de reproductor activo mediante WinRT GSMTC.
- **Mezclador de audio y salidas** — Volumen maestro, silencio, sesiones por aplicación (Core Audio) y cambio verificado de salida predeterminada con ranuras favoritas `A`, `B` y `C` en Inicio.
- **Mini Sonar y enrutamiento opcional** — Controles independientes de volumen y silencio para `Gaming`, `Media`, `Aux` y `Chat` cuando SteelSeries Sonar está activo; se ocultan automáticamente si no está disponible.
- **Perfiles de un toque** — Combina salida de Windows o Sonar, volúmenes por canal y estado multimedia desde un solo botón.
- **Accesos táctiles de Windows y sincronización** — Autoriza apps locales y macros multipaso con GIFs locales (`<= 256×256 px`, `<= 1 MiB`) desde Windows; sincroniza los metadatos del Deck móvil hacia la bandeja del PC.
- **Mando multimedia de Android** — Publica opcionalmente la canción y los controles de Windows como sesión remota para usar pantalla bloqueada o pulseras compatibles.
- **9 temas curados** — `Obsidiana Neón`, `Estudio Ámbar`, `Ciber Púrpura`, `Esmeralda Pro`, `Medianoche`, `Aurora`, `Palo de rosa`, `Estudio Claro` y `Papel cálido`, además de acentos y tonos personalizados.
- **Seguridad local** — Filtro de red privada RFC1918, *certificate pinning* SHA-256 desde el QR de un solo uso, credenciales cifradas con Android Keystore (`AES-256-GCM`) y revocación inmediata desde la bandeja de Windows.

---

## 1. Compatibilidad de Windows 10 y versión mínima

### Cómo comprobar tu compilación de Windows 10 (`winver`)
1. Presiona **`Win + R`**.
2. Escribe **`winver`** y pulsa **Enter**.
3. Anota la **Versión** (por ejemplo `22H2`) y la **Compilación del SO** (por ejemplo `19045.xxxx`).

### Compilación mínima por función

| Función | API de Windows utilizada | Compilación mínima de Windows 10 | Comportamiento si no está disponible |
| :--- | :--- | :--- | :--- |
| Volumen maestro y silencio | Core Audio (`IMMDeviceEnumerator`, `IAudioEndpointVolume`) | **10240** (1507) | Muestra advertencia y mantiene operativos los demás controles. |
| Mezclador por aplicación | Core Audio (`IAudioSessionManager2`, `ISimpleAudioVolume`) | **10240** (1507) | Si ninguna app emite audio o no expone sesión, muestra lista vacía sin afectar el volumen general. |
| Cambio de salida predeterminada | COM `IPolicyConfig` encapsulada + verificación posterior | **10240 – 19045** (1507–22H2) | Si `IPolicyConfig` falla o Windows no confirma el cambio, informa el motivo y conserva la última salida confirmada. |
| Sesiones multimedia (título, artista, carátula, play/pausa, siguiente/anterior) | WinRT `GlobalSystemMediaTransportControls` (GSMTC) | **17763** (1809) | Si la compilación es inferior a `17763`, desactiva solo controles multimedia e informa la versión requerida; audio, salidas y botones siguen funcionando. |
| Notificaciones del sistema | Windows 10 Toast (`winrt-notification`) | **14393** (1607) | Si el usuario silencia notificaciones (Asistente de concentración), el agente sigue funcionando en silencio en la bandeja. |

### Detalle técnico: `IPolicyConfig` y aplicaciones con salida asignada manualmente
- **Interfaz no documentada encapsulada:** Windows 10 no ofrece una API Win32 pública para cambiar el dispositivo de reproducción predeterminado. El módulo aislado `policy_config` dentro de `windows-agent/src/windows_audio.rs` encapsula `CLSID_PolicyConfigClient` (`{870af99c-171d-4f9e-af0d-e63df40c2bc9}`) e `IPolicyConfig` (`{f8679f50-850a-41cf-9c72-430f290290c8}`) aplicando el cambio en los roles `eConsole`, `eMultimedia` y `eCommunications`. Inmediatamente después vuelve a consultar `IMMDeviceEnumerator::GetDefaultAudioEndpoint` para **confirmar** que Windows aplicó el cambio.
- **Apps con salida individual en Windows 10 (build 17134 / 1803+):** Si fijaste manualmente una salida para una app específica (por ejemplo Discord o un juego) en **Configuración → Sistema → Sonido → Preferencias de dispositivo y volumen de la aplicación**, Windows 10 **respeta esa asignación fija** aunque cambies la salida predeterminada desde PocketDeck. Para que dicha aplicación siga los cambios globales del Deck o de tus perfiles, selecciona **«Predeterminado»** para esa app en los ajustes de sonido de Windows.

---

## 2. Compilar e instalar el agente de Windows 10 (Rust)

### Requisitos previos en Windows 10
1. Instala **Visual Studio Build Tools 2022** con la carga de trabajo **«Desarrollo para el escritorio con C++»** (incluye Windows 10 SDK).
2. Instala **Rust** desde [https://rustup.rs](https://rustup.rs) (toolchain `x86_64-pc-windows-msvc`).

### Compilación en modo release (optimizado para baja RAM/CPU)
Abre PowerShell dentro de la carpeta del proyecto:

```powershell
cd windows-agent
cargo build --release
```

El ejecutable final quedará en:
`windows-agent\target\release\pocketdeck-agent.exe`

### Instalador para Windows
El instalador permite elegir la carpeta de destino y activar opcionalmente **Iniciar PocketDeck con Windows**. También explica la integración opcional con SteelSeries Sonar e incluye un enlace oficial; no instala Sonar automáticamente. La instalación es por usuario y conserva los datos de `%APPDATA%\PocketDeck` al desinstalar. El menú Inicio incluye **Reparar PocketDeck**, que vuelve a abrir el instalador para restaurar los archivos.

Para compilar el instalador desde el código, construye primero el agente en modo release y ejecuta Inno Setup 7 sobre `windows-agent/installer/PocketDeck.iss`. El archivo resultante se genera en `windows-agent/target/installer/`.

### Instalación y arranque opcional con Windows
Si prefieres usar el ejecutable independiente sin instalador (`PocketDeck-Windows-Portable-v1.7.1.exe` desde Releases, o `pocketdeck-agent.exe` compilado desde código):
1. Copia `PocketDeck-Windows-Portable-v1.7.1.exe` (o `pocketdeck-agent.exe`) a una carpeta fija, por ejemplo:
   `C:\Users\<TU_USUARIO>\AppData\Local\Programs\PocketDeck\PocketDeck-Windows-Portable-v1.7.1.exe`
2. Ejecútalo con doble clic: aparecerá el **icono de PocketDeck en la bandeja del sistema** (junto al reloj).
3. *(Opcional)* Para iniciarlo automáticamente al encender el PC:
   - Presiona `Win + R`, escribe `shell:startup` y pulsa Enter.
   - Crea ahí un acceso directo apuntando a tu archivo `.exe`.
4. En la bandeja de Windows, haz clic derecho en PocketDeck y elige **Abrir configuración de PocketDeck**. En **Aplicaciones**, autoriza una app del menú Inicio o selecciona un `.exe` local. Puedes renombrarla o quitar su permiso sin desinstalarla. En Android, edita un botón del Deck y selecciona **Abrir aplicación**.

---

## 3. Configurar el Firewall de Windows (solo Red Privada)

Por defecto, el agente escucha en el puerto TCP `8443` sobre una dirección IPv4 privada. Una dirección privada por sí sola no identifica una red de confianza: comprueba la interfaz y utiliza además el firewall de Windows.

### Paso A: Verifica que tu Wi‑Fi esté marcada como Red Privada
Ve a **Configuración → Red e Internet → Wi‑Fi → Propiedades de la red** y selecciona **Privada** (no Pública).

### Paso B: Permite solo el ejecutable del agente en el perfil Privado
Comprueba si ya existe una regla para PocketDeck y evita duplicarla. En PowerShell como administrador (si usas el portable, apunta `$agentPath` a `PocketDeck-Windows-Portable-v1.7.1.exe`):

```powershell
$agentPath = Join-Path $env:LOCALAPPDATA "Programs\PocketDeck\pocketdeck-agent.exe"
New-NetFirewallRule `
  -DisplayName "PocketDeck Local TLS (Red Privada)" `
  -Direction Inbound `
  -Program $agentPath `
  -Protocol TCP `
  -LocalPort 8443 `
  -RemoteAddress LocalSubnet `
  -Profile Private `
  -Action Allow
```

> Nunca abras esta regla para el perfil `Public` ni reenvíes puertos en tu router.

---

## 4. Compilar la app Android y generar una APK de prueba con Android Studio

### Opción A: Con Android Studio (interfaz gráfica)
1. Abre la carpeta raíz del proyecto (donde está `settings.gradle.kts`) en **Android Studio** (**File → Open**).
2. Espera a que finalice **Gradle Sync**.
3. Para generar la APK de prueba:
   - Ve al menú superior **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
   - Al terminar, haz clic en **locate** en la notificación inferior. La APK estará en:
     `app/build/outputs/apk/debug/app-debug.apk`
4. Transfiere `app-debug.apk` a tu celular Android e instálala (activa «Instalar apps desconocidas» solo para tu gestor de archivos), o presiona **Run** con depuración USB activada.

### Opción B: Desde terminal
```bash
./gradlew assembleDebug
```

En esta copia falta `gradlew.bat`. En PowerShell para Windows, con Java y el SDK de Android configurados:

```powershell
java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleDebug
```

---

## 5. Emparejamiento por código QR y revocación de dispositivos

### Emparejar tu celular Android
1. Conecta el PC con Windows 10 y el celular Android a la **misma red Wi‑Fi privada**.
2. En Windows 10, haz **clic derecho** en el icono de PocketDeck en la bandeja del sistema y elige **«Mostrar QR de emparejamiento»**.
   - Se generará un **código QR de un solo uso** (válido por 120 segundos) junto con la **huella SHA‑256 del certificado TLS** de tu PC.
3. En la app Android, entra en la pestaña **PC**, pulsa **«Escanear QR con la cámara»** (o pega el enlace `pocketdeck://pair?...`) y apunta al código en pantalla.
4. La app Android:
   - Verifica que la IP sea de red privada.
   - Fija (*certificate pinning*) la huella SHA‑256 incluida en el QR.
   - Canjea el código de un solo uso y guarda el token Bearer cifrado con **Android Keystore (AES‑256‑GCM)**.

### Revocar un celular desde Windows
1. Haz clic derecho en el icono de PocketDeck en la bandeja de Windows.
2. Ve a **Dispositivos emparejados → Revocar último teléfono emparejado**.
3. Windows cierra de inmediato el WebSocket con código `4401` y borra el hash del dispositivo en `%APPDATA%\PocketDeck\paired_devices.json`. La app Android mostrará **«Dispositivo revocado»** y bloqueará cualquier nuevo comando hasta volver a emparejar con un QR nuevo.

---

## 6. Cómo medir consumo de RAM y CPU en reposo (Windows 10)

Con `pocketdeck-agent.exe` (o `PocketDeck-Windows-Portable-v1.7.1.exe`) ejecutándose en segundo plano y sin ningún teléfono enviando comandos:

### Desde el Administrador de tareas
1. Presiona `Ctrl + Shift + Esc` → pestaña **Detalles**.
2. Busca `pocketdeck-agent.exe` (o `PocketDeck-Windows-Portable-v1.7.1.exe`) y observa las columnas **CPU** (`00` en reposo) y **Memoria (espacio de trabajo privado activo)** (esperado: `~6–16 MB`).

### Desde PowerShell (muestra promedio de 30 segundos en reposo)
```powershell
$proc = Get-Process pocketdeck-agent # o PocketDeck-Windows-Portable-v1.7.1
$cpu1 = $proc.CPU
Start-Sleep -Seconds 30
$proc.Refresh()
$cpu2 = $proc.CPU
$ramMB = [math]::Round($proc.PrivateMemorySize64 / 1MB, 2)
$cpuPct = [math]::Round((($cpu2 - $cpu1) / (30 * [Environment]::ProcessorCount)) * 100, 3)
Write-Host "PocketDeck en reposo -> RAM privada: $ramMB MB | CPU promedio (30s): $cpuPct%"
```

---

## 7. Desinstalación limpia

### En Windows 10
1. Haz clic derecho en el icono de la bandeja y pulsa **Salir de PocketDeck**.
2. Desinstala desde Aplicaciones de Windows (o elimina `PocketDeck-Windows-Portable-v1.7.1.exe` / `pocketdeck-agent.exe` y el acceso directo en `shell:startup`).
3. Elimina la carpeta de datos y certificados locales: `%APPDATA%\PocketDeck`.
4. Elimina la regla del firewall (PowerShell como Administrador):
   ```powershell
   Remove-NetFirewallRule -DisplayName "PocketDeck Local TLS (Red Privada)"
   ```

### En Android
- Mantén presionado el icono de **PocketDeck** → **Desinstalar**. Al desinstalar se borran automáticamente la base de datos Room local, las preferencias y la clave cifrada en Android Keystore.

---

## 8. Plan de pruebas reproducibles

### Pruebas automatizadas de Android (JVM + Robolectric)
```bash
./gradlew :app:testDebugUnitTest
```

Incluyen:
- **`AudioAndMediaControlTest.kt`**: pausa/reanudación, canción siguiente/anterior, cambio de sesión multimedia (Spotify / Edge), ajuste y límites de volumen general, silencio/reactivación, volumen por aplicación, cambio entre salidas y preservación del último estado confirmado ante fallos.
- **`ProfilesAndDeckTest.kt`**: creación, persistencia local en Room y aplicación completa de perfiles («Música» y «Noche»), además de reordenamiento y ejecución de botones del Deck.
- **`ConnectionAndSecurityTest.kt`**: `MockWebServer` probando rechazo `HTTP 401` sin bucles de reconexión, reconexión automática, validación RFC1918, huella TLS SHA‑256 y credenciales cifradas.
- **`PocketDeckRobolectricTest.kt`**: prueba de interfaz Compose en Robolectric verificando banner de modo simulado, Play/Pausa, Silencio, salidas favoritas y aplicación de perfiles.

### Pruebas automatizadas del agente Rust
```powershell
cd windows-agent
cargo test
```
Verifican el canje único del QR, rechazo de tokens no emparejados y revocados, filtro de red privada RFC1918, lista blanca de aplicaciones y compatibilidad del protocolo JSON.

### Pruebas físicas recomendadas
1. **Multimedia real:** Abre Spotify y YouTube en Edge; cambia de sesión desde el celular y prueba Pausar, Reanudar, Siguiente y Anterior comprobando título, artista y carátula.
2. **Audio real y salidas físicas:** Ajusta el volumen y silencio desde el celular y verifica Windows; luego cambia volumen en Windows y confirma que el celular lo refleja en `~1 s`. Alterna entre salidas físicas y desconecta audífonos USB para confirmar reporte de error.
3. **Perfiles:** Aplica «Música» y «Noche» y verifica salida y volumen reales.
4. **Reconexión Wi‑Fi:** Apaga y enciende el Wi‑Fi del celular (o reinicia `pocketdeck-agent.exe`) y confirma que pasa de «Reconectando…» a «Conectado (TLS)».
5. **Revocación:** Revoca tu celular desde la bandeja de Windows e intenta pulsar cualquier botón: debe mostrar «Dispositivo revocado».
6. **Consumo en reposo:** Ejecuta el script de PowerShell de la sección 6 durante 30 segundos en reposo.

---

## Accesos de Windows y Mini Sonar

- En Windows abre el icono de bandeja de PocketDeck y entra a **Aplicaciones** para autorizar las que el teléfono puede abrir.
- En **Accesos táctiles** puedes crear un botón, ordenar varios pasos de apertura y asignarle un GIF local (`<= 256×256 px`, `<= 1 MiB`; animados en Android 9+, primer fotograma en Android 7 y 8).
- Para **Forzar cierre…**, abre primero la aplicación si es de Microsoft Store, elige su proceso en la lista y confirma la ruta exacta.
- **Inicio → Volumen de Windows → Mini Sonar** controla por separado el volumen y el mute de las salidas virtuales `Gaming`, `Media`, `Aux` y `Chat` que SteelSeries GG tenga activas, sin alterar el enrutamiento ni los efectos.
- **Inicio → Botones del Deck → Editar → Cambiar icono** ofrece un buscador sobre 56 iconos integrados en español sin importar los acentos.
- En **Audio → Salidas de audio**, asigna cada salida al botón **A**, **B** o **C** para mostrarla en **Inicio → Salidas favoritas**.

Los accesos nuevos usan la conexión TLS existente y solo aceptan identificadores de macros aprobadas en el PC — nunca rutas de archivos, PIDs o comandos enviados desde el teléfono.

## Mando multimedia de Android

Con un PC real conectado, entra en **Audio → Mando multimedia de Android** y actívalo. Android publica la canción y los controles de Windows como sesión remota sin reproducir audio en el teléfono, permitiendo controlar el PC desde pantalla bloqueada o una pulsera compatible.

## Deck del celular en Windows

Con PocketDeck 1.3+ y el agente actualizado, al conectar Android se sincronizan nombres, etiquetas, tipo y orden de los botones hacia **Deck del celular** en Windows. No se copian perfiles, archivos, rutas de ejecutables ni comandos desde el celular.

---

## Estructura del proyecto

```text
PocketDeck/
├── .github/
│   └── workflows/pages.yml    # Validación y despliegue de GitHub Pages
├── app/                       # App Android (Kotlin + Jetpack Compose + Material 3)
├── windows-agent/             # Agente Windows 10 en bandeja (Rust + WinRT + Core Audio)
│   ├── assets/                # Generador de icono y recursos .ico
│   ├── installer/             # Script Inno Setup (PocketDeck.iss)
│   └── src/                   # Servidor TLS, auth, GSMTC, Core Audio, Sonar, bandeja
├── docs/
│   ├── icon.svg               # Ícono vectorial usado en los READMEs
│   └── screenshots/           # Capturas recortadas del dispositivo real
├── site/                      # Landing page (pocketdeck.s-mazo.tech), SEO y OG assets
├── third-party/               # Licencias de fuentes incluidas
├── CHANGELOG.md
├── LICENSE                    # GPL-3.0-only
├── SECURITY.md
└── THIRD_PARTY.md
```

---

## Licencia

El código de PocketDeck se distribuye bajo **[GNU GPL versión 3 únicamente](LICENSE)** (`GPL-3.0-only`). Los recursos de terceros conservan sus propias licencias y atribuciones; consulta [THIRD_PARTY.md](THIRD_PARTY.md).

Desarrollado por **[@S-mazo](https://github.com/S-mazo)**.
