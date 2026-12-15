package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.model.ThemeSettings
import com.example.model.ThemePreset
import com.example.ui.theme.buildColorScheme
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [36])
class DeckAppearanceTest {
    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance()
        val y = b.luminance()
        return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
    }

    @Test fun brightAndDarkAccentsRemainLegibleAcrossThemes() {
        for (preset in ThemePreset.entries) {
            for (hex in listOf("#FFFFFF", "#000000", "#EC4899", "#FFFF00")) {
                val scheme = buildColorScheme(ThemeSettings(preset = preset, customAccentHex = hex))
                assertTrue("$preset $hex accent", contrast(scheme.primary, scheme.surface) >= 4.5f)
                assertTrue("$preset $hex label", contrast(scheme.primary, scheme.onPrimary) >= 4.5f)
            }
        }
    }

    @Test fun chosenTextToneRetainsContrastInDarkAndLightThemes() {
        ThemePreset.entries.forEach { preset ->
            com.example.model.DeckTextTone.entries.filter { it.hex != null }.forEach { tone ->
                val scheme = buildColorScheme(ThemeSettings(preset = preset, textTone = tone))
                assertTrue(contrast(scheme.onSurface, scheme.surface) >= 4.5f)
                assertTrue(contrast(scheme.onPrimary, scheme.primary) >= 4.5f)
            }
        }
    }

    @Test fun sonarLabelsAndReadoutsMaintainContrastAcrossThemes() {
        for (preset in ThemePreset.entries) {
            for (tone in com.example.model.DeckTextTone.entries) {
                val colors = buildColorScheme(ThemeSettings(preset = preset, textTone = tone))
                val backdrop = com.example.ui.components.sonarPanelBackground(colors)
                for (candidate in listOf(colors.onSurface, colors.onSurfaceVariant, Color.Black, Color.White, Color(0xFF9368FF))) {
                    val label = com.example.ui.theme.readable(candidate, backdrop)
                    assertTrue("$preset $tone: $candidate", contrast(label, backdrop) >= 4.5f)
                    if (!preset.isLight) assertNotEquals(Color.Black, label)
                }
            }
        }
    }

    @Test fun newThemesChangeMoreThanAccent() {
        val palettes = ThemePreset.entries.map { buildColorScheme(ThemeSettings(preset = it)) }
        assertTrue(palettes.size >= 9)
        assertNotEquals(palettes[0].background, palettes.last().background)
        assertNotEquals(palettes[0].surface, palettes.last().surface)
    }
}
