package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ProfileEntity
import com.example.model.AudioOutputDevice
import com.example.model.DeckIconKey
import com.example.ui.components.AccentColorPickerDialog
import com.example.ui.components.DeckButtonIcon
import com.example.ui.components.DeckIconPicker
import com.example.ui.components.EditorAppearanceCard
import com.example.ui.components.deckIconKeyLabel
import com.example.ui.components.editorColorOn
import com.example.ui.components.parseHexColor
import com.example.ui.theme.CuratedAccentSwatches
import com.example.viewmodel.PocketDeckUiState

@Composable
fun ProfilesScreen(
    uiState: PocketDeckUiState,
    onApplyProfile: (ProfileEntity) -> Unit,
    onSaveProfile: (ProfileEntity) -> Unit,
    onDeleteProfile: (ProfileEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var editingProfile by remember { mutableStateOf<ProfileEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    val outputs = uiState.windowsState?.audioOutputs.orEmpty()
    val sonarOutputs = uiState.windowsState?.sonarRouting?.devices.orEmpty()
    val sonarAvailable = uiState.windowsState?.sonarRouting?.allowAll == true

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("Perfiles", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Combina salida de audio, volumen y estado multimedia en un solo toque.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (uiState.profiles.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("Aún no tienes perfiles", style = MaterialTheme.typography.titleMedium)
                            Text("Guarda una combinación para volver a usarla con un toque.", style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { showCreateDialog = true }) { Text("Crear perfil") }
                        }
                    }
                }
            }

            items(uiState.profiles, key = { it.id }) { profile ->
                ProfileCard(
                    profile = profile,
                    isActive = uiState.activeProfileId == profile.id,
                    onApply = { onApplyProfile(profile) },
                    onEdit = { editingProfile = profile }
                )
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("create_profile_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.cd_add_item)
            )
        }
    }

    if (showCreateDialog) {
        ProfileEditorDialog(
            initial = null,
            availableOutputs = outputs,
            availableSonarOutputs = sonarOutputs,
            sonarChannels = uiState.windowsState?.sonarChannels.orEmpty(),
            sonarAvailable = sonarAvailable,
            onDismiss = { showCreateDialog = false },
            onSave = {
                onSaveProfile(it)
                showCreateDialog = false
            }
        )
    }

    editingProfile?.let { current ->
        ProfileEditorDialog(
            initial = current,
            availableOutputs = outputs,
            availableSonarOutputs = sonarOutputs,
            sonarChannels = uiState.windowsState?.sonarChannels.orEmpty(),
            sonarAvailable = sonarAvailable,
            onDismiss = { editingProfile = null },
            onSave = {
                onSaveProfile(it)
                editingProfile = null
            },
            onDelete = {
                onDeleteProfile(it)
                editingProfile = null
            }
        )
    }
}

@Composable
private fun ProfileCard(
    profile: ProfileEntity,
    isActive: Boolean,
    onApply: () -> Unit,
    onEdit: () -> Unit
) {
    val accent = parseHexColor(profile.colorHex) ?: MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) accent else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("profile_card_${profile.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent)
                ) {
                    DeckButtonIcon(
                        key = profile.iconKey,
                        contentDescription = null,
                        tint = editorColorOn(accent),
                        modifier = Modifier.size(26.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(profile.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (isActive) Text(
                        "EN USO", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (profile.description.isNotBlank()) {
                        Text(
                            text = profile.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_profile_${profile.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.cd_edit_item)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProfileSpecPill(
                    text = when {
                        profile.targetOutputName.isNullOrBlank() -> "Sin cambio de salida"
                        profile.targetOutputType == "SONAR_ALL" -> "Sonar: ${profile.targetOutputName}"
                        else -> "Windows: ${profile.targetOutputName}"
                    },
                    modifier = Modifier.weight(1f)
                )
                ProfileSpecPill(
                    text = if (profile.targetOutputType == "SONAR_ALL") {
                        val parts = listOfNotNull(
                            profile.sonarGamingVolume?.let { "G${it}" },
                            profile.sonarChatVolume?.let { "C${it}" },
                            profile.sonarMediaVolume?.let { "M${it}" },
                            profile.sonarAuxVolume?.let { "A${it}" }
                        )
                        if (parts.isEmpty()) "Sonar: sin cambios" else parts.joinToString(" ")
                    } else if (profile.muteMaster) "Silenciado" else "Vol ${profile.targetVolumePercent}%"
                )
            }

            Button(
                onClick = onApply,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = editorColorOn(accent)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("apply_profile_${profile.id}")
            ) {
                Icon(
                    imageVector = if (isActive) Icons.Rounded.Check else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isActive) "Perfil activo · Reaplicar" else "Aplicar perfil",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun ProfileSpecPill(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileEditorDialog(
    initial: ProfileEntity?,
    availableOutputs: List<AudioOutputDevice>,
    availableSonarOutputs: List<com.example.model.SonarRoutingDevice>,
    sonarChannels: List<com.example.model.SonarChannelState>,
    sonarAvailable: Boolean,
    onDismiss: () -> Unit,
    onSave: (ProfileEntity) -> Unit,
    onDelete: ((ProfileEntity) -> Unit)? = null
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var selectedOutputType by remember {
        mutableStateOf(
            if (initial?.targetOutputType == "SONAR_ALL") "SONAR_ALL" else "WINDOWS"
        )
    }
    val outputOptions = if (selectedOutputType == "SONAR_ALL") {
        availableSonarOutputs.map { it.id to it.name }
    } else {
        availableOutputs.filter { it.available }.map { it.id to it.name }
    }
    var selectedOutputId by remember {
        mutableStateOf(
            initial?.targetOutputId?.takeIf { id -> outputOptions.any { it.first == id } }
                ?: outputOptions.firstOrNull { it.second == initial?.targetOutputName }?.first
                ?: initial?.targetOutputId
        )
    }
    var selectedOutputName by remember {
        mutableStateOf(
            outputOptions.firstOrNull { it.first == selectedOutputId }?.second
                ?: initial?.targetOutputName
        )
    }
    var volume by remember { mutableFloatStateOf((initial?.targetVolumePercent ?: 50).toFloat()) }
    var muteMaster by remember { mutableStateOf(initial?.muteMaster ?: false) }
    fun sonarDefault(id: String, fallback: Int?): Float {
        return (fallback ?: sonarChannels.firstOrNull { it.channel.id == id }?.volumePercent ?: 50).toFloat()
    }
    var sonarGaming by remember { mutableFloatStateOf(sonarDefault("gaming", initial?.sonarGamingVolume)) }
    var sonarChat by remember { mutableFloatStateOf(sonarDefault("chat", initial?.sonarChatVolume)) }
    var sonarMedia by remember { mutableFloatStateOf(sonarDefault("media", initial?.sonarMediaVolume)) }
    var sonarAux by remember { mutableFloatStateOf(sonarDefault("aux", initial?.sonarAuxVolume)) }
    var mediaAction by remember { mutableStateOf(initial?.mediaAction ?: "NONE") }
    var selectedIcon by remember { mutableStateOf(initial?.iconKey ?: DeckIconKey.MUSIC.name) }
    var showIconPicker by remember { mutableStateOf(false) }
    var showColorPicker by remember { mutableStateOf(false) }
    var selectedColor by remember { mutableStateOf(initial?.colorHex ?: CuratedAccentSwatches.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial == null) "Crear perfil" else "Editar perfil",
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
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre del perfil") },
                    placeholder = { Text("Ej. Cine, Trabajo, Noche") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_name_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descripción") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                EditorAppearanceCard(
                    title = name.ifBlank { "Tu perfil" },
                    subtitle = description.ifBlank { deckIconKeyLabel(selectedIcon) },
                    iconKey = selectedIcon,
                    colorHex = selectedColor,
                    onChooseIcon = { showIconPicker = true },
                    onChooseColor = { showColorPicker = true },
                    iconButtonTag = "open_profile_icon_picker"
                )

                Text("Salida de audio", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedOutputType == "WINDOWS",
                        onClick = {
                            selectedOutputType = "WINDOWS"
                            val opts = availableOutputs.filter { it.available }.map { it.id to it.name }
                            if (opts.none { it.first == selectedOutputId }) {
                                selectedOutputId = null
                                selectedOutputName = null
                            } else {
                                selectedOutputName = opts.firstOrNull { it.first == selectedOutputId }?.second
                            }
                        },
                        label = { Text("Windows (predeterminada)") }
                    )
                    FilterChip(
                        selected = selectedOutputType == "SONAR_ALL",
                        onClick = {
                            selectedOutputType = "SONAR_ALL"
                            val opts = availableSonarOutputs.map { it.id to it.name }
                            if (opts.none { it.first == selectedOutputId }) {
                                selectedOutputId = null
                                selectedOutputName = null
                            } else {
                                selectedOutputName = opts.firstOrNull { it.first == selectedOutputId }?.second
                            }
                        },
                        label = { Text("Sonar (Gaming/Chat/Media/Aux)") }
                    )
                }
                Text(
                    if (selectedOutputType == "SONAR_ALL")
                        "Rutea los canales de Sonar al dispositivo elegido (como el botón 'Audífonos/Bafles' de Sonar), sin cambiar la salida predeterminada de Windows."
                    else
                        "Cambia la salida predeterminada de Windows (lo que usan apps sin salida fija).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (selectedOutputType == "SONAR_ALL" && !sonarAvailable) {
                    Text(
                        "Sonar no está disponible ahora (abre SteelSeries GG en modo clásico). Puedes guardar el perfil igual.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedOutputId == null,
                        onClick = {
                            selectedOutputId = null
                            selectedOutputName = null
                        },
                        label = { Text("Mantener actual") }
                    )
                    outputOptions.forEach { (id, outName) ->
                        FilterChip(
                            selected = selectedOutputId == id,
                            onClick = {
                                selectedOutputId = id
                                selectedOutputName = outName
                            },
                            label = { Text(outName.take(28)) }
                        )
                    }
                }

                if (selectedOutputType == "SONAR_ALL") {
                    Text("Volumen Sonar (Gaming / Chat / Media / Aux)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Ajusta canales de Sonar (no el volumen maestro de Windows).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    @Composable
                    fun SonarSlider(label: String, value: Float, onChange: (Float) -> Unit) {
                        Text(label + ": " + value.toInt().toString() + "%", style = MaterialTheme.typography.bodyMedium)
                        Slider(value = value, onValueChange = onChange, valueRange = 0f..100f)
                    }
                    SonarSlider("Gaming", sonarGaming) { sonarGaming = it }
                    SonarSlider("Chat", sonarChat) { sonarChat = it }
                    SonarSlider("Media", sonarMedia) { sonarMedia = it }
                    SonarSlider("Aux", sonarAux) { sonarAux = it }
                } else {
                    Text("Volumen maestro (Windows): " + volume.toInt().toString() + "%", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = volume,
                        onValueChange = { volume = it },
                        valueRange = 0f..100f
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Silenciar audio general", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = muteMaster, onCheckedChange = { muteMaster = it })
                    }
                }

                Text("Acción multimedia", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("NONE" to "Sin cambio", "PLAY" to "Reproducir", "PAUSE" to "Pausar").forEach { (key, label) ->
                        FilterChip(
                            selected = mediaAction == key,
                            onClick = { mediaAction = key },
                            label = { Text(label) }
                        )
                    }
                }


            }
        },
        dismissButton = {
            Row {
                if (initial != null && onDelete != null) {
                    TextButton(onClick = { onDelete(initial) }) {
                        Text("Eliminar", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val safeName = name.trim().ifBlank { "Perfil personalizado" }
                    onSave(
                        ProfileEntity(
                            id = initial?.id ?: 0L,
                            name = safeName,
                            description = description.trim(),
                            iconKey = selectedIcon,
                            colorHex = selectedColor,
                            targetOutputId = selectedOutputId,
                            targetOutputName = selectedOutputName,
                            targetOutputType = selectedOutputType,
                            targetVolumePercent = volume.toInt(),
                            muteMaster = muteMaster,
                            sonarGamingVolume = if (selectedOutputType == "SONAR_ALL") sonarGaming.toInt() else initial?.sonarGamingVolume,
                            sonarChatVolume = if (selectedOutputType == "SONAR_ALL") sonarChat.toInt() else initial?.sonarChatVolume,
                            sonarMediaVolume = if (selectedOutputType == "SONAR_ALL") sonarMedia.toInt() else initial?.sonarMediaVolume,
                            sonarAuxVolume = if (selectedOutputType == "SONAR_ALL") sonarAux.toInt() else initial?.sonarAuxVolume,
                            mediaAction = mediaAction,
                            sortOrder = initial?.sortOrder ?: 0
                        )
                    )
                },
                modifier = Modifier.testTag("save_profile_button")
            ) {
                Text("Guardar")
            }
        }
    )
    if (showColorPicker) {
        AccentColorPickerDialog(
            initialHex = selectedColor,
            onDismiss = { showColorPicker = false },
            onSelect = { selectedColor = it; showColorPicker = false },
            title = "Color del perfil"
        )
    }
    if (showIconPicker) {
        DeckIconPicker(
            selected = selectedIcon,
            onSelect = { selectedIcon = it; showIconPicker = false },
            onDismiss = { showIconPicker = false }
        )
    }
}



