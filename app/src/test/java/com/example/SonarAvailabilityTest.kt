package com.example

import com.example.model.SonarChannel
import com.example.model.SonarChannelState
import com.example.model.SonarRoutingDevice
import com.example.model.SonarRoutingState
import com.example.model.WindowsStateSnapshot
import com.example.model.hasSonar
import com.example.model.hasSonarChannels
import com.example.model.hasSonarRouting
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SonarAvailabilityTest {
    private val windows = WindowsStateSnapshot(
        pcName = "PC", masterVolume = 25, masterMuted = false,
        mediaSessions = emptyList(), selectedMediaSessionId = null,
        audioOutputs = emptyList(), appSessions = emptyList()
    )
    private val channel = SonarChannelState(SonarChannel.GAMING, 50, false)
    private val routing = SonarRoutingState(
        listOf(SonarRoutingDevice("physical", "Speakers")), mapOf("gaming" to "physical"), true
    )

    @Test fun snapshotsChangeVisibilityWithoutRetainingPreviousState() {
        val snapshots = listOf(null, windows, windows.copy(sonarChannels = listOf(channel)),
            windows.copy(sonarRouting = routing), windows, windows.copy(sonarChannels = listOf(channel)))
        assertFalse(snapshots[0].hasSonar())
        assertFalse(snapshots[1].hasSonar())
        assertTrue(snapshots[2].hasSonarChannels())
        assertFalse(snapshots[2].hasSonarRouting())
        assertTrue(snapshots[3].hasSonarRouting())
        assertFalse(snapshots[3].hasSonarChannels())
        assertFalse(snapshots[4].hasSonar())
        assertTrue(snapshots[5].hasSonar())
    }

    @Test fun emptyRoutingDoesNotExposeControls() {
        assertFalse(windows.copy(sonarRouting = routing.copy(devices = emptyList())).hasSonarRouting())
        assertFalse(windows.copy(sonarRouting = routing.copy(outputs = emptyMap())).hasSonarRouting())
        assertFalse(windows.copy(sonarRouting = routing.copy(outputs = mapOf("unknown" to "physical"))).hasSonarRouting())
    }
}
