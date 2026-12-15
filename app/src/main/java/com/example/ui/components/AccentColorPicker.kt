package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CuratedAccentSwatches
import java.util.Locale
import kotlin.math.roundToInt

private val extendedSwatches = (CuratedAccentSwatches + listOf(
    "#F87171", "#F43F5E", "#BE123C", "#F97316", "#FACC15", "#84CC16", "#4ADE80", "#0D9488",
    "#2DD4BF", "#06B6D4", "#2563EB", "#4338CA", "#7C3AED", "#D946EF", "#F472B6", "#A855F7",
    "#FFFFFF", "#CBD5E1", "#64748B", "#334155", "#1E293B", "#0F172A", "#111111", "#000000"
)).distinct()
private val hexPattern = Regex("[0-9A-Fa-f]{6}")
internal fun canonicalDeckHex(input: String): String? =
    input.trim().removePrefix("#").takeIf(hexPattern::matches)?.let { "#" + it.uppercase(Locale.ROOT) }
private fun deckHex(color: Color): String = String.format(Locale.ROOT, "#%06X", color.toArgb() and 0xFFFFFF)
internal fun editorColorOn(accent: Color) = if (accent.luminance() > .179f) Color.Black else Color.White
private data class Hsv(val hue: Float, val saturation: Float, val brightness: Float) {
    fun color(): Color = Color.hsv(if (hue >= 360f) 0f else hue, saturation, brightness)
}
private fun toHsv(color: Color): Hsv {
    val out = FloatArray(3)
    AndroidColor.colorToHSV(color.toArgb(), out)
    return Hsv(out[0], out[1], out[2])
}
private enum class ColorMode(val caption: String) { PALETTE("Paleta"), HSV("HSV"), RGB("RGB") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccentColorPickerDialog(
    initialHex: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    title: String = "Elegir color"
) {
    val fallback = MaterialTheme.colorScheme.primary
    val initial = canonicalDeckHex(initialHex) ?: deckHex(fallback)
    var hexInput by remember(initial) { mutableStateOf(initial) }
    var currentColor by remember(initial) { mutableStateOf(parseHexColor(initial) ?: fallback) }
    var hsv by remember(initial) { mutableStateOf(toHsv(currentColor)) }
    var mode by remember { mutableStateOf(ColorMode.PALETTE) }
    val validHex = canonicalDeckHex(hexInput)
    fun setColor(color: Color) {
        currentColor = color
        hsv = toHsv(color)
        hexInput = deckHex(color)
    }
    fun setHsv(value: Hsv) {
        hsv = value
        currentColor = value.color()
        hexInput = deckHex(currentColor)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(color = currentColor, shape = RoundedCornerShape(16.dp)) {
                    Text(
                        validHex ?: deckHex(currentColor), style = MaterialTheme.typography.titleMedium,
                        color = editorColorOn(currentColor), modifier = Modifier.fillMaxWidth().padding(14.dp)
                    )
                }
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { edited ->
                        if (edited.length <= 8) {
                            hexInput = edited
                            canonicalDeckHex(edited)?.let(::parseHexColor)?.let {
                                currentColor = it
                                hsv = toHsv(it)
                            }
                        }
                    },
                    label = { Text("Código HEX") }, placeholder = { Text("#A78BFA") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    isError = validHex == null,
                    supportingText = if (validHex == null) ({ Text("Escribe 6 dígitos hexadecimales.") }) else null,
                    modifier = Modifier.fillMaxWidth().testTag("deck_color_hex")
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    ColorMode.entries.forEach { option ->
                        FilterChip(
                            selected = mode == option, onClick = { mode = option }, label = { Text(option.caption) },
                            modifier = Modifier.testTag("deck_color_mode_" + option.name)
                        )
                    }
                }
                when (mode) {
                    ColorMode.PALETTE -> FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        extendedSwatches.forEach { hex ->
                            AccentSwatch(hex, validHex == hex) { parseHexColor(hex)?.let(::setColor) }
                        }
                    }
                    ColorMode.HSV -> {
                        ColorChannel("Tono", hsv.hue, 0f..360f, "°") { setHsv(hsv.copy(hue = it)) }
                        ColorChannel("Saturación", hsv.saturation * 100f, 0f..100f, "%") { setHsv(hsv.copy(saturation = it / 100f)) }
                        ColorChannel("Brillo", hsv.brightness * 100f, 0f..100f, "%") { setHsv(hsv.copy(brightness = it / 100f)) }
                    }
                    ColorMode.RGB -> {
                        val r = (currentColor.red * 255).roundToInt()
                        val g = (currentColor.green * 255).roundToInt()
                        val b = (currentColor.blue * 255).roundToInt()
                        ColorChannel("Rojo", r.toFloat(), 0f..255f, "") { setColor(Color(it.roundToInt(), g, b)) }
                        ColorChannel("Verde", g.toFloat(), 0f..255f, "") { setColor(Color(r, it.roundToInt(), b)) }
                        ColorChannel("Azul", b.toFloat(), 0f..255f, "") { setColor(Color(r, g, it.roundToInt())) }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        confirmButton = {
            Button(enabled = validHex != null, onClick = { validHex?.let(onSelect) },
                modifier = Modifier.testTag("deck_color_apply")) { Text("Usar color") }
        }
    )
}
@Composable
private fun ColorChannel(label: String, value: Float, range: ClosedFloatingPointRange<Float>, suffix: String, onEdit: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value.roundToInt().toString() + suffix, style = MaterialTheme.typography.labelMedium)
        }
        Slider(value = value, onValueChange = onEdit, valueRange = range,
            modifier = Modifier.semantics { contentDescription = label })
    }
}
@Composable
private fun AccentSwatch(hex: String, selected: Boolean, onSelect: () -> Unit) {
    val color = parseHexColor(hex) ?: MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(48.dp).clip(CircleShape).selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .semantics { contentDescription = "Color " + hex }.testTag("deck_color_" + hex),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(33.dp).background(color, CircleShape)
                .border(if (selected) 2.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = editorColorOn(color))
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorAppearanceCard(
    title: String,
    subtitle: String,
    iconKey: String,
    colorHex: String,
    onChooseIcon: () -> Unit,
    onChooseColor: () -> Unit,
    iconButtonTag: String
) {
    val accent = parseHexColor(colorHex) ?: MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Apariencia", style = MaterialTheme.typography.titleSmall)
        Surface(
            shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .72f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(46.dp).background(accent, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                        DeckButtonIcon(key = iconKey, contentDescription = null, tint = editorColorOn(accent), modifier = Modifier.size(25.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(onClick = onChooseIcon, modifier = Modifier.testTag(iconButtonTag)) { Text("Cambiar icono") }
                    FilledTonalButton(onClick = onChooseColor, modifier = Modifier.testTag("open_deck_color_picker")) { Text("Elegir color") }
                }
            }
        }
    }
}
