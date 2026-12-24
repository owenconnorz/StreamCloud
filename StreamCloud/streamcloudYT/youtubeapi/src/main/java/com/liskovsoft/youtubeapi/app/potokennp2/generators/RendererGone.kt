package com.liskovsoft.youtubeapi.app.potokennp2.generators

import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import com.liskovsoft.sharedutils.mylogger.Log

/**
 * MEETUBE(meetube#461): the system kills a hidden WebView's renderer when memory runs low (a cached app on
 * a busy phone). Unhandled, Android then kills the whole app, which crashed on opening or changing videos.
 * The dead page goes to [onGone] instead (on the main thread); the next token builds a new generator.
 */
internal fun WebView.dropOnRendererGone(onGone: () -> Unit) {
    webViewClient = object : WebViewClient() {
        @RequiresApi(26)
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            Log.e("PoTokenWebView", "renderer gone, crashed=%s", detail.didCrash())
            onGone()
            return true
        }
    }
}
