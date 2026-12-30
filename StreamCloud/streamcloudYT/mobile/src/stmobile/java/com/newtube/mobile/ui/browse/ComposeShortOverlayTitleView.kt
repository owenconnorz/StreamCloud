package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newtube.mobile.ui.common.AppFont

/** Compose title overlay for a Short card; visibility is still controlled by its existing binder. */
class ComposeShortOverlayTitleView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var title by mutableStateOf("")

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            ShortOverlayTitle(title)
        }
    }

    fun setText(value: CharSequence?) {
        title = value?.toString().orEmpty()
    }
}

@Composable
private fun ShortOverlayTitle(title: String) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.medium(context)) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = title },
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            androidx.compose.ui.graphics.Color.Transparent,
                            androidx.compose.ui.graphics.Color(0xA6000000),
                        ),
                    ),
                ),
        )
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 24.dp, end = 10.dp, bottom = 10.dp),
            color = androidx.compose.ui.graphics.Color.White,
            fontFamily = fontFamily,
            fontSize = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
