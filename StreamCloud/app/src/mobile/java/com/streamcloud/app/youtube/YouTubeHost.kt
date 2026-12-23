package com.streamcloud.app.youtube

import android.content.Context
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
 * Phones: YouTube is MeeTube's own app (meetube/), running in the ":youtube" process.
 * MeeTube's Application class does nothing in StreamCloud's other processes.
 */
open class YouTubeHostApplication : MobileMainApplication(), Configuration.Provider {
    /** ":youtube", or the ":phoenix" helper that restarts it. */
    protected fun inMeeTubeProcess(): Boolean = isYouTubeProcess || isPhoenixProcess

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(SkipMeeTubeWorkers).build()
}

/**
 * WorkManager runs jobs in StreamCloud's main process, where MeeTube is not started and its
 * settings must not be written. MeeTube's background jobs are therefore switched off.
 */
private object SkipMeeTubeWorkers : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        val meeTube = workerClassName.startsWith("com.liskovsoft.") ||
            workerClassName.startsWith("com.newtube.")
        if (!meeTube) return null // WorkManager creates it as usual.
        Log.w("YouTubeHost", "MeeTube background job is not supported yet: $workerClassName")
        return SkippedWorker(appContext, workerParameters)
    }
}

private class SkippedWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = Result.success()
}

object YouTubeApp {
    const val AVAILABLE = true

    fun open(context: Context) {
        context.startActivity(
            Intent(context, SplashActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
