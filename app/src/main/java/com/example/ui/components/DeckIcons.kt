package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Link
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.model.DeckIconKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun deckIconForKey(key: String?): ImageVector {
    val parsed = key?.let { runCatching { DeckIconKey.valueOf(it.uppercase()) }.getOrNull() }
    return when (parsed) {
        DeckIconKey.MUSIC -> Icons.Rounded.MusicNote
        DeckIconKey.HEADPHONES -> Icons.Rounded.Headphones
        DeckIconKey.SPEAKER -> Icons.Rounded.Speaker
        DeckIconKey.NIGHT -> Icons.Rounded.NightsStay
        DeckIconKey.MIC -> Icons.Rounded.Mic
        DeckIconKey.PLAY -> Icons.Rounded.PlayArrow
        DeckIconKey.SKIP_NEXT -> Icons.Rounded.SkipNext
        DeckIconKey.VOLUME_OFF -> Icons.AutoMirrored.Rounded.VolumeOff
        DeckIconKey.APPS -> Icons.Rounded.Apps
        DeckIconKey.BROWSER -> Icons.Rounded.Language
        DeckIconKey.CHAT -> Icons.Rounded.ChatBubble
        DeckIconKey.VIDEO -> Icons.Rounded.Videocam
        DeckIconKey.GAME -> Icons.Rounded.SportsEsports
        DeckIconKey.TERMINAL -> Icons.Rounded.Terminal
        DeckIconKey.BOLT -> Icons.Rounded.Bolt
        DeckIconKey.STAR -> Icons.Rounded.Star
        DeckIconKey.ALBUM -> Icons.Rounded.Album
        DeckIconKey.ARTIST -> Icons.Rounded.Person
        DeckIconKey.EQUALIZER -> Icons.Rounded.Equalizer
        DeckIconKey.RADIO -> Icons.Rounded.Radio
        DeckIconKey.PODCAST -> Icons.Rounded.Podcasts
        DeckIconKey.PAUSE -> Icons.Rounded.Pause
        DeckIconKey.PREVIOUS -> Icons.Rounded.SkipPrevious
        DeckIconKey.STOP -> Icons.Rounded.Stop
        DeckIconKey.SHUFFLE -> Icons.Rounded.Shuffle
        DeckIconKey.REPEAT -> Icons.Rounded.Repeat
        DeckIconKey.VOLUME_UP -> Icons.Rounded.VolumeUp
        DeckIconKey.VOLUME_DOWN -> Icons.Rounded.VolumeDown
        DeckIconKey.MIC_OFF -> Icons.Rounded.MicOff
        DeckIconKey.MONITOR -> Icons.Rounded.Monitor
        DeckIconKey.LAPTOP -> Icons.Rounded.Laptop
        DeckIconKey.PHONE -> Icons.Rounded.Smartphone
        DeckIconKey.KEYBOARD -> Icons.Rounded.Keyboard
        DeckIconKey.MOUSE -> Icons.Rounded.Mouse
        DeckIconKey.BLUETOOTH -> Icons.Rounded.Bluetooth
        DeckIconKey.WIFI -> Icons.Rounded.Wifi
        DeckIconKey.CAMERA -> Icons.Rounded.PhotoCamera
        DeckIconKey.MOVIE -> Icons.Rounded.Movie
        DeckIconKey.PHONE_CALL -> Icons.Rounded.Call
        DeckIconKey.MAIL -> Icons.Rounded.Mail
        DeckIconKey.NOTIFICATIONS -> Icons.Rounded.Notifications
        DeckIconKey.TIMER -> Icons.Rounded.Timer
        DeckIconKey.CLOCK -> Icons.Rounded.Schedule
        DeckIconKey.CALENDAR -> Icons.Rounded.CalendarToday
        DeckIconKey.FOLDER -> Icons.Rounded.Folder
        DeckIconKey.DOWNLOAD -> Icons.Rounded.Download
        DeckIconKey.SETTINGS -> Icons.Rounded.Settings
        DeckIconKey.POWER -> Icons.Rounded.PowerSettingsNew
        DeckIconKey.LOCK -> Icons.Rounded.Lock
        DeckIconKey.SUN -> Icons.Rounded.LightMode
        DeckIconKey.HEART -> Icons.Rounded.Favorite
        DeckIconKey.FIRE -> Icons.Rounded.LocalFireDepartment
        DeckIconKey.ROCKET -> Icons.Rounded.RocketLaunch
        DeckIconKey.TROPHY -> Icons.Rounded.EmojiEvents
        DeckIconKey.PALETTE -> Icons.Rounded.Palette
        DeckIconKey.LINK -> Icons.Rounded.Link
        null -> Icons.Rounded.Bolt
    }
}

fun outputDeviceIcon(deviceType: String): ImageVector = when (deviceType.lowercase()) {
    "headphones" -> Icons.Rounded.Headphones
    "hdmi" -> Icons.Rounded.Tv
    "bluetooth" -> Icons.Rounded.BluetoothAudio
    else -> Icons.Rounded.Speaker
}

fun parseHexColor(hex: String?, fallback: Color? = Color(0xFF22D3EE)): Color? {
    if (hex.isNullOrBlank()) return fallback
    return runCatching {
        val cleaned = hex.trim().removePrefix("#")
        val value = cleaned.toLong(16)
        when (cleaned.length) {
            6 -> Color(0xFF000000 or value)
            8 -> Color(value)
            else -> fallback
        }
    }.getOrDefault(fallback)
}

fun formatTimestampHms(epochMs: Long): String {
    return runCatching {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(epochMs))
    }.getOrDefault("--:--:--")
}

private val artworkDecodeDispatcher = Dispatchers.Default.limitedParallelism(2)

@Composable
fun rememberBase64ImageBitmap(base64: String?): ImageBitmap? = key(base64) {
    produceState<ImageBitmap?>(initialValue = null) {
        value = withContext(artworkDecodeDispatcher) { decodeMediaArtwork(base64) }
    }.value
}

private fun decodeMediaArtwork(base64: String?): ImageBitmap? {
    // Windows currently caps the original thumbnail at 256 KiB. Bound Base64 before decoding.
    if (base64.isNullOrBlank() || base64.length > 400_000) return null
    return runCatching {
        val bytes = Base64.decode(base64.substringAfter("base64,", base64), Base64.DEFAULT)
        if (bytes.isEmpty() || bytes.size > 288 * 1024) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width !in 1..8192 || height !in 1..8192 || width.toLong() * height > 32_000_000) return null
        var sample = 1
        var longest = maxOf(width, height)
        while (longest > 384) {
            sample *= 2
            longest = (longest + 1) / 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }.getOrNull()
}

@Composable
fun DeckButtonIcon(
    key: String?,
    contentDescription: String?,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    tint: Color = androidx.compose.material3.LocalContentColor.current
) {
    val bitmap = remember(key) { WebDeckIcons.storedBitmap(key)?.asImageBitmap() }
    if (bitmap == null) {
        androidx.compose.material3.Icon(deckIconForKey(key), contentDescription, modifier, tint)
    } else {
        androidx.compose.foundation.Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            modifier = modifier,
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(tint)
        )
    }
}

fun deckIconKeyLabel(key: String): String =
    WebDeckIcons.storedId(key) ?: DeckIconKey.entries.firstOrNull { it.name == key }?.labelEs.orEmpty()
