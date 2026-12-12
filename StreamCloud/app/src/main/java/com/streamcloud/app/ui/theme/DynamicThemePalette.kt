package com.streamcloud.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.hct.Hct

enum class DynamicThemePaletteStyle(
    val id: String,
    val label: String,
) {
    DYNAMIC("dynamic", "Dynamic"),
    TONAL_SPOT("tonal_spot", "Tonal spot"),
    VIBRANT("vibrant", "Vibrant"),
    EXPRESSIVE("expressive", "Expressive"),
    RAINBOW("rainbow", "Rainbow"),
    FRUIT_SALAD("fruit_salad", "Fruit salad"),
    MONOCHROME("monochrome", "Monochrome"),
    NEUTRAL("neutral", "Neutral"),
    CONTENT("content", "Content"),
    ;

    companion object {
        fun fromId(id: String): DynamicThemePaletteStyle =
            entries.firstOrNull { it.id == id.trim().lowercase() } ?: DYNAMIC
    }
}

internal fun resolveMaterialPaletteStyle(
    paletteStyle: DynamicThemePaletteStyle,
    seedColor: Color,
    seedFromArtwork: Boolean,
): PaletteStyle = when (paletteStyle) {
    DynamicThemePaletteStyle.DYNAMIC -> {
        if (!seedFromArtwork) {
            PaletteStyle.TonalSpot
        } else {
            val chroma = Hct.fromInt(seedColor.toArgb()).chroma
            when {
                chroma < 24.0 -> PaletteStyle.Neutral
                chroma < 48.0 -> PaletteStyle.TonalSpot
                else -> PaletteStyle.Vibrant
            }
        }
    }
    DynamicThemePaletteStyle.TONAL_SPOT -> PaletteStyle.TonalSpot
    DynamicThemePaletteStyle.VIBRANT -> PaletteStyle.Vibrant
    DynamicThemePaletteStyle.EXPRESSIVE -> PaletteStyle.Expressive
    DynamicThemePaletteStyle.RAINBOW -> PaletteStyle.Rainbow
    DynamicThemePaletteStyle.FRUIT_SALAD -> PaletteStyle.FruitSalad
    DynamicThemePaletteStyle.MONOCHROME -> PaletteStyle.Monochrome
    DynamicThemePaletteStyle.NEUTRAL -> PaletteStyle.Neutral
    DynamicThemePaletteStyle.CONTENT -> PaletteStyle.Content
}

internal fun shouldUsePlatformDynamicPalette(
    paletteStyle: DynamicThemePaletteStyle,
    seedColor: Color,
): Boolean = resolveMaterialPaletteStyle(
    paletteStyle = paletteStyle,
    seedColor = seedColor,
    seedFromArtwork = false,
) == PaletteStyle.TonalSpot

internal fun dynamicThemeColorScheme(
    seedColor: Color,
    isDark: Boolean,
    paletteStyle: DynamicThemePaletteStyle,
    seedFromArtwork: Boolean,
): ColorScheme = dynamicColorScheme(
    seedColor = seedColor,
    isDark = isDark,
    isAmoled = false,
    style = resolveMaterialPaletteStyle(paletteStyle, seedColor, seedFromArtwork),
    contrastLevel = 0.0,
)

internal fun musicArtworkColorScheme(
    inherited: ColorScheme,
    seedColor: Color,
    isDark: Boolean,
    paletteStyle: DynamicThemePaletteStyle,
    useArtworkColors: Boolean,
): ColorScheme = if (useArtworkColors) {
    dynamicThemeColorScheme(
        seedColor = seedColor,
        isDark = isDark,
        paletteStyle = paletteStyle,
        seedFromArtwork = true,
    )
} else {
    inherited
}

internal fun ColorScheme.pureBlackDynamicTheme(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceBright = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color.Black,
    surfaceContainer = Color.Black,
    surfaceContainerHigh = Color.Black,
    surfaceContainerHighest = Color.Black,
    surfaceVariant = Color.Black,
)
