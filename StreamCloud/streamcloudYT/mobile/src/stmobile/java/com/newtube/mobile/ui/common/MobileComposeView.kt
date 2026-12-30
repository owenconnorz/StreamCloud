package com.newtube.mobile.ui.common

import android.content.Context
import android.util.AttributeSet
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy

/**
 * Hosts Compose content inside a normal Android container.
 *
 * ComposeView itself is final, so legacy XML-backed custom views use this
 * wrapper when they need a View subclass API.
 */
open class MobileComposeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {
    private val composeContent = ComposeView(context)

    init {
        addView(
            composeContent,
            LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
    }

    fun setContent(content: @Composable () -> Unit) {
        composeContent.setContent(content)
    }

    fun setViewCompositionStrategy(strategy: ViewCompositionStrategy) {
        composeContent.setViewCompositionStrategy(strategy)
    }
}
