package com.newtube.mobile.ui.settings

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.liskovsoft.smartyoutubetv2.tv.R

class ComposeSettingsSearchIconView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var icon by mutableIntStateOf(0)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { SettingsSearchIcon(icon) }
    }

    fun setImageResource(resourceId: Int) {
        icon = resourceId
    }

    fun clearIcon() {
        icon = 0
    }
}

class ComposeSettingsSearchForgetView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    init {
        isFocusable = true
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { SettingsSearchForget { performClick() } }
    }
}

@Composable
private fun SettingsSearchIcon(icon: Int) {
    if (icon != 0) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                colorResource(R.color.mobile_color_on_surface),
            ),
        )
    }
}

@Composable
private fun SettingsSearchForget(activate: () -> Boolean) {
    val label = stringResource(R.string.mobile_settings_search_forget)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(role = Role.Button) { activate() }
            .semantics {
                contentDescription = label
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_sheet_close),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                colorResource(R.color.mobile_color_on_surface_secondary),
            ),
        )
    }
}
