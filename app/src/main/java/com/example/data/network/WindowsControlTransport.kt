package com.example.data.network

import com.example.data.security.NetworkPolicyValidator
import com.example.model.AllowlistedAppInfo
import com.example.model.AppAudioSession
import com.example.model.AudioOutputDevice
import com.example.model.CommandAck
import com.example.model.CommandRequest
import com.example.model.ConnectionState
import com.example.model.MediaSessionInfo
import com.example.model.PairDeviceRequest
import com.example.model.PairDeviceResponse
import com.example.model.PairedPcCredential
import com.example.model.PhoneDeckButton
import com.example.model.PhoneDeckEdit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import com.example.model.PairingQrPayload
import com.example.model.WindowsCapabilities
import com.example.model.WindowsDeckPad
import com.example.model.WindowsStateSnapshot
import com.example.model.WsEnvelope
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

interface WindowsControlTransport {
    val isSimulated: Boolean
    val connectionState: StateFlow<ConnectionState>
    val lastConfirmedState: StateFlow<WindowsStateSnapshot?>
    val lastError: StateFlow<String?>

    fun connect()
    fun disconnect()
    suspend fun sendCommand(command: CommandRequest): CommandAck
    fun clearError()
    suspend fun loadDeckIcon(pad: WindowsDeckPad): ByteArray? = null
    val phoneEdits: Flow<PhoneDeckEdit> get() = emptyFlow()
    suspend fun syncPhoneDeck(buttons: List<PhoneDeckButton>, editAck: String? = null): Boolean = false
}

/**
 * Real LAN TLS + WebSocket client communicating with the Windows 10 Rust background agent.
 * Supports certificate pinning, Bearer auth, auto-reconnection with backoff, and immediate
 * halt when the server rejects an unpaired or revoked phone (HTTP 401).
 */
class LanWindowsAgentClient(
    private val credential: PairedPcCredential,
    private val okHttpClient: OkHttpClient = PinnedTlsFactory.createPinnedClient(
        expectedFingerprintSha256 = credential.certFingerprintSha256,
        expectedHost = credential.host
    ),
    private val useTls: Boolean = true,
    private val allowLoopbackForTest: Boolean = false,
    private val baseReconnectDelayMs: Long = 1_500L,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : WindowsControlTransport {

    override val isSimulated: Boolean = false

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val commandAdapter = moshi.adapter(CommandRequest::class.java)
    private val envelopeAdapter = moshi.adapter(WsEnvelope::class.java)

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _lastConfirmedState = MutableStateFlow<WindowsStateSnapshot?>(null)
    override val lastConfirmedState: StateFlow<WindowsStateSnapshot?> = _lastConfirmedState.asStateFlow()

    private val receivedPhoneEdits = MutableSharedFlow<PhoneDeckEdit>(extraBufferCapacity = 1)
    override val phoneEdits: Flow<PhoneDeckEdit> = receivedPhoneEdits
    private val _lastError = MutableStateFlow<String?>(null)
    override val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val iconCache = object : android.util.LruCache<String, ByteArray>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }
    private val iconClient by lazy {
        okHttpClient.newBuilder().followRedirects(false).followSslRedirects(false).build()
    }

    override suspend fun loadDeckIcon(pad: WindowsDeckPad): ByteArray? = withContext(Dispatchers.IO) {
        val revision = pad.iconRevision ?: return@withContext null
        if (!useTls || _connectionState.value != ConnectionState.CONNECTED ||
            !NetworkPolicyValidator.isAllowedPrivateHost(credential.host, allowLoopbackForTest) ||
            !pad.id.matches(Regex("[0-9a-fA-F-]{36}")) ||
            !revision.matches(Regex("[0-9a-fA-F]{64}"))
        ) return@withContext null
        val cacheKey = "${pad.id}/$revision"
        iconCache.get(cacheKey)?.let { return@withContext it }
        val request = Request.Builder()
            .url("https://${credential.host}:${credential.port}/api/deck-icon/$cacheKey")
            .header("Authorization", "Bearer ${credential.authToken}")
            .build()
        try {
            iconClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val limit = 1024L * 1024L
                val len = body.contentLength()
                if (body.contentType()?.let { it.type == "image" && it.subtype == "gif" } != true ||
                    len !in 13L..limit
                ) return@use null
                val source = body.source()
                if (!source.request(len) || source.request(len + 1)) return@use null
                val bytes = source.readByteArray(len)
                if (!validDeckGifHeader(bytes)) return@use null
                val sha = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                    .joinToString("") { "%02x".format(it) }
                if (!sha.equals(revision, ignoreCase = true)) return@use null
                if (_connectionState.value != ConnectionState.CONNECTED) return@use null
                iconCache.put(cacheKey, bytes)
                bytes
            }
        } catch (_: java.io.IOException) {
            null
        }
    }

    private val pendingAcks = ConcurrentHashMap<String, CompletableDeferred<CommandAck>>()

    @Volatile
    private var activeSocket: WebSocket? = null

    @Volatile
    private var manuallyDisconnected = false

    private var reconnectJob: Job? = null
    private var reconnectAttempt = 0

    override fun connect() {
        if (!NetworkPolicyValidator.isAllowedPrivateHost(credential.host, allowLoopbackForTest)) {
            _connectionState.value = ConnectionState.DISCONNECTED
            _lastError.value = "Dirección rechazada: solo se permiten redes Wi-Fi privadas."
            return
        }
        manuallyDisconnected = false
        reconnectJob?.cancel()
        reconnectAttempt = 0
        openSocket(isReconnect = false)
    }

    override fun disconnect() {
        manuallyDisconnected = true
        reconnectJob?.cancel()
        activeSocket?.close(1000, "Desconexión solicitada por el usuario")
        activeSocket = null
        failPendingAcks("Conexión cerrada.")
        _connectionState.value = ConnectionState.DISCONNECTED
    }

    override fun clearError() {
        _lastError.value = null
    }

    override suspend fun sendCommand(command: CommandRequest): CommandAck =
        sendCommandInternal(command, reportFeedback = true)

    override suspend fun syncPhoneDeck(buttons: List<PhoneDeckButton>, editAck: String?): Boolean {
        if (!useTls || buttons.size > 256 || lastConfirmedState.value?.phoneDeckSync != true) return false
        return sendCommandInternal(
            CommandRequest(UUID.randomUUID().toString(),
                if (lastConfirmedState.value?.phoneDeckEdit == true) "phone_deck_sync_v2" else "phone_deck_sync",
                phoneDeck = buttons, phoneEditAck = editAck),
            reportFeedback = false
        ).ok
    }

    private suspend fun sendCommandInternal(command: CommandRequest, reportFeedback: Boolean): CommandAck {
        val socket = activeSocket
        if (socket == null || _connectionState.value != ConnectionState.CONNECTED) {
            val msg = when (_connectionState.value) {
                ConnectionState.UNAUTHORIZED ->
                    "Este teléfono fue revocado o no está emparejado. Escanea un nuevo QR en Windows."
                else ->
                    "Sin conexión con el PC. Se mantiene el último estado confirmado."
            }
            if (reportFeedback) _lastError.value = msg
            return CommandAck(requestId = command.requestId, ok = false, message = msg)
        }

        val deferred = CompletableDeferred<CommandAck>()
        pendingAcks[command.requestId] = deferred

        val payload = commandAdapter.toJson(command)
        val enqueued = socket.send(payload)
        if (!enqueued) {
            pendingAcks.remove(command.requestId)
            val msg = "No se pudo enviar la orden al PC. Reintentando conexión…"
            if (reportFeedback) _lastError.value = msg
            return CommandAck(requestId = command.requestId, ok = false, message = msg)
        }

        val ack = try {
            withTimeoutOrNull(when (command.action) {
                    "deck_run" -> 45_000L
                    "sonar_route_output" -> 20_000L
                    else -> 4_500L
                }) { deferred.await() }
        } finally {
            pendingAcks.remove(command.requestId)
        }
        if (ack == null) {
            val msg = "Windows no confirmó la acción a tiempo. Se conserva el último estado confirmado."
            if (reportFeedback) _lastError.value = msg
            return CommandAck(requestId = command.requestId, ok = false, message = msg)
        }
        if (reportFeedback) {
            if (!ack.ok && !ack.message.isNullOrBlank()) _lastError.value = ack.message
            else if (ack.ok) _lastError.value = null
        }
        ack.state?.let { _lastConfirmedState.value = it }
        return ack
    }

    private fun openSocket(isReconnect: Boolean) {
        if (manuallyDisconnected) return
        _connectionState.value = if (isReconnect) {
            ConnectionState.RECONNECTING
        } else {
            ConnectionState.CONNECTING
        }

        val scheme = if (useTls) "wss" else "ws"
        val url = "$scheme://${credential.host}:${credential.port}/ws"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${credential.authToken}")
            .header("X-PocketDeck-Device-Id", credential.deviceId)
            .build()

        activeSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                reconnectAttempt = 0
                // A media relay must wait for a fresh snapshot after reconnect.
                _lastConfirmedState.value = null
                _connectionState.value = ConnectionState.CONNECTED
                _lastError.value = null
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val envelope = runCatching { envelopeAdapter.fromJson(text) }.getOrNull() ?: return
                when (envelope.type) {
                    "phone_deck_edit" -> {
                        if (useTls && webSocket === activeSocket && !manuallyDisconnected &&
                            lastConfirmedState.value?.phoneDeckEdit == true
                        ) envelope.phoneEdit?.let(receivedPhoneEdits::tryEmit)
                    }
                    "state" -> {
                        envelope.state?.let { _lastConfirmedState.value = it }
                    }
                    "ack" -> {
                        envelope.ack?.let { ack ->
                            ack.state?.let { _lastConfirmedState.value = it }
                            pendingAcks.remove(ack.requestId)?.complete(ack)
                        }
                    }
                    "error" -> {
                        envelope.error?.let { _lastError.value = it }
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                activeSocket = null
                failPendingAcks("Conexión cerrada por el PC.")
                if (code == 4401 || code == 4403) {
                    _connectionState.value = ConnectionState.UNAUTHORIZED
                    _lastError.value = "Dispositivo revocado desde Windows. Empareja nuevamente con QR."
                    return
                }
                if (!manuallyDisconnected) {
                    scheduleReconnect("Se perdió la conexión con el PC. Reconectando…")
                } else {
                    _connectionState.value = ConnectionState.DISCONNECTED
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                activeSocket = null
                val statusCode = response?.code
                failPendingAcks("Fallo de comunicación con Windows.")
                if (statusCode == 401 || statusCode == 403) {
                    _connectionState.value = ConnectionState.UNAUTHORIZED
                    _lastError.value = "Acceso rechazado (HTTP $statusCode): teléfono no emparejado o revocado."
                    return
                }
                if (!manuallyDisconnected) {
                    val detail = t.message?.take(100) ?: "PC inalcanzable en la red Wi-Fi"
                    scheduleReconnect("Reconectando con ${credential.pcName}: $detail")
                }
            }
        })
    }

    private fun scheduleReconnect(reason: String) {
        if (manuallyDisconnected) return
        _connectionState.value = ConnectionState.RECONNECTING
        _lastError.value = reason
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val factor = 1L shl min(reconnectAttempt, 4)
            val delayMs = min(baseReconnectDelayMs * factor, 15_000L)
            reconnectAttempt++
            delay(delayMs)
            if (!manuallyDisconnected) {
                openSocket(isReconnect = true)
            }
        }
    }

    private fun failPendingAcks(reason: String) {
        val entries = pendingAcks.entries.toList()
        pendingAcks.clear()
        for ((id, deferred) in entries) {
            deferred.complete(CommandAck(requestId = id, ok = false, message = reason))
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        suspend fun pairWithPc(
            payload: PairingQrPayload,
            deviceName: String,
            okHttpClient: OkHttpClient? = null,
            useTls: Boolean = true,
            allowLoopbackForTest: Boolean = false
        ): Result<PairedPcCredential> = withContext(Dispatchers.IO) {
            runCatching {
                if (!NetworkPolicyValidator.isAllowedPrivateHost(payload.host, allowLoopbackForTest)) {
                    throw SecurityException("Solo se permite emparejar en una red Wi-Fi privada.")
                }

                val client = okHttpClient ?: PinnedTlsFactory.createPinnedClient(
                    expectedFingerprintSha256 = payload.fingerprintSha256,
                    expectedHost = payload.host
                )

                val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
                val reqAdapter = moshi.adapter(PairDeviceRequest::class.java)
                val resAdapter = moshi.adapter(PairDeviceResponse::class.java)

                val bodyJson = reqAdapter.toJson(
                    PairDeviceRequest(
                        pairingCode = payload.code,
                        deviceName = deviceName
                    )
                )

                val scheme = if (useTls) "https" else "http"
                val request = Request.Builder()
                    .url("$scheme://${payload.host}:${payload.port}/api/pair")
                    .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                client.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val reason = when (response.code) {
                            401, 403 -> "Código QR expirado, inválido o ya utilizado."
                            else -> "El PC rechazó el emparejamiento (HTTP ${response.code})."
                        }
                        throw IllegalStateException(reason)
                    }
                    val parsed = resAdapter.fromJson(rawBody)
                        ?: throw IllegalStateException("Respuesta de emparejamiento inválida.")

                    val normalizedExpected = NetworkPolicyValidator.normalizeSha256Fingerprint(
                        payload.fingerprintSha256
                    )
                    val normalizedReturned = NetworkPolicyValidator.normalizeSha256Fingerprint(
                        parsed.fingerprintSha256
                    )
                    if (normalizedExpected != normalizedReturned) {
                        throw SecurityException("La huella devuelta por el PC no coincide con el código QR.")
                    }

                    PairedPcCredential(
                        host = payload.host,
                        port = payload.port,
                        pcName = parsed.pcName.ifBlank { payload.pcName },
                        deviceId = parsed.deviceId,
                        authToken = parsed.authToken,
                        certFingerprintSha256 = normalizedExpected,
                        pairedAtMs = System.currentTimeMillis()
                    )
                }
            }
        }
    }
}

/**
 * Clearly labeled local preview simulator for AI Studio Streaming Emulator or offline demos
 * when the Windows 10 Rust desktop companion is not running on the same network.
 */
class SimulatedWindowsAgentClient : WindowsControlTransport {

    override val isSimulated: Boolean = true

    private val trackPool = mapOf(
        "sess_spotify" to listOf(
            "Midnight City (Studio Live)" to "M83 · Hurry Up, We're Dreaming",
            "Instant Crush" to "Daft Punk ft. Julian Casablancas",
            "Resonance" to "HOME · Odyssey",
            "Nightcall" to "Kavinsky · OutRun"
        ),
        "sess_edge" to listOf(
            "Lo-Fi Beats para Programar 24/7" to "YouTube · Microsoft Edge",
            "Rust + Windows Core Audio Deep Dive" to "Tech Talks · Microsoft Edge"
        ),
        "sess_vlc" to listOf(
            "Concierto Acústico (FLAC 24-bit)" to "VLC Media Player",
            "Grabación Podcast Episodio 14" to "VLC Media Player"
        )
    )

    private val trackIndices = mutableMapOf(
        "sess_spotify" to 0,
        "sess_edge" to 0,
        "sess_vlc" to 0
    )

    private val _connectionState = MutableStateFlow(ConnectionState.SIMULATED_PREVIEW)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    override val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _lastConfirmedState = MutableStateFlow<WindowsStateSnapshot?>(buildInitialSnapshot())
    override val lastConfirmedState: StateFlow<WindowsStateSnapshot?> = _lastConfirmedState.asStateFlow()

    @Volatile
    var simulateOutputDisconnectError: Boolean = false

    override fun connect() {
        _connectionState.value = ConnectionState.SIMULATED_PREVIEW
        if (_lastConfirmedState.value == null) {
            _lastConfirmedState.value = buildInitialSnapshot()
        }
    }

    override fun disconnect() {
        _connectionState.value = ConnectionState.DISCONNECTED
    }

    override fun clearError() {
        _lastError.value = null
    }

    /**
     * Simulates an external change made directly on Windows 10 (e.g., keyboard volume wheel)
     * so users can verify bidirectional live state reflection in preview mode.
     */
    fun simulateExternalWindowsChange() {
        val current = _lastConfirmedState.value ?: return
        val nextVol = if (current.masterVolume >= 75) 45 else current.masterVolume + 12
        _lastConfirmedState.value = current.copy(
            masterVolume = nextVol,
            masterMuted = false,
            timestampMs = System.currentTimeMillis()
        )
    }

    override suspend fun sendCommand(command: CommandRequest): CommandAck {
        val current = _lastConfirmedState.value ?: buildInitialSnapshot()

        val result: Pair<WindowsStateSnapshot?, CommandAck> = when (command.action) {
            "media_play_pause" -> {
                val targetId = command.sessionId ?: current.selectedMediaSessionId ?: current.mediaSessions.firstOrNull()?.id
                val updatedSessions = current.mediaSessions.map { s ->
                    if (s.id == targetId) {
                        val nextStatus = if (s.status == "playing") "paused" else "playing"
                        s.copy(status = nextStatus, isSelected = true)
                    } else {
                        s.copy(isSelected = false)
                    }
                }
                val next = current.copy(
                    mediaSessions = updatedSessions,
                    selectedMediaSessionId = targetId,
                    timestampMs = System.currentTimeMillis()
                )
                next to CommandAck(command.requestId, true, "Estado de reproducción actualizado", state = next)
            }

            "media_play", "media_pause" -> {
                val targetStatus = if (command.action == "media_play") "playing" else "paused"
                val targetId = command.sessionId ?: current.selectedMediaSessionId ?: current.mediaSessions.firstOrNull()?.id
                val updatedSessions = current.mediaSessions.map { s ->
                    if (s.id == targetId) s.copy(status = targetStatus) else s
                }
                val next = current.copy(
                    mediaSessions = updatedSessions,
                    timestampMs = System.currentTimeMillis()
                )
                next to CommandAck(command.requestId, true, null, state = next)
            }

            "media_next", "media_previous" -> {
                val targetId = command.sessionId ?: current.selectedMediaSessionId ?: current.mediaSessions.firstOrNull()?.id
                val delta = if (command.action == "media_next") 1 else -1
                val pool = trackPool[targetId].orEmpty()
                if (targetId != null && pool.isNotEmpty()) {
                    val oldIdx = trackIndices[targetId] ?: 0
                    val newIdx = (oldIdx + delta + pool.size) % pool.size
                    trackIndices[targetId] = newIdx
                    val (title, artist) = pool[newIdx]
                    val updatedSessions = current.mediaSessions.map { s ->
                        if (s.id == targetId) s.copy(title = title, artist = artist, status = "playing") else s
                    }
                    val next = current.copy(
                        mediaSessions = updatedSessions,
                        timestampMs = System.currentTimeMillis()
                    )
                    next to CommandAck(command.requestId, true, null, state = next)
                } else {
                    null to CommandAck(command.requestId, false, "No hay sesión multimedia activa.")
                }
            }

            "media_select_session" -> {
                val targetId = command.sessionId
                val exists = current.mediaSessions.any { it.id == targetId }
                if (!exists || targetId == null) {
                    null to CommandAck(command.requestId, false, "Sesión multimedia no disponible.")
                } else {
                    val updatedSessions = current.mediaSessions.map { it.copy(isSelected = it.id == targetId) }
                    val next = current.copy(
                        mediaSessions = updatedSessions,
                        selectedMediaSessionId = targetId,
                        timestampMs = System.currentTimeMillis()
                    )
                    next to CommandAck(command.requestId, true, null, state = next)
                }
            }

            "volume_set_master" -> {
                val vol = (command.volumePercent ?: current.masterVolume).coerceIn(0, 100)
                val next = current.copy(
                    masterVolume = vol,
                    masterMuted = if (vol > 0 && command.muted == false) false else current.masterMuted,
                    timestampMs = System.currentTimeMillis()
                )
                next to CommandAck(command.requestId, true, null, state = next)
            }

            "volume_toggle_mute" -> {
                val muted = command.muted ?: !current.masterMuted
                val next = current.copy(
                    masterMuted = muted,
                    timestampMs = System.currentTimeMillis()
                )
                next to CommandAck(command.requestId, true, null, state = next)
            }

            "volume_set_app" -> {
                val pid = command.processId
                val updated = current.appSessions.map { app ->
                    if (app.processId == pid) {
                        app.copy(
                            volumePercent = (command.volumePercent ?: app.volumePercent).coerceIn(0, 100),
                            muted = command.muted ?: app.muted
                        )
                    } else app
                }
                val next = current.copy(appSessions = updated, timestampMs = System.currentTimeMillis())
                next to CommandAck(command.requestId, true, null, state = next)
            }

            "audio_switch_output" -> {
                val outId = command.outputId
                val target = current.audioOutputs.firstOrNull { it.id == outId }
                if (target == null || !target.available || simulateOutputDisconnectError) {
                    val err = "La salida seleccionada está desconectada o Windows no confirmó el cambio. Se mantiene '${current.defaultOutput?.name ?: "actual"}'."
                    _lastError.value = err
                    null to CommandAck(command.requestId, false, err, confirmedOutputId = current.defaultOutput?.id)
                } else {
                    val updatedOutputs = current.audioOutputs.map { it.copy(isDefault = it.id == outId) }
                    val next = current.copy(
                        audioOutputs = updatedOutputs,
                        timestampMs = System.currentTimeMillis()
                    )
                    next to CommandAck(
                        requestId = command.requestId,
                        ok = true,
                        message = "Salida confirmada por Windows: ${target.name}",
                        confirmedOutputId = target.id,
                        state = next
                    )
                }
            }

            "app_launch" -> {
                val app = current.allowlistedApps.firstOrNull { it.id == command.appId }
                if (app == null) {
                    val err = "Aplicación '${command.appId}' no está en la lista permitida del PC."
                    _lastError.value = err
                    null to CommandAck(command.requestId, false, err)
                } else {
                    current to CommandAck(
                        requestId = command.requestId,
                        ok = true,
                        message = "Simulación: abierto ${app.name} en Windows 10",
                        state = current.copy(timestampMs = System.currentTimeMillis())
                    )
                }
            }

            else -> {
                null to CommandAck(command.requestId, false, "Acción no soportada: ${command.action}")
            }
        }

        result.first?.let {
            _lastConfirmedState.value = it
            _lastError.value = null
        }
        return result.second
    }

    private fun buildInitialSnapshot(): WindowsStateSnapshot {
        return WindowsStateSnapshot(
            pcName = "DESKTOP-WIN10 (Simulado)",
            masterVolume = 62,
            masterMuted = false,
            mediaSessions = listOf(
                MediaSessionInfo(
                    id = "sess_spotify",
                    appName = "Spotify",
                    title = "Midnight City (Studio Live)",
                    artist = "M83 · Hurry Up, We're Dreaming",
                    status = "playing",
                    thumbnailBase64 = null,
                    isSelected = true
                ),
                MediaSessionInfo(
                    id = "sess_edge",
                    appName = "Microsoft Edge",
                    title = "Lo-Fi Beats para Programar 24/7",
                    artist = "YouTube · Microsoft Edge",
                    status = "paused",
                    thumbnailBase64 = null,
                    isSelected = false
                ),
                MediaSessionInfo(
                    id = "sess_vlc",
                    appName = "VLC",
                    title = "Concierto Acústico (FLAC 24-bit)",
                    artist = "VLC Media Player",
                    status = "paused",
                    thumbnailBase64 = null,
                    isSelected = false
                )
            ),
            selectedMediaSessionId = "sess_spotify",
            audioOutputs = listOf(
                AudioOutputDevice(
                    id = "out_speakers_realtek",
                    name = "Parlantes (Realtek Audio)",
                    isDefault = true,
                    deviceType = "speakers",
                    available = true
                ),
                AudioOutputDevice(
                    id = "out_headphones_usb",
                    name = "Audífonos USB Studio",
                    isDefault = false,
                    deviceType = "headphones",
                    available = true
                ),
                AudioOutputDevice(
                    id = "out_monitor_hdmi",
                    name = "Monitor 27\" (HDMI Audio)",
                    isDefault = false,
                    deviceType = "hdmi",
                    available = true
                ),
                AudioOutputDevice(
                    id = "out_bt_disconnected",
                    name = "Bocina Bluetooth (Desconectada)",
                    isDefault = false,
                    deviceType = "bluetooth",
                    available = false
                )
            ),
            appSessions = listOf(
                AppAudioSession(processId = 4120, appName = "Spotify", volumePercent = 82, muted = false),
                AppAudioSession(processId = 5892, appName = "Discord", volumePercent = 90, muted = false, hasCustomOutput = true),
                AppAudioSession(processId = 7310, appName = "Microsoft Edge", volumePercent = 65, muted = false),
                AppAudioSession(processId = 9044, appName = "OBS Studio", volumePercent = 100, muted = true)
            ),
            allowlistedApps = listOf(
                AllowlistedAppInfo("spotify", "Spotify", "music"),
                AllowlistedAppInfo("discord", "Discord", "chat"),
                AllowlistedAppInfo("browser", "Navegador", "browser"),
                AllowlistedAppInfo("obs", "OBS Studio", "video"),
                AllowlistedAppInfo("vlc", "VLC Media Player", "play"),
                AllowlistedAppInfo("terminal", "Windows Terminal", "terminal"),
                AllowlistedAppInfo("calculator", "Calculadora", "apps")
            ),
            capabilities = WindowsCapabilities(
                windowsBuild = 19045,
                windowsDisplayVersion = "22H2",
                coreAudioAvailable = true,
                mediaControlsAvailable = true,
                outputSwitchingAvailable = true,
                perAppMixerAvailable = true,
                warnings = listOf(
                    "Modo vista previa: las acciones actualizan un PC Windows 10 simulado. Empareja tu PC real con el programa Rust para controlar audio físico."
                )
            )
        )
    }

    companion object {
        fun nextRequestId(): String = UUID.randomUUID().toString()
    }
}


internal fun validDeckGifHeader(bytes: ByteArray): Boolean {
    if (bytes.size !in 13..(1024 * 1024)) return false
    val signature = String(bytes, 0, 6, Charsets.US_ASCII)
    fun le16(i: Int) = (bytes[i].toInt() and 255) or ((bytes[i + 1].toInt() and 255) shl 8)
    return (signature == "GIF87a" || signature == "GIF89a") &&
        le16(6) in 1..256 && le16(8) in 1..256
}
