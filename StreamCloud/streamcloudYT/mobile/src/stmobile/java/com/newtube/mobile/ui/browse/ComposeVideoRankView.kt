package com.newtube.mobile.ui.browse

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newtube.mobile.ui.common.AppFont

/** Small chart placement label on the top-left of a video thumbnail. */
class ComposeVideoRankView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    @get:JvmName("getComposeRank")
    @set:JvmName("setComposeRank")
    private var rank by mutableIntStateOf(0)
    @get:JvmName("getComposeCompactState")
    @set:JvmName("setComposeCompactState")
    private var compact by mutableStateOf(false)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        visibility = View.GONE
        setContent { VideoRank(rank, compact) }
    }

    fun setRank(value: Int) {
        rank = value
        visibility = if (value > 0) View.VISIBLE else View.GONE
    }

    fun setCompact(value: Boolean) {
        compact = value
    }
}

@Composable
private fun VideoRank(rank: Int, compact: Boolean) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.bold(context)) }
    val shape = RoundedCornerShape(if (compact) 8.dp else 11.dp)
    val label = rank.toString()
    Box(
        modifier = Modifier
            .widthIn(min = if (compact) 22.dp else 34.dp)
            .background(Color(0xB3000000), shape)
            .border(0.5.dp, Color(0x33FFFFFF), shape)
            .padding(horizontal = if (compact) 5.dp else 9.dp, vertical = if (compact) 1.dp else 3.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = if (compact) 12.sp else 17.sp,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            textAlign = TextAlign.Center,
        )
    }
}
