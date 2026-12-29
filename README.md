<div align="center">

**English** · [Español](README.es.md)

<img src="docs/icon.svg" alt="PocketDeck" width="76" height="76" />

# PocketDeck

**A local pocket Stream Deck for Windows 10 and Android: media control, per-app audio mixer, output switching, and custom actions over encrypted LAN (TLS).**

**[Live Website: pocketdeck.s-mazo.tech](https://pocketdeck.s-mazo.tech)** · **[Latest Release](https://github.com/S-mazo/PocketDeck/releases/latest)** · **[Security](SECURITY.md)**

[![Pages](https://github.com/S-mazo/PocketDeck/actions/workflows/pages.yml/badge.svg)](https://pocketdeck.s-mazo.tech)
[![Release](https://img.shields.io/github/v/release/S-mazo/PocketDeck?include_prereleases&style=flat-square&label=Release&color=2563EB)](https://github.com/S-mazo/PocketDeck/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/S-mazo/PocketDeck/total?style=flat-square&label=Downloads&color=10B981)](https://github.com/S-mazo/PocketDeck/releases)
![Windows Agent](https://img.shields.io/badge/Windows_Agent-Rust_1.7.1-000000?style=flat-square&logo=rust&logoColor=white)
![Kotlin](https://img.shields.io/badge/Android-Kotlin_+_Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Android SDK](https://img.shields.io/badge/Android-7.0_to_16_(API_24--36)-3DDC84?style=flat-square&logo=android&logoColor=white)
![Local TLS](https://img.shields.io/badge/Network-100%25_Local_·_TLS_+_QR-0EA5E9?style=flat-square)
[![License](https://img.shields.io/badge/License-GPL--3.0--only-F59E0B?style=flat-square)](LICENSE)

</div>

---

## Download

Get the latest binaries directly from **[GitHub Releases](https://github.com/S-mazo/PocketDeck/releases/latest)**:

- **Android (`v1.8.4`):** `PocketDeck-v1.8.4.apk` for **Android 7.0 – 16** (API 24–36). Open it on your device and enable *"Install unknown apps"* for your browser or file manager.
- **Windows 10 Agent (`v1.7.1`):** per-user installer `PocketDeck-Windows-Setup-v1.7.1.exe` (`~3.0 MB`) or portable executable `PocketDeck-Windows-Portable-v1.7.1.exe` (`x64`, `~2.8 MB`).
- **Integrity:** verify downloads using `SHA256SUMS.txt` attached to the release.

The **Downloads** badge above automatically tracks total asset downloads across all GitHub Releases.

**PocketDeck** connects an Android phone to a lightweight Windows tray agent over your local private Wi-Fi using TLS and one-time QR pairing. No cloud account is required.

1. **Android App (`app/`)** — Built with **Kotlin + Jetpack Compose + Material 3** for one-handed use: media controls with album art and session switcher, master volume and per-app mixer, active audio outputs with favorite quick slots (`A`, `B`, `C`), configurable profiles (e.g., Music, Night, Meeting), customizable Deck buttons, and 9 themes.
2. **Windows 10 Agent (`windows-agent/`)** — Built in **Rust**, runs silently in the **system tray** with minimal idle RAM and CPU usage. Drives media sessions (WinRT GSMTC), master and per-app volume (Core Audio COM), verified default output switching (`IPolicyConfig`), and optional SteelSeries Sonar integration.

> **Note:** When no PC is connected, the Android app provides a preview mode with simulated data. Features depend on your device, Windows build, and installed media apps.

> **Security:** Only pair trusted devices, use a private network, and never expose the agent port to the Internet. The agent can control your PC and run actions you explicitly approve. See [SECURITY.md](SECURITY.md) to report vulnerabilities.

| Component | Source | Build System |
|---|---|---|
| Android | [`app/`](app/) | Gradle / Android Studio |
| Windows Agent | [`windows-agent/`](windows-agent/) | Rust / Cargo |

See [THIRD_PARTY.md](THIRD_PARTY.md) for third-party font notices and license notes.

---

## Real-Device Screenshots

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/deck-home.png" alt="Deck — Media control and Mini Sonar" width="100%" />
      <br /><sub><b>Deck · Media &amp; Mini Sonar</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/audio-mixer.png" alt="Audio — Windows outputs and favorite slots" width="100%" />
      <br /><sub><b>Audio · Outputs &amp; Mixer</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/profiles.png" alt="Profiles — One-tap audio scenes" width="100%" />
      <br /><sub><b>Profiles · Quick Scenes</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/customize-themes.png" alt="Style — Themes and accent colors" width="100%" />
      <br /><sub><b>Style · Themes &amp; Layout</b></sub>
    </td>
  </tr>
</table>

<sub>Captured on a real Android 16 (API 36, <code>arm64-v8a</code>) device connected over local TLS to the Windows agent. The top status bar and bottom system navigation bar were cropped for privacy.</sub>

---

## Features

- **Media Control & Session Switching** — Play/pause, previous/next track, album art, and active player selector via WinRT GSMTC.
- **Audio Mixer & Output Switching** — Master volume, mute toggle, per-app sessions (Core Audio), and verified default output switching with `A`, `B`, and `C` favorite slots on Home.
- **Mini Sonar & Optional Routing** — Independent sliders and mute toggles for SteelSeries Sonar channels (`Gaming`, `Media`, `Aux`, `Chat`) when GG/Sonar is active, automatically hidden when unavailable.
- **One-Tap Profiles** — Combine Windows or Sonar audio output, per-channel volumes, and media actions in a single tap.
- **Windows Touch Pads & Phone Deck Sync** — Authorize local apps and multi-step macros with optional local GIF icons (`<= 256×256 px`, `<= 1 MiB`) from Windows; sync phone button metadata back to the PC tray UI.
- **Android Remote Media Bridge** — Optionally publish Windows playback state and controls as a remote Android media session so lock screens or compatible wearables can control your PC.
- **9 Curated Themes** — `Obsidian Neon`, `Studio Amber`, `Cyber Violet`, `Emerald Pro`, `Midnight`, `Aurora`, `Rosewood`, `Light Studio`, and `Paper`, plus custom accent swatches and typography tones.
- **Security by Design** — Private RFC1918 network checks, self-signed TLS certificate pinning via SHA-256 fingerprint from the one-time QR code, Android Keystore (`AES-256-GCM`) token storage, and instant device revocation from the Windows tray.

---

## 1. Windows 10 Compatibility & Minimum Build

### Check your Windows 10 build (`winver`)
1. Press **`Win + R`**.
2. Type **`winver`** and press **Enter**.
3. Note the **Version** (for example `22H2`) and **OS Build** (for example `19045.xxxx`).

### Minimum build per feature

| Feature | Windows API | Min Windows 10 Build | Fallback if unavailable |
| :--- | :--- | :--- | :--- |
| Master volume and mute | Core Audio (`IMMDeviceEnumerator`, `IAudioEndpointVolume`) | **10240** (1507) | Shows warning and keeps other controls operational. |
| Per-app mixer | Core Audio (`IAudioSessionManager2`, `ISimpleAudioVolume`) | **10240** (1507) | Shows an empty list without affecting master volume. |
| Default output switching | Wrapped COM `IPolicyConfig` + post-change verification | **10240 – 19045** (1507–22H2) | Reports the reason and keeps the last confirmed output. |
| Media sessions (title, artist, cover art, transport) | WinRT `GlobalSystemMediaTransportControls` (GSMTC) | **17763** (1809) | Disables only media controls and reports the required build; audio, outputs, and buttons stay active. |
| System notifications | Windows 10 Toast (`winrt-notification`) | **14393** (1607) | Continues running silently in the tray if muted by Focus Assist. |

### Technical note: `IPolicyConfig` & per-app audio routing
- **Wrapped undocumented interface:** Windows 10 has no public Win32 API to change the default playback device. The isolated `policy_config` module inside `windows-agent/src/windows_audio.rs` wraps `CLSID_PolicyConfigClient` (`{870af99c-171d-4f9e-af0d-e63df40c2bc9}`) and `IPolicyConfig` (`{f8679f50-850a-41cf-9c72-430f290290c8}`), applying the change across `eConsole`, `eMultimedia`, and `eCommunications`. Immediately afterward, it re-queries `IMMDeviceEnumerator::GetDefaultAudioEndpoint` to **confirm** Windows applied the change.
- **Apps with fixed per-app output (Windows 10 build 17134 / 1803+):** If you pinned an output for a specific app (e.g., Discord or a game) in **Settings → System → Sound → App volume and device preferences**, Windows keeps honoring that override. Set that app back to **Default** for it to follow PocketDeck global switches and profiles.

---

## 2. Build & Install the Windows 10 Agent (Rust)

### Prerequisites on Windows 10
1. Install **Visual Studio Build Tools 2022** with the **Desktop development with C++** workload (includes Windows 10 SDK).
2. Install **Rust** from [https://rustup.rs](https://rustup.rs) (`x86_64-pc-windows-msvc` toolchain).

### Build in release mode (low RAM/CPU)
```powershell
cd windows-agent
cargo build --release
```

The resulting executable is written to:
`windows-agent\target\release\pocketdeck-agent.exe`

### Windows Installer
The installer lets you choose the destination folder and optionally enable **Start PocketDeck with Windows**. It also explains the optional SteelSeries Sonar integration with an official link (Sonar is never installed automatically). Installation is per-user and preserves `%APPDATA%\PocketDeck` on uninstall. The Start Menu includes **Repair PocketDeck** to restore files.

To compile the installer from source, build the release agent first and run Inno Setup 7 on `windows-agent/installer/PocketDeck.iss`. Output is placed in `windows-agent/target/installer/`.

### Portable setup & optional auto-start
If you prefer the standalone executable (`PocketDeck-Windows-Portable-v1.7.1.exe` from Releases, or `pocketdeck-agent.exe` built from source):
1. Copy `PocketDeck-Windows-Portable-v1.7.1.exe` (or `pocketdeck-agent.exe`) to a permanent folder, for example:
   `C:\Users\<YOUR_USER>\AppData\Local\Programs\PocketDeck\PocketDeck-Windows-Portable-v1.7.1.exe`
2. Double-click it: the **PocketDeck icon** appears in the system tray (near the clock).
3. *(Optional)* Start with Windows:
   - Press `Win + R`, type `shell:startup`, and press Enter.
   - Create a shortcut pointing to your `.exe` file.
4. Right-click the tray icon and choose **Open PocketDeck settings**. Under **Apps**, authorize a Start Menu app or local `.exe`. You can rename or revoke permission without uninstalling. In Android, edit a Deck button and pick **Open app**.

---

## 3. Configure Windows Firewall (Private Network Only)

By default, the agent listens on TCP port `8443` on a private IPv4 address. A private address alone does not guarantee a trusted network: verify the interface and keep the Windows Firewall rule restricted to the `Private` profile.

### Step A: Set your Wi-Fi to Private
Go to **Settings → Network & Internet → Wi-Fi → Network properties** and choose **Private** (not Public).

### Step B: Allow only the agent executable on the Private profile
Check that no duplicate PocketDeck rule exists, then run in PowerShell as Administrator (if using the portable binary, point `$agentPath` to `PocketDeck-Windows-Portable-v1.7.1.exe` instead):

```powershell
$agentPath = Join-Path $env:LOCALAPPDATA "Programs\PocketDeck\pocketdeck-agent.exe"
New-NetFirewallRule `
  -DisplayName "PocketDeck Local TLS (Private Network)" `
  -Direction Inbound `
  -Program $agentPath `
  -Protocol TCP `
  -LocalPort 8443 `
  -RemoteAddress LocalSubnet `
  -Profile Private `
  -Action Allow
```

> Never open this rule for the `Public` profile or forward port `8443` on your router.

---

## 4. Build the Android App & Generate a Debug APK

### Option A: Android Studio (GUI)
1. Open the repository root folder (containing `settings.gradle.kts`) via **File → Open**.
2. Wait for **Gradle Sync** to finish.
3. Select **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Click **locate** in the notification. The APK is saved to:
   `app/build/outputs/apk/debug/app-debug.apk`
5. Transfer it to your Android phone and install it, or click **Run** with debugging enabled.

### Option B: Command line
```bash
./gradlew assembleDebug
```

If `gradlew.bat` is not present on Windows PowerShell (with Java and Android SDK configured):

```powershell
java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleDebug
```

---

## 5. QR Pairing & Device Revocation

### Pair your Android phone
1. Connect your Windows 10 PC and Android phone to the **same private Wi-Fi network**.
2. On Windows 10, right-click the PocketDeck tray icon and select **Show pairing QR**.
   - This generates a **one-time QR code** (valid for 120 seconds) along with the **SHA-256 fingerprint** of your PC's TLS certificate.
3. In the Android app, open the **PC** tab, tap **Scan QR with camera** (or paste the `pocketdeck://pair?...` link), and point at the code.
4. The Android app:
   - Verifies that the IP belongs to a private subnet.
   - Pins the TLS certificate to the SHA-256 fingerprint from the QR code.
   - Exchanges the one-time token and stores the Bearer credential encrypted in **Android Keystore (AES-256-GCM)**.

### Revoke a phone from Windows
1. Right-click the PocketDeck tray icon on Windows.
2. Go to **Paired devices → Revoke last paired phone**.
3. Windows immediately closes the WebSocket with code `4401` and deletes the device hash from `%APPDATA%\PocketDeck\paired_devices.json`. Android displays **Device revoked** and blocks commands until re-paired with a new QR code.

---

## 6. Measuring Idle RAM & CPU Usage (Windows 10)

With `pocketdeck-agent.exe` (or `PocketDeck-Windows-Portable-v1.7.1.exe`) running idle and no phone sending commands:

### Task Manager
1. Press `Ctrl + Shift + Esc` → **Details** tab.
2. Find `pocketdeck-agent.exe` (or `PocketDeck-Windows-Portable-v1.7.1.exe`) and inspect **CPU** (`00` idle) and **Memory (active private working set)** (expected: `~6–16 MB`).

### PowerShell (30-second idle sample)
```powershell
$proc = Get-Process pocketdeck-agent # or PocketDeck-Windows-Portable-v1.7.1
$cpu1 = $proc.CPU
Start-Sleep -Seconds 30
$proc.Refresh()
$cpu2 = $proc.CPU
$ramMB = [math]::Round($proc.PrivateMemorySize64 / 1MB, 2)
$cpuPct = [math]::Round((($cpu2 - $cpu1) / (30 * [Environment]::ProcessorCount)) * 100, 3)
Write-Host "PocketDeck idle -> Private RAM: $ramMB MB | Avg CPU (30s): $cpuPct%"
```

---

## 7. Clean Uninstall

### Windows 10
1. Right-click the tray icon and click **Exit PocketDeck**.
2. Uninstall from Windows Apps (or remove `PocketDeck-Windows-Portable-v1.7.1.exe` / `pocketdeck-agent.exe` and any shortcut in `shell:startup`).
3. Remove local data and certificates: `%APPDATA%\PocketDeck`.
4. Remove the firewall rule (PowerShell as Administrator):
   ```powershell
   Remove-NetFirewallRule -DisplayName "PocketDeck Local TLS (Private Network)"
   ```

### Android
- Long-press **PocketDeck** → **Uninstall**. This automatically removes the Room database, preferences, and Android Keystore keys.

---

## 8. Reproducible Test Plan

### Automated Android unit tests (JVM + Robolectric)
```bash
./gradlew :app:testDebugUnitTest
```

Covers:
- **`AudioAndMediaControlTest.kt`**: media transport, session switching (Spotify / Edge), master volume & mute limits, per-app mixer, output switching, and last-confirmed state preservation on failures.
- **`ProfilesAndDeckTest.kt`**: creation, Room persistence, profile application (Music / Night), Deck button reordering and execution.
- **`ConnectionAndSecurityTest.kt`**: `MockWebServer` tests for `HTTP 401` rejection without reconnect loops, auto-reconnect resync, RFC1918 private network validation, TLS SHA-256 pinning, and encrypted credential storage.
- **`PocketDeckRobolectricTest.kt`**: Compose UI test covering preview banner, Play/Pause, Mute, favorite outputs, and profiles.

### Automated Rust agent tests
```powershell
cd windows-agent
cargo test
```
Covers one-time QR redemption (rejecting reuse), unpaired/revoked token rejection, RFC1918 filtering, app allowlists, and JSON protocol compatibility.

### Recommended physical device checks
1. **Live media:** Open Spotify and YouTube in Edge; switch sessions from the phone and test Play/Pause/Next/Prev, title, artist, and album art.
2. **Audio & physical outputs:** Adjust volume and mute from Android and verify Windows updates; change volume on Windows and confirm Android reflects it within ~1 s. Switch between two physical outputs and unplug a USB headset to verify rollback/error reporting.
3. **Profiles:** Apply Music and Night profiles and verify real output and volume changes.
4. **Wi-Fi reconnect:** Toggle phone Wi-Fi or restart `pocketdeck-agent.exe` and confirm status transitions from Reconnecting to Connected (TLS).
5. **Revocation:** Revoke the phone from the Windows tray and confirm Android shows Device revoked and blocks commands.
6. **Idle footprint:** Run the 30-second PowerShell measurement from section 6.

---

## Windows Touch Pads & Mini Sonar

- Open the PocketDeck tray icon on Windows and enter **Apps** to authorize apps the phone is allowed to launch.
- Under **Touch Pads**, build buttons with ordered launch steps and optional local GIF icons (`<= 256×256 px`, `<= 1 MiB`; animated on Android 9+, first frame on Android 7–8).
- For **Force close**, open Store apps first, pick the process from the list, and confirm the exact executable path.
- **Deck → Windows Volume → Mini Sonar** controls virtual `Gaming`, `Media`, `Aux`, and `Chat` channels independently without altering GG routing or effects.
- **Deck → Edit → Change icon** includes a searchable library of 56 built-in icons (accent-insensitive Spanish search).
- In **Audio → Audio outputs**, pin outputs to slots **A**, **B**, or **C** so they appear under **Deck → Favorite outputs**.

Macros only accept approved PC macro IDs over TLS — never raw file paths, PIDs, or shell commands sent from the phone.

## Android Remote Media Bridge

When connected to a real PC, open **Audio → Android remote media** to publish Windows track metadata and controls as a remote Android media session without playing audio on the phone. Compatible wearables can use system media controls to drive your PC. Toggle it off from the same switch or the PocketDeck notification.

## Phone Deck on Windows

With PocketDeck 1.3+ and the updated agent, connecting Android syncs button labels, order, and action type into **Phone Deck** on Windows. Profiles and actions stay managed on Android; only metadata is synced — never profiles, files, executable paths, or commands.

---

## Project Structure

```text
PocketDeck/
├── .github/
│   └── workflows/pages.yml    # GitHub Pages validation & deployment
├── app/                       # Android app (Kotlin + Jetpack Compose + Material 3)
├── windows-agent/             # Lightweight Windows 10 tray agent (Rust + WinRT + Core Audio)
│   ├── assets/                # Icon generator & Windows .ico resources
│   ├── installer/             # Inno Setup script (PocketDeck.iss)
│   └── src/                   # TLS server, auth, GSMTC media, Core Audio, Sonar, tray
├── docs/
│   ├── icon.svg               # Vector launcher icon used in READMEs
│   └── screenshots/           # Cropped real-device screenshots
├── site/                      # Landing page (pocketdeck.s-mazo.tech), SEO & OG assets
├── third-party/               # Third-party font licenses
├── CHANGELOG.md
├── LICENSE                    # GPL-3.0-only
├── SECURITY.md
└── THIRD_PARTY.md
```

---

## License

PocketDeck source code is distributed under **[GNU GPL version 3 only](LICENSE)** (`GPL-3.0-only`). Third-party resources retain their own licenses and attributions; see [THIRD_PARTY.md](THIRD_PARTY.md).

Built by **[@S-mazo](https://github.com/S-mazo)**.
