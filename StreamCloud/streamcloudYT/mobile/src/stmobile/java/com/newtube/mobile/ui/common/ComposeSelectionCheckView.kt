package com.newtube.mobile.ui.common

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import com.liskovsoft.smartyoutubetv2.tv.R

/** Compose check glyph shared by mobile picker rows. */
class ComposeSelectionCheckView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { SelectionCheck() }
    }
}

@Composable
private fun SelectionCheck() {
    Image(
        painter = painterResource(R.drawable.ic_mobile_check),
        contentDescription = null,
        modifier = Modifier.fillMaxSize(),
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
            colorResource(R.color.mobile_color_on_surface),
        ),
    )
}
