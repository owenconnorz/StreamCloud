package com.nuvio.tv.music

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.music.bitchord.data.model.artworkAt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** StreamCloud Music's three looks, including the artwork-tinted StreamCloud theme. */
internal enum class MusicLook(
    val background: Long, val backgroundTop: Long, val surface: Long, val surfaceRaised: Long, val surfaceFocused: Long,
    val border: Long, val ink: Long, val text: Long, val textSecondary: Long, val textMuted: Long,
    val accent: Long, val accentSoft: Long, val accentTeal: Long, val accentCoral: Long, val error: Long
) {
    STREAMCLOUD(
        0xFF000000, 0xFF1A1A1A, 0xFF181818, 0xFF262626, 0xFF333333,
        0xFF303030, 0xFFFFFFFF, 0xFFF1F1F1, 0xFFB8B8B8, 0xFF909090,
        0xFFFF4E45, 0xFF262626, 0xFF3EA6FF, 0xFFFF8A80, 0xFFFF6B6B
    ),
    DARK(
        0xFF0F0F0F, 0xFF1A1A1A, 0xFF1C1C1C, 0xFF272727, 0xFF3F3F3F,
        0xFF303030, 0xFFFFFFFF, 0xFFF1F1F1, 0xFFAAAAAA, 0xFF8A8A8A,
        0xFFFF4E45, 0xFF272727, 0xFF3EA6FF, 0xFFFF8A80, 0xFFFF6B6B
    ),
    LIGHT(
        0xFFFFFFFF, 0xFFF2F2F2, 0xFFF5F5F5, 0xFFEBEBEB, 0xFFE0E0E0,
        0xFFD9D9D9, 0xFF0F0F0F, 0xFF0F0F0F, 0xFF606060, 0xFF717171,
        0xFFD90000, 0xFFEBEBEB, 0xFF065FD4, 0xFFC5221F, 0xFFC5221F
    )
}

internal object MusicPalette {
    var look by mutableStateOf(MusicLook.STREAMCLOUD)
        private set

    /** Accepts the legacy "meetube" theme value and stores its StreamCloud name. */
    fun use(context: Context, id: String?) {
        val prefs = StreamCloudMusicPreferences.get(context)
        val canonical = when (id?.lowercase()) {
            "meetube", "streamcloud" -> "streamcloud"
            "dark" -> "dark"
            "light" -> "light"
            else -> id
        }
        if (canonical != null) {
            val legacyValue = if (canonical == "streamcloud") "meetube" else canonical
            StreamCloudMusicPreferences.edit(
                context = context,
                action = { putString("theme", canonical) },
                legacyAction = { putString("theme", legacyValue) },
            )
        }
        val named = canonical ?: prefs.getString("theme", null)
        look = when (named?.lowercase()) {
            "meetube", "streamcloud" -> MusicLook.STREAMCLOUD
            "dark" -> MusicLook.DARK
            "light" -> MusicLook.LIGHT
            else -> MusicLook.STREAMCLOUD
        }
    }

    val background get() = Color(look.background)
    val backgroundTop get() = Color(look.backgroundTop)
    val surface get() = Color(look.surface)
    val surfaceRaised get() = Color(look.surfaceRaised)
    /** In the StreamCloud theme, the focused card follows its artwork colour. */
    val surfaceFocused get() = MusicTint.panel ?: Color(look.surfaceFocused)
    val border get() = Color(look.border)
    /** Focus rings and strong shapes on the page: white on a dark one, near black on a light one */
    val ink get() = Color(look.ink)
    val text get() = Color(look.text)
    val textSecondary get() = Color(look.textSecondary)
    val textMuted get() = Color(look.textMuted)
    val accent get() = Color(look.accent)
    val accentPurple get() = Color(0xFF606060)
    val accentSoft get() = Color(look.accentSoft)
    val accentTeal get() = Color(look.accentTeal)
    val accentCoral get() = Color(look.accentCoral)
    val error get() = Color(look.error)
}

/** In the StreamCloud theme, the page and focused card use a dark shade of the focused artwork. */
internal object MusicTint {
    private var picture by mutableStateOf<String?>(null)
    private var colour by mutableStateOf<Int?>(null)
    private val found = object : LinkedHashMap<String, Int>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Int>) = size > 60
    }

    val page: Color? get() = shade(1.3f, 0.8f, 0.12f, 0.16f, 0.07)
    val panel: Color? get() = shade(1.5f, 0.9f, 0.24f, 0.08f, 0.09)

    fun follow(url: String?) {
        if (!url.isNullOrBlank()) picture = url
    }

    @Composable
    fun Load() {
        val context = LocalContext.current
        val url = picture
        // (a picture that arrives after focus moved on is dropped with its effect)
        LaunchedEffect(url, MusicPalette.look) {
            if (url == null || MusicPalette.look != MusicLook.STREAMCLOUD) return@LaunchedEffect
            val known = found[url] ?: withContext(Dispatchers.Default) { colourOf(context, url) } ?: return@LaunchedEffect
            found[url] = known
            colour = known
        }
    }

    /** The picture's pixels averaged, the more colourful ones counting more */
    private suspend fun colourOf(context: Context, url: String): Int? {
        val request = ImageRequest.Builder(context).data(url.artworkAt(480)).size(32).allowHardware(false).build()
        val bitmap = SingletonImageLoader.get(context).execute(request).image?.toBitmap() ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var weight = 0.0
        for (p in pixels) {
            val pr = p shr 16 and 255
            val pg = p shr 8 and 255
            val pb = p and 255
            val w = 0.1 + (maxOf(pr, pg, pb) - minOf(pr, pg, pb)) / 255.0
            r += pr * w
            g += pg * w
            b += pb * w
            weight += w
        }
        return if (weight > 0) android.graphics.Color.rgb((r / weight).toInt(), (g / weight).toInt(), (b / weight).toInt()) else null
    }

    /** Keep the artwork tint dark enough for readable white text. */
    private fun shade(more: Float, most: Float, dark: Float, span: Float, luminance: Double): Color? {
        val from = colour?.takeIf { MusicPalette.look == MusicLook.STREAMCLOUD } ?: return null
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(from, hsl)
        hsl[2] = dark + span * minOf(1f, hsl[1] / 0.3f)
        hsl[1] = minOf(most, hsl[1] * more)
        while (hsl[2] > 0.05f && ColorUtils.calculateLuminance(ColorUtils.HSLToColor(hsl)) > luminance) hsl[2] -= 0.01f
        return Color(ColorUtils.HSLToColor(hsl))
    }
}

@Composable
internal fun MusicTintLoader() = MusicTint.Load()

/** The page takes [url]'s colour while this, or something in it, has focus; [song], its video id, is made ready to play. */
internal fun Modifier.tintOnFocus(url: String?, song: String? = null): Modifier = onFocusChanged {
    if (it.hasFocus) {
        MusicTint.follow(url)
        MusicPlayer.preload(song)
    }
}

/** The page's background with the StreamCloud artwork tint glowing from the top left. */
internal fun Modifier.musicPage(): Modifier = composed {
    val background = MusicPalette.background
    val tint by animateColorAsState(MusicTint.page ?: background, tween(200), label = "musicTint")
    background(background).drawBehind {
        if (tint == background) return@drawBehind
        val unit = size.width / 1280f
        val centre = Offset(230f * unit, 86f * unit)
        scale(1f, 828f / 1216f, centre) {
            drawCircle(
                Brush.radialGradient(
                    0f to tint, 0.22f to tint.copy(alpha = 0.82f), 0.5f to tint.copy(alpha = 0.45f),
                    0.78f to tint.copy(alpha = 0.14f), 1f to tint.copy(alpha = 0f),
                    center = centre, radius = 1216f * unit
                ),
                1216f * unit, centre
            )
        }
    }
}
