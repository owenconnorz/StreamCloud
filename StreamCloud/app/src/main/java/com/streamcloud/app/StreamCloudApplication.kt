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
import com.streamcloud.app.data.updates.PluginUpdateWorker
import com.streamcloud.app.data.updater.UpdateApkCleanup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
            }.onFailure { failure ->
                android.util.Log.w("StreamCloud", "Unable to schedule periodic startup work", failure)
            }
        }

        NewPipe.init(
            com.streamcloud.app.data.newpipe.NewPipeDownloader.instance,
            Localization.DEFAULT,
            ContentCountry.DEFAULT,
        )
        // The movie trailer resolver uses the shared YouTube stream extractor.
        com.streamcloud.app.data.ytmusic.YtPlayerUtils.appContext = applicationContext
        com.streamcloud.app.data.ytmusic.StreamUrlCache.initialize(applicationContext)

        com.streamcloud.app.data.plugins.CloudStreamExtractorBootstrap.start(applicationContext)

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
