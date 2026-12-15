package com.example

import com.example.data.network.validDeckGifHeader
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowsPadIconTest {
    private fun header(width: Int, height: Int) =
        "GIF89a".toByteArray() + byteArrayOf(
            width.toByte(), (width shr 8).toByte(),
            height.toByte(), (height shr 8).toByte(), 0, 0, 0
        )

    @Test fun acceptsBoundedGifDimensions() {
        assertTrue(validDeckGifHeader(header(128, 128)))
        assertTrue(validDeckGifHeader(header(256, 256)))
    }

    @Test fun rejectsZeroAndOversizedDimensions() {
        assertFalse(validDeckGifHeader(header(0, 128)))
        assertFalse(validDeckGifHeader(header(128, 257)))
    }

    @Test fun rejectsWrongSignatureAndOversizedPayload() {
        assertFalse(validDeckGifHeader(ByteArray(13)))
        assertFalse(validDeckGifHeader(header(1, 1) + ByteArray(1024 * 1024)))
    }
}
