package com.newtube.mobile.ui.browse

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** Compose title used by mobile video cards while keeping their existing RecyclerView binder. */
class ComposeVideoTitleView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var title by mutableStateOf("")
    private var sizeSp by mutableFloatStateOf(16f)
    @get:JvmName("getComposeMaxLines")
    @set:JvmName("setComposeMaxLines")
    private var maxLines by mutableIntStateOf(2)
    private var lineExtraSp by mutableFloatStateOf(2f)
    private var lineMultiplier by mutableFloatStateOf(1f)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            VideoTitle(
                title = title,
                sizeSp = sizeSp,
                maxLines = maxLines,
                lineExtraSp = lineExtraSp,
                lineMultiplier = lineMultiplier,
            )
        }
    }

    fun setText(value: CharSequence?) {
        title = value?.toString().orEmpty()
    }

    fun setTextSizeSp(value: Float) {
        sizeSp = value
    }

    fun setMaxLines(value: Int) {
        maxLines = value
    }

    fun setLineSpacing(extra: Float, multiplier: Float) {
        lineExtraSp = extra
        lineMultiplier = multiplier
    }
}

@Composable
private fun VideoTitle(
    title: String,
    sizeSp: Float,
    maxLines: Int,
    lineExtraSp: Float,
    lineMultiplier: Float,
) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.medium(context)) }
    Text(
        text = title,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = title },
        color = colorResource(R.color.mobile_color_on_surface),
        fontFamily = fontFamily,
        fontSize = sizeSp.sp,
        lineHeight = (sizeSp * lineMultiplier + lineExtraSp).sp,
        maxLines = maxLines,
        textAlign = TextAlign.Start,
        overflow = TextOverflow.Ellipsis,
    )
}
