package com.example

import com.example.model.DeckIconKey
import com.example.ui.components.deckIconForKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckIconCatalogTest {
    @Test
    fun everyCatalogEntryResolvesToADistinctVector() {
        val keys = DeckIconKey.entries
        assertEquals(56, keys.size)
        assertEquals(keys.size, keys.map { deckIconForKey(it.name).name }.toSet().size)
        assertTrue(keys.all { it.labelEs.isNotBlank() })
    }

    @Test
    fun existingSavedIconKeysAndFallbackStillResolve() {
        assertEquals("Rounded.MusicNote", deckIconForKey("music").name)
        assertEquals("Rounded.Bolt", deckIconForKey("unknown").name)
    }
}
