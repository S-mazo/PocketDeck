package com.example.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.model.DeckHeading
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.model.BackgroundStyle
import com.example.model.ThemePreset
import com.example.model.ThemeSettings
import com.example.ui.components.parseHexColor

fun buildColorScheme(settings: ThemeSettings): ColorScheme {
    val customAccent = settings.customAccentHex?.let { parseHexColor(it, fallback = null) }

    val base = when (settings.preset) {
        ThemePreset.OBSIDIAN_NEON -> darkColorScheme(
            primary = NeonCyan,
            onPrimary = Color(0xFF042029),
            primaryContainer = Color(0xFF103542),
            onPrimaryContainer = Color(0xFFCFFAFE),
            secondary = NeonCobalt,
            onSecondary = Color(0xFF062033),
            background = ObsidianBg,
            onBackground = Color(0xFFF1F5F9),
            surface = ObsidianSurface,
            onSurface = Color(0xFFF1F5F9),
            surfaceVariant = ObsidianSurfaceHigh,
            onSurfaceVariant = Color(0xFF94A3B8),
            outline = Color(0xFF283549),
            error = StatusError,
            onError = Color.White
        )

        ThemePreset.STUDIO_AMBER -> darkColorScheme(
            primary = StudioAmber,
            onPrimary = Color(0xFF271702),
            primaryContainer = Color(0xFF3B280D),
            onPrimaryContainer = Color(0xFFFEF3C7),
            secondary = StudioCoral,
            onSecondary = Color(0xFF2F0812),
            background = CharcoalBg,
            onBackground = Color(0xFFFAF5F0),
            surface = CharcoalSurface,
            onSurface = Color(0xFFFAF5F0),
            surfaceVariant = CharcoalSurfaceHigh,
            onSurfaceVariant = Color(0xFFB3A598),
            outline = Color(0xFF3D332B),
            error = StatusError,
            onError = Color.White
        )

        ThemePreset.CYBER_VIOLET -> darkColorScheme(
            primary = CyberViolet,
            onPrimary = Color(0xFF1F123A),
            primaryContainer = Color(0xFF312159),
            onPrimaryContainer = Color(0xFFEDE9FE),
            secondary = CyberMagenta,
            onSecondary = Color(0xFF34061E),
            background = CyberBg,
            onBackground = Color(0xFFF5F3FF),
            surface = CyberSurface,
            onSurface = Color(0xFFF5F3FF),
            surfaceVariant = CyberSurfaceHigh,
            onSurfaceVariant = Color(0xFFA79EC2),
            outline = Color(0xFF352C57),
            error = StatusError,
            onError = Color.White
        )

        ThemePreset.EMERALD_PRO -> darkColorScheme(
            primary = EmeraldGlow,
            onPrimary = Color(0xFF032318),
            primaryContainer = Color(0xFF11382B),
            onPrimaryContainer = Color(0xFFD1FAE5),
            secondary = MintAccent,
            onSecondary = Color(0xFF04261B),
            background = GraphiteBg,
            onBackground = Color(0xFFECFDF5),
            surface = GraphiteSurface,
            onSurface = Color(0xFFECFDF5),
            surfaceVariant = GraphiteSurfaceHigh,
            onSurfaceVariant = Color(0xFF93B8A9),
            outline = Color(0xFF234239),
            error = StatusError,
            onError = Color.White
        )

        ThemePreset.MIDNIGHT -> extraDeckScheme(false, 0xFF8EA7FA, 0xFF080B12, 0xFF111724, 0xFF1B2435)
        ThemePreset.AURORA -> extraDeckScheme(false, 0xFF7DD3FC, 0xFF090F22, 0xFF111B32, 0xFF1C2B49)
        ThemePreset.ROSEWOOD -> extraDeckScheme(false, 0xFFFDA4AF, 0xFF1A1017, 0xFF281B25, 0xFF3A2835)
        ThemePreset.PAPER -> extraDeckScheme(true, 0xFF884D27, 0xFFF7F2E8, 0xFFFFFAF2, 0xFFF0E6D6)

        ThemePreset.LIGHT_STUDIO -> lightColorScheme(
            primary = DeepCobalt,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE0F2FE),
            onPrimaryContainer = Color(0xFF0C4A6E),
            secondary = Color(0xFF6366F1),
            onSecondary = Color.White,
            background = PaperBg,
            onBackground = DeepSlateText,
            surface = PaperSurface,
            onSurface = DeepSlateText,
            surfaceVariant = PaperSurfaceHigh,
            onSurfaceVariant = Color(0xFF475569),
            outline = Color(0xFFCBD5E1),
            error = Color(0xFFDC2626),
            onError = Color.White
        )
    }

    val accented = if (customAccent != null) {
        // Keep text and icons accessible even when an arbitrary hex is picked.
        val anchor = if (settings.preset.isLight) Color.Black else Color.White
        var primary: Color = customAccent
        repeat(16) {
            if (contrast(primary, base.surface) < 4.5f) primary = lerp(primary, anchor, 0.18f)
        }
        val onAccent = if (primary.luminance() > 0.179f) Color.Black else Color.White
        base.copy(
            primary = primary,
            onPrimary = onAccent,
            primaryContainer = lerp(base.surface, primary, if (settings.preset.isLight) 0.16f else 0.22f),
            onPrimaryContainer = base.onSurface
        )
    } else {
        base
    }
    val selected = settings.textTone.hex?.let { parseHexColor(it) } ?: return accented
    return accented.copy(
        onBackground = readable(selected, accented.background),
        onSurface = readable(selected, accented.surface),
        onSurfaceVariant = readable(selected, accented.surfaceVariant),
        onPrimary = readable(selected, accented.primary),
        onPrimaryContainer = readable(selected, accented.primaryContainer),
        onSecondary = readable(selected, accented.secondary),
        onSecondaryContainer = readable(selected, accented.secondaryContainer),
    )
}

internal fun readable(preferred: Color, background: Color): Color {
    val safe = if (background.luminance() >= .179f) Color.Black else Color.White
    var current = preferred
    repeat(20) {
        if (contrast(current, background) >= 4.5f) return current
        current = lerp(current, safe, .22f)
    }
    return safe
}

private fun contrast(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

private fun extraDeckScheme(light: Boolean, p: Long, bg: Long, sf: Long, sv: Long): ColorScheme {
    val accent = Color(p)
    val surface = Color(sf)
    val body = if (light) Color(0xFF271D15) else Color(0xFFF4F6FC)
    val muted = if (light) Color(0xFF67584A) else Color(0xFFAFBBD0)
    val base = if (light) lightColorScheme() else darkColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = if (light) Color.White else Color(0xFF0B1120),
        secondary = accent,
        secondaryContainer = lerp(surface, accent, 0.18f),
        onSecondaryContainer = body,
        primaryContainer = lerp(surface, accent, 0.22f),
        onPrimaryContainer = body,
        background = Color(bg),
        onBackground = body,
        surface = surface,
        onSurface = body,
        surfaceVariant = Color(sv),
        onSurfaceVariant = muted,
        outline = lerp(surface, muted, 0.38f)
    )
}

private val LocalHeadingColors = staticCompositionLocalOf<Map<DeckHeading, String>> { emptyMap() }

@Composable
fun deckHeadingColor(heading: DeckHeading, onCard: Boolean = false, background: Color? = null): Color {
    val colors = MaterialTheme.colorScheme
    val hex = LocalHeadingColors.current[heading]
    val preferred = remember(hex) { hex?.let { parseHexColor(it, fallback = null) } }
    val backdrop = background ?: if (onCard) colors.surface else colors.background
    return readable(preferred ?: if (onCard) colors.onSurface else colors.onBackground, backdrop)
}

@Composable
fun PocketDeckTheme(
    settings: ThemeSettings = ThemeSettings(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = remember(settings.preset, settings.customAccentHex, settings.textTone) {
            buildColorScheme(settings)
        },
        typography = PocketDeckTypography
    ) {
        CompositionLocalProvider(
            LocalHeadingColors provides settings.headingColors,
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            content = content
        )
    }
}

@Composable
fun DeckCanvasBackground(
    settings: ThemeSettings,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        when (settings.backgroundStyle) {
            BackgroundStyle.RADIAL_GLOW -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                colors.primary.copy(alpha = if (settings.preset.isLight) 0.14f else 0.18f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.85f, size.height * 0.08f),
                            radius = size.maxDimension * 0.65f
                        )
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                colors.secondary.copy(alpha = if (settings.preset.isLight) 0.08f else 0.10f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.12f, size.height * 0.85f),
                            radius = size.maxDimension * 0.55f
                        )
                    )
                }
            }

            BackgroundStyle.TACTILE_GRID -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 56f
                    val dotColor = colors.onBackground.copy(alpha = if (settings.preset.isLight) 0.08f else 0.07f)
                    var x = step / 2f
                    while (x < size.width) {
                        var y = step / 2f
                        while (y < size.height) {
                            drawCircle(color = dotColor, radius = 2.2f, center = Offset(x, y))
                            y += step
                        }
                        x += step
                    }
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                colors.primary.copy(alpha = 0.09f),
                                Color.Transparent
                            )
                        )
                    )
                }
            }

            BackgroundStyle.STUDIO_ART -> {
                Image(
                    painter = painterResource(id = R.drawable.img_deck_studio_bg_1796685470192),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = if (settings.preset.isLight) 0.15f else 0.68f,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            colors.background.copy(
                                alpha = if (settings.preset.isLight) 0.84f else 0.45f
                            )
                        )
                )
            }

            BackgroundStyle.MATTE_SOLID -> Unit
        }
        content()
    }
}
