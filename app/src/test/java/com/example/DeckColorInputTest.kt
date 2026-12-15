package com.example

import com.example.ui.components.canonicalDeckHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeckColorInputTest {
    @Test
    fun normalizesOnlySixDigitRgbInput() {
        assertEquals("#A78BFA", canonicalDeckHex("  #a78bfa "))
        assertEquals("#000000", canonicalDeckHex("000000"))
        assertEquals("#FFFFFF", canonicalDeckHex("#ffffff"))
        listOf("", "#F0F", "##FFFFFF", "#FF001122", "#ZEF123", "1 2345").forEach {
            assertNull(canonicalDeckHex(it))
        }
    }
}
