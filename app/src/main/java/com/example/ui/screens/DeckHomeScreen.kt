package com.example.ui.screens

import com.example.model.DeckHeading
import com.example.ui.theme.deckHeadingColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DeckButtonEntity
import com.example.model.AudioOutputDevice
import com.example.model.ConnectionState
import com.example.model.PlaybackStatus
import com.example.model.FavoriteOutput
import com.example.model.resolveFavoriteOutputs
import com.example.model.hasSonarChannels
import com.example.model.hasSonarRouting
import com.example.model.sonarChannel
import com.example.model.WindowsDeckPad
import com.example.ui.components.WindowsPadPanel
import com.example.ui.components.DeckButtonEditorDialog
import com.example.ui.components.DeckButtonIcon
import com.example.ui.components.formatTimestampHms
import com.example.ui.components.outputDeviceIcon
import com.example.ui.components.parseHexColor
import com.example.ui.components.rememberBase64ImageBitmap
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSimulated
import com.example.ui.theme.StatusWarning
import com.example.model.SonarChannel
import com.example.ui.components.MiniSonarMixer
import com.example.viewmodel.PocketDeckUiState
import com.example.model.HomeBlock
import com.example.model.HomeLayouts
import com.example.data.local.HomeLayoutRepository
import com.example.ui.components.HomeLayoutEntry
import com.example.ui.components.HomeLayoutDialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun DeckHomeScreen(
    uiState: PocketDeckUiState,
    onNavigateToPairing: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onPreviousTrack: () -> Unit,
    onSelectMediaSession: (String) -> Unit,
    onMasterVolumeChange: (Int) -> Unit,
    onMasterVolumeStep: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onSwitchOutput: (String) -> Unit,
    onExecuteButton: (DeckButtonEntity) -> Unit,
    onSaveButton: (DeckButtonEntity) -> Unit,
    onDeleteButton: (DeckButtonEntity) -> Unit,
    onMoveButton: (Int, Int) -> Unit,
    onToggleEditMode: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier,
    onSonarChannelChange: (SonarChannel, Int?, Boolean?) -> Unit = { _, _, _ -> },
    onRunWindowsPad: (WindowsDeckPad) -> Unit = {},
    loadWindowsPadIcon: suspend (WindowsDeckPad) -> ByteArray? = { null }
) {
    var editingButton by remember { mutableStateOf<DeckButtonEntity?>(null) }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showHomeLayout by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    val layoutRepository = remember(context) { HomeLayoutRepository(context) }
    val homeLayouts by layoutRepository.layouts.collectAsStateWithLifecycle(initialValue = HomeLayouts())

    val win = uiState.windowsState
    val outputs = win?.audioOutputs.orEmpty()
    val favorites = uiState.themeSettings.resolveFavoriteOutputs(outputs)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .testTag("deck_home_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "header") {
                DeckHeaderBar(
                    pcName = win?.pcName ?: uiState.pairedPc?.pcName ?: "Tu PC",
                    connectionState = uiState.connectionState,
                    lastConfirmedMs = win?.timestampMs,
                    isEditMode = uiState.isEditMode,
                    onStatusClick = onNavigateToPairing,
                    onToggleEditMode = onToggleEditMode
                )
            }

            if (uiState.isSimulatedMode && uiState.connectionState == ConnectionState.SIMULATED_PREVIEW) {
                item(key = "simulated_banner") {
                    SimulatedPreviewNotice(onPairClick = onNavigateToPairing)
                }
            }

            item(key = "layout_settings") {
                HomeLayoutEntry(homeLayouts.active?.name) { showHomeLayout = true }
            }

            homeLayouts.blocks.forEach { block ->
                when (block) {
                    HomeBlock.NOW_PLAYING -> {
                        item(key = "now_playing") {
                            NowPlayingConsoleCard(
                                uiState = uiState,
                                onTogglePlayPause = onTogglePlayPause,
                                onNextTrack = onNextTrack,
                                onPreviousTrack = onPreviousTrack,
                                onSelectSession = onSelectMediaSession
                            )
                        }
                    }
                    HomeBlock.WINDOWS_PADS -> {
                        if (uiState.connectionState == ConnectionState.CONNECTED && win != null) {
                            item(key = "windows_pads") {
                                WindowsPadPanel(
                                    pads = win.deckPads,
                                    pcKey = uiState.pairedPc?.deviceId.orEmpty(),
                                    columns = uiState.themeSettings.deckColumns,
                                    loadIcon = loadWindowsPadIcon,
                                    onRun = onRunWindowsPad
                                )
                            }
                        }
                    }
                    HomeBlock.PHONE_DECK -> {
                        item(key = "deck_section_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "Mis botones",
            color = deckHeadingColor(DeckHeading.MIS_BOTONES),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = if (uiState.isEditMode) "Toca un botón para editar o usa flechas para mover"
                                        else "Tu deck personal",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { showCreateDialog = true },
                                    modifier = Modifier.testTag("add_deck_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = stringResource(R.string.cd_add_item),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Botón")
                                }
                            }
                        }
            
                        item(key = "deck_grid") {
                            val visibleButtons = uiState.deckButtons.filterNot {
                                it.actionType == com.example.model.DeckActionType.SWITCH_SONAR_OUTPUT.name &&
                                    (uiState.connectionState != ConnectionState.CONNECTED ||
                                        !win.hasSonarRouting() || win?.sonarRouting?.allowAll != true)
                            }
                            DeckPadGrid(
                                buttons = visibleButtons,
                                columns = uiState.themeSettings.deckColumns,
                                isEditMode = uiState.isEditMode,
                                onPadClick = { button ->
                                    if (uiState.isEditMode) editingButton = button
                                    else onExecuteButton(button)
                                },
                                onMoveButton = { from, to ->
                                    val originalFrom = uiState.deckButtons.indexOf(visibleButtons[from])
                                    val originalTo = uiState.deckButtons.indexOf(visibleButtons[to])
                                    onMoveButton(originalFrom, originalTo)
                                }
                            )
                        }
                    }
                    HomeBlock.MASTER_VOLUME -> {
                        item(key = "master_volume") {
                            MasterVolumeConsoleCard(
                                volumePercent = win?.masterVolume ?: 0,
                                isMuted = win?.masterMuted ?: false,
                                onVolumeChange = onMasterVolumeChange,
                                onVolumeStep = onMasterVolumeStep,
                                onToggleMute = onToggleMute
                            )
                        }
                    }
                    HomeBlock.MINI_SONAR -> if (uiState.connectionState == ConnectionState.CONNECTED && win.hasSonarChannels()) {
                        item(key = "mini_sonar") {
                            MiniSonarMixer(
                                channels = win?.sonarChannels.orEmpty(),
                                connected = uiState.connectionState == ConnectionState.CONNECTED,
                                onChange = onSonarChannelChange
                            )
                        }
                    }
                    HomeBlock.FAVORITE_OUTPUTS -> {
                        item(key = "favorite_outputs") {
                            FavoriteOutputsRow(
                                favorites = favorites,
                                canSwitch = uiState.connectionState in setOf(ConnectionState.CONNECTED, ConnectionState.SIMULATED_PREVIEW),
                                onSwitchOutput = onSwitchOutput
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(38.dp)) }
        }
        AnimatedVisibility(
            visible = !uiState.statusBannerMessage.isNullOrBlank(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 640.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            StatusFeedbackBanner(
                message = uiState.statusBannerMessage.orEmpty(),
                isError = uiState.isBannerError,
                onDismiss = onDismissBanner
            )
        }
    }

    if (showHomeLayout) HomeLayoutDialog(homeLayouts, layoutRepository, sonarAvailable = uiState.connectionState == ConnectionState.CONNECTED && win.hasSonarChannels()) { showHomeLayout = false }

    if (showCreateDialog) {
        DeckButtonEditorDialog(
            initial = null,
            availableApps = win?.allowlistedApps.orEmpty(),
            availableProfiles = uiState.profiles,
            availableOutputs = outputs,
            availableSonarOutputs = win?.sonarRouting?.takeIf { uiState.connectionState == ConnectionState.CONNECTED && win.hasSonarRouting() && it.allowAll }?.devices.orEmpty(),
            onDismiss = { showCreateDialog = false },
            onSave = {
                onSaveButton(it)
                showCreateDialog = false
            }
        )
    }

    editingButton?.let { target ->
        DeckButtonEditorDialog(
            initial = target,
            availableApps = win?.allowlistedApps.orEmpty(),
            availableProfiles = uiState.profiles,
            availableOutputs = outputs,
            availableSonarOutputs = win?.sonarRouting?.takeIf { uiState.connectionState == ConnectionState.CONNECTED && win.hasSonarRouting() && it.allowAll }?.devices.orEmpty(),
            onDismiss = { editingButton = null },
            onSave = {
                onSaveButton(it)
                editingButton = null
            },
            onDelete = {
                onDeleteButton(it)
                editingButton = null
            }
        )
    }
}

@Composable
private fun DeckHeaderBar(
    pcName: String,
    connectionState: ConnectionState,
    lastConfirmedMs: Long?,
    isEditMode: Boolean,
    onStatusClick: () -> Unit,
    onToggleEditMode: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("CONTROL DE ESCRITORIO", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary)
                Text("PocketDeck", style = MaterialTheme.typography.headlineMedium, color = deckHeadingColor(DeckHeading.POCKETDECK))
            }
            FilledIconButton(
                onClick = onToggleEditMode,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isEditMode) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (isEditMode) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier.testTag("toggle_edit_mode_button")
            ) {
                Icon(if (isEditMode) Icons.Rounded.Check else Icons.Rounded.Edit,
                    stringResource(if (isEditMode) R.string.done_editing else R.string.edit_layout))
            }
        }
        val shape = RoundedCornerShape(19.dp)
        Surface(
            onClick = onStatusClick, shape = shape, color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .testTag("connection_status_pill")
        ) {
            Row(Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                ConnectionBadge(connectionState, Modifier.weight(1f), pcName)
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Detalles de conexión",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (lastConfirmedMs != null && connectionState != ConnectionState.CONNECTED) {
            Text("Última respuesta: ${formatTimestampHms(lastConfirmedMs)}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("last_confirmed_timestamp"))
        }
    }
}

@Composable
internal fun ConnectionBadge(state: ConnectionState, modifier: Modifier = Modifier, pcName: String? = null) {
    val light = MaterialTheme.colorScheme.surface.luminance() > .5f
    val live = state == ConnectionState.CONNECTED
    val (label, glyph, tint) = when (state) {
        ConnectionState.CONNECTED -> Triple("Conexión segura", Icons.Rounded.Lock, if (light) Color(0xFF00734E) else Color(0xFF6EE7B7))
        ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> Triple("Conectando…", Icons.Rounded.Sync, if (light) Color(0xFF875200) else Color(0xFFFCD484))
        ConnectionState.UNAUTHORIZED -> Triple("Acceso revocado", Icons.Rounded.WarningAmber, MaterialTheme.colorScheme.error)
        ConnectionState.DISCONNECTED -> Triple("Sin conexión", Icons.Rounded.LinkOff, MaterialTheme.colorScheme.onSurfaceVariant)
        ConnectionState.SIMULATED_PREVIEW -> Triple("Vista previa", Icons.Rounded.Science, MaterialTheme.colorScheme.primary)
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(tint.copy(alpha = .16f), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
            Icon(glyph, null, Modifier.size(19.dp), tint = tint)
        }
        Column(Modifier.weight(1f)) {
            if (pcName != null) Text(pcName, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (live) "$label · TLS" else label, style = MaterialTheme.typography.labelMedium, color = tint)
        }
    }
}

@Composable
private fun SimulatedPreviewNotice(onPairClick: () -> Unit) {
    Surface(
        onClick = onPairClick,
        shape = RoundedCornerShape(16.dp),
        color = StatusSimulated.copy(alpha = 0.12f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, StatusSimulated.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            .testTag("simulated_mode_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.QrCodeScanner,
                contentDescription = stringResource(R.string.cd_scan_qr),
                tint = StatusSimulated,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.simulated_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = StatusSimulated
                )
                Text(
                    text = stringResource(R.string.simulated_banner_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatusFeedbackBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val accent = if (isError) StatusError else MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.14f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .testTag("feedback_banner")
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isError) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Cerrar aviso",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun NowPlayingConsoleCard(
    uiState: PocketDeckUiState,
    onTogglePlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onPreviousTrack: () -> Unit,
    onSelectSession: (String) -> Unit
) {
    val win = uiState.windowsState
    val sessions = win?.mediaSessions.orEmpty()
    val active = win?.activeMediaSession
    val isPlaying = active?.playbackStatus == PlaybackStatus.PLAYING
    val artworkBitmap = rememberBase64ImageBitmap(active?.thumbnailBase64)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                            Color.Transparent
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Session switcher chips
            if (sessions.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sessions.forEach { session ->
                        val selected = session.id == active?.id
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectSession(session.id) },
                            label = {
                                Text(
                                    text = session.appName,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            modifier = Modifier.testTag("media_session_chip_${session.id}")
                        )
                    }
                }
            }

            // Artwork + track metadata
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                            RoundedCornerShape(16.dp)
                        )
                ) {
                    if (artworkBitmap != null) {
                        Image(
                            bitmap = artworkBitmap,
                            contentDescription = stringResource(R.string.cd_album_art),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (uiState.isSimulatedMode && uiState.connectionState == ConnectionState.SIMULATED_PREVIEW) {
                        Image(
                            painter = painterResource(id = R.drawable.img_media_art_fallback_1796685469841),
                            contentDescription = stringResource(R.string.cd_album_art),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center).size(30.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val playbackLabel = when (active?.playbackStatus) {
                        PlaybackStatus.PLAYING -> "Reproduciendo"
                        PlaybackStatus.PAUSED -> "En pausa"
                        PlaybackStatus.STOPPED -> "Detenido"
                        else -> "Sin sesión activa"
                    }
                    Text(
                        text = listOfNotNull(playbackLabel, active?.appName?.takeIf { it.isNotBlank() })
                            .joinToString(" · "),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPlaying) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("media_status_label")
                    )
                    Text(
                        text = active?.title?.takeIf { it.isNotBlank() } ?: "Nada sonando",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("media_title_text")
                    )
                    Text(
                        text = active?.artist ?: "Sin reproducción detectada",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Large one-handed transport controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onPreviousTrack,
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp)
                        .testTag("media_prev_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = stringResource(R.string.cd_previous_track),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Surface(
                    onClick = onTogglePlayPause,
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .weight(1.5f)
                        .height(62.dp)
                        .testTag("media_play_pause_button")
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_pause),
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isPlaying) "Pausar" else "Reproducir",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                Surface(
                    onClick = onNextTrack,
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp)
                        .testTag("media_next_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.cd_next_track),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MasterVolumeConsoleCard(
    volumePercent: Int,
    isMuted: Boolean,
    onVolumeChange: (Int) -> Unit,
    onVolumeStep: (Int) -> Unit,
    onToggleMute: () -> Unit
) {
    var sliderDraft by remember(volumePercent) { mutableFloatStateOf(volumePercent.toFloat()) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = onToggleMute,
                        shape = RoundedCornerShape(14.dp),
                        color = if (isMuted) StatusError.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("master_mute_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff
                                else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = stringResource(R.string.cd_toggle_mute),
                                tint = if (isMuted) StatusError else MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Column {
                        Text(
                            text = "Volumen Windows",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (isMuted) "Silenciado" else "${sliderDraft.toInt()}%",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (isMuted) StatusError else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("master_volume_text")
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = { onVolumeStep(-5) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("volume_minus_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Remove,
                                contentDescription = stringResource(R.string.cd_volume_down)
                            )
                        }
                    }
                    Surface(
                        onClick = { onVolumeStep(+5) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("volume_plus_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.cd_volume_up)
                            )
                        }
                    }
                }
            }

            Slider(
                value = sliderDraft,
                onValueChange = { sliderDraft = it },
                onValueChangeFinished = { onVolumeChange(sliderDraft.toInt()) },
                valueRange = 0f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = if (isMuted) StatusError else MaterialTheme.colorScheme.primary,
                    activeTrackColor = if (isMuted) StatusError.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("master_volume_slider")
            )
        }
    }
}

@Composable
private fun FavoriteOutputsRow(
    favorites: List<FavoriteOutput>,
    canSwitch: Boolean,
    onSwitchOutput: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Salidas favoritas",
            color = deckHeadingColor(DeckHeading.FAVORITAS),
            style = MaterialTheme.typography.titleSmall
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            favorites.forEach { favorite ->
                val out = favorite.output
                FavoriteOutputPad(
                    favorite = favorite,
                    enabled = canSwitch && out?.available == true,
                    onClick = { if (out != null) onSwitchOutput(out.id) },
                    modifier = Modifier.weight(1f)
                        .testTag("favorite_output_" + favorite.slot.name.lowercase() + "_button")
                )
            }
        }
    }
}

@Composable
private fun FavoriteOutputPad(
    favorite: FavoriteOutput,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val output = favorite.output
    val active = output?.isDefault == true
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = if (active) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
        modifier = modifier
            .heightIn(min = 86.dp)
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) accent else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(16.dp)
            )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = outputDeviceIcon(output?.deviceType ?: "speakers"),
                    contentDescription = null,
                    tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = favorite.slot.name + if (active) " · Activa" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = when {
                    output != null -> output.sonarChannel()?.label ?: output.name
                    favorite.selectedId != null -> "No disponible"
                    else -> "Sin salida"
                },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DeckPadGrid(
    buttons: List<DeckButtonEntity>,
    columns: Int,
    isEditMode: Boolean,
    onPadClick: (DeckButtonEntity) -> Unit,
    onMoveButton: (Int, Int) -> Unit
) {
    val safeCols = columns.coerceIn(2, 3)
    val rows = buttons.chunked(safeCols)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEachIndexed { rowIndex, rowButtons ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowButtons.forEachIndexed { colIndex, button ->
                    val flatIndex = rowIndex * safeCols + colIndex
                    DeckHardwarePad(
                        button = button,
                        isEditMode = isEditMode,
                        canMovePrev = flatIndex > 0,
                        canMoveNext = flatIndex < buttons.lastIndex,
                        onClick = { onPadClick(button) },
                        onMovePrev = { onMoveButton(flatIndex, flatIndex - 1) },
                        onMoveNext = { onMoveButton(flatIndex, flatIndex + 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(safeCols - rowButtons.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DeckHardwarePad(
    button: DeckButtonEntity,
    isEditMode: Boolean,
    canMovePrev: Boolean,
    canMoveNext: Boolean,
    onClick: () -> Unit,
    onMovePrev: () -> Unit,
    onMoveNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = parseHexColor(button.colorHex) ?: MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = modifier
            .height(if (isEditMode) 132.dp else 108.dp)
            .border(
                width = 1.25.dp,
                color = accent.copy(alpha = if (isEditMode) 0.85f else 0.42f),
                shape = RoundedCornerShape(20.dp)
            )
            .testTag("deck_pad_${button.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.16f),
                            Color.Transparent
                        )
                    )
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.22f))
                ) {
                    DeckButtonIcon(
                        key = button.iconKey,
                        contentDescription = button.title,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }

                if (isEditMode) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.cd_edit_item),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Column {
                Text(
                    text = button.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (button.subtitle.isNotBlank()) {
                    Text(
                        text = button.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isEditMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = onMovePrev,
                        enabled = canMovePrev,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_move_left),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    TextButton(
                        onClick = onMoveNext,
                        enabled = canMoveNext,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = stringResource(R.string.cd_move_right),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
