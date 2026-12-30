package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** Compose text used for an account name or its secondary account hint. */
class ComposeAccountRowTextView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var text by mutableStateOf("")
    private var secondary by mutableStateOf(false)
    private var color by mutableIntStateOf(0)

    init {
        color = ContextCompat.getColor(context, R.color.mobile_color_on_surface)
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { AccountRowText(text, secondary, color) }
    }

    fun setText(value: CharSequence?) {
        text = value?.toString().orEmpty()
        contentDescription = text
    }

    fun setTextResource(resourceId: Int) {
        setText(context.getText(resourceId))
    }

    fun setSecondaryStyle(value: Boolean) {
        secondary = value
        if (value) color = ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary)
    }

    fun setTextColor(value: Int) {
        color = value
    }
}

@Composable
private fun AccountRowText(text: String, secondary: Boolean, color: Int) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = text },
        color = if (color == 0) {
            if (secondary) colorResource(R.color.mobile_color_on_surface_secondary)
            else colorResource(R.color.mobile_color_on_surface)
        } else {
            Color(color)
        },
        fontFamily = fontFamily,
        fontSize = if (secondary) 12.sp else 15.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
