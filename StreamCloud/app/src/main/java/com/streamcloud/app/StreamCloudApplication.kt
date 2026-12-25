package com.streamcloud.app

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Bundle
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import com.streamcloud.app.data.util.ThumbnailCache
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.updates.PluginUpdateWorker
import com.streamcloud.app.data.ytmusic.YouTubeUploadAlertWorker
import com.streamcloud.app.data.updater.UpdateApkCleanup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class StreamCloudApplication : com.streamcloud.app.youtube.YouTubeHostApplication(), ImageLoaderFactory {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun newImageLoader(): ImageLoader = ThumbnailCache.loader(this)

    override fun onCreate() {
        installCrashCapture()
        super.onCreate()
        // The YouTube client process runs its own startup (in super), not StreamCloud's main startup.
        if (inYouTubeClientProcess()) return
        UpdateApkCleanup.cleanupAbandonedDownloadsOnStartup(this)
        registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                UpdateApkCleanup.cleanupAfterInstallerReturns(this@StreamCloudApplication)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        com.lagradost.cloudstream3.CloudStreamApp.installContext(applicationContext)
        com.streamcloud.app.data.network.Net.init(cacheDir)
        com.streamcloud.app.data.spotify.SpotifyPlaylistRepository.initialize(applicationContext)

        // WorkManager setup touches its database; schedule background maintenance away
        // from the main thread so it cannot delay the first Activity frame.
        scope.launch(Dispatchers.IO) {
            runCatching {
                WorkManager.getInstance(this@StreamCloudApplication).enqueueUniquePeriodicWork(
                    "plugin_update_check",
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<PluginUpdateWorker>(24, TimeUnit.HOURS)
                        .setConstraints(
                            Constraints.Builder()
                                .setRequiredNetworkType(NetworkType.CONNECTED)
                                .build()
                        )
                        .build(),
                )
                com.streamcloud.app.data.nuvio.NuvioAutoSync.installPeriodic(
                    this@StreamCloudApplication,
                )
                YouTubeUploadAlertWorker.schedule(this@StreamCloudApplication)
            }.onFailure { failure ->
                android.util.Log.w("StreamCloud", "Unable to schedule periodic startup work", failure)
            }
        }

        NewPipe.init(
            com.streamcloud.app.data.newpipe.NewPipeDownloader.instance,
            Localization.DEFAULT,
            ContentCountry.DEFAULT,
        )
        // Playback prefetch can run before MusicPlaybackService starts. Give it the same app
        // context the service uses so web-client fallback and PoToken resolution are available.
        com.streamcloud.app.data.ytmusic.YtPlayerUtils.appContext = applicationContext
        com.streamcloud.app.data.ytmusic.StreamUrlCache.initialize(applicationContext)

        com.streamcloud.app.data.plugins.CloudStreamExtractorBootstrap.start(applicationContext)

        scope.launch {
            val cookie = ServiceLocator.get(this@StreamCloudApplication).settings.spotifyCookie.first()
            if (cookie.isNotBlank()) {
                com.streamcloud.app.data.spotify.SpotifyCanvasRepository.setSpotifyCookie(cookie)
            }
        }

        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.streamcloud.app.data.downloads.YtMusicDownloadUtil.downloadManager(this@StreamCloudApplication)
        }

        scope.launch {
            val settings = ServiceLocator.get(this@StreamCloudApplication).settings
            val authUserFlow = settings.activeYtMusicAuthUser
            com.streamcloud.app.data.ytmusic.YtMusicAuth.authUserIndex = authUserFlow.first()
            launch {
                authUserFlow.collectLatest { authUser ->
                    com.streamcloud.app.data.ytmusic.YtMusicAuth.authUserIndex = authUser.coerceAtLeast(0)
                }
            }
            val qualityFlow = settings.audioQuality
            com.streamcloud.app.data.ytmusic.YtPlayerUtils.audioQuality = qualityFlow.first()
            launch {
                qualityFlow.collectLatest { quality ->
                    com.streamcloud.app.data.ytmusic.YtPlayerUtils.audioQuality = quality
                }
            }

            val cookieFlow = settings.ytMusicCookie
            val initialCookie = cookieFlow.first()
            com.streamcloud.app.data.newpipe.NewPipeDownloader.instance.ytMusicCookie = initialCookie
            com.streamcloud.app.data.ytmusic.YtPlayerUtils.ytMusicCookie = initialCookie

            launch {
                cookieFlow.collectLatest { cookie ->
                    com.streamcloud.app.data.newpipe.NewPipeDownloader.instance.ytMusicCookie = cookie
                    com.streamcloud.app.data.ytmusic.YtPlayerUtils.ytMusicCookie = cookie
                    val accountInfo = if (cookie.isNotBlank()) {
                        com.streamcloud.app.data.util.GoogleAccountHelper.fetchYtMusicAccountInfo(cookie)
                    } else {
                        null
                    }
                    if (com.streamcloud.app.data.ytmusic.YtPlayerUtils.ytMusicCookie == cookie) {
                        accountInfo?.profilePhotoUrl
                            ?.takeIf(String::isNotBlank)
                            ?.let { settings.setYtMusicUserAvatar(it) }
                        com.streamcloud.app.data.ytmusic.YtPlayerUtils.updateYtMusicPremiumStatus(
                            if (cookie.isBlank()) false else accountInfo?.hasPremium,
                        )
                    }
                }
            }
            // MusicPlaybackService warms the resolver when music playback is opened.
            // Avoid network, JavaScript, and token work on every Movies cold start.
        }

        scope.launch {
            val settings = ServiceLocator.get(this@StreamCloudApplication).settings
            val enabled = settings.discordRpcEnabled.first()
            val token   = settings.discordToken.first()
            if (enabled && token.isNotBlank()) {
                val cfg = com.streamcloud.app.data.discord.DiscordRpcService.RpcConfig(
                    appName       = settings.discordRpcAppName.first(),
                    activityType  = settings.discordRpcActType.first().toIntOrNull() ?: 2,
                    showTitle     = settings.discordRpcShowTitle.first(),
                    showArtist    = settings.discordRpcShowArtist.first(),
                    showArtwork   = settings.discordRpcShowArt.first(),
                    showTimestamps = settings.discordRpcShowTimestamps.first(),
                    timestampMode = settings.discordRpcTsMode.first(),
                    clearOnPause  = settings.discordRpcClearPause.first(),
                    showButton    = settings.discordRpcShowButton.first(),
                )
                com.streamcloud.app.data.discord.DiscordRpcService.start(
                    this@StreamCloudApplication, token, cfg,
                )
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            ThumbnailCache.trimMemory()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        ThumbnailCache.trimMemory()
    }

    private fun installCrashCapture() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val report = buildString {
                    append("Thread: ${thread.name}\n")
                    append("Android: ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})\n")
                    append("Device: ${Build.MANUFACTURER} ${Build.MODEL}\n\n")
                    append(sw.toString())
                }
                File(filesDir, CRASH_FILE).writeText(report)
                Log.e("StreamCloud", "CRASH CAPTURED:\n$report")
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        const val CRASH_FILE = "last_crash.txt"
    }
}
