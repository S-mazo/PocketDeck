package com.example.ui.components

import com.example.model.DeckHeading
import com.example.ui.theme.deckHeadingColor
import com.example.ui.theme.readable
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.SonarChannel
import com.example.model.SonarChannelState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// Blend once into an opaque surface. Material3 cannot infer a foreground from a tinted
// or translucent color, and these labels must stay legible over any dashboard wallpaper.
internal fun sonarPanelBackground(colors: ColorScheme): Color = lerp(colors.background, colors.surfaceVariant, 0.65f)

@Composable
internal fun MiniSonarMixer(
    channels: List<SonarChannelState>,
    connected: Boolean,
    onChange: (SonarChannel, Int?, Boolean?) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val background = sonarPanelBackground(colors)
    val heading = deckHeadingColor(DeckHeading.MINI_SONAR, onCard = true, background = background)
    val secondary = readable(colors.onSurfaceVariant, background)
    Surface(
        color = background,
        contentColor = heading,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Mini Sonar", style = MaterialTheme.typography.titleLarge, color = heading)
            Text(
                text = when {
                    !connected -> "Conéctate a tu PC para ajustar los canales."
                    channels.isEmpty() -> "No hay canales activos. Activa Sonar en SteelSeries GG."
                    else -> "Ajusta cada canal de reproducción por separado."
                },
                style = MaterialTheme.typography.bodySmall,
                color = secondary
            )
            if (connected && channels.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                SonarChannel.entries.forEach { kind ->
                    val channel = channels.firstOrNull { it.channel == kind }
                    if (channel == null) {
                        Text(
                            kind.label + " no disponible",
                            style = MaterialTheme.typography.bodySmall,
                            color = secondary
                        )
                    } else {
                        SonarChannelRow(channel = channel, labelColor = heading, secondaryColor = secondary, onChange = onChange)
                    }
                }
            }
        }
    }
}

@Composable
private fun SonarChannelRow(
    channel: SonarChannelState,
    labelColor: Color,
    secondaryColor: Color,
    onChange: (SonarChannel, Int?, Boolean?) -> Unit
) {
    var draft by remember(channel.channel, channel.volumePercent) {
        mutableFloatStateOf(channel.volumePercent.toFloat())
    }
    var pending by remember(channel.channel, channel.volumePercent) { mutableStateOf<Int?>(null) }
    LaunchedEffect(pending, channel.volumePercent) {
        if (pending != null) {
            delay(1_500)
            draft = channel.volumePercent.toFloat()
            pending = null
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                channel.channel.label,
                color = labelColor,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (channel.muted) "Silenciado" else draft.roundToInt().toString() + "%",
                color = secondaryColor,
                style = MaterialTheme.typography.labelMedium
            )
            IconButton(onClick = { onChange(channel.channel, null, !channel.muted) }) {
                Icon(
                    imageVector = if (channel.muted) Icons.AutoMirrored.Rounded.VolumeOff
                    else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = if (channel.muted) "Activar audio de " + channel.channel.label
                    else "Silenciar " + channel.channel.label,
                    tint = if (channel.muted) secondaryColor
                    else MaterialTheme.colorScheme.primary
                )
            }
        }
        Slider(
            value = draft,
            valueRange = 0f..100f,
            onValueChange = {
                pending = null
                draft = it
            },
            onValueChangeFinished = {
                val volume = draft.roundToInt()
                if (volume != channel.volumePercent) {
                    pending = volume
                    onChange(channel.channel, volume, null)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sonar_volume_" + channel.channel.id)
        )
    }
}
