package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.model.SonarRoutingState
import kotlinx.coroutines.launch

private val sonarOutputLabels = linkedMapOf(
    "gaming" to "Gaming", "chat" to "Chat", "media" to "Media", "aux" to "Aux"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SonarRouteCard(state: SonarRoutingState, onRoute: suspend (String, String) -> String?) {
    val scope = rememberCoroutineScope()
    val channels = sonarOutputLabels.filterKeys(state.outputs::containsKey)
    val devices = state.devices.associateBy { it.id }
    val single = state.outputs.values.toSet().singleOrNull()?.let(devices::get)?.name
    var open by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var choice by remember(state.allowAll, channels.keys) { mutableStateOf(if (state.allowAll) "all" else channels.keys.firstOrNull().orEmpty()) }
    var selected by remember(choice) { mutableStateOf<String?>(null) }
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().testTag("sonar_hardware_card")) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Headphones, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text("Salida física de Sonar", style = MaterialTheme.typography.titleMedium)
                    Text(single ?: "Audífonos, bafles y otras salidas", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (single == null) {
                channels.forEach { (id, label) ->
                    val current = state.outputs[id]?.let(devices::get)?.name ?: "No disponible"
                    Text("$label · $current", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FilledTonalButton(onClick = { open = true; result = null; selected = null },
                enabled = devices.isNotEmpty() && channels.isNotEmpty() && !busy) { Text("Cambiar salida de Sonar") }
            result?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    if (open) {
        val activeId = if (choice == "all") state.outputs.values.toSet().singleOrNull() else state.outputs[choice]
        val picked = selected ?: activeId
        AlertDialog(
            onDismissRequest = { if (!busy) open = false },
            title = { Text("Cambiar salida de Sonar") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("El audio sigue pasando por Sonar. No cambia la salida de Windows ni el micrófono.",
                        style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (if (state.allowAll) mapOf("all" to "Todos") + channels else channels).forEach { (id, label) ->
                            FilterChip(selected = choice == id, enabled = !busy, onClick = { choice = id }, label = { Text(label) })
                        }
                    }
                    LazyColumn(Modifier.heightIn(max = 230.dp)) {
                        items(state.devices, key = { it.id }) { device ->
                            Row(Modifier.fillMaxWidth().selectable(device.id == picked, enabled = !busy,
                                role = Role.RadioButton, onClick = { selected = device.id })
                                .padding(horizontal = 5.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = device.id == picked, onClick = null, enabled = !busy)
                                Column {
                                    Text(device.name, style = MaterialTheme.typography.bodyMedium)
                                    if (device.id == activeId) Text("Salida actual", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (failed && result != null) Text(result.orEmpty(), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { open = false }) { Text("Cancelar") } },
            confirmButton = {
                TextButton(enabled = !busy && picked != null && picked != activeId, onClick = {
                    val target = picked ?: return@TextButton
                    busy = true
                    result = null
                    scope.launch {
                        try {
                            val error = onRoute(choice, target)
                            failed = error != null
                            result = error ?: "Salida de Sonar actualizada."
                            if (!failed) open = false
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Aplicar") }
            }
        )
    }
}
