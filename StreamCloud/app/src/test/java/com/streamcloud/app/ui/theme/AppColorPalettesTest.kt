package com.streamcloud.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.darkColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class AppColorPalettesTest {

    @Test
    fun palettesMatchTheReferenceSwatches() {
        val expected = mapOf(
            "modern_blue" to listOf(
                Color(0xFF0D0D0F), Color(0xFF17191D), Color(0xFF292B2F),
                Color.White, Color(0xFF13A9D8), Color(0xFF62D5F2),
            ),
            "purple_aurora" to listOf(
                Color(0xFF0D0D0F), Color(0xFF17191D), Color(0xFF292B2F),
                Color.White, Color(0xFFA855F7), Color(0xFFA855F7),
            ),
            "sunset_orange" to listOf(
                Color(0xFF0D0D0F), Color(0xFF17191D), Color(0xFF292B2F),
                Color.White, Color(0xFFFDBA74), Color(0xFFFDBA74),
            ),
            "forest_green" to listOf(
                Color(0xFF0D0D0F), Color(0xFF17191D), Color(0xFF292B2F),
                Color.White, Color(0xFF86EFAC), Color(0xFF86EFAC),
            ),
            "light_clean" to listOf(
                Color(0xFF0D0D0F), Color(0xFF17191D), Color(0xFF292B2F),
                Color.White, Color(0xFF3B82F6), Color(0xFF3B82F6),
            ),
            "monochrome" to listOf(
                Color(0xFF0D0D0F), Color(0xFF17191D), Color(0xFF292B2F),
                Color.White, Color(0xFFF2F2F2), Color(0xFFC5C6C8),
            ),
        )

        assertEquals(expected.keys, AllAppColorPalettes.map { it.id }.toSet())
        expected.forEach { (id, swatches) ->
            assertEquals(swatches, palettes[id]?.swatches)
        }
    }

    @Test
    fun darkSchemesKeepNeutralSurfacesAndUsePaletteColorsForAccents() {
        AllAppColorPalettes.forEach { palette ->
            val scheme = appColorScheme(palette.id, light = false)
            assertEquals(Color(0xFF0D0D0F), scheme.background)
            assertEquals(Color(0xFF17191D), scheme.surface)
            assertEquals(Color(0xFF23252A), scheme.surfaceVariant)
            assertEquals(palette.primary, scheme.primary)
            assertEquals(palette.secondary, scheme.secondary)
            assertEquals(Color.White, scheme.onSurface)
            assertEquals(Color(0xFFB3B3B3), scheme.onSurfaceVariant)
        }
    }

    @Test
    fun legacyScreensKeepTheirExistingPaletteColors() {
        val sunset = legacyAppColorScheme("sunset_orange", light = false)
        assertEquals(Color(0xFF23252A), sunset.surfaceVariant)
        assertEquals(Color(0xFFF97316), sunset.primary)
        assertEquals(Color.White, sunset.onSurface)

        val forest = legacyAppColorScheme("forest_green", light = false)
        assertEquals(Color(0xFF23252A), forest.surfaceVariant)
        assertEquals(Color(0xFF2DD4BF), forest.primary)
        assertEquals(Color.White, forest.onSurface)
    }

    @Test
    fun legacyPalettePreferencesMapToTheNewSchemes() {
        assertEquals("modern_blue", normalizeAppColorPaletteId("ocean"))
        assertEquals("purple_aurora", normalizeAppColorPaletteId("violet"))
        assertEquals("sunset_orange", normalizeAppColorPaletteId("sunset"))
        assertEquals("forest_green", normalizeAppColorPaletteId("emerald"))
        assertEquals("monochrome", normalizeAppColorPaletteId("black-and-white"))
    }

    @Test
    fun lightPaletteSurfacesStayNeutralAndKeepTheBlueAccent() {
        val scheme = appColorScheme("light_clean", light = true)

        assertNotNull(scheme)
        assertEquals(Color(0xFFF4F5F7), scheme.background)
        assertEquals(Color.White, scheme.surface)
        assertEquals(Color(0xFFE6E8EB), scheme.surfaceVariant)
        assertEquals(Color(0xFF3B82F6), scheme.primary)
    }

    @Test
    fun monochromeKeepsNeutralContrastInLightMode() {
        val scheme = appColorScheme("monochrome", light = true)

        assertEquals(Color(0xFFF4F5F7), scheme.background)
        assertEquals(Color(0xFFE6E8EB), scheme.surfaceVariant)
        assertEquals(Color(0xFF151515), scheme.primary)
        assertEquals(Color.White, scheme.onPrimary)
    }

    @Test
    fun dynamicSchemesKeepTheirAccentsButUseNeutralSurfaces() {
        val dynamic = darkColorScheme(
            primary = Color(0xFF7D5CFF),
            background = Color(0xFF211B30),
            surface = Color(0xFF2C243C),
            surfaceVariant = Color(0xFF40364F),
        )

        val normalized = dynamic.withNeutralPaletteSurfaces(light = false)

        assertEquals(Color(0xFF7D5CFF), normalized.primary)
        assertEquals(Color(0xFF0D0D0F), normalized.background)
        assertEquals(Color(0xFF17191D), normalized.surface)
        assertEquals(Color(0xFF23252A), normalized.surfaceVariant)
    }

    @Test
    fun blackModeFlattensEverySurfaceWithoutChangingTheAccent() {
        val scheme = appColorScheme("forest_green", light = false)
            .withNeutralPaletteSurfaces(light = false, pureBlack = true)

        assertEquals(Color(0xFF86EFAC), scheme.primary)
        assertEquals(Color.Black, scheme.background)
        assertEquals(Color.Black, scheme.surface)
        assertEquals(Color.Black, scheme.surfaceContainerHigh)
        assertEquals(Color.Black, scheme.surfaceVariant)
    }
}
