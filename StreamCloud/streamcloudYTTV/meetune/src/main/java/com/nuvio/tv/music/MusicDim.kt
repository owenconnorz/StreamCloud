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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

/**
 * MeeTube's screen dimming (Settings › Screen off › Dim the screen there, handed over as "minutes,percent"): a black veil
 * fades in after those minutes without a press, music playing or not, and any press lifts it at once (and goes on to do
 * what it does); a touch or a pointer's move counts as a press, as in MeeTube. Drawn over the screen and over each panel,
 * which are windows of their own.
 */
internal object MusicDim {
    private val on = mutableStateOf(false)
    private var pressed = SystemClock.uptimeMillis()

    fun use(context: Context, dim: String?) {
        dim?.takeIf { it.isNotEmpty() }?.let { prefs(context).edit().putString("dim", it).apply() }
    }

    fun press() {
        pressed = SystemClock.uptimeMillis()
        on.value = false
    }

    private fun prefs(context: Context) = context.getSharedPreferences("meetube", Context.MODE_PRIVATE)

    private fun setting(context: Context) =
        (prefs(context).getString("dim", null) ?: "1,70").split(',').map { it.toIntOrNull() ?: 0 } + listOf(0, 0)

    /** The wait; once, in the screen */
    @Composable
    fun Watch() {
        val minutes = setting(LocalContext.current)[0]
        LaunchedEffect(minutes) {
            while (minutes > 0) {
                delay(5000)
                if (SystemClock.uptimeMillis() - pressed >= minutes * 60_000L) on.value = true
            }
        }
    }

    @Composable
    fun Veil() {
        val percent = setting(LocalContext.current)[1]
        val dark = on.value
        val alpha by animateFloatAsState(if (dark) percent / 100f else 0f, tween(if (dark) 4000 else 250), label = "dim")
        Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.background(Color.Black))
    }
}
