package com.streamcloud.app

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.PermissionChecker
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.streamcloud.app.ui.StreamCloudApp
import com.streamcloud.app.ui.StartupSplashScreen
import com.streamcloud.app.ui.theme.StreamCloudTheme
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.detectFormFactor
import com.streamcloud.app.ui.StreamCloudMusicLaunchRequest
import com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicActivity
import java.io.File
import kotlinx.coroutines.delay

class MainActivity : AppCompatActivity() {

    private var pendingNavigationRoute by mutableStateOf<String?>(null)
    private var pendingMusicLaunchRequest by mutableStateOf<StreamCloudMusicLaunchRequest?>(null)

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {  }


    override fun onCreate(savedInstanceState: Bundle?) {

        setTheme(R.style.Theme_StreamCloud)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        showPreviousCrashIfAny()
        pendingNavigationRoute = navigationRouteRequest(intent)
        pendingMusicLaunchRequest = musicLaunchRequest(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PermissionChecker.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            StreamCloudTheme {
                var appReady by remember { mutableStateOf(false) }
                var splashVisible by remember { mutableStateOf(true) }

                LaunchedEffect(appReady) {
                    if (appReady) {
                        delay(650)
                        splashVisible = false
                    }
                }
                LaunchedEffect(Unit) {
                    delay(12_000)
                    splashVisible = false
                }

                Box(Modifier.fillMaxSize()) {
                    StreamCloudApp(
                        onStartupContentReady = { appReady = true },
                        navigationRouteRequest = pendingNavigationRoute,
                        musicLaunchRequest = pendingMusicLaunchRequest,
                        onNavigationRouteRequestConsumed = { route ->
                            if (pendingNavigationRoute == route) {
                                pendingNavigationRoute = null
                            }
                        },
                        onMusicLaunchRequestConsumed = { request ->
                            if (pendingMusicLaunchRequest == request) {
                                pendingMusicLaunchRequest = null
                            }
                        },
                    )
                    AnimatedVisibility(
                        visible = splashVisible,
                        modifier = Modifier.fillMaxSize(),
                        enter = fadeIn(tween(durationMillis = 120)),
                        exit = fadeOut(tween(durationMillis = 320)),
                    ) {
                        StartupSplashScreen()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        navigationRouteRequest(intent)?.let {
            pendingNavigationRoute = it
        }
        pendingMusicLaunchRequest = musicLaunchRequest(intent)
    }

    private fun navigationRouteRequest(incoming: Intent?): String? =
        incoming?.getStringExtra(EXTRA_NAVIGATION_ROUTE)
            ?.takeIf { it in setOf("music", "movies", "library", "youtube") }

    private fun musicLaunchRequest(incoming: Intent?): StreamCloudMusicLaunchRequest? {
        incoming ?: return null
        val videoId = incoming.getStringExtra(StreamCloudMusicActivity.EXTRA_MUSIC_VIDEO_ID)
            ?.takeIf(String::isNotBlank)
        val browseId = incoming.getStringExtra(StreamCloudMusicActivity.EXTRA_MUSIC_BROWSE_ID)
            ?.takeIf(String::isNotBlank)
        if (videoId == null && browseId == null) return null
        return StreamCloudMusicLaunchRequest(
            videoId = videoId,
            positionMs = incoming.getLongExtra(StreamCloudMusicActivity.EXTRA_MUSIC_POSITION_MS, 0L),
            browseId = browseId,
            browseType = incoming.getStringExtra(StreamCloudMusicActivity.EXTRA_MUSIC_BROWSE_TYPE),
            title = incoming.getStringExtra(StreamCloudMusicActivity.EXTRA_MUSIC_TITLE),
            subtitle = incoming.getStringExtra(StreamCloudMusicActivity.EXTRA_MUSIC_SUBTITLE),
            thumbnailUrl = incoming.getStringExtra(StreamCloudMusicActivity.EXTRA_MUSIC_THUMBNAIL),
        )
    }

    private fun showPreviousCrashIfAny() {
        val crashFile = File(filesDir, StreamCloudApplication.CRASH_FILE)
        if (!crashFile.exists()) return
        val report = runCatching { crashFile.readText() }.getOrNull() ?: return
        crashFile.delete()

        runOnUiThread {
            runCatching {
                val isTv = detectFormFactor(this) == UiFormFactor.Tv
                val dialog = AlertDialog.Builder(this, R.style.Theme_StreamCloud_AppCompat)
                    .setTitle("Previous crash detected")
                    .setMessage(report.take(2000))
                    .setPositiveButton("OK", null)
                    .setNeutralButton("Copy") { _, _ ->
                        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", report))
                        Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                    }
                    .create()
                dialog.setOnShowListener {
                    if (isTv) {
                        dialog.findViewById<TextView>(android.R.id.message)
                            ?.setTextColor(Color.WHITE)
                        dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)
                            ?.setTextColor(Color.WHITE)
                    }
                }
                dialog.show()
            }
        }
    }

    companion object {
        const val EXTRA_NAVIGATION_ROUTE = "com.streamcloud.app.EXTRA_NAVIGATION_ROUTE"
    }
}
