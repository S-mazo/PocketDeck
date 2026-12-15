package com.example

import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.example.ui.components.WebDeckIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WebDeckIconsRoboTest {
    private fun svg(body: String) =
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">""" + body + "</svg>"

    @Test fun simpleIconIsRasterizedAndRestoredOffline() {
        val image = WebDeckIcons.rasterize(svg("""<path fill="currentColor" d="M2 2h20v20H2z"/>""").toByteArray())
        assertTrue((image.getPixel(32, 32) ushr 24) > 200)
        val saved = WebDeckIcons.store("mdi:test", image)
        assertEquals("mdi:test", WebDeckIcons.storedId(saved))
        assertNotNull(WebDeckIcons.storedBitmap(saved))
        assertNull(WebDeckIcons.storedBitmap("web:../test:test|ignored"))
    }

    @Test fun activeOrUnboundedSvgIsRejected() {
        val invalid = listOf(
            svg("<script/>"),
            svg("""<image href="https://example.com/a.svg"/>"""),
            svg("""<path d="M2 2 h20" fill="url(test)"/>"""),
            svg("""<path d="M2 2 H999999"/>"""),
            "<!DOCTYPE svg>" + svg("<circle/>"),
            svg("<g>".repeat(10) + "</g>".repeat(10))
        )
        invalid.forEach { source ->
            assertTrue(runCatching { WebDeckIcons.rasterize(source.toByteArray()) }.isFailure)
        }
    }
}
