package com.nuvio.tv

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import com.nuvio.tv.music.MusicDim
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.compose.ui.graphics.toArgb
import com.nuvio.tv.core.util.AppLocale
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.music.MusicHours
import com.nuvio.tv.music.MusicPalette
import com.nuvio.tv.music.MusicScreen
import com.nuvio.tv.youtube.StreamCloudYouTubeAccount
import com.nuvio.tv.youtube.YouTubeAccountViewModel
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * StreamCloud Music's TV screen. The signed StreamCloud TV client may hand over the active YouTube account and settings.
 * The old "meetube" handoff flag remains accepted for already-installed clients.
 */
class MainActivity : ComponentActivity() {
    private val account: YouTubeAccountViewModel by viewModels()

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.withAppLocale())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GlobalPreferences.instance(applicationContext)
        val heard = hear(intent, recreateOnLocaleChange = BuildConfig.STANDALONE)
        if (!BuildConfig.STANDALONE) {
            lifecycleScope.launch {
                if (heard) account.state.first { it.checked }
                startActivity(
                    Intent().setClassName(this@MainActivity, "com.streamcloud.app.MainActivity")
                        .putExtra("com.streamcloud.app.EXTRA_NAVIGATION_ROUTE", "music")
                        .addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP,
                        ),
                )
                finish()
            }
            return
        }
        if (!heard && !account.state.value.checked) {
            account.useLast()
        }
        MusicPalette.use(this, intent.getStringExtra("theme")?.takeIf { heard })
        if (heard) MusicHours.use(this, intent.getStringExtra("clock"))
        MusicDim.use(this, intent.getStringExtra("dim")?.takeIf { heard })
        window.setBackgroundDrawable(ColorDrawable(MusicPalette.background.toArgb()))
        askNotifications()
        setContent {
            Box {
                MusicScreen(accountViewModel = account, onExit = ::leave)
                MusicDim.Watch()
                MusicDim.Veil()
            }
        }
    }

    /** (opened or come back to: the press that did it went to another app) */
    override fun onResume() {
        super.onResume()
        MusicDim.press()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        MusicDim.press()
        return super.dispatchKeyEvent(event)
    }

    /** (a touch or a pointer counts as a press: on a phone or with a TV's air mouse no key is pressed; #50) */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        MusicDim.press()
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        MusicDim.press()
        return super.dispatchGenericMotionEvent(event)
    }

    /** Accepts the current or legacy signed TV-client handoff. */
    private fun hear(intent: Intent, recreateOnLocaleChange: Boolean): Boolean {
        val caller = callingPackage ?: return false
        if ((!intent.getBooleanExtra("streamcloud", false) && !intent.getBooleanExtra("meetube", false)) ||
            packageManager.checkSignatures(caller, packageName) != PackageManager.SIGNATURE_MATCH
        ) {
            return false
        }
        val language = intent.getStringExtra("language").orEmpty()
        val other = language != AppLocale.get(this)
        AppLocale.set(this, language)
        account.use(intent.getStringExtra("token")?.takeIf { it.isNotEmpty() }?.let {
            StreamCloudYouTubeAccount(it, intent.getStringExtra("page")?.takeIf(String::isNotEmpty), intent.getStringExtra("name"), intent.getStringExtra("picture")?.takeIf(String::isNotEmpty))
        })
        // (heard once: a screen made again has the account already, and the token is not left lying in the intent)
        listOf("streamcloud", "meetube", "token").forEach(intent::removeExtra)
        if (other && recreateOnLocaleChange) window.decorView.post(::recreate)
        return true
    }

    /** The playing track's notification is what keeps music going in the background (Android 13 asks for it) */
    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    /** Return to StreamCloud when Music was opened directly from its navigation. */
    private fun leave() {
        if (isTaskRoot && !BuildConfig.STANDALONE) {
            val streamCloud = Intent().setClassName(packageName, "com.streamcloud.app.MainActivity")
                .putExtra("com.streamcloud.app.EXTRA_NAVIGATION_ROUTE", "movies")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            runCatching { startActivity(streamCloud) }
        }
        finish()
    }
}
