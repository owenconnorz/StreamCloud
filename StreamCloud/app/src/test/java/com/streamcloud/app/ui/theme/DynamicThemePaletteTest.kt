package com.streamcloud.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.darkColorScheme
import com.materialkolor.PaletteStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicThemePaletteTest {
    @Test
    fun paletteStyleIdsRoundTripAndUnknownValuesUseDynamic() {
        DynamicThemePaletteStyle.entries.forEach { style ->
            assertEquals(style, DynamicThemePaletteStyle.fromId(style.id))
        }
        assertEquals(DynamicThemePaletteStyle.DYNAMIC, DynamicThemePaletteStyle.fromId("unknown"))
    }

    @Test
    fun dynamicArtworkStyleAdaptsToSeedChroma() {
        assertEquals(
            PaletteStyle.Neutral,
            resolveMaterialPaletteStyle(
                DynamicThemePaletteStyle.DYNAMIC,
                Color(0xFF777777),
                seedFromArtwork = true,
            ),
        )
        assertEquals(
            PaletteStyle.Vibrant,
            resolveMaterialPaletteStyle(
                DynamicThemePaletteStyle.DYNAMIC,
                Color(0xFFFF0000),
                seedFromArtwork = true,
            ),
        )
    }

    @Test
    fun explicitPaletteStylesMapToMaterialKolorStyles() {
        val expected = mapOf(
            DynamicThemePaletteStyle.TONAL_SPOT to PaletteStyle.TonalSpot,
            DynamicThemePaletteStyle.VIBRANT to PaletteStyle.Vibrant,
            DynamicThemePaletteStyle.EXPRESSIVE to PaletteStyle.Expressive,
            DynamicThemePaletteStyle.RAINBOW to PaletteStyle.Rainbow,
            DynamicThemePaletteStyle.FRUIT_SALAD to PaletteStyle.FruitSalad,
            DynamicThemePaletteStyle.MONOCHROME to PaletteStyle.Monochrome,
            DynamicThemePaletteStyle.NEUTRAL to PaletteStyle.Neutral,
            DynamicThemePaletteStyle.CONTENT to PaletteStyle.Content,
        )

        expected.forEach { (style, materialStyle) ->
            assertEquals(
                materialStyle,
                resolveMaterialPaletteStyle(style, Color(0xFF6750A4), seedFromArtwork = true),
            )
        }
    }

    @Test
    fun wallpaperUsesAndroidDynamicSchemeOnlyForDynamicAndTonalSpotStyles() {
        val wallpaperSeed = Color(0xFF4285F4)
        assertTrue(shouldUsePlatformDynamicPalette(DynamicThemePaletteStyle.DYNAMIC, wallpaperSeed))
        assertTrue(shouldUsePlatformDynamicPalette(DynamicThemePaletteStyle.TONAL_SPOT, wallpaperSeed))
        assertFalse(shouldUsePlatformDynamicPalette(DynamicThemePaletteStyle.VIBRANT, wallpaperSeed))
    }

    @Test
    fun generatedTextRolesMaintainReadableContrastForEveryPaletteStyle() {
        DynamicThemePaletteStyle.entries.forEach { style ->
            listOf(true, false).forEach { isDark ->
                val scheme = dynamicThemeColorScheme(
                    seedColor = Color(0xFFBA4D82),
                    isDark = isDark,
                    paletteStyle = style,
                    seedFromArtwork = true,
                )
                assertTrue("${style.label} onSurface", contrastRatio(scheme.onSurface, scheme.surface) >= 4.0)
                assertTrue(
                    "${style.label} onBackground",
                    contrastRatio(scheme.onBackground, scheme.background) >= 4.0,
                )
                assertTrue("${style.label} onPrimary", contrastRatio(scheme.onPrimary, scheme.primary) >= 4.0)
            }
        }
    }

    @Test
    fun musicArtworkThemeReplacesPureBlackSurfacesWithArtworkPalette() {
        val pureBlack = darkColorScheme(
            background = Color.Black,
            surface = Color.Black,
            surfaceVariant = Color.Black,
        )
        val themed = musicArtworkColorScheme(
            inherited = pureBlack,
            seedColor = Color(0xFF9FCB18),
            isDark = true,
            paletteStyle = DynamicThemePaletteStyle.DYNAMIC,
            useArtworkColors = true,
        )

        assertTrue(themed.background != Color.Black)
        assertTrue(themed.surface != Color.Black)
        assertTrue(contrastRatio(themed.onSurface, themed.surface) >= 4.0)
    }

    @Test
    fun musicArtworkThemeKeepsInheritedColorsWhenArtworkThemeIsDisabled() {
        val inherited = darkColorScheme(
            background = Color(0xFF171717),
            surface = Color(0xFF222222),
        )

        assertEquals(
            inherited,
            musicArtworkColorScheme(
                inherited = inherited,
                seedColor = Color(0xFF9FCB18),
                isDark = true,
                paletteStyle = DynamicThemePaletteStyle.DYNAMIC,
                useArtworkColors = false,
            ),
        )
    }

    private fun contrastRatio(first: Color, second: Color): Double {
        val lighter = maxOf(first.luminance(), second.luminance())
        val darker = minOf(first.luminance(), second.luminance())
        return (lighter + 0.05) / (darker + 0.05)
    }
}
