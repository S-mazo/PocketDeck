package com.example.ui.screens

import com.example.model.DeckHeading
import com.example.ui.components.AccentColorPickerDialog
import com.example.ui.theme.deckHeadingColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.model.BackgroundStyle
import com.example.model.DeckTextTone
import com.example.model.ThemePreset
import com.example.model.ThemeSettings
import com.example.ui.components.parseHexColor
import com.example.ui.theme.CuratedAccentSwatches
import com.example.ui.theme.buildColorScheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomizeScreen(
    settings: ThemeSettings,
    onSelectPreset: (ThemePreset) -> Unit,
    onSelectCustomAccent: (String?) -> Unit,
    onSelectBackgroundStyle: (BackgroundStyle) -> Unit,
    onSelectDeckColumns: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onSelectTextTone: (DeckTextTone) -> Unit = {},
    onSelectHeadingColor: (DeckHeading, String?) -> Unit = { _, _ -> }
) {
    var showColorDialog by rememberSaveable { mutableStateOf(false) }
    var editingHeading by rememberSaveable { mutableStateOf<DeckHeading?>(null) }
    val palettes = remember {
        ThemePreset.entries.associateWith { buildColorScheme(ThemeSettings(preset = it)) }
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item("heading") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("TU DECK", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text("Apariencia", style = MaterialTheme.typography.headlineMedium)
                    Text("Elige un estilo para este dispositivo.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item("themes") {
                AppearanceSection("Temas", "Cambia el fondo, las tarjetas y la paleta.") {
                    ThemePreset.entries.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { preset ->
                                val palette = palettes.getValue(preset)
                                val active = settings.preset == preset
                                val shape = RoundedCornerShape(16.dp)
                                Column(
                                    modifier = Modifier.weight(1f).clip(shape)
                                        .background(palette.surface)
                                        .border(if (active) 2.dp else 1.dp, if (active) palette.primary else palette.outline, shape)
                                        .selectable(active, role = Role.RadioButton) { onSelectPreset(preset) }
                                        .testTag("theme_preset_${preset.name}").padding(11.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        listOf(palette.primary, palette.surfaceVariant, palette.background).forEach { c ->
                                            Box(Modifier.size(15.dp).background(c, CircleShape).border(1.dp, palette.outline, CircleShape))
                                        }
                                        Spacer(Modifier.weight(1f))
                                        if (active) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = palette.primary)
                                    }
                                    Text(preset.labelEs, style = MaterialTheme.typography.labelLarge, color = palette.onSurface)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            item("accents") {
                AppearanceSection("Color de acento", "Afina el color de botones y controles.") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = settings.customAccentHex == null, onClick = { onSelectCustomAccent(null) },
                            label = { Text("Del tema") })
                        FilterChip(selected = settings.customAccentHex != null && settings.customAccentHex !in CuratedAccentSwatches,
                            onClick = { showColorDialog = true }, label = { Text("Personalizado…") })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        CuratedAccentSwatches.forEach { hex ->
                            val color = parseHexColor(hex) ?: Color.Cyan
                            val selected = settings.customAccentHex.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier.size(44.dp).clip(CircleShape)
                                    .selectable(selected, role = Role.RadioButton) { onSelectCustomAccent(hex) }
                                    .semantics { contentDescription = "Color $hex" }
                                    .testTag("accent_swatch_$hex"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(Modifier.size(34.dp).background(color, CircleShape).border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                    CircleShape), contentAlignment = Alignment.Center) {
                                    if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp),
                                        tint = if (color.luminance() > .179f) Color.Black else Color.White)
                                }
                            }
                        }
                    }
                }
            }
            item("heading_colors") {
                AppearanceSection("Colores de los títulos", "Personaliza los encabezados de Inicio uno por uno.") {
                    DeckHeading.entries.forEach { heading ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val textColor = deckHeadingColor(heading, onCard = true)
                            Box(Modifier.size(18.dp).background(textColor, CircleShape))
                            Text(heading.label, color = textColor, style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f))
                            if (heading in settings.headingColors) {
                                TextButton(onClick = { onSelectHeadingColor(heading, null) }) { Text("Reiniciar") }
                            }
                            TextButton(onClick = { editingHeading = heading },
                                modifier = Modifier.testTag("heading_color_${heading.name}")) { Text("Color…") }
                        }
                    }
                }
            }
            item("text_tone") {
                AppearanceSection("Color del texto", "Corrige el contraste sobre cada fondo sin cambiar tu tema.") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DeckTextTone.entries.forEach { tone ->
                            FilterChip(selected = settings.textTone == tone,
                                onClick = { onSelectTextTone(tone) },
                                label = { Text(tone.labelEs) },
                                modifier = Modifier.testTag("text_tone_${tone.name}"))
                        }
                    }
                }
            }
            item("layout") {
                AppearanceSection("Distribución", "Ajusta el lienzo y el tamaño de tus accesos.") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BackgroundStyle.entries.forEach { bg ->
                            FilterChip(
                                selected = settings.backgroundStyle == bg,
                                onClick = { onSelectBackgroundStyle(bg) },
                                label = { Text(bg.labelEs) },
                                modifier = Modifier.testTag("bg_style_${bg.name}")
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (2..3).forEach { n ->
                            FilterChip(selected = settings.deckColumns == n, onClick = { onSelectDeckColumns(n) },
                                label = { Text("$n columnas") }, modifier = Modifier.testTag("cols_${n}_chip"))
                        }
                    }
                }
            }
            item("about") {
                AppearanceSection("PocketDeck ${BuildConfig.VERSION_NAME}", "Desarrollado por s-mazo") {}
            }
        }
    }
    editingHeading?.let { heading ->
        AccentColorPickerDialog(
            initialHex = settings.headingColors[heading] ?: settings.customAccentHex ?: "#81A1FF",
            onDismiss = { editingHeading = null },
            onSelect = { hex -> onSelectHeadingColor(heading, hex); editingHeading = null },
            title = "Color de ${heading.label}"
        )
    }
    if (showColorDialog) {
        var input by rememberSaveable { mutableStateOf(settings.customAccentHex.orEmpty()) }
        val hex = input.trim().removePrefix("#").uppercase()
        val valid = hex.matches(Regex("[A-F0-9]{6}"))
        AlertDialog(
            onDismissRequest = { showColorDialog = false },
            title = { Text("Color personalizado") },
            text = {
                OutlinedTextField(value = input, onValueChange = { if (it.length <= 8) input = it },
                    singleLine = true, label = { Text("Código HEX") }, placeholder = { Text("#81A1FF") },
                    leadingIcon = {
                        if (valid) Box(Modifier.size(20.dp).background(parseHexColor("#$hex") ?: Color.Cyan, CircleShape))
                    })
            },
            dismissButton = { TextButton(onClick = { showColorDialog = false }) { Text("Cancelar") } },
            confirmButton = {
                TextButton(enabled = valid, onClick = { onSelectCustomAccent("#$hex"); showColorDialog = false }) { Text("Aplicar") }
            }
        )
    }
}

@Composable
private fun AppearanceSection(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .65f), shape),
        shape = shape, color = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}
