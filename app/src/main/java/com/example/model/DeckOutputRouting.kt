package com.example.model

/**
 * Legacy buttons used a Windows endpoint ID for every output. Sonar and Core Audio report the
 * same MMDevice ID for physical devices; use that identity, never a label or a device type guess.
 */
internal sealed interface DeckOutputRoute {
    data class Windows(val id: String) : DeckOutputRoute
    data class Sonar(val id: String) : DeckOutputRoute
    data class Unavailable(val message: String) : DeckOutputRoute
}

internal fun resolveDeckOutputRoute(
    action: DeckActionType,
    targetId: String?,
    snapshot: WindowsStateSnapshot?
): DeckOutputRoute {
    if (targetId.isNullOrBlank()) return DeckOutputRoute.Unavailable("Este botón no tiene una salida asignada.")
    if (snapshot == null) return DeckOutputRoute.Unavailable("Conecta PocketDeck a Windows para cambiar la salida.")

    val windowsMatches = snapshot.audioOutputs.filter { it.available && it.id.equals(targetId, ignoreCase = true) }
    val windows = windowsMatches.singleOrNull()
    val sonar = snapshot.sonarRouting
    val sonarMatches = sonar?.devices.orEmpty().filter { it.id.equals(targetId, ignoreCase = true) }

    fun windowsRoute(): DeckOutputRoute = windows?.let { DeckOutputRoute.Windows(it.id) }
        ?: DeckOutputRoute.Unavailable("Esa salida de Windows no está disponible. Revisa el destino del botón.")

    fun sonarRoute(): DeckOutputRoute {
        if (sonar?.allowAll != true) {
            return DeckOutputRoute.Unavailable(
                "Sonar no tiene disponibles los cuatro canales de salida. Abre SteelSeries GG y revisa el modo clásico."
            )
        }
        return sonarMatches.singleOrNull()?.let { DeckOutputRoute.Sonar(it.id) }
            ?: DeckOutputRoute.Unavailable("Esa salida de Sonar no está disponible. Revisa el destino del botón.")
    }

    return when (action) {
        DeckActionType.SWITCH_WINDOWS_OUTPUT -> windowsRoute()
        DeckActionType.SWITCH_SONAR_OUTPUT -> sonarRoute()
        DeckActionType.SWITCH_OUTPUT -> {
            when {
                sonarMatches.size > 1 || windowsMatches.size > 1 ->
                    DeckOutputRoute.Unavailable("La salida de este botón no se pudo identificar de forma única.")
                sonarMatches.size == 1 -> sonarRoute()
                windows == null -> windowsRoute()
                windows.name.contains("SteelSeries Sonar", ignoreCase = true) -> windowsRoute()
                sonar != null || snapshot.sonarChannels.isNotEmpty() || snapshot.audioOutputs.any {
                    it.available && it.name.contains("SteelSeries Sonar", ignoreCase = true)
                } -> DeckOutputRoute.Unavailable(
                    "No encontré esa salida en Sonar. Edita el botón para elegir una salida de Sonar o de Windows."
                )
                else -> windowsRoute()
            }
        }
        else -> DeckOutputRoute.Unavailable("Este botón no cambia la salida de audio.")
    }
}

