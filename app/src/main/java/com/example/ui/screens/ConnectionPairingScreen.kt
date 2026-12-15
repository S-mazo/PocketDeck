package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ConnectionState
import com.example.ui.components.QrCameraScannerCard
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSimulated
import com.example.ui.theme.StatusWarning
import com.example.viewmodel.PocketDeckUiState

@Composable
fun ConnectionPairingScreen(
    uiState: PocketDeckUiState,
    onPairFromQr: (String) -> Unit,
    onReconnectPc: () -> Unit,
    onForgetPc: () -> Unit,
    onEnablePreviewMode: () -> Unit,
    onSimulateWindowsUpdate: () -> Unit,
    onToggleSimulateOutputFailure: () -> Unit,
    modifier: Modifier = Modifier
) {
    var manualQrInput by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }

    var showCertificate by remember { mutableStateOf(false) }
    val pairedPc = uiState.pairedPc
    val capabilities = uiState.windowsState?.capabilities

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Tu PC", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "El mando se conecta directamente a tu PC en la misma red Wi-Fi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Current PC / Paired Credential Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Computer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pairedPc?.pcName ?: "Ningún PC emparejado",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (pairedPc != null) "${pairedPc.host}:${pairedPc.port}"
                                    else "Escanea el QR del agente de Windows 10 en la bandeja del sistema",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (pairedPc != null) {
                            ConnectionBadge(uiState.connectionState, Modifier.fillMaxWidth())
                            TextButton(onClick = { showCertificate = !showCertificate }) {
                                Text(if (showCertificate) "Ocultar certificado" else "Ver certificado TLS")
                            }
                            if (showCertificate) {
                                Text("Huella SHA-256 · ${pairedPc.certFingerprintSha256}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onReconnectPc,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("reconnect_pc_button")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reconectar")
                                }
                                OutlinedButton(
                                    onClick = onForgetPc,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("forget_pc_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteForever,
                                        contentDescription = null,
                                        tint = StatusError,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Olvidar PC")
                                }
                            }
                        }

                        if (!uiState.isSimulatedMode) {
                            FilledTonalButton(
                                onClick = onEnablePreviewMode,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Cambiar a modo vista previa simulada")
                            }
                        }
                    }
                }
            }

            // QR Pairing Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Emparejar mediante código QR de un solo uso", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "En Windows 10 haz clic derecho en el icono de PocketDeck en la bandeja del sistema y elige «Mostrar código QR de emparejamiento».",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Button(
                            onClick = { showScanner = !showScanner },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("toggle_qr_scanner_button")
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (showScanner) "Ocultar escáner QR" else "Escanear QR con la cámara")
                        }

                        if (showScanner) {
                            QrCameraScannerCard(
                                onQrDetected = { qrText ->
                                    showScanner = false
                                    onPairFromQr(qrText)
                                }
                            )
                        }

                        OutlinedTextField(
                            value = manualQrInput,
                            onValueChange = { manualQrInput = it },
                            label = { Text("O pega el enlace / JSON de emparejamiento") },
                            placeholder = { Text("pocketdeck://pair?host=192.168.1.25&port=8443&code=…&fp=…") },
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_qr_input")
                        )

                        FilledTonalButton(
                            onClick = { onPairFromQr(manualQrInput) },
                            enabled = manualQrInput.isNotBlank() && !uiState.isPairingInProgress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pair_manual_button")
                        ) {
                            if (uiState.isPairingInProgress) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Verificando identidad TLS…")
                            } else {
                                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Verificar y emparejar PC")
                            }
                        }
                    }
                }
            }

            // Windows 10 Capabilities Card
            if (capabilities != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Compatibilidad Windows 10", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Compilación detectada: Windows 10 ${capabilities.windowsDisplayVersion} (Build ${capabilities.windowsBuild})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            CapabilityRow("Core Audio (Volumen y Mute · Build 10240+)", capabilities.coreAudioAvailable)
                            CapabilityRow("Sesiones multimedia GSMTC (Build 17763+)", capabilities.mediaControlsAvailable)
                            CapabilityRow("Cambio de salida predeterminada (IPolicyConfig)", capabilities.outputSwitchingAvailable)
                            CapabilityRow("Mezclador por aplicación (IAudioSessionManager2)", capabilities.perAppMixerAvailable)

                            capabilities.warnings.forEach { warn ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = StatusWarning,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = warn,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Preview Simulator Diagnostics (clearly marked)
            if (uiState.isSimulatedMode || uiState.connectionState == ConnectionState.SIMULATED_PREVIEW) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = StatusSimulated.copy(alpha = 0.08f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, StatusSimulated.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Herramientas del modo vista previa",
                                style = MaterialTheme.typography.titleMedium,
                                color = StatusSimulated
                            )
                            Text(
                                text = "Prueba cómo reacciona la interfaz ante cambios hechos directamente en Windows o si se desconecta una salida de audio.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onSimulateWindowsUpdate,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("simulate_external_windows_change_button")
                            ) {
                                Text("Simular cambio de volumen hecho en Windows")
                            }
                            OutlinedButton(
                                onClick = onToggleSimulateOutputFailure,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("simulate_output_failure_button")
                            ) {
                                Text("Alternar error de salida desconectada")
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun CapabilityRow(label: String, available: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (available) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (available) StatusConnected else StatusWarning,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
