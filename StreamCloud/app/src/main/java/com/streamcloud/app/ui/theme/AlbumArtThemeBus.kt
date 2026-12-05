package com.streamcloud.app.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.media3.common.util.UnstableApi
import androidx.palette.graphics.Palette
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.streamcloud.app.data.util.ThumbnailCache
import com.streamcloud.app.audio.MusicController
import com.streamcloud.app.audio.PlaybackBus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
object AlbumArtThemeBus {

    val DEFAULT           = Color(0xFF7C5CFF)
    val DEFAULT_SECONDARY = Color(0xFF4A3A99)
    private val DEFAULT_MINI_BG = Color(0xFF12101E)
    private val DEFAULT_NAV_BG  = Color(0xFF1C1826)
    private val DEFAULT_BG_TINT = Color(0xFF09080F)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _accent          = MutableStateFlow(DEFAULT)
    private val _accentSecondary = MutableStateFlow(DEFAULT_SECONDARY)
    private val _hasArtwork      = MutableStateFlow(false)
    private val _miniPlayerBg    = MutableStateFlow(DEFAULT_MINI_BG)
    private val _navPillBg       = MutableStateFlow(DEFAULT_NAV_BG)
    private val _vibrant         = MutableStateFlow(DEFAULT)
    private val _bgTint          = MutableStateFlow(DEFAULT_BG_TINT)

    val accent:          StateFlow<Color>   = _accent.asStateFlow()
    val accentSecondary: StateFlow<Color>   = _accentSecondary.asStateFlow()
    val hasArtwork:      StateFlow<Boolean> = _hasArtwork.asStateFlow()
    /** Brighter artwork-derived surface for the mini-player card. */
    val miniPlayerBg:    StateFlow<Color>   = _miniPlayerBg.asStateFlow()
    /** Slightly lighter/different tint for the floating nav pill (L≈0.22). */
    val navPillBg:       StateFlow<Color>   = _navPillBg.asStateFlow()
    /** Raw vibrant accent — use for text highlights and selected-tab indicators. */
    val vibrant:         StateFlow<Color>   = _vibrant.asStateFlow()
    /** Barely-perceptible hue tint for full-screen backgrounds (L≈0.06). */
    val bgTint:          StateFlow<Color>   = _bgTint.asStateFlow()

    @Volatile private var attached = false

    fun attach(context: Context) {
        if (attached) return
        attached = true
        val app = context.applicationContext

        scope.launch {
            runCatching { PlaybackBus.ensureAttached(app) }

            PlaybackBus.nowPlayingMediaId.collectLatest artwork@{ _ ->
                val artworkUrl = withContext(Dispatchers.Main) {
                    runCatching {
                        MusicController.get(app)
                            .currentMediaItem?.mediaMetadata?.artworkUri?.toString()
                    }.getOrNull()
                }

                if (artworkUrl.isNullOrBlank()) {
                    resetToDefaults()
                    return@artwork
                }

                val result = computePalette(app, artworkUrl)
                if (result != null) {
                    _accent.value          = result.accent
                    _accentSecondary.value = result.accentSecondary
                    _miniPlayerBg.value    = result.miniPlayerBg
                    _navPillBg.value       = result.navPillBg
                    _vibrant.value         = result.vibrant
                    _bgTint.value          = result.bgTint
                    _hasArtwork.value      = true
                } else {
                    resetToDefaults()
                }
            }
        }
    }

    private fun resetToDefaults() {
        _hasArtwork.value      = false
        _accent.value          = DEFAULT
        _accentSecondary.value = DEFAULT_SECONDARY
        _miniPlayerBg.value    = DEFAULT_MINI_BG
        _navPillBg.value       = DEFAULT_NAV_BG
        _vibrant.value         = DEFAULT
        _bgTint.value          = DEFAULT_BG_TINT
    }

    private data class PaletteResult(
        val accent: Color,
        val accentSecondary: Color,
        val miniPlayerBg: Color,
        val navPillBg: Color,
        val vibrant: Color,
        val bgTint: Color,
    )

    /**
     * A real colour quantized from the artwork. Keep this separate from the
     * Android Palette classes so the selection rules remain unit-testable.
     */
    internal data class AlbumArtColorSample(
        val hue: Float,
        val saturation: Float,
        val lightness: Float,
        val population: Int,
    )

    /**
     * Choose an artwork seed using population and vibrancy rather than always
     * selecting the most saturated swatch. Warm skin-tone colors are ignored
     * unless the artwork makes them a strong, deliberate accent.
     */
    internal fun selectAlbumArtColorSample(
        samples: List<AlbumArtColorSample>,
    ): AlbumArtColorSample? {
        val usable = samples.filter {
            it.population > 0 &&
                it.lightness in 0.05f..0.95f &&
                it.saturation in 0f..1f &&
                isAllowedArtworkColor(it)
        }
        if (usable.isEmpty()) return null

        val dominant = usable.maxByOrNull { it.population } ?: return null
        val best = usable.maxByOrNull { sample ->
            val hsv = hsvForArtworkSample(sample)
            val vibrancyBonus = if (hsv[1] > 0.3f && hsv[2] > 0.3f) 1.5f else 1f
            sample.population * vibrancyBonus * (hsv[1] + hsv[2])
        } ?: return dominant
        val bestHsv = hsvForArtworkSample(best)

        return if (bestHsv[1] > 0.25f && bestHsv[2] > 0.2f && bestHsv[2] < 0.9f) {
            best
        } else {
            dominant
        }
    }

    /** Keep the artwork hue while applying a bounded vividness lift and brightness cap. */
    internal fun themeHsvForAlbumArt(sample: AlbumArtColorSample): FloatArray {
        val hsv = hsvForArtworkSample(sample)
        val isVibrant = hsv[1] > 0.25f && hsv[2] > 0.2f && hsv[2] < 0.9f
        val saturationBoost = if (isVibrant) 1.3f else 1.1f
        return floatArrayOf(
            sample.hue,
            (hsv[1] * saturationBoost).coerceAtMost(1f),
            (hsv[2] * 0.9f).coerceIn(0.4f, 0.85f),
        )
    }

    private fun isAllowedArtworkColor(sample: AlbumArtColorSample): Boolean =
        sample.hue !in 10f..37f || sample.saturation > 0.82f

    private fun hsvForArtworkSample(sample: AlbumArtColorSample): FloatArray {
        val lightness = sample.lightness
        val value = lightness + sample.saturation * minOf(lightness, 1f - lightness)
        val saturation = if (value <= 0f) {
            0f
        } else {
            (2f * (1f - lightness / value)).coerceIn(0f, 1f)
        }
        return floatArrayOf(sample.hue, saturation, value.coerceIn(0f, 1f))
    }

    private suspend fun computePalette(context: Context, url: String): PaletteResult? =
        withContext(Dispatchers.IO) palette@{
            try {
                val req = ImageRequest.Builder(context)
                    .data(url)
                    .allowHardware(false)
                    .size(200)
                    .build()
                val res = ThumbnailCache.loader(context).execute(req) as? SuccessResult
                    ?: return@palette null
                val bitmap: Bitmap = (res.drawable as? BitmapDrawable)?.bitmap
                    ?: return@palette null

                val palette = Palette.from(bitmap).maximumColorCount(8).generate()
                val primary = selectAlbumArtColorSample(
                    palette.swatches.map { swatch ->
                        val hsl = swatch.hsl
                        AlbumArtColorSample(
                            hue = hsl[0],
                            saturation = hsl[1],
                            lightness = hsl[2],
                            population = swatch.population,
                        )
                    },
                ) ?: return@palette null

                // Preserve the selected artwork hue; neutral covers stay neutral
                // while vivid covers receive only a bounded saturation lift.
                val hsv = themeHsvForAlbumArt(primary)
                val accent = Color.hsv(hsv[0], hsv[1], hsv[2])

                // ── Secondary (legacy compat) ──────────────────────────────────────
                val hslSec = FloatArray(3)
                ColorUtils.colorToHSL(accent.toArgb(), hslSec)
                hslSec[1] *= 0.65f
                hslSec[2] = (hslSec[2] - 0.28f).coerceAtLeast(0.18f)
                val secondary = Color(ColorUtils.HSLToColor(hslSec))

                // ── Miniplayer background ─────────────────────────────────────────
                // Keep the artwork hue prominent on the player surface.
                val hslMini = FloatArray(3)
                ColorUtils.colorToHSL(accent.toArgb(), hslMini)
                hslMini[1] = (hslMini[1] * 0.92f).coerceAtMost(0.92f)
                hslMini[2] = 0.52f
                val miniPlayerBg = Color(ColorUtils.HSLToColor(hslMini))

                // ── Nav-pill background ───────────────────────────────────────────
                // Same hue but distinctly darker (L≈0.22) and less saturated than
                // the mini-player — keeps navigation visually separate.
                val hslNav = FloatArray(3)
                ColorUtils.colorToHSL(accent.toArgb(), hslNav)
                hslNav[1] *= 0.32f
                hslNav[2] = 0.22f
                val navPillBg = Color(ColorUtils.HSLToColor(hslNav))

                // ── Screen background tint ────────────────────────────────────────
                // Barely perceptible — same hue, very low saturation, almost-black.
                val hslBg = FloatArray(3)
                ColorUtils.colorToHSL(accent.toArgb(), hslBg)
                hslBg[1] = 0.08f
                hslBg[2] = 0.06f
                val bgTint = Color(ColorUtils.HSLToColor(hslBg))

                PaletteResult(accent, secondary, miniPlayerBg, navPillBg, accent, bgTint)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
}
