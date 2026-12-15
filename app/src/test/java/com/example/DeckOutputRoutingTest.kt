package com.example

import com.example.data.local.DeckButtonEntity
import com.example.data.local.toPhoneDeckMetadata
import com.example.model.AudioOutputDevice
import com.example.model.DeckActionType
import com.example.model.DeckOutputRoute
import com.example.model.SonarRoutingDevice
import com.example.model.SonarRoutingState
import com.example.model.WindowsStateSnapshot
import com.example.model.resolveDeckOutputRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckOutputRoutingTest {
    private val realtekId = "{0.0.0.00000000}.{aaaaaaaa-1234-1234-1234-aaaaaaaaaaaa}"
    private val headsetId = "{0.0.0.00000000}.{bbbbbbbb-1234-1234-1234-bbbbbbbbbbbb}"
    private val sonarGameId = "{0.0.0.00000000}.{cccccccc-1234-1234-1234-cccccccccccc}"
    private val unknownId = "{0.0.0.00000000}.{dddddddd-1234-1234-1234-dddddddddddd}"

    private val native = listOf(
        AudioOutputDevice(realtekId, "Altavoces (Realtek(R) Audio)", isDefault = false),
        AudioOutputDevice(headsetId, "Auriculares (Black Shark Goblin X4 USB Dongle)", isDefault = false),
        AudioOutputDevice(sonarGameId, "SteelSeries Sonar - Gaming", isDefault = true)
    )
    private val devices = listOf(
        SonarRoutingDevice(realtekId, "Realtek"),
        SonarRoutingDevice(headsetId, "Black Shark")
    )
    private val routing = SonarRoutingState(devices,
        mapOf("gaming" to headsetId, "chat" to headsetId, "media" to headsetId, "aux" to headsetId),
        allowAll = true
    )
    private val snapshot = WindowsStateSnapshot(
        pcName = "Test PC",
        masterVolume = 20,
        masterMuted = false,
        mediaSessions = emptyList(),
        selectedMediaSessionId = null,
        audioOutputs = native,
        appSessions = emptyList(),
        sonarRouting = routing
    )

    @Test
    fun legacyPhysicalShortcutsForSpeakersAndHeadsetFollowSonar() {
        assertEquals(DeckOutputRoute.Sonar(realtekId),
            resolveDeckOutputRoute(DeckActionType.SWITCH_OUTPUT, realtekId.uppercase(), snapshot))
        assertEquals(DeckOutputRoute.Sonar(headsetId),
            resolveDeckOutputRoute(DeckActionType.SWITCH_OUTPUT, headsetId, snapshot))
    }

    @Test
    fun explicitWindowsChoiceNeverChangesSonarAndVirtualEndpointStillWorks() {
        assertEquals(DeckOutputRoute.Windows(realtekId),
            resolveDeckOutputRoute(DeckActionType.SWITCH_WINDOWS_OUTPUT, realtekId, snapshot))
        assertEquals(DeckOutputRoute.Windows(sonarGameId),
            resolveDeckOutputRoute(DeckActionType.SWITCH_OUTPUT, sonarGameId, snapshot))
    }

    @Test
    fun legacyWindowsShortcutStillWorksWhenSonarIsNotRunning() {
        assertEquals(DeckOutputRoute.Windows(headsetId),
            resolveDeckOutputRoute(DeckActionType.SWITCH_OUTPUT, headsetId,
                snapshot.copy(audioOutputs = native.take(2), sonarRouting = null)))
    }

    @Test
    fun neverBypassesSonarWhileRoutesAreUnavailableOrAmbiguous() {
        listOf(
            snapshot.copy(sonarRouting = null),
            snapshot.copy(sonarRouting = routing.copy(allowAll = false)),
            snapshot.copy(sonarRouting = routing.copy(devices = devices + devices.first())),
            snapshot.copy(sonarRouting = routing.copy(devices = listOf(SonarRoutingDevice(unknownId, native.first().name))))
        ).forEach {
            assertTrue(resolveDeckOutputRoute(DeckActionType.SWITCH_OUTPUT, realtekId, it)
                is DeckOutputRoute.Unavailable)
        }
    }

    @Test
    fun newOutputActionsSynchronizeAsLegacyKindWithoutLosingLocalMode() {
        val modes = listOf(DeckActionType.SWITCH_SONAR_OUTPUT, DeckActionType.SWITCH_WINDOWS_OUTPUT)
        val saved = modes.mapIndexed { i, action ->
            DeckButtonEntity(id = i + 1L, title = action.labelEs,
                iconKey = "SPEAKER", colorHex = "#102030", actionType = action.name, targetId = realtekId)
        }
        assertEquals(listOf("SWITCH_OUTPUT", "SWITCH_OUTPUT"), saved.toPhoneDeckMetadata().map { it.kind })
        assertEquals(modes.map { it.name }, saved.map { it.actionType })
    }

    @Test
    fun explicitSonarDoesNotFallBackToWindowsForOfflineOrInvalidTarget() {
        assertEquals(DeckOutputRoute.Sonar(realtekId),
            resolveDeckOutputRoute(DeckActionType.SWITCH_SONAR_OUTPUT, realtekId, snapshot))
        assertTrue(resolveDeckOutputRoute(DeckActionType.SWITCH_SONAR_OUTPUT, realtekId, snapshot.copy(sonarRouting = null))
            is DeckOutputRoute.Unavailable)
        assertTrue(resolveDeckOutputRoute(DeckActionType.SWITCH_SONAR_OUTPUT, unknownId, snapshot)
            is DeckOutputRoute.Unavailable)
    }
}

