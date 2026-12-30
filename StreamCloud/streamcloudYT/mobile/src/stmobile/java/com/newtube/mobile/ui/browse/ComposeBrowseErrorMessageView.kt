package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** Compose empty/error text shown in the Browse content panel. */
class ComposeBrowseErrorMessageView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var message by mutableStateOf("")

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { BrowseErrorMessage(message) }
    }

    fun setText(value: CharSequence?) {
        message = value?.toString().orEmpty()
        contentDescription = message
    }

    fun setText(resourceId: Int) {
        setText(context.getText(resourceId))
    }
}

@Composable
private fun BrowseErrorMessage(message: String) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Text(
        text = message,
        modifier = Modifier.semantics { contentDescription = message },
        color = colorResource(R.color.mobile_color_on_surface),
        fontFamily = fontFamily,
        fontSize = 16.sp,
        textAlign = TextAlign.Center,
    )
}
