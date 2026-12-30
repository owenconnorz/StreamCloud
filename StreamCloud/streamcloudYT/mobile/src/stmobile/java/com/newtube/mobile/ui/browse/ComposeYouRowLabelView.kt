package com.newtube.mobile.ui.browse

import kotlin.jvm.JvmName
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

/** Compose text label for a Browse "You" section pill or tile. */
class ComposeYouRowLabelView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var label by mutableStateOf("")
    private var tile by mutableStateOf(false)
    private var action by mutableStateOf(false)
    @get:JvmName("getComposeMaxLines")
    @set:JvmName("setComposeMaxLines")
    private var maxLines by mutableIntStateOf(1)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { YouRowLabel(label, tile, action, maxLines) }
    }

    fun setText(value: CharSequence?) {
        label = value?.toString().orEmpty()
        contentDescription = label
    }

    fun setTileStyle(value: Boolean) {
        tile = value
    }

    fun setActionStyle(value: Boolean) {
        action = value
    }

    fun setMaxLines(value: Int) {
        maxLines = value
    }
}

@Composable
internal fun YouRowLabel(
    label: String,
    tile: Boolean,
    action: Boolean,
    maxLines: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context, tile, action) {
        FontFamily(if (tile || action) AppFont.regular(context) else AppFont.medium(context))
    }
    Text(
        text = label,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = label },
        color = colorResource(R.color.mobile_color_on_surface),
        fontFamily = fontFamily,
        fontSize = if (tile) 11.sp else if (action) 15.sp else 16.sp,
        maxLines = maxLines,
        textAlign = if (tile) TextAlign.Center else TextAlign.Start,
        overflow = TextOverflow.Ellipsis,
    )
}
