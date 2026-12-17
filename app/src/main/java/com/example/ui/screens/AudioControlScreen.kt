package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppAudioSession
import com.example.model.AudioOutputDevice
import com.example.model.ConnectionState
import com.example.model.FavoriteOutput
import com.example.model.FavoriteOutputSlot
import com.example.model.hasSonarRouting
import com.example.model.resolveFavoriteOutputs
import com.example.ui.components.outputDeviceIcon
import com.example.ui.components.SonarRouteCard
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusWarning
import com.example.viewmodel.PocketDeckUiState

@Composable
fun AudioControlScreen(
    uiState: PocketDeckUiState,
    onSwitchOutput: (String) -> Unit,
    onSetFavoriteA: (String) -> Unit,
    onSetFavoriteB: (String) -> Unit,
    onAppVolumeChange: (Int, Int, Boolean?) -> Unit,
    modifier: Modifier = Modifier,
    remoteMediaActive: Boolean = false,
    onRemoteMediaChange: (Boolean) -> Unit = {},
    onSetFavoriteC: (String) -> Unit = {},
    onResetFavorite: (FavoriteOutputSlot) -> Unit = {},
    onSonarRoute: suspend (String, String) -> String? = { _, _ -> "Sonar no está disponible." }
) {
    val win = uiState.windowsState
    val outputs = win?.audioOutputs.orEmpty()
    val appSessions = win?.appSessions.orEmpty()
    val favorites = uiState.themeSettings.resolveFavoriteOutputs(outputs)
    val favoriteIds = favorites.map { it.output?.id }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (remoteMediaActive || uiState.connectionState == ConnectionState.CONNECTED) {
                item(key = "remote_media_controls") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Mando multimedia de Android", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Controla Windows desde la pantalla bloqueada o una pulsera compatible. El audio sigue en el PC.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = remoteMediaActive,
                                onCheckedChange = onRemoteMediaChange,
                                modifier = Modifier.testTag("android_remote_media_switch")
                            )
                        }
                    }
                }
            }
            if (uiState.connectionState == ConnectionState.CONNECTED && win.hasSonarRouting() && win?.sonarRouting != null) {
                item(key = "sonar_hardware_output") {
                    SonarRouteCard(win.sonarRouting, onSonarRoute)
                }
            }
            item {
                Text("Salidas de audio de Windows", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Toca una salida para activarla en Windows, o pulsa A, B o C para fijarla en Inicio sin cambiar el audio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item(key = "favorite_slots") {
                FavoriteSlotSettings(favorites, onResetFavorite)
            }

            items(outputs, key = { it.id }) { output ->
                AudioOutputRowCard(
                    output = output,
                    isFavA = output.id == favoriteIds.getOrNull(0),
                    isFavB = output.id == favoriteIds.getOrNull(1),
                    isFavC = output.id == favoriteIds.getOrNull(2),
                    onSelect = { onSwitchOutput(output.id) },
                    onPinFavA = { onSetFavoriteA(output.id) },
                    onPinFavB = { onSetFavoriteB(output.id) },
                    onPinFavC = { onSetFavoriteC(output.id) }
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Nota Windows 10: las apps con salida asignada manualmente en «Preferencias de dispositivo y volumen de la aplicación» (ej. Discord) conservan su propia salida aunque cambies la predeterminada del sistema.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(6.dp))
                Text("Mezclador por aplicación", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (appSessions.isEmpty()) "No hay aplicaciones reproduciendo audio en Windows ahora mismo."
                    else "Control individual de sesiones Core Audio expuestas por Windows 10.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            items(appSessions, key = { it.processId }) { appSession ->
                AppMixerCard(
                    session = appSession,
                    onVolumeChange = { vol -> onAppVolumeChange(appSession.processId, vol, null) },
                    onToggleMute = { onAppVolumeChange(appSession.processId, appSession.volumePercent, !appSession.muted) }
                )
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun FavoriteSlotSettings(favorites: List<FavoriteOutput>, onReset: (FavoriteOutputSlot) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text("Accesos de Inicio", style = MaterialTheme.typography.titleSmall)
            favorites.forEach { favorite ->
                val slot = favorite.slot
                val chosen = favorite.selectedId != null
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        if (chosen) "Fijado " + slot.name else "Auto " + slot.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = favorite.output?.name ?: if (chosen) "Salida no disponible" else "Sin salida",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (chosen) {
                        TextButton(
                            onClick = { onReset(slot) },
                            modifier = Modifier.testTag("reset_favorite_" + slot.name.lowercase())
                        ) {
                            Text("Restablecer")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioOutputRowCard(
    output: AudioOutputDevice,
    isFavA: Boolean,
    isFavB: Boolean,
    isFavC: Boolean,
    onSelect: () -> Unit,
    onPinFavA: () -> Unit,
    onPinFavB: () -> Unit,
    onPinFavC: () -> Unit
) {
    val active = output.isDefault
    val accent = MaterialTheme.colorScheme.primary

    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(18.dp),
        color = if (active) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) accent else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(18.dp)
            )
            .testTag("audio_output_card_${output.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (active) accent else MaterialTheme.colorScheme.surfaceVariant
                        )
                ) {
                    Icon(
                        imageVector = outputDeviceIcon(output.deviceType),
                        contentDescription = output.name,
                        tint = if (active) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = output.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            !output.available -> "Desconectada en Windows"
                            active -> "Salida predeterminada actual"
                            else -> "Disponible · toca para activar"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            !output.available -> StatusWarning
                            active -> StatusConnected
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                if (active) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Predeterminada",
                        tint = StatusConnected
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    Triple(FavoriteOutputSlot.A, isFavA, onPinFavA),
                    Triple(FavoriteOutputSlot.B, isFavB, onPinFavB),
                    Triple(FavoriteOutputSlot.C, isFavC, onPinFavC)
                ).forEach { (slot, selected, onPin) ->
                    FilterChip(
                        selected = selected,
                        onClick = onPin,
                        label = { Text(slot.name) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = "Fijar acceso " + slot.name,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        modifier = Modifier.testTag("pin_favorite_" + slot.name.lowercase() + "_" + output.id)
                    )
                }
            }
        }
    }
}

@Composable
private fun AppMixerCard(
    session: AppAudioSession,
    onVolumeChange: (Int) -> Unit,
    onToggleMute: () -> Unit
) {
    var draft by remember(session.volumePercent) { mutableFloatStateOf(session.volumePercent.toFloat()) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .testTag("app_mixer_${session.processId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        onClick = onToggleMute,
                        shape = RoundedCornerShape(12.dp),
                        color = if (session.muted) StatusError.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("app_mute_${session.processId}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (session.muted) Icons.AutoMirrored.Rounded.VolumeOff
                                else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = stringResource(R.string.cd_toggle_mute),
                                tint = if (session.muted) StatusError else MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session.appName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (session.hasCustomOutput) {
                            AssistChip(
                                onClick = {},
                                label = {
                                    Text(
                                        text = "Salida fija en Windows",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }

                Text(
                    text = if (session.muted) "MUTE" else "${draft.toInt()}%",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (session.muted) StatusError else MaterialTheme.colorScheme.primary
                )
            }

            Slider(
                value = draft,
                onValueChange = { draft = it },
                onValueChangeFinished = { onVolumeChange(draft.toInt()) },
                valueRange = 0f..100f,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
