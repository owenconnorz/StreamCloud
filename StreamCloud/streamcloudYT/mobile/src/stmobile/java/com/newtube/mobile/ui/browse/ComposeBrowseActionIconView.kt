package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose icon content for Browse actions; the Android view still owns its click listeners. */
class ComposeBrowseActionIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var iconResource by mutableIntStateOf(R.drawable.ic_mobile_search)

    init {
        isClickable = true
        isFocusable = true
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { ActionIcon(iconResource) }
    }

    fun setIconResource(resource: Int) {
        iconResource = resource
    }
}

@Composable
private fun ActionIcon(iconResource: Int) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconResource),
            contentDescription = null,
            tint = colorResource(R.color.mobile_color_on_surface),
            modifier = Modifier.size(22.dp),
        )
    }
}
