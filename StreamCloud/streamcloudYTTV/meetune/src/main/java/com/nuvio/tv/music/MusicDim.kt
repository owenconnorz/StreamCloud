package com.nuvio.tv.music

import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

/**
 * StreamCloud's TV screen dimming (configured in the YouTube client and handed over as "minutes,percent"): a black veil
 * fades in after those minutes without a press, music playing or not, and any press lifts it at once (and goes on to do
 * what it does); a touch or a pointer's move counts as a press, as on the TV screen. Drawn over the screen and over each panel,
 * which are windows of their own.
 */
internal object MusicDim {
    private val on = mutableStateOf(false)
    private val minutes = mutableIntStateOf(1)
    private val percent = mutableIntStateOf(70)
    private var pressed = SystemClock.uptimeMillis()

    fun use(context: Context, dim: String?) {
        val store = prefs(context)
        dim?.takeIf { it.isNotEmpty() }?.let { value ->
            StreamCloudMusicPreferences.edit(context) { putString("dim", value) }
        }
        val values = (store.getString("dim", null) ?: "1,70")
            .split(',')
            .map { it.toIntOrNull() ?: 0 }
        minutes.intValue = values.getOrElse(0) { 1 }.coerceIn(0, 60)
        percent.intValue = values.getOrElse(1) { 70 }.coerceIn(0, 90)
    }

    fun set(context: Context, waitMinutes: Int, opacityPercent: Int) {
        val safeMinutes = waitMinutes.coerceIn(0, 60)
        val safePercent = opacityPercent.coerceIn(0, 90)
        StreamCloudMusicPreferences.edit(context) {
            putString("dim", "$safeMinutes,$safePercent")
        }
        minutes.intValue = safeMinutes
        percent.intValue = safePercent
        press()
    }

    fun waitMinutes(): Int = minutes.intValue

    fun opacityPercent(): Int = percent.intValue

    fun waitOptions(): List<Int> = listOf(0, 1, 5, 10)

    fun opacityOptions(): List<Int> = listOf(30, 50, 70, 90)

    private fun prefs(context: Context) = StreamCloudMusicPreferences.get(context)

    @Composable
    fun Watch() {
        val wait = minutes.intValue
        LaunchedEffect(wait) {
            while (wait > 0) {
                delay(5000)
                if (SystemClock.uptimeMillis() - pressed >= wait * 60_000L) on.value = true
            }
        }
    }

    @Composable
    fun Veil() {
        val shade = percent.intValue
        val dark = on.value
        val alpha by animateFloatAsState(if (dark) shade / 100f else 0f, tween(if (dark) 4000 else 250), label = "dim")
        Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.background(Color.Black))
    }

    fun press() {
        pressed = SystemClock.uptimeMillis()
        on.value = false
    }
}
