package com.example

import com.example.model.AudioOutputDevice
import com.example.model.ThemeSettings
import com.example.model.resolveFavoriteOutputs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FavoriteOutputsTest {
    private val chat = AudioOutputDevice("chat", "SteelSeries Sonar - Chat", false)
    private val media = AudioOutputDevice("media", "SteelSeries Sonar - Media", false)
    private val game = AudioOutputDevice("game", "SteelSeries Sonar - Gaming (SteelSeries Sonar Virtual Audio Device)", true)
    private val physical = AudioOutputDevice("headset", "Auriculares", false)

    @Test fun prefersEachSonarEndpointRegardlessOfEnumerationOrder() {
        val resolved = ThemeSettings().resolveFavoriteOutputs(listOf(physical, media, game, chat))
        assertEquals(listOf("chat", "game", "media"), resolved.map { it.output?.id })
    }

    @Test fun preservesPinnedChoicesAndDoesNotSilentlyReplaceMissingOne() {
        val resolved = ThemeSettings(favoriteOutputAId = "headset", favoriteOutputBId = "unplugged")
            .resolveFavoriteOutputs(listOf(media, game, chat, physical))
        assertEquals("headset", resolved[0].output?.id)
        assertEquals("unplugged", resolved[1].selectedId)
        assertNull(resolved[1].output)
        assertEquals("media", resolved[2].output?.id)
    }

    @Test fun automaticSlotsDoNotDuplicateEachOtherOrConsumeAnotherSlotsPreferredOutput() {
        val resolved = ThemeSettings().resolveFavoriteOutputs(listOf(game, media))
        assertEquals(listOf(null, "game", "media"), resolved.map { it.output?.id })
    }
}
