package com.streamcloud.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.streamcloud.app.data.ServiceLocator

internal val AioColors = darkColorScheme(
    primary = Salmon,
    onPrimary = TextPrimary,
    primaryContainer = SalmonDark,
    onPrimaryContainer = TextPrimary,
    secondary = Teal,
    onSecondary = Bg,
    tertiary = Rose,
    onTertiary = TextPrimary,
    background = Bg,
    onBackground = TextPrimary,
    surface = BgElevated,
    onSurface = TextPrimary,
    surfaceContainerHigh = Color(0xFF2D2019),
    surfaceVariant = BgSurface,
    onSurfaceVariant = TextSecondary,
    outline = Outline,
    outlineVariant = Outline,
    error = Color(0xFFEF4444),
    onError = TextPrimary,
)

internal fun shouldUseAlbumArtDynamicTheme(
    dynamicColorEnabled: Boolean,
    dynamicMiniPlayerThemeEnabled: Boolean,
    hasArtwork: Boolean,
): Boolean = hasArtwork && (dynamicColorEnabled || dynamicMiniPlayerThemeEnabled)

internal fun shouldUseSystemDynamicTheme(
    dynamicColorEnabled: Boolean,
    supportsDynamic: Boolean,
): Boolean = dynamicColorEnabled && supportsDynamic

@Composable
fun SelectedAppPaletteTheme(
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val sl = remember(context) { ServiceLocator.get(context) }
    val paletteId by sl.settings.colorPalette.collectAsState(initial = "modern_blue")
    val themeMode by sl.settings.theme.collectAsState(initial = "dark")
    val inheritedColors = MaterialTheme.colorScheme
    val inheritedFocusColor = LocalTvFocusColor.current
    val typography = MaterialTheme.typography
    val isSystemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        "light" -> false
        "system" -> isSystemDark
        else -> true
    }
    val normalizedPaletteId = normalizeAppColorPaletteId(paletteId)
    val paletteLight = !useDark
    val paletteColors = appColorScheme(normalizedPaletteId, light = paletteLight)
    val selectedColors = paletteColors.withNeutralPaletteSurfaces(
        light = paletteLight,
        pureBlack = themeMode == "black",
    )
    val colors = if (enabled) selectedColors else inheritedColors
    val focusColor = if (enabled) colors.primary else inheritedFocusColor

    CompositionLocalProvider(LocalTvFocusColor provides focusColor) {
        MaterialTheme(
            colorScheme = colors,
            typography = typography,
            content = content,
        )
    }
}

@Composable
fun MusicArtworkTheme(
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val sl = remember(context) { ServiceLocator.get(context) }
    val dynamicEnabled by sl.settings.dynamicColor.collectAsState(initial = false)
    val dynamicMiniTheme by sl.settings.dynamicMiniPlayerTheme.collectAsState(initial = true)
    val albumArtAccent by AlbumArtThemeBus.accent.collectAsState()
    val hasArtwork by AlbumArtThemeBus.hasArtwork.collectAsState()
    val paletteStyleId by sl.settings.dynamicThemePaletteStyle.collectAsState(initial = "dynamic")
    val themeMode by sl.settings.theme.collectAsState(initial = "dark")
    val isSystemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        "light" -> false
        "system" -> isSystemDark
        else -> true
    }
    val inheritedColors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val useArtworkColors = enabled && shouldUseAlbumArtDynamicTheme(
        dynamicColorEnabled = dynamicEnabled,
        dynamicMiniPlayerThemeEnabled = dynamicMiniTheme,
        hasArtwork = hasArtwork,
    )
    // Keep music surfaces artwork-tinted even when the app's Black mode
    // flattens the shared scheme to pure black.
    val colors = musicArtworkColorScheme(
        inherited = inheritedColors,
        seedColor = albumArtAccent,
        isDark = useDark,
        paletteStyle = DynamicThemePaletteStyle.fromId(paletteStyleId),
        useArtworkColors = useArtworkColors,
    )

    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}

private val AioTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black,
        fontSize = 38.sp, lineHeight = 46.sp, letterSpacing = (-0.5).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
        fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp, lineHeight = 26.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp, lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
        fontSize = 15.sp, lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
        fontSize = 15.sp, lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
        fontSize = 13.sp, lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp,
    ),
)

@Composable
fun StreamCloudTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val sl = remember { ServiceLocator.get(context) }
    val dynamicEnabled  by sl.settings.dynamicColor.collectAsState(initial = false)
    val dynamicMiniTheme by sl.settings.dynamicMiniPlayerTheme.collectAsState(initial = true)
    val albumArtAccent  by AlbumArtThemeBus.accent.collectAsState()
    val hasArtwork      by AlbumArtThemeBus.hasArtwork.collectAsState()
    val dynamicPaletteStyleId by sl.settings.dynamicThemePaletteStyle.collectAsState(initial = "dynamic")
    val themeMode       by sl.settings.theme.collectAsState(initial = "dark")
    val colorPaletteId  by sl.settings.colorPalette.collectAsState(initial = "modern_blue")
    val appPaletteId = normalizeAppColorPaletteId(colorPaletteId)
    // Keep Music's fallback palette independent when Black & White is selected;
    // non-music routes opt into the Appearance palette below the app root.
    val inheritedPaletteId = if (appPaletteId == "monochrome") {
        "modern_blue"
    } else {
        appPaletteId
    }
    val isSystemDark = isSystemInDarkTheme()

    // Always auto-detect — no manual override allowed.
    val formFactor = remember(context) { detectFormFactor(context) }

    val useDark = when (themeMode) {
        "light"  -> false
        "system" -> isSystemDark
        else     -> true
    }

    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val dynamicPaletteStyle = DynamicThemePaletteStyle.fromId(dynamicPaletteStyleId)
    val wallpaperSeed = remember(context, inheritedPaletteId, supportsDynamic) {
        if (supportsDynamic) {
            runCatching {
                Color(context.getColor(android.R.color.system_accent1_500))
            }.getOrDefault(legacyAppColorScheme(inheritedPaletteId, light = false).primary)
        } else {
            legacyAppColorScheme(inheritedPaletteId, light = false).primary
        }
    }






    val useAlbumArtDynamicTheme = shouldUseAlbumArtDynamicTheme(
        dynamicColorEnabled = dynamicEnabled,
        dynamicMiniPlayerThemeEnabled = dynamicMiniTheme,
        hasArtwork = hasArtwork,
    )
    val useSystemDynamicTheme = shouldUseSystemDynamicTheme(
        dynamicColorEnabled = dynamicEnabled,
        supportsDynamic = supportsDynamic,
    )

    val baseColors = when {

        // Album-art extracted palette — highest priority when dynamic theme is ON and artwork exists
        useAlbumArtDynamicTheme -> {
            val generated = dynamicThemeColorScheme(
                seedColor = albumArtAccent,
                isDark = useDark,
                paletteStyle = dynamicPaletteStyle,
                seedFromArtwork = true,
            )
            if (themeMode == "black") {
                generated.pureBlackDynamicTheme()
            } else {
                generated
            }
        }

        // Android 12+ Material You wallpaper-based dynamic colours (fallback when no artwork)
        useSystemDynamicTheme -> {
            if (shouldUsePlatformDynamicPalette(dynamicPaletteStyle, wallpaperSeed)) {
                if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                val generated = dynamicThemeColorScheme(
                    seedColor = wallpaperSeed,
                    isDark = useDark,
                    paletteStyle = dynamicPaletteStyle,
                    seedFromArtwork = false,
                )
                if (themeMode == "black") {
                    generated.pureBlackDynamicTheme()
                } else {
                    generated
                }
            }
        }

        !useDark -> legacyAppColorScheme(inheritedPaletteId, light = true)
        else -> {
            val scheme = legacyAppColorScheme(inheritedPaletteId, light = false)
            if (themeMode == "black") scheme.copy(
                background           = Color.Black,
                surface              = Color(0xFF0D0D0D),
                surfaceVariant       = Color(0xFF121212),
                surfaceContainerHigh = Color(0xFF1A1A1A),
            ) else scheme
        }
    }
    // Non-music routes use neutral surfaces; their selected palette remains
    // available for focus, borders, and highlighted controls.
    val colors = baseColors.withNeutralPaletteSurfaces(
        light = !useDark,
        pureBlack = themeMode == "black",
    )
    val tvFocusColor = legacyAppColorScheme(inheritedPaletteId, light = false).primary
    val usesLightBars = when {
        themeMode == "black" -> false
        !useDark -> true
        useAlbumArtDynamicTheme -> false
        useSystemDynamicTheme -> !useDark
        else -> false
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars     = usesLightBars
                controller.isAppearanceLightNavigationBars = usesLightBars
            }
        }
    }
    ProvideUiFormFactor(formFactor) {
        CompositionLocalProvider(LocalTvFocusColor provides tvFocusColor) {
            MaterialTheme(colorScheme = colors, typography = AioTypography, content = content)
        }
    }
}

/** Keep legacy route wrappers, but inherit the app-wide palette instead of resetting it. */
@Composable
fun StaticAppTheme(content: @Composable () -> Unit) {
    content()
}
