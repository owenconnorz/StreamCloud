package com.newtube.mobile.ui.settings

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** Compose section heading shared by Settings, search results, and editors. */
class ComposeSettingsHeaderView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var title by mutableStateOf("")

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { SettingsHeader(title) }
    }

    fun setText(value: CharSequence?) {
        title = value?.toString().orEmpty()
        contentDescription = title
    }

    fun setTextResource(resourceId: Int) {
        setText(context.getText(resourceId))
    }
}

@Composable
private fun SettingsHeader(title: String) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.medium(context)) }
    Text(
        text = title,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = title
                heading()
            },
        color = colorResource(R.color.mobile_color_on_surface_secondary),
        fontFamily = fontFamily,
        fontSize = 14.sp,
        letterSpacing = 0.28.sp,
    )
}
