package com.streamcloud.app.youtube

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.webkit.WebView

/** Keeps the embedded TV YouTube client isolated from StreamCloud's main process. */
open class YouTubeHostApplication : Application() {
    @Volatile
    private var youtubeProcess = false

    override fun onCreate() {
        super.onCreate()
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            activityManager?.runningAppProcesses
                ?.firstOrNull { it.pid == Process.myPid() }
                ?.processName
        }
        youtubeProcess = processName == "$packageName:youtube"
        if (youtubeProcess && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WebView.setDataDirectorySuffix("youtube")
        }
    }

    protected fun inYouTubeClientProcess(): Boolean = youtubeProcess
}

object YouTubeApp {
    const val AVAILABLE = true

    fun open(context: Context) {
        context.startActivity(
            Intent().setComponent(
                ComponentName(context.packageName, "io.yash.meetube.tv.MainActivity"),
            ),
        )
    }
}
