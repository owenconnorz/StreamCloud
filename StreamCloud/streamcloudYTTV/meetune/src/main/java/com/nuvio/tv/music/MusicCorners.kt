package com.nuvio.tv.music

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The ring MeeTube's own logo has when it is focused (its src/youtube/ui/theme.ts) */
private val RING = Brush.sweepGradient(
    listOf(Color(0xFF4285F4), Color(0xFFEA4335), Color(0xFFFBBC05), Color(0xFF34A853), Color(0xFF4285F4))
)

/** The top left corner as MeeTube's: the account's picture (signed out: MeeTune's logo), its ring turning for 2 seconds at
 * OK, and the menu that opens: the account, Settings and the way back to MeeTube */
@Composable
internal fun MusicBrand(
    name: String?,
    picture: String?,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val turn = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(modifier) {
        Row(
            Modifier
                .onFocusChanged { focused = it.isFocused }
                .clickable(interactionSource = null, indication = null) {
                    open = true
                    scope.launch {
                        turn.snapTo(0f)
                        turn.animateTo(720f, tween(2000, easing = LinearEasing))
                    }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .drawBehind {
                        if (focused || open || turn.isRunning) {
                            val width = 3.dp.toPx()
                            rotate(turn.value) { drawCircle(RING, (size.minDimension - width) / 2, style = Stroke(width)) }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (picture != null) {
                    AsyncImage(picture, name, Modifier.size(36.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                } else {
                    Image(painterResource(R.drawable.ic_meetune), null, Modifier.size(28.dp))
                }
            }
            Text(
                "MeeTune", Modifier.padding(start = 7.dp), MusicPalette.text,
                fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp, maxLines = 1
            )
        }
        if (open) {
            Popup(
                offset = with(LocalDensity.current) { IntOffset(0, 52.dp.roundToPx()) },
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true)
            ) {
                MusicTextTheme {
                    BrandMenu(
                        listOfNotNull(
                            (name ?: stringResource(R.string.music_account_sign_in).takeIf { BuildConfig.STANDALONE })?.let { it to onOpenAccount },
                            stringResource(R.string.music_sidebar_settings) to onOpenSettings,
                            ("MeeTube" to onExit).takeUnless { BuildConfig.STANDALONE }
                        )
                    ) { open = false }
                }
            }
        }
    }
}

@Composable
private fun BrandMenu(entries: List<Pair<String, () -> Unit>>, onDone: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .width(190.dp)
            .clip(shape)
            .background(MusicPalette.surfaceRaised)
            .border(1.dp, MusicPalette.ink.copy(alpha = 0.12f), shape)
            .padding(6.dp)
    ) {
        entries.forEachIndexed { at, (label, action) ->
            var focused by remember { mutableStateOf(false) }
            Text(
                label,
                Modifier
                    .fillMaxWidth()
                    .then(if (at == 0) Modifier.focusRequester(first) else Modifier)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (focused) MusicPalette.ink else Color.Transparent)
                    .onFocusChanged { focused = it.isFocused }
                    .clickable(interactionSource = null, indication = null) {
                        onDone()
                        action()
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                if (focused) MusicPalette.background else MusicPalette.text,
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Whether the clock counts 12 hours or 24, as MeeTube last said; the device's own way until it has */
internal object MusicHours {
    fun use(context: Context, hours: String?) = prefs(context).edit().putString("clock", hours).apply()

    fun twelve(context: Context): Boolean = when (prefs(context).getString("clock", null)) {
        "12" -> true
        "24" -> false
        else -> !DateFormat.is24HourFormat(context)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("meetube", Context.MODE_PRIVATE)
}

/** The fill and edge of the top line's pills, as MeeTube's: glass in its own look, plain in YouTube's two */
internal fun Modifier.musicPill(): Modifier {
    val glass = MusicPalette.look == MusicLook.MEETUBE
    val ink = MusicPalette.ink
    val shape = RoundedCornerShape(50)
    val fill = if (glass) {
        Brush.verticalGradient(0f to ink.copy(alpha = 0.3f), 0.5f to ink.copy(alpha = 0.12f), 1f to ink.copy(alpha = 0.19f))
    } else {
        SolidColor(MusicPalette.surface)
    }
    return clip(shape).background(fill).border(1.dp, ink.copy(alpha = if (glass) 0.28f else 0.1f), shape)
}

/** The time with the day under it, as MeeTube's Date clock */
@Composable
internal fun MusicClock() {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    val time = remember(locale) { SimpleDateFormat(if (MusicHours.twelve(context)) "h:mm a" else "HH:mm", locale) }
    // ("Sat Dec 19", without English's comma, as MeeTube writes it)
    val day = remember(locale) {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEMMMd").let { if (locale.language == "en") it.replace(",", "") else it }, locale)
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = System.currentTimeMillis()
        }
    }
    Column(
        Modifier
            .height(40.dp)
            .musicPill()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(time.format(Date(now)), color = MusicPalette.text, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(day.format(Date(now)), color = MusicPalette.text.copy(alpha = 0.8f), fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1)
    }
}
