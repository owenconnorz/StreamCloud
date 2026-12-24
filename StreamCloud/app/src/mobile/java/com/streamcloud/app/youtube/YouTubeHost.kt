package com.streamcloud.app.youtube

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.Worker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity
import com.newtube.mobile.MobileMainApplication

/**
 * The phone YouTube client runs in StreamCloud's isolated ":youtube" process.
 * Its upstream Application startup stays out of StreamCloud's main process.
 */
open class YouTubeHostApplication : MobileMainApplication(), Configuration.Provider {
    /** ":youtube", or the ":phoenix" helper that restarts it. */
    protected fun inYouTubeClientProcess(): Boolean = isYouTubeProcess || isPhoenixProcess

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(SkipYouTubeClientWorkers).build()
}

/**
 * WorkManager runs jobs in StreamCloud's main process, where the YouTube client is not started
 * and its settings must not be written. Its background jobs are therefore switched off.
 */
private object SkipYouTubeClientWorkers : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        val isYouTubeClientWorker = workerClassName.startsWith("com.liskovsoft.") ||
            workerClassName.startsWith("com.newtube.")
        if (!isYouTubeClientWorker) return null // WorkManager creates it as usual.
        Log.w("YouTubeHost", "YouTube client background job is not supported yet: $workerClassName")
        return SkippedWorker(appContext, workerParameters)
    }
}

private class SkippedWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = Result.success()
}

object YouTubeApp {
    const val AVAILABLE = true

    fun open(context: Context) {
        val intent = Intent(context, SplashActivity::class.java)
        if (!context.hasActivityInBaseChain()) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun Context.hasActivityInBaseChain(): Boolean {
        var current = this
        while (true) {
            if (current is Activity) return true
            val wrapper = current as? ContextWrapper ?: return false
            current = wrapper.baseContext
        }
    }
}
