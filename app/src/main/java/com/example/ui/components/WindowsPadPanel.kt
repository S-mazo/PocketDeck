package com.example.ui.components

import com.example.model.DeckHeading
import com.example.ui.theme.deckHeadingColor
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.WindowsDeckPad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

@Composable
fun WindowsPadPanel(
    pads: List<WindowsDeckPad>,
    pcKey: String,
    columns: Int,
    loadIcon: suspend (WindowsDeckPad) -> ByteArray?,
    onRun: (WindowsDeckPad) -> Unit
) {
    val cols = columns.coerceIn(2, 4)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Accesos de Windows", style = MaterialTheme.typography.titleMedium, color = deckHeadingColor(DeckHeading.WINDOWS))
        Text(
            if (pads.isEmpty()) {
                "Todavía no hay macros. En el PC, abre PocketDeck → Accesos táctiles → Nuevo."
            } else {
                "Crea y edita macros en PocketDeck → Accesos táctiles en el PC."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        pads.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { pad ->
                    key(pcKey, pad.id) {
                        Surface(
                            onClick = { onRun(pad) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.weight(1f).testTag("windows_pad_" + pad.id)
                        ) {
                            Column(
                                Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    Modifier.size(if (cols == 4) 40.dp else 50.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    WindowsPadIcon(pad, loadIcon)
                                }
                                Text(
                                    pad.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun WindowsPadIcon(pad: WindowsDeckPad, loadIcon: suspend (WindowsDeckPad) -> ByteArray?) {
    val resources = LocalContext.current.resources
    val drawable by produceState<Drawable?>(null, pad.id, pad.iconRevision) {
        value = null
        if (pad.iconRevision != null) {
            val bytes = loadIcon(pad)
            if (bytes != null) {
                value = withContext(Dispatchers.Default) {
                    runCatching {
                        if (Build.VERSION.SDK_INT >= 28) {
                            ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
                        } else {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let {
                                BitmapDrawable(resources, it)
                            }
                        }
                    }.getOrNull()
                }
            }
        }
    }
    val icon = drawable
    if (icon == null) {
        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
    } else {
        AndroidView(
            factory = { context -> ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                if (view.drawable !== icon) view.setImageDrawable(icon)
                if (Build.VERSION.SDK_INT >= 28 && icon is AnimatedImageDrawable && !icon.isRunning) {
                    icon.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    icon.start()
                }
            }
        )
        DisposableEffect(icon) {
            onDispose { if (Build.VERSION.SDK_INT >= 28 && icon is AnimatedImageDrawable) icon.stop() }
        }
    }
}
