package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DeckIconKey
import kotlinx.coroutines.delay
import java.text.Normalizer

private fun normalizedIconSearch(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .trim()
        .lowercase()

@Composable
internal fun DeckIconPicker(
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var online by remember { mutableStateOf(false) }
    var localQuery by remember { mutableStateOf("") }
    var remoteQuery by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(0) }
    var remote by remember { mutableStateOf<List<String>?>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val local = remember(localQuery) {
        val search = normalizedIconSearch(localQuery)
        DeckIconKey.entries.filter {
            normalizedIconSearch(it.labelEs + " " + it.name.replace('_', ' ')).contains(search)
        }
    }
    LaunchedEffect(online, remoteQuery, page) {
        remote = emptyList()
        searching = false
        if (online && remoteQuery.trim().length >= 2) {
            searching = true
            delay(400)
            remote = WebDeckIcons.search(remoteQuery, page * 32)
            searching = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Elegir icono") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !online, onClick = { online = false }, label = { Text("Incluidos") })
                    FilterChip(selected = online, onClick = { online = true }, label = { Text("Iconos web") })
                }
                OutlinedTextField(
                    value = if (online) remoteQuery else localQuery,
                    onValueChange = {
                        if (online) { remoteQuery = it.take(56); page = 0 } else localQuery = it.take(56)
                    },
                    label = { Text(if (online) "Buscar en Iconify" else "Buscar iconos") },
                    placeholder = { if (online) Text("Ej. music, headset, cat") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("deck_icon_search")
                )
                if (online) {
                    Text(
                        "La búsqueda envía solo el término a Iconify. El icono guardado queda disponible sin internet.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    when {
                        remoteQuery.trim().length < 2 -> Text("Escribe al menos dos caracteres.")
                        searching -> Text("Buscando…")
                        remote == null -> Text("No se pudo consultar Iconify. Puedes usar los iconos incluidos.")
                        remote.isNullOrEmpty() -> Text("No se encontraron iconos.")
                        else -> {
                            LazyVerticalGrid(GridCells.Adaptive(65.dp), Modifier.heightIn(max = 200.dp)) {
                                items(remote.orEmpty(), key = { it }) { id ->
                                    val bitmap by produceState<Bitmap?>(null, id) { value = WebDeckIcons.load(id) }
                                    val preview = bitmap
                                    TextButton(
                                        onClick = { preview?.let { WebDeckIcons.store(id, it) }?.let(onSelect) },
                                        enabled = preview != null,
                                        modifier = Modifier.testTag("deck_web_icon_" + id)
                                    ) {
                                        Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                                            if (preview != null) {
                                                Image(
                                                    bitmap = remember(preview) { preview.asImageBitmap() },
                                                    contentDescription = id,
                                                    modifier = Modifier.size(25.dp),
                                                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary)
                                                )
                                            } else {
                                                Icon(deckIconForKey(null), null, Modifier.size(25.dp))
                                            }
                                            Text(id.substringAfter(':'), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (page > 0 || remote?.size == 32) {
                        Row {
                            TextButton(onClick = { page-- }, enabled = !searching && page > 0) { Text("Anterior") }
                            TextButton(onClick = { page++ }, enabled = !searching && remote?.size == 32 && page < 4) { Text("Más") }
                        }
                    }
                } else if (local.isEmpty()) {
                    Text("No hay iconos con ese nombre")
                } else {
                    LazyVerticalGrid(GridCells.Adaptive(76.dp), Modifier.heightIn(max = 232.dp)) {
                        items(local, key = { it.name }) { icon ->
                            FilterChip(
                                selected = icon.name == selected,
                                onClick = { onSelect(icon.name) },
                                label = { Text(icon.labelEs, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(deckIconForKey(icon.name), null, Modifier.size(16.dp)) },
                                modifier = Modifier.testTag("deck_icon_" + icon.name)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Volver") } }
    )
}
