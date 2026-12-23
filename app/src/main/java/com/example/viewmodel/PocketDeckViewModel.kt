package com.example.viewmodel

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.DeckButtonEntity
import com.example.data.local.DeckLocalRepository
import com.example.data.local.PocketDeckDatabase
import com.example.data.local.ProfileEntity
import com.example.data.local.ThemePreferencesRepository
import com.example.data.network.LanWindowsAgentClient
import com.example.data.network.SimulatedWindowsAgentClient
import com.example.data.network.WindowsControlTransport
import com.example.data.security.AndroidKeystoreCredentialStore
import com.example.data.security.CredentialVault
import com.example.data.security.PairingQrParser
import com.example.media.RemoteMediaBridge
import com.example.model.CommandRequest
import com.example.model.ConnectionState
import com.example.model.DeckActionType
import com.example.model.DeckOutputRoute
import com.example.model.resolveDeckOutputRoute
import com.example.model.FavoriteOutputSlot
import com.example.model.PairedPcCredential
import com.example.model.PairingQrPayload
import com.example.data.local.toPhoneDeckMetadata
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import com.example.model.ThemePreset
import com.example.model.ThemeSettings
import com.example.model.BackgroundStyle
import com.example.model.SonarChannel
import com.example.model.WindowsStateSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.example.model.WindowsDeckPad
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class PocketDeckUiState(
    val connectionState: ConnectionState = ConnectionState.SIMULATED_PREVIEW,
    val isSimulatedMode: Boolean = true,
    val windowsState: WindowsStateSnapshot? = null,
    val pairedPc: PairedPcCredential? = null,
    val profiles: List<ProfileEntity> = emptyList(),
    val deckButtons: List<DeckButtonEntity> = emptyList(),
    val themeSettings: ThemeSettings = ThemeSettings(),
    val isEditMode: Boolean = false,
    val statusBannerMessage: String? = null,
    val isBannerError: Boolean = false,
    val isPairingInProgress: Boolean = false,
    val activeProfileId: Long? = null
)

class PocketDeckViewModel internal constructor(
    application: Application,
    private val localRepository: DeckLocalRepository,
    private val themePrefs: ThemePreferencesRepository,
    private val credentialVault: CredentialVault,
    private val transportFactory: (PairedPcCredential) -> WindowsControlTransport = { cred ->
        LanWindowsAgentClient(cred)
    },
    private val pairWithPc: suspend (PairingQrPayload, String) -> Result<PairedPcCredential> =
        { payload, deviceName -> LanWindowsAgentClient.pairWithPc(payload, deviceName) }
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        localRepository = PocketDeckDatabase.getInstance(application).let { db ->
            DeckLocalRepository(db.profileDao(), db.deckButtonDao())
        },
        themePrefs = ThemePreferencesRepository(application),
        credentialVault = AndroidKeystoreCredentialStore(application)
    )

    val remoteMediaActive: StateFlow<Boolean> = RemoteMediaBridge.active
    private val remoteMediaOwner = Any()

    private val simulatedTransport = SimulatedWindowsAgentClient()
    private var activeTransport: WindowsControlTransport = simulatedTransport

    private val _connectionState = MutableStateFlow(ConnectionState.SIMULATED_PREVIEW)
    private val _windowsState = MutableStateFlow<WindowsStateSnapshot?>(null)
    private val _pairedPc = MutableStateFlow<PairedPcCredential?>(null)
    private val _isEditMode = MutableStateFlow(false)
    private val _bannerMessage = MutableStateFlow<String?>(null)
    private var bannerTimeout: Job? = null
    private var bannerFromTransport = false
    private val _isBannerError = MutableStateFlow(false)
    private val _isPairing = MutableStateFlow(false)
    private val _activeProfileId = MutableStateFlow<Long?>(null)
    private val _isSimulated = MutableStateFlow(true)

    private var transportJobs: List<Job> = emptyList()
    private val deckSeeded = MutableStateFlow(false)
    private val phoneDeckSyncMutex = Mutex()

    private val coreConnectionFlow = combine(
        _connectionState,
        _isSimulated,
        _windowsState,
        _pairedPc,
        _isPairing
    ) { conn, sim, win, paired, pairing ->
        ConnectionSlice(conn, sim, win, paired, pairing)
    }

    private val uiFeedbackFlow = combine(
        _isEditMode,
        _bannerMessage,
        _isBannerError,
        _activeProfileId
    ) { edit, msg, isErr, profId ->
        FeedbackSlice(edit, msg, isErr, profId)
    }

    val uiState: StateFlow<PocketDeckUiState> = combine(
        coreConnectionFlow,
        uiFeedbackFlow,
        localRepository.profiles,
        localRepository.buttons,
        themePrefs.settingsFlow
    ) { connSlice, feedbackSlice, profiles, buttons, theme ->
        PocketDeckUiState(
            connectionState = connSlice.connectionState,
            isSimulatedMode = connSlice.isSimulated,
            windowsState = connSlice.windowsState,
            pairedPc = connSlice.pairedPc,
            profiles = profiles,
            deckButtons = buttons,
            themeSettings = theme,
            isEditMode = feedbackSlice.isEditMode,
            statusBannerMessage = feedbackSlice.bannerMessage,
            isBannerError = feedbackSlice.isBannerError,
            isPairingInProgress = connSlice.isPairing,
            activeProfileId = feedbackSlice.activeProfileId
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PocketDeckUiState()
    )

    init {
        viewModelScope.launch {
            localRepository.ensureSeeded()
            deckSeeded.value = true
        }
        val savedCred = credentialVault.load()
        _pairedPc.value = savedCred
        if (savedCred != null) {
            switchToRealTransport(savedCred)
        } else {
            attachTransport(simulatedTransport)
        }
    }

    private fun attachTransport(transport: WindowsControlTransport, connect: Boolean = true) {
        transportJobs.forEach { it.cancel() }
        activeTransport = transport
        _isSimulated.value = transport.isSimulated
        if (connect) transport.connect()

        transportJobs = listOf(
            viewModelScope.launch {
                transport.connectionState.collect { _connectionState.value = it }
            },
            viewModelScope.launch {
                transport.lastConfirmedState.collect { snapshot ->
                    if (snapshot != null) {
                        _windowsState.value = snapshot
                    }
                }
            },
            viewModelScope.launch {
                transport.lastError.collect { err ->
                    if (!err.isNullOrBlank()) {
                        displayBanner(err, isError = true, fromTransport = true)
                    } else if (bannerFromTransport) {
                        clearBannerDisplay()
                    }
                }
            }
        ) + if (transport.isSimulated) emptyList() else listOf(
            viewModelScope.launch {
                combine(
                    transport.connectionState,
                    transport.lastConfirmedState,
                    localRepository.buttons,
                    deckSeeded
                ) { connection, snapshot, buttons, seeded ->
                    if (connection != ConnectionState.CONNECTED || snapshot?.phoneDeckSync != true ||
                        !seeded || buttons.size > 256
                    ) null else buttons.toPhoneDeckMetadata()
                }.distinctUntilChanged().collectLatest { deck ->
                    if (deck == null) return@collectLatest
                    // Coalesce edits/reorders. Retry only while the same connection still supports sync.
                    delay(250)
                    for (attempt in 0..2) {
                        val synced = phoneDeckSyncMutex.withLock {
                            val buttons = localRepository.currentButtons()
                            buttons.size <= 256 && transport.syncPhoneDeck(buttons.toPhoneDeckMetadata())
                        }
                        if (synced) break
                        if (attempt < 2) delay(1_000L * (attempt + 1))
                    }
                }
            },
            viewModelScope.launch {
                transport.phoneEdits.collect { edit ->
                    if (!deckSeeded.value || activeTransport !== transport ||
                        transport.connectionState.value != ConnectionState.CONNECTED ||
                        !edit.id.matches(Regex("[0-9a-f-]{36}"))
                    ) return@collect
                    phoneDeckSyncMutex.withLock {
                        if (activeTransport !== transport || transport.connectionState.value != ConnectionState.CONNECTED)
                            return@withLock
                        val actual = localRepository.applyPhoneDeckEdit(edit).toPhoneDeckMetadata()
                        transport.syncPhoneDeck(actual, editAck = edit.id)
                    }
                }
            }
        )
    }

    private fun switchToRealTransport(credential: PairedPcCredential) {
        val retained = RemoteMediaBridge.attachUi(credential, remoteMediaOwner)
        if (retained === activeTransport) return
        if (retained != null) {
            activeTransport.disconnect()
            attachTransport(retained, connect = false)
        } else {
            stopRemoteMedia()
            activeTransport.disconnect()
            attachTransport(transportFactory(credential))
        }
    }

    fun enableSimulatedPreviewMode() {
        stopRemoteMedia()
        activeTransport.disconnect()
        attachTransport(simulatedTransport)
        viewModelScope.launch { themePrefs.setPreviewMode(true) }
        showInfo("Modo vista previa activado con datos simulados.")
    }

    fun reconnectToPairedPc() {
        val cred = _pairedPc.value
        if (cred == null) {
            showError("No hay ningún PC emparejado todavía. Escanea el código QR en Windows.")
            return
        }
        switchToRealTransport(cred)
        viewModelScope.launch { themePrefs.setPreviewMode(false) }
        showInfo("Conectando con ${cred.pcName} (${cred.host})…")
    }

    fun forgetPairedPc() {
        stopRemoteMedia()
        activeTransport.disconnect()
        credentialVault.clear()
        _pairedPc.value = null
        attachTransport(simulatedTransport)
        showInfo("Credenciales eliminadas del teléfono. Volviendo al modo vista previa.")
    }

    fun pairFromQrContent(rawQr: String) {
        val parsed = PairingQrParser.parse(rawQr)
        if (parsed.isFailure) {
            showError(parsed.exceptionOrNull()?.message ?: "Código QR no válido.")
            return
        }
        val payload = parsed.getOrThrow()
        viewModelScope.launch {
            _isPairing.value = true
            val phoneName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android PocketDeck" }
            val result = pairWithPc(payload, phoneName)
            result.onSuccess { credential ->
                try {
                    withContext(Dispatchers.IO) { credentialVault.save(credential) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    showError(
                        "No se pudieron guardar de forma segura las credenciales del PC. " +
                            "Revoca este dispositivo en Windows antes de volver a intentarlo."
                    )
                    return@launch
                } finally {
                    _isPairing.value = false
                }
                _pairedPc.value = credential
                themePrefs.setPreviewMode(false)
                switchToRealTransport(credential)
                showInfo("Emparejado con ${credential.pcName} por TLS cifrado.")
            }.onFailure { err ->
                _isPairing.value = false
                showError(err.message ?: "Error al emparejar con el PC.")
            }
        }
    }

    fun setRemoteMediaEnabled(enabled: Boolean) {
        if (!enabled) {
            stopRemoteMedia()
            return
        }
        val credential = _pairedPc.value
        if (credential == null || !RemoteMediaBridge.start(
            getApplication<Application>(), credential, activeTransport, remoteMediaOwner
        )) {
            showError("Conecta PocketDeck a Windows antes de activar el mando multimedia.")
        }
    }

    private fun stopRemoteMedia() = RemoteMediaBridge.stop(getApplication<Application>())

    // --- Media Controls ---

    fun togglePlayPause() = sendSimpleAction("media_play_pause", sessionId = currentMediaSessionId())

    fun nextTrack() = sendSimpleAction("media_next", sessionId = currentMediaSessionId())

    fun previousTrack() = sendSimpleAction("media_previous", sessionId = currentMediaSessionId())

    fun selectMediaSession(sessionId: String) =
        sendSimpleAction("media_select_session", sessionId = sessionId)

    suspend fun setSonarRoute(channel: String, deviceId: String): String? {
        val transport = activeTransport
        val routing = transport.lastConfirmedState.value?.sonarRouting
        if (transport.isSimulated || transport.connectionState.value != ConnectionState.CONNECTED || routing == null)
            return "Abre SteelSeries GG y conecta PocketDeck a Windows."
        if (routing.devices.none { it.id == deviceId } ||
            !(channel in routing.outputs || (channel == "all" && routing.allowAll))
        ) return "Esa salida o canal de Sonar ya no está disponible."
        val ack = transport.sendCommand(CommandRequest(
            requestId = UUID.randomUUID().toString(), action = "sonar_route_output",
            outputId = deviceId, appId = channel
        ))
        return if (ack.ok) null else ack.message ?: "Sonar no confirmó el cambio."
    }

    // --- Volume & Per-App Controls ---

    fun setMasterVolume(volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 100)
        viewModelScope.launch {
            val ack = activeTransport.sendCommand(
                CommandRequest(
                    requestId = UUID.randomUUID().toString(),
                    action = "volume_set_master",
                    volumePercent = clamped,
                    muted = if (clamped > 0) false else null
                )
            )
            if (!ack.ok && !ack.message.isNullOrBlank()) {
                showError(ack.message)
            }
        }
    }

    fun stepMasterVolume(delta: Int) {
        val current = _windowsState.value?.masterVolume ?: 50
        setMasterVolume((current + delta).coerceIn(0, 100))
    }

    fun toggleMasterMute() {
        val currentMuted = _windowsState.value?.masterMuted ?: false
        viewModelScope.launch {
            val ack = activeTransport.sendCommand(
                CommandRequest(
                    requestId = UUID.randomUUID().toString(),
                    action = "volume_toggle_mute",
                    muted = !currentMuted
                )
            )
            if (!ack.ok && !ack.message.isNullOrBlank()) {
                showError(ack.message)
            }
        }
    }

    fun setAppVolume(processId: Int, volumePercent: Int, muted: Boolean? = null) {
        viewModelScope.launch {
            val ack = activeTransport.sendCommand(
                CommandRequest(
                    requestId = UUID.randomUUID().toString(),
                    action = "volume_set_app",
                    processId = processId,
                    volumePercent = volumePercent.coerceIn(0, 100),
                    muted = muted
                )
            )
            if (!ack.ok && !ack.message.isNullOrBlank()) {
                showError(ack.message)
            }
        }
    }

    fun setSonarChannel(channel: SonarChannel, volumePercent: Int?, muted: Boolean?) {
        if (activeTransport.connectionState.value != ConnectionState.CONNECTED) return
        viewModelScope.launch {
            val ack = activeTransport.sendCommand(
                CommandRequest(
                    requestId = UUID.randomUUID().toString(),
                    action = "sonar_set_channel",
                    outputId = channel.id,
                    volumePercent = volumePercent?.coerceIn(0, 100),
                    muted = muted
                )
            )
            if (!ack.ok) showError(ack.message ?: "No se pudo cambiar el canal de Sonar.")
        }
    }

    // --- Audio Outputs & Favorites ---

    fun switchAudioOutput(outputId: String) {
        viewModelScope.launch {
            val ack = activeTransport.sendCommand(
                CommandRequest(
                    requestId = UUID.randomUUID().toString(),
                    action = "audio_switch_output",
                    outputId = outputId
                )
            )
            if (ack.ok) {
                showInfo(ack.message ?: "Salida de audio confirmada por Windows.")
            } else {
                showError(ack.message ?: "No se pudo cambiar la salida de audio.")
            }
        }
    }

    fun setFavoriteOutputA(outputId: String) {
        viewModelScope.launch {
            themePrefs.setFavoriteOutputA(outputId)
            showInfo("Acceso rápido A actualizado.")
        }
    }

    fun setFavoriteOutputB(outputId: String) {
        viewModelScope.launch {
            themePrefs.setFavoriteOutputB(outputId)
            showInfo("Acceso rápido B actualizado.")
        }
    }

    fun setFavoriteOutputC(outputId: String) {
        viewModelScope.launch {
            themePrefs.setFavoriteOutputC(outputId)
            showInfo("Acceso rápido C actualizado.")
        }
    }

    fun resetFavoriteOutput(slot: FavoriteOutputSlot) {
        viewModelScope.launch {
            themePrefs.resetFavoriteOutput(slot)
            showInfo("Acceso rápido " + slot.name + " en modo automático.")
        }
    }

    // --- Profiles ---

    fun applyProfile(profile: ProfileEntity) {
        viewModelScope.launch {
            val errors = mutableListOf<String>()

            if (!profile.targetOutputId.isNullOrBlank()) {
                val windowsState = _windowsState.value
                if (profile.targetOutputType == "SONAR_ALL") {
                    val sonarDevices = windowsState?.sonarRouting?.devices.orEmpty()
                    val resolved = sonarDevices.firstOrNull { it.id == profile.targetOutputId }
                        ?: profile.targetOutputName?.let { savedName ->
                            sonarDevices.firstOrNull { it.name == savedName }
                        }
                    val outputId = resolved?.id ?: profile.targetOutputId
                    val outputName = resolved?.name ?: profile.targetOutputName ?: profile.targetOutputId
                    val sonarError = setSonarRoute("all", outputId)
                    if (sonarError != null) {
                        errors.add(sonarError)
                    } else if (resolved != null &&
                        (resolved.id != profile.targetOutputId || resolved.name != profile.targetOutputName)
                    ) {
                        localRepository.saveProfile(
                            profile.copy(
                                targetOutputId = resolved.id,
                                targetOutputName = resolved.name,
                                targetOutputType = "SONAR_ALL"
                            )
                        )
                    }
                } else {
                    val outputs = windowsState?.audioOutputs.orEmpty()
                    val resolvedOutput = outputs.firstOrNull { it.id == profile.targetOutputId }
                        ?: profile.targetOutputName?.let { savedName ->
                            outputs.firstOrNull { it.name == savedName }
                        }
                    val outputId = resolvedOutput?.id ?: profile.targetOutputId
                    val outputName = resolvedOutput?.name ?: profile.targetOutputName ?: profile.targetOutputId

                    val outAck = activeTransport.sendCommand(
                        CommandRequest(
                            requestId = UUID.randomUUID().toString(),
                            action = "audio_switch_output",
                            outputId = outputId
                        )
                    )
                    if (!outAck.ok) {
                        errors.add(outAck.message ?: "No se pudo activar la salida '$outputName'.")
                    } else if (resolvedOutput != null &&
                        (resolvedOutput.id != profile.targetOutputId || resolvedOutput.name != profile.targetOutputName)
                    ) {
                        localRepository.saveProfile(
                            profile.copy(
                                targetOutputId = resolvedOutput.id,
                                targetOutputName = resolvedOutput.name,
                                targetOutputType = "WINDOWS"
                            )
                        )
                    }
                }
            }

            if (profile.targetOutputType == "SONAR_ALL") {
                val sonarVolumes = listOf(
                    "gaming" to profile.sonarGamingVolume,
                    "chat" to profile.sonarChatVolume,
                    "media" to profile.sonarMediaVolume,
                    "aux" to profile.sonarAuxVolume
                )
                for ((channelId, volume) in sonarVolumes) {
                    if (volume == null) continue
                    val ack = activeTransport.sendCommand(
                        CommandRequest(
                            requestId = UUID.randomUUID().toString(),
                            action = "sonar_set_channel",
                            appId = channelId,
                            volumePercent = volume.coerceIn(0, 100)
                        )
                    )
                    if (!ack.ok) {
                        errors.add(ack.message ?: "No se pudo ajustar Sonar ${channelId}.")
                    }
                }
            } else {
                val volAck = activeTransport.sendCommand(
                    CommandRequest(
                        requestId = UUID.randomUUID().toString(),
                        action = "volume_set_master",
                        volumePercent = profile.targetVolumePercent.coerceIn(0, 100),
                        muted = profile.muteMaster
                    )
                )
                if (!volAck.ok) {
                    errors.add(volAck.message ?: "Error al ajustar volumen.")
                }

                if (profile.muteMaster) {
                    activeTransport.sendCommand(
                        CommandRequest(
                            requestId = UUID.randomUUID().toString(),
                            action = "volume_toggle_mute",
                            muted = true
                        )
                    )
                }
            }

            when (profile.mediaAction) {
                "PLAY" -> activeTransport.sendCommand(
                    CommandRequest(
                        requestId = UUID.randomUUID().toString(),
                        action = "media_play",
                        sessionId = currentMediaSessionId()
                    )
                )
                "PAUSE" -> activeTransport.sendCommand(
                    CommandRequest(
                        requestId = UUID.randomUUID().toString(),
                        action = "media_pause",
                        sessionId = currentMediaSessionId()
                    )
                )
            }

            if (errors.isEmpty()) {
                _activeProfileId.value = profile.id
                showInfo("Perfil «${profile.name}» aplicado y confirmado.")
            } else {
                showError("Perfil «${profile.name}» aplicado parcialmente: ${errors.first()}")
            }
        }
    }

    fun saveProfile(profile: ProfileEntity) {
        viewModelScope.launch {
            localRepository.saveProfile(profile)
            showInfo("Perfil «${profile.name}» guardado.")
        }
    }

    fun deleteProfile(profile: ProfileEntity) {
        viewModelScope.launch {
            localRepository.deleteProfile(profile)
            showInfo("Perfil «${profile.name}» eliminado.")
        }
    }

    // --- Custom Deck Buttons ---

    fun executeDeckButton(button: DeckButtonEntity) {
        val action = runCatching { DeckActionType.valueOf(button.actionType) }.getOrNull() ?: return
        when (action) {
            DeckActionType.LAUNCH_APP -> {
                val appId = button.targetId ?: return
                viewModelScope.launch {
                    val ack = activeTransport.sendCommand(
                        CommandRequest(
                            requestId = UUID.randomUUID().toString(),
                            action = "app_launch",
                            appId = appId
                        )
                    )
                    if (ack.ok) showInfo(ack.message ?: "Abriendo ${button.title}…")
                    else showError(ack.message ?: "No se pudo abrir ${button.title}.")
                }
            }
            DeckActionType.APPLY_PROFILE -> {
                val profileId = button.targetId?.toLongOrNull() ?: return
                viewModelScope.launch {
                    val profile = localRepository.getProfileById(profileId)
                    if (profile != null) applyProfile(profile)
                    else showError("El perfil asignado a este botón ya no existe.")
                }
            }
            DeckActionType.SWITCH_OUTPUT,
            DeckActionType.SWITCH_WINDOWS_OUTPUT,
            DeckActionType.SWITCH_SONAR_OUTPUT -> {
                val route = resolveDeckOutputRoute(action, button.targetId, activeTransport.lastConfirmedState.value)
                when (route) {
                    is DeckOutputRoute.Windows -> switchAudioOutput(route.id)
                    is DeckOutputRoute.Sonar -> viewModelScope.launch {
                        val problem = setSonarRoute("all", route.id)
                        if (problem == null) showInfo("Salida de Sonar actualizada.")
                        else showError(problem)
                    }
                    is DeckOutputRoute.Unavailable -> showError(route.message)
                }
            }
            DeckActionType.PLAY_PAUSE -> togglePlayPause()
            DeckActionType.NEXT_TRACK -> nextTrack()
            DeckActionType.PREV_TRACK -> previousTrack()
            DeckActionType.TOGGLE_MUTE -> toggleMasterMute()
            DeckActionType.VOLUME_STEP_UP -> stepMasterVolume(+10)
            DeckActionType.VOLUME_STEP_DOWN -> stepMasterVolume(-10)
        }
    }

    suspend fun loadWindowsDeckIcon(pad: WindowsDeckPad): ByteArray? =
        activeTransport.loadDeckIcon(pad)

    fun executeWindowsDeckPad(pad: WindowsDeckPad) {
        viewModelScope.launch {
            val ack = activeTransport.sendCommand(
                CommandRequest(
                    requestId = UUID.randomUUID().toString(),
                    action = "deck_run",
                    appId = pad.id
                )
            )
            if (ack.ok) showInfo(ack.message ?: "Listo: ${pad.name}.")
            else showError(ack.message ?: "No se pudo ejecutar ${pad.name}.")
        }
    }

    fun saveDeckButton(button: DeckButtonEntity) {
        viewModelScope.launch {
            val currentSize = uiState.value.deckButtons.size
            val toSave = if (button.id == 0L) button.copy(position = currentSize) else button
            localRepository.saveButton(toSave)
            showInfo("Botón «${button.title}» guardado.")
        }
    }

    fun deleteDeckButton(button: DeckButtonEntity) {
        viewModelScope.launch {
            localRepository.deleteButton(button)
            showInfo("Botón «${button.title}» eliminado.")
        }
    }

    fun moveDeckButton(fromIndex: Int, toIndex: Int) {
        val current = uiState.value.deckButtons
        viewModelScope.launch {
            localRepository.swapButtonPositions(current, fromIndex, toIndex)
        }
    }

    fun toggleEditMode() {
        _isEditMode.value = !_isEditMode.value
    }

    // --- Customization ---

    fun setThemePreset(preset: ThemePreset) {
        viewModelScope.launch { themePrefs.updatePreset(preset) }
    }

    fun setCustomAccent(hex: String?) {
        viewModelScope.launch { themePrefs.updateCustomAccent(hex) }
    }

    fun setHeadingColor(heading: com.example.model.DeckHeading, hex: String?) {
        viewModelScope.launch { themePrefs.updateHeadingColor(heading, hex) }
    }

    fun setTextTone(tone: com.example.model.DeckTextTone) {
        viewModelScope.launch { themePrefs.updateTextTone(tone) }
    }

    fun setBackgroundStyle(style: BackgroundStyle) {
        viewModelScope.launch { themePrefs.updateBackgroundStyle(style) }
    }

    fun setDeckColumns(columns: Int) {
        viewModelScope.launch { themePrefs.updateDeckColumns(columns) }
    }

    // --- Preview Diagnostic Helpers ---

    fun triggerSimulatedWindowsExternalUpdate() {
        if (activeTransport === simulatedTransport) {
            simulatedTransport.simulateExternalWindowsChange()
            showInfo("Simulación: Windows cambió el volumen externamente y el móvil se sincronizó.")
        }
    }

    fun toggleSimulatedOutputFailure(): Boolean {
        simulatedTransport.simulateOutputDisconnectError = !simulatedTransport.simulateOutputDisconnectError
        val enabled = simulatedTransport.simulateOutputDisconnectError
        showInfo(
            if (enabled) "Simulación activa: el próximo cambio de salida fallará para probar recuperación."
            else "Simulación de fallo de salida desactivada."
        )
        return enabled
    }

    fun dismissBanner() {
        clearBannerDisplay()
        activeTransport.clearError()
    }

    private fun clearBannerDisplay() {
        bannerTimeout?.cancel()
        bannerFromTransport = false
        _bannerMessage.value = null
    }

    private fun currentMediaSessionId(): String? = _windowsState.value?.selectedMediaSessionId

    private fun sendSimpleAction(action: String, sessionId: String? = null) {
        viewModelScope.launch {
            val ack = activeTransport.sendCommand(
                CommandRequest(
                    requestId = UUID.randomUUID().toString(),
                    action = action,
                    sessionId = sessionId
                )
            )
            if (!ack.ok && !ack.message.isNullOrBlank()) {
                showError(ack.message)
            }
        }
    }

    private fun showInfo(message: String) = displayBanner(message, isError = false)
    private fun showError(message: String) = displayBanner(message, isError = true)

    private fun displayBanner(message: String, isError: Boolean, fromTransport: Boolean = false) {
        bannerTimeout?.cancel()
        bannerFromTransport = fromTransport
        _isBannerError.value = isError
        _bannerMessage.value = message
        bannerTimeout = viewModelScope.launch {
            delay(if (isError) 6_000L else 3_000L)
            bannerFromTransport = false
            _bannerMessage.value = null
            if (fromTransport) activeTransport.clearError()
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (!RemoteMediaBridge.detachUi(activeTransport, remoteMediaOwner)) activeTransport.disconnect()
    }

    private data class ConnectionSlice(
        val connectionState: ConnectionState,
        val isSimulated: Boolean,
        val windowsState: WindowsStateSnapshot?,
        val pairedPc: PairedPcCredential?,
        val isPairing: Boolean
    )

    private data class FeedbackSlice(
        val isEditMode: Boolean,
        val bannerMessage: String?,
        val isBannerError: Boolean,
        val activeProfileId: Long?
    )
}
