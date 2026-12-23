package com.streamcloud.app.youtube

import android.app.Application
import android.content.Context

/** TV keeps StreamCloud's own YouTube screens. */
open class YouTubeHostApplication : Application() {
    protected fun inMeeTubeProcess(): Boolean = false
}

object YouTubeApp {
    const val AVAILABLE = false

    fun open(context: Context) = Unit
}
