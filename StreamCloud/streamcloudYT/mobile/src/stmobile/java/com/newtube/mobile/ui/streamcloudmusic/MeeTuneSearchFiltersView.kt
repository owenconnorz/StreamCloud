package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy

/** Compose filter strip used by MeeTune search results. */
class MeeTuneSearchFiltersView(context: Context) : FrameLayout(context) {
    fun interface OnPicked {
        fun onPicked(index: Int)
    }

    private val composeView = ComposeView(context)
    @get:JvmName("getComposeLabels")
    @set:JvmName("setComposeLabels")
    private var labels by mutableStateOf(emptyList<String>())
    private var selected by mutableIntStateOf(0)
    private var accent by mutableIntStateOf(0)
    private var listener: OnPicked? = null

    init {
        setPadding(dp(context, 14), dp(context, 4), dp(context, 14), dp(context, 8))
        clipToPadding = false
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        addView(
            composeView,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        composeView.setContent {
            MeeTuneChipStrip(labels, selected, accent) { index -> listener?.onPicked(index) }
        }
    }

    fun setLabels(value: List<String>) {
        labels = value.toList()
    }

    fun setSelectedIndex(value: Int) {
        selected = value
    }

    fun setAccentColor(value: Int) {
        accent = value
    }

    fun setOnPicked(value: OnPicked?) {
        listener = value
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
