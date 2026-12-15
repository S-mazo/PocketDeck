package com.example.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

enum class ConnectionState {
    SIMULATED_PREVIEW,
    CONNECTED,
    CONNECTING,
    RECONNECTING,
    DISCONNECTED,
    UNAUTHORIZED
}

enum class PlaybackStatus {
    PLAYING,
    PAUSED,
    STOPPED,
    UNKNOWN
}

@JsonClass(generateAdapter = true)
data class MediaTimeline(
    @Json(name = "position_ms") val positionMs: Long,
    @Json(name = "duration_ms") val durationMs: Long,
    @Json(name = "updated_at_ms") val updatedAtMs: Long? = null,
    @Json(name = "rate_milli") val rateMilli: Int = 1000,
    @Json(name = "can_seek") val canSeek: Boolean = false
)

@JsonClass(generateAdapter = true)
data class MediaSessionInfo(
    val id: String,
    @Json(name = "app_name") val appName: String,
    val title: String,
    val artist: String,
    val status: String, // "playing", "paused", "stopped"
    @Json(name = "thumbnail_base64") val thumbnailBase64: String? = null,
    @Json(name = "is_selected") val isSelected: Boolean = false,
    val timeline: MediaTimeline? = null
) {
    val playbackStatus: PlaybackStatus
        get() = when (status.lowercase()) {
            "playing" -> PlaybackStatus.PLAYING
            "paused" -> PlaybackStatus.PAUSED
            "stopped" -> PlaybackStatus.STOPPED
            else -> PlaybackStatus.UNKNOWN
        }
}

@JsonClass(generateAdapter = true)
data class AudioOutputDevice(
    val id: String,
    val name: String,
    @Json(name = "is_default") val isDefault: Boolean,
    @Json(name = "device_type") val deviceType: String = "speakers", // speakers, headphones, hdmi, bluetooth
    val available: Boolean = true
)

@JsonClass(generateAdapter = false)
enum class SonarChannel(val id: String, val label: String) {
    @Json(name = "gaming") GAMING("gaming", "Gaming"),
    @Json(name = "media") MEDIA("media", "Media"),
    @Json(name = "aux") AUX("aux", "Aux"),
    @Json(name = "chat") CHAT("chat", "Chat")
}

@JsonClass(generateAdapter = true)
data class SonarChannelState(
    val channel: SonarChannel,
    @Json(name = "volume_percent") val volumePercent: Int,
    val muted: Boolean
)

@JsonClass(generateAdapter = true)
data class AppAudioSession(
    @Json(name = "process_id") val processId: Int,
    @Json(name = "app_name") val appName: String,
    @Json(name = "volume_percent") val volumePercent: Int,
    val muted: Boolean,
    @Json(name = "has_custom_output") val hasCustomOutput: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AllowlistedAppInfo(
    val id: String,
    val name: String,
    @Json(name = "icon_hint") val iconHint: String = "apps"
)

@JsonClass(generateAdapter = true)
data class WindowsCapabilities(
    @Json(name = "windows_build") val windowsBuild: Int = 19045,
    @Json(name = "windows_display_version") val windowsDisplayVersion: String = "22H2",
    @Json(name = "core_audio_available") val coreAudioAvailable: Boolean = true,
    @Json(name = "media_controls_available") val mediaControlsAvailable: Boolean = true,
    @Json(name = "output_switching_available") val outputSwitchingAvailable: Boolean = true,
    @Json(name = "per_app_mixer_available") val perAppMixerAvailable: Boolean = true,
    val warnings: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class WindowsDeckPad(
    val id: String,
    val name: String,
    @Json(name = "icon_revision") val iconRevision: String? = null
)

@JsonClass(generateAdapter = true)
data class SonarRoutingDevice(val id: String, val name: String)

@JsonClass(generateAdapter = true)
data class SonarRoutingState(
    val devices: List<SonarRoutingDevice>,
    val outputs: Map<String, String>,
    @Json(name = "allow_all") val allowAll: Boolean = false
)

@JsonClass(generateAdapter = true)
data class WindowsStateSnapshot(
    @Json(name = "pc_name") val pcName: String,
    @Json(name = "master_volume") val masterVolume: Int,
    @Json(name = "master_muted") val masterMuted: Boolean,
    @Json(name = "media_sessions") val mediaSessions: List<MediaSessionInfo>,
    @Json(name = "selected_media_session_id") val selectedMediaSessionId: String?,
    @Json(name = "audio_outputs") val audioOutputs: List<AudioOutputDevice>,
    @Json(name = "app_sessions") val appSessions: List<AppAudioSession>,
    @Json(name = "sonar_channels") val sonarChannels: List<SonarChannelState> = emptyList(),
    @Json(name = "allowlisted_apps") val allowlistedApps: List<AllowlistedAppInfo> = emptyList(),
    @Json(name = "sonar_routing") val sonarRouting: SonarRoutingState? = null,
    @Json(name = "deck_pads") val deckPads: List<WindowsDeckPad> = emptyList(),
    @Json(name = "phone_deck_sync") val phoneDeckSync: Boolean = false,
    @Json(name = "phone_deck_edit") val phoneDeckEdit: Boolean = false,
    val capabilities: WindowsCapabilities = WindowsCapabilities(),
    @Json(name = "timestamp_ms") val timestampMs: Long = System.currentTimeMillis()
) {
    val activeMediaSession: MediaSessionInfo?
        get() = mediaSessions.firstOrNull { it.id == selectedMediaSessionId }
            ?: mediaSessions.firstOrNull { it.isSelected }
            ?: mediaSessions.firstOrNull()

    val defaultOutput: AudioOutputDevice?
        get() = audioOutputs.firstOrNull { it.isDefault }
}

@JsonClass(generateAdapter = true)
data class PhoneDeckButton(
    val id: Long,
    val title: String,
    val subtitle: String,
    val kind: String
)

@JsonClass(generateAdapter = true)
data class PhoneDeckEdit(
    val id: String,
    val expected: List<PhoneDeckButton>,
    val desired: List<PhoneDeckButton>
)

@JsonClass(generateAdapter = true)
data class CommandRequest(
    @Json(name = "request_id") val requestId: String,
    val action: String,
    @Json(name = "session_id") val sessionId: String? = null,
    @Json(name = "volume_percent") val volumePercent: Int? = null,
    val muted: Boolean? = null,
    @Json(name = "output_id") val outputId: String? = null,
    @Json(name = "process_id") val processId: Int? = null,
    @Json(name = "app_id") val appId: String? = null,
    @Json(name = "phone_deck") val phoneDeck: List<PhoneDeckButton>? = null,
    @Json(name = "phone_edit_ack") val phoneEditAck: String? = null,
    @Json(name = "position_ms") val positionMs: Long? = null
)

@JsonClass(generateAdapter = true)
data class CommandAck(
    @Json(name = "request_id") val requestId: String,
    val ok: Boolean,
    val message: String? = null,
    @Json(name = "confirmed_output_id") val confirmedOutputId: String? = null,
    val state: WindowsStateSnapshot? = null
)

@JsonClass(generateAdapter = true)
data class WsEnvelope(
    val type: String, // "state", "ack", "error", "pong"
    val state: WindowsStateSnapshot? = null,
    val ack: CommandAck? = null,
    @Json(name = "phone_edit") val phoneEdit: PhoneDeckEdit? = null,
    val error: String? = null
)

@JsonClass(generateAdapter = true)
data class PairingQrPayload(
    val host: String,
    val port: Int,
    val code: String,
    @Json(name = "fingerprint_sha256") val fingerprintSha256: String,
    @Json(name = "pc_name") val pcName: String = "Windows 10 PC"
)

@JsonClass(generateAdapter = true)
data class PairDeviceRequest(
    @Json(name = "pairing_code") val pairingCode: String,
    @Json(name = "device_name") val deviceName: String
)

@JsonClass(generateAdapter = true)
data class PairDeviceResponse(
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "auth_token") val authToken: String,
    @Json(name = "pc_name") val pcName: String,
    @Json(name = "fingerprint_sha256") val fingerprintSha256: String
)

data class PairedPcCredential(
    val host: String,
    val port: Int,
    val pcName: String,
    val deviceId: String,
    val authToken: String,
    val certFingerprintSha256: String,
    val pairedAtMs: Long
)

enum class DeckActionType(val labelEs: String) {
    LAUNCH_APP("Abrir app en PC"),
    APPLY_PROFILE("Aplicar perfil"),
    SWITCH_OUTPUT("Salida automática"),
    SWITCH_SONAR_OUTPUT("Salida de Sonar"),
    SWITCH_WINDOWS_OUTPUT("Salida de Windows"),
    PLAY_PAUSE("Reproducir / Pausar"),
    NEXT_TRACK("Siguiente canción"),
    PREV_TRACK("Canción anterior"),
    TOGGLE_MUTE("Silenciar / Activar"),
    VOLUME_STEP_UP("Subir volumen +10%"),
    VOLUME_STEP_DOWN("Bajar volumen -10%")
}

enum class DeckIconKey(val labelEs: String) {
    MUSIC("Música"),
    HEADPHONES("Audífonos"),
    SPEAKER("Parlantes"),
    NIGHT("Noche"),
    MIC("Reunión"),
    PLAY("Play"),
    SKIP_NEXT("Siguiente"),
    VOLUME_OFF("Silencio"),
    APPS("Aplicación"),
    BROWSER("Navegador"),
    CHAT("Chat / Discord"),
    VIDEO("Streaming / OBS"),
    GAME("Juego"),
    TERMINAL("Terminal"),
    BOLT("Acción rápida"),
    STAR("Favorito"),
    ALBUM("Álbum"),
    ARTIST("Artista"),
    EQUALIZER("Ecualizador"),
    RADIO("Radio"),
    PODCAST("Pódcast"),
    PAUSE("Pausa"),
    PREVIOUS("Anterior"),
    STOP("Detener"),
    SHUFFLE("Aleatorio"),
    REPEAT("Repetir"),
    VOLUME_UP("Volumen alto"),
    VOLUME_DOWN("Volumen bajo"),
    MIC_OFF("Micrófono apagado"),
    MONITOR("Monitor"),
    LAPTOP("Portátil"),
    PHONE("Celular"),
    KEYBOARD("Teclado"),
    MOUSE("Ratón"),
    BLUETOOTH("Bluetooth"),
    WIFI("Wi-Fi"),
    CAMERA("Cámara"),
    MOVIE("Película"),
    PHONE_CALL("Llamada"),
    MAIL("Correo"),
    NOTIFICATIONS("Notificaciones"),
    TIMER("Cronómetro"),
    CLOCK("Reloj"),
    CALENDAR("Calendario"),
    FOLDER("Carpeta"),
    DOWNLOAD("Descarga"),
    SETTINGS("Ajustes"),
    POWER("Encendido"),
    LOCK("Candado"),
    SUN("Sol"),
    HEART("Corazón"),
    FIRE("Fuego"),
    ROCKET("Cohete"),
    TROPHY("Trofeo"),
    PALETTE("Paleta de colores"),
    LINK("Enlace")
}

enum class ThemePreset(val labelEs: String, val isLight: Boolean = false) {
    OBSIDIAN_NEON("Obsidiana Neón"),
    STUDIO_AMBER("Estudio Ámbar"),
    CYBER_VIOLET("Ciber Púrpura"),
    EMERALD_PRO("Esmeralda Pro"),
    LIGHT_STUDIO("Estudio Claro", isLight = true),
    MIDNIGHT("Medianoche"),
    AURORA("Aurora"),
    ROSEWOOD("Palo de rosa"),
    PAPER("Papel cálido", isLight = true)
}

enum class BackgroundStyle(val labelEs: String) {
    RADIAL_GLOW("Gradiente radial"),
    TACTILE_GRID("Malla táctil"),
    STUDIO_ART("Cabina estudio"),
    MATTE_SOLID("Sólido mate")
}

enum class DeckTextTone(val labelEs: String, val hex: String?) {
    AUTOMATICO("Automático", null),
    CLARO("Claro", "#FFFFFF"),
    OSCURO("Oscuro", "#111827"),
    HIELO("Hielo", "#BFDBFE"),
    MENTA("Menta", "#A7F3D0"),
    ROSA("Rosa", "#FBCFE8"),
    CREMA("Crema", "#FEF0D8")
}

enum class DeckHeading(val label: String) {
    POCKETDECK("PocketDeck"),
    MIS_BOTONES("Mis botones"),
    WINDOWS("Accesos de Windows"),
    MINI_SONAR("Mini Sonar"),
    FAVORITAS("Salidas favoritas")
}

data class ThemeSettings(
    val preset: ThemePreset = ThemePreset.OBSIDIAN_NEON,
    val customAccentHex: String? = null,
    val textTone: DeckTextTone = DeckTextTone.AUTOMATICO,
    val backgroundStyle: BackgroundStyle = BackgroundStyle.RADIAL_GLOW,
    val deckColumns: Int = 2,
    val favoriteOutputAId: String? = null,
    val favoriteOutputBId: String? = null,
    val previewModeEnabled: Boolean = true,
    val favoriteOutputCId: String? = null,
    val headingColors: Map<DeckHeading, String> = emptyMap()
)
