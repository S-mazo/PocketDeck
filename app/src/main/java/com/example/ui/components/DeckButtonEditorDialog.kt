package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.DeckButtonEntity
import com.example.data.local.ProfileEntity
import com.example.model.AllowlistedAppInfo
import com.example.model.AudioOutputDevice
import com.example.model.visibleDeckActions
import com.example.model.DeckActionType
import com.example.model.SonarRoutingDevice
import com.example.model.DeckIconKey
import com.example.ui.theme.CuratedAccentSwatches

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeckButtonEditorDialog(
    initial: DeckButtonEntity?,
    availableApps: List<AllowlistedAppInfo>,
    availableProfiles: List<ProfileEntity>,
    availableOutputs: List<AudioOutputDevice>,
    onDismiss: () -> Unit,
    onSave: (DeckButtonEntity) -> Unit,
    onDelete: ((DeckButtonEntity) -> Unit)? = null,
    availableSonarOutputs: List<SonarRoutingDevice> = emptyList()
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var subtitle by remember { mutableStateOf(initial?.subtitle ?: "") }
    var selectedAction by remember {
        mutableStateOf(
            initial?.actionType?.let { runCatching { DeckActionType.valueOf(it) }.getOrNull() }
                ?: DeckActionType.LAUNCH_APP
        )
    }
    var selectedTargetId by remember { mutableStateOf(initial?.targetId ?: availableApps.firstOrNull()?.id) }
    var selectedIcon by remember { mutableStateOf(initial?.iconKey ?: DeckIconKey.BOLT.name) }
    var showIconPicker by remember { mutableStateOf(false) }
    var showColorPicker by remember { mutableStateOf(false) }
    var selectedColorHex by remember { mutableStateOf(initial?.colorHex ?: CuratedAccentSwatches.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial == null) "Nuevo botón del Deck" else "Editar botón",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nombre del botón") },
                    placeholder = { Text("Ej. Spotify, Modo Noche") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("button_editor_title_input")
                )

                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("Etiqueta secundaria (opcional)") },
                    placeholder = { Text("Ej. Abrir app / Parlantes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Acción", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    visibleDeckActions(availableSonarOutputs.isNotEmpty(),
                        initial?.actionType == DeckActionType.SWITCH_OUTPUT.name).forEach { action ->
                        FilterChip(
                            selected = selectedAction == action,
                            onClick = {
                                if (selectedAction != action) {
                                    val previousTarget = selectedTargetId
                                    selectedAction = action
                                    selectedTargetId = when (action) {
                                        DeckActionType.LAUNCH_APP -> availableApps.firstOrNull()?.id
                                        DeckActionType.APPLY_PROFILE -> availableProfiles.firstOrNull()?.id?.toString()
                                        DeckActionType.SWITCH_OUTPUT, DeckActionType.SWITCH_WINDOWS_OUTPUT ->
                                            availableOutputs.firstOrNull { it.available && it.id.equals(previousTarget, ignoreCase = true) }?.id
                                                ?: availableOutputs.firstOrNull { it.available }?.id
                                        DeckActionType.SWITCH_SONAR_OUTPUT ->
                                            availableSonarOutputs.firstOrNull { it.id.equals(previousTarget, ignoreCase = true) }?.id
                                                ?: availableSonarOutputs.firstOrNull()?.id
                                        else -> null
                                    }
                                }
                            },
                            label = { Text(action.labelEs, style = MaterialTheme.typography.bodySmall) }
                        )
                    }
                }

                when (selectedAction) {
                    DeckActionType.LAUNCH_APP -> {
                        Text("Aplicación permitida en Windows", style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableApps.forEach { app ->
                                FilterChip(
                                    selected = selectedTargetId == app.id,
                                    onClick = {
                                        selectedTargetId = app.id
                                        if (title.isBlank()) title = app.name
                                        if (subtitle.isBlank()) subtitle = "Abrir app"
                                    },
                                    label = { Text(app.name) }
                                )
                            }
                        }
                    }

                    DeckActionType.APPLY_PROFILE -> {
                        Text("Perfil a aplicar", style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableProfiles.forEach { prof ->
                                FilterChip(
                                    selected = selectedTargetId == prof.id.toString(),
                                    onClick = {
                                        selectedTargetId = prof.id.toString()
                                        if (title.isBlank()) title = prof.name
                                    },
                                    label = { Text(prof.name) }
                                )
                            }
                        }
                    }

                    DeckActionType.SWITCH_OUTPUT, DeckActionType.SWITCH_WINDOWS_OUTPUT -> {
                        Text("Salida de audio destino", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (selectedAction == DeckActionType.SWITCH_OUTPUT && availableSonarOutputs.isNotEmpty())
                                "Este botón antiguo usa Sonar si el dispositivo coincide."
                            else "Cambia la salida predeterminada de Windows.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableOutputs.filter { it.available }.forEach { out ->
                                FilterChip(
                                    selected = selectedTargetId == out.id,
                                    onClick = {
                                        selectedTargetId = out.id
                                        if (title.isBlank()) title = out.name.take(18)
                                    },
                                    label = { Text(out.name) }
                                )
                            }
                        }
                    }

                    DeckActionType.SWITCH_SONAR_OUTPUT -> if (availableSonarOutputs.isNotEmpty()) {
                        Text("Dispositivo de Sonar", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (availableSonarOutputs.isEmpty())
                                "Conecta el PC y abre Sonar en modo clásico con sus cuatro canales activos."
                            else
                                "Cambia Gaming, Chat, Media y Aux sin cambiar la salida de Windows.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableSonarOutputs.forEach { out ->
                                FilterChip(
                                    selected = out.id.equals(selectedTargetId, ignoreCase = true),
                                    onClick = {
                                        selectedTargetId = out.id
                                        if (title.isBlank()) title = out.name.take(36)
                                    },
                                    label = { Text(out.name) }
                                )
                            }
                        }
                    }

                    else -> Unit
                }

                EditorAppearanceCard(
                    title = title.ifBlank { "Tu botón" },
                    subtitle = subtitle.ifBlank { deckIconKeyLabel(selectedIcon) },
                    iconKey = selectedIcon,
                    colorHex = selectedColorHex,
                    onChooseIcon = { showIconPicker = true },
                    onChooseColor = { showColorPicker = true },
                    iconButtonTag = "open_deck_icon_picker"
                )
                Spacer(Modifier.height(4.dp))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (initial != null && onDelete != null) {
                    TextButton(
                        onClick = { onDelete(initial) },
                        modifier = Modifier.testTag("button_editor_delete")
                    ) {
                        Text("Eliminar", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancelar")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val safeTitle = title.trim().ifBlank { selectedAction.labelEs }
                    onSave(
                        DeckButtonEntity(
                            id = initial?.id ?: 0L,
                            title = safeTitle,
                            subtitle = subtitle.trim().ifBlank { selectedAction.labelEs },
                            iconKey = selectedIcon,
                            colorHex = selectedColorHex,
                            actionType = selectedAction.name,
                            targetId = selectedTargetId,
                            position = initial?.position ?: 0
                        )
                    )
                },
                enabled = when (selectedAction) {
                    DeckActionType.SWITCH_OUTPUT, DeckActionType.SWITCH_WINDOWS_OUTPUT -> !selectedTargetId.isNullOrBlank()
                    DeckActionType.SWITCH_SONAR_OUTPUT -> availableSonarOutputs.isNotEmpty() && !selectedTargetId.isNullOrBlank()
                    else -> true
                },
                modifier = Modifier.testTag("button_editor_save")
            ) {
                Text("Guardar")
            }
        }
    )
    if (showColorPicker) {
        AccentColorPickerDialog(
            initialHex = selectedColorHex,
            onDismiss = { showColorPicker = false },
            onSelect = { selectedColorHex = it; showColorPicker = false },
            title = "Color del botón"
        )
    }
    if (showIconPicker) {
        DeckIconPicker(
            selected = selectedIcon,
            onSelect = { icon ->
                selectedIcon = icon
                showIconPicker = false
            },
            onDismiss = { showIconPicker = false }
        )
    }

}

