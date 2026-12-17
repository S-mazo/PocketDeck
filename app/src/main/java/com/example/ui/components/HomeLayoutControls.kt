package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.HomeLayoutRepository
import com.example.model.visibleHomeBlocks
import com.example.model.HomeLayouts
import com.example.model.defaultHomeOrder
import com.example.model.moveHomeBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun HomeLayoutEntry(activeName: String?, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag("home_layout_entry")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary)
            Text("Ordenar Inicio", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(
                activeName ?: "Predeterminado", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
internal fun HomeLayoutDialog(layouts: HomeLayouts, repository: HomeLayoutRepository, sonarAvailable: Boolean = false, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var selectedId by remember { mutableStateOf(layouts.active?.id) }
    var draft by remember { mutableStateOf(layouts.blocks) }
    var newName by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val chosen = layouts.saved.firstOrNull { it.id == selectedId }
    val original = chosen?.blocks ?: defaultHomeOrder
    val dirty = draft != original

    fun apply(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                operation()
                onDismiss()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                error = ex.message ?: "No se pudo guardar el diseño."
            } finally { busy = false }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy && !naming && !removing) onDismiss() },
        title = { Text("Diseño de Inicio") },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                Text("Elige un diseño o reordena los bloques con las flechas. Esto no cambia tus perfiles de audio.",
                    style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedId == null,
                        onClick = { selectedId = null; draft = defaultHomeOrder; error = null },
                        enabled = !busy,
                        label = { Text("Predeterminado") },
                        modifier = Modifier.testTag("home_layout_default")
                    )
                    layouts.saved.forEach { layout ->
                        FilterChip(
                            selected = selectedId == layout.id,
                            onClick = { selectedId = layout.id; draft = layout.blocks; error = null },
                            enabled = !busy,
                            label = { Text(layout.name) },
                            modifier = Modifier.testTag("home_layout_" + layout.id)
                        )
                    }
                }
                val visibleBlocks = visibleHomeBlocks(draft, sonarAvailable)
                visibleBlocks.forEachIndexed { index, block ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp).testTag("home_block_" + block.name),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(block.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        IconButton(
                            onClick = { draft = moveHomeBlock(draft, draft.indexOf(block), draft.indexOf(visibleBlocks[index - 1])) },
                            enabled = !busy && index > 0
                        ) { Icon(Icons.Rounded.KeyboardArrowUp, "Subir " + block.label) }
                        IconButton(
                            onClick = { draft = moveHomeBlock(draft, draft.indexOf(block), draft.indexOf(visibleBlocks[index + 1])) },
                            enabled = !busy && index < visibleBlocks.lastIndex
                        ) { Icon(Icons.Rounded.KeyboardArrowDown, "Bajar " + block.label) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { newName = ""; naming = true; error = null },
                        enabled = !busy && layouts.saved.size < 12
                    ) { Text("Guardar como…") }
                    if (chosen != null) {
                        TextButton(onClick = { removing = true; error = null }, enabled = !busy) {
                            Text("Eliminar", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") } },
        confirmButton = {
            TextButton(
                onClick = {
                    if (dirty && chosen == null) {
                        newName = ""
                        naming = true
                    } else if (dirty && chosen != null) {
                        apply { repository.save(chosen.id, chosen.name, draft) }
                    } else {
                        apply { repository.activate(selectedId) }
                    }
                },
                enabled = !busy && (!(dirty && chosen == null) || layouts.saved.size < 12),
                modifier = Modifier.testTag("home_layout_apply")
            ) { Text(if (dirty) "Guardar diseño" else "Usar diseño") }
        }
    )
    if (naming) {
        AlertDialog(
            onDismissRequest = { if (!busy) naming = false },
            title = { Text("Guardar nuevo diseño") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(36) },
                    label = { Text("Nombre del diseño") },
                    singleLine = true,
                    modifier = Modifier.testTag("home_layout_name")
                )
            },
            dismissButton = { TextButton(onClick = { naming = false }, enabled = !busy) { Text("Volver") } },
            confirmButton = {
                TextButton(
                    onClick = { naming = false; apply { repository.save(null, newName, draft) } },
                    enabled = !busy && newName.isNotBlank()
                ) { Text("Guardar") }
            }
        )
    }
    if (removing && chosen != null) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text("¿Eliminar este diseño?") },
            text = { Text("Se eliminará «" + chosen.name + "». Tus botones y perfiles de audio no cambian.") },
            dismissButton = { TextButton(onClick = { removing = false }) { Text("Cancelar") } },
            confirmButton = { TextButton(onClick = { removing = false; apply { repository.remove(chosen.id) } }) { Text("Eliminar") } }
        )
    }
}
