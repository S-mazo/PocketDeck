package com.example

import com.example.data.network.SimulatedWindowsAgentClient
import com.example.model.CommandRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioAndMediaControlTest {

    @Test
    fun playPauseNextPreviousAndSessionSwitchingWork() = runTest {
        val client = SimulatedWindowsAgentClient()
        client.connect()

        val initial = client.lastConfirmedState.value!!
        assertEquals("sess_spotify", initial.selectedMediaSessionId)
        assertEquals("playing", initial.activeMediaSession?.status)

        // Pause playback
        val pauseAck = client.sendCommand(CommandRequest("r1", "media_play_pause"))
        assertTrue(pauseAck.ok)
        assertEquals("paused", client.lastConfirmedState.value?.activeMediaSession?.status)

        // Resume playback
        val resumeAck = client.sendCommand(CommandRequest("r2", "media_play_pause"))
        assertTrue(resumeAck.ok)
        assertEquals("playing", client.lastConfirmedState.value?.activeMediaSession?.status)

        // Next track changes title
        val oldTitle = client.lastConfirmedState.value?.activeMediaSession?.title
        val nextAck = client.sendCommand(CommandRequest("r3", "media_next"))
        assertTrue(nextAck.ok)
        val newTitle = client.lastConfirmedState.value?.activeMediaSession?.title
        assertTrue(newTitle != oldTitle)

        // Switch media session to Edge
        val switchAck = client.sendCommand(
            CommandRequest("r4", "media_select_session", sessionId = "sess_edge")
        )
        assertTrue(switchAck.ok)
        assertEquals("sess_edge", client.lastConfirmedState.value?.selectedMediaSessionId)
        assertEquals("Microsoft Edge", client.lastConfirmedState.value?.activeMediaSession?.appName)
    }

    @Test
    fun masterVolumeMuteAndPerAppMixerAdjustCorrectly() = runTest {
        val client = SimulatedWindowsAgentClient()
        client.connect()

        // Clamp above 100
        val highAck = client.sendCommand(CommandRequest("v1", "volume_set_master", volumePercent = 135))
        assertTrue(highAck.ok)
        assertEquals(100, client.lastConfirmedState.value?.masterVolume)

        // Toggle mute on and off
        client.sendCommand(CommandRequest("v2", "volume_toggle_mute", muted = true))
        assertTrue(client.lastConfirmedState.value!!.masterMuted)

        client.sendCommand(CommandRequest("v3", "volume_toggle_mute", muted = false))
        assertFalse(client.lastConfirmedState.value!!.masterMuted)

        // Per-app volume update (Spotify PID 4120)
        val appAck = client.sendCommand(
            CommandRequest("v4", "volume_set_app", processId = 4120, volumePercent = 35, muted = true)
        )
        assertTrue(appAck.ok)
        val spotifySession = client.lastConfirmedState.value!!.appSessions.first { it.processId == 4120 }
        assertEquals(35, spotifySession.volumePercent)
        assertTrue(spotifySession.muted)
    }

    @Test
    fun switchingBetweenTwoOutputsConfirmsAndPreservesLastConfirmedStateOnFailure() = runTest {
        val client = SimulatedWindowsAgentClient()
        client.connect()

        assertEquals("out_speakers_realtek", client.lastConfirmedState.value?.defaultOutput?.id)

        // Switch to physical output 2 (Headphones)
        val switchAck = client.sendCommand(
            CommandRequest("o1", "audio_switch_output", outputId = "out_headphones_usb")
        )
        assertTrue(switchAck.ok)
        assertEquals("out_headphones_usb", switchAck.confirmedOutputId)
        assertEquals("out_headphones_usb", client.lastConfirmedState.value?.defaultOutput?.id)

        // Attempt switching to disconnected Bluetooth output -> must fail & preserve last confirmed output
        val failAck = client.sendCommand(
            CommandRequest("o2", "audio_switch_output", outputId = "out_bt_disconnected")
        )
        assertFalse(failAck.ok)
        assertEquals("out_headphones_usb", client.lastConfirmedState.value?.defaultOutput?.id)
        assertTrue(client.lastError.value!!.contains("desconectada"))
    }
}
