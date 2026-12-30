package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** Two-line Compose copy for the update action on Browse's You page. */
class ComposeYouUpdateTextView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var title by mutableStateOf("")
    private var subtitle by mutableStateOf("")

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { YouUpdateText(title, subtitle) }
    }

    fun bind(titleValue: CharSequence?, subtitleValue: CharSequence?) {
        title = titleValue?.toString().orEmpty()
        subtitle = subtitleValue?.toString().orEmpty()
        contentDescription = listOf(title, subtitle).filter { it.isNotEmpty() }.joinToString(", ")
    }
}

@Composable
private fun YouUpdateText(title: String, subtitle: String) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = listOf(title, subtitle).filter { it.isNotEmpty() }.joinToString(", ") },
    ) {
        Text(
            text = title,
            color = colorResource(R.color.mobile_color_on_surface),
            fontFamily = fontFamily,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            color = colorResource(R.color.mobile_color_on_surface_secondary),
            fontFamily = fontFamily,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
