package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.liskovsoft.smartyoutubetv2.tv.R

/** Compose three-dot action button; Android click listeners remain the action routing boundary. */
class ComposeOverflowButtonView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var label by mutableStateOf("")

    init {
        isFocusable = true
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            OverflowButton(label) { performClick() }
        }
    }

    fun setLabel(value: CharSequence?) {
        label = value?.toString().orEmpty()
    }
}

@Composable
private fun OverflowButton(label: String, activate: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(role = Role.Button, onClick = activate)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_mobile_more_vert),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
    }
}
