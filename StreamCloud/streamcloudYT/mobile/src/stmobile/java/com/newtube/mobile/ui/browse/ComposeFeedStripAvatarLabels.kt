package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

class ComposeFeedStripAvatarNameView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var name by mutableStateOf("")
    private var ink by mutableIntStateOf(android.graphics.Color.WHITE)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { FeedAvatarName(name, ink) }
    }

    fun setText(value: CharSequence?) {
        name = value?.toString().orEmpty()
        contentDescription = name
    }

    fun setTextColor(value: Int) {
        ink = value
    }
}

class ComposeFeedStripUploadBadgeView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var count by mutableIntStateOf(0)
    private var accent by mutableIntStateOf(android.graphics.Color.TRANSPARENT)
    private var ink by mutableIntStateOf(android.graphics.Color.WHITE)
    private var outline by mutableIntStateOf(android.graphics.Color.BLACK)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        visibility = View.GONE
        setContent { FeedUploadBadge(count, accent, ink, outline) }
    }

    fun bind(value: Int, accentColor: Int, textColor: Int, outlineColor: Int) {
        count = value
        accent = accentColor
        ink = textColor
        outline = outlineColor
        visibility = if (value > 0) View.VISIBLE else View.GONE
        contentDescription = if (value > 0) context.getString(R.string.mobile_feed_new_uploads, value) else null
    }
}

@Composable
private fun FeedAvatarName(name: String, ink: Int) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Text(
        text = name,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = name },
        color = Color(ink),
        fontFamily = fontFamily,
        fontSize = 12.sp,
        maxLines = 1,
        textAlign = TextAlign.Center,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun FeedUploadBadge(count: Int, accent: Int, ink: Int, outline: Int) {
    val description = stringResource(R.string.mobile_feed_new_uploads, count)
    val badgeTextSize = with(LocalDensity.current) { 11.dp.toSp() }
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .widthIn(min = 20.dp)
            .height(20.dp)
            .background(Color(accent), shape)
            .border(2.dp, Color(outline), shape)
            .padding(horizontal = 5.dp)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (count > 9) "9+" else count.toString(),
            color = Color(ink),
            fontSize = badgeTextSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
