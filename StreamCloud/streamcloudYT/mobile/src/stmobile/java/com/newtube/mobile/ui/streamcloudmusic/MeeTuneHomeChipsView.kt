package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import com.liskovsoft.smartyoutubetv2.tv.R

/** Home's pinned category strip, rendered in Compose inside the existing frosted top region. */
class MeeTuneHomeChipsView(context: Context) : FrameLayout(context) {
    fun interface OnPicked {
        fun onPicked(index: Int)
    }

    private val composeView = ComposeView(context)
    @get:JvmName("getComposeLabels")
    @set:JvmName("setComposeLabels")
    private var labels by mutableStateOf(emptyList<String>())
    private var selected by mutableIntStateOf(0)
    private var accent by mutableIntStateOf(0)
    private var listener: OnPicked? = null

    init {
        setPadding(dp(context, 14), dp(context, 4), dp(context, 14), dp(context, 8))
        clipToPadding = false
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        addView(
            composeView,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        composeView.setContent {
            MeeTuneChipStrip(labels, selected, accent) { index -> listener?.onPicked(index) }
        }
    }

    fun setLabels(value: List<String>) {
        labels = value.toList()
    }

    fun setSelectedIndex(value: Int) {
        selected = value
    }

    fun setAccentColor(value: Int) {
        accent = value
    }

    fun setOnPicked(value: OnPicked?) {
        listener = value
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}

@Composable
internal fun MeeTuneChipStrip(
    labels: List<String>,
    selected: Int,
    accent: Int,
    onPicked: (Int) -> Unit,
) {
    val scroll = rememberScrollState()
    val selectedTint = if (accent != 0) Color(accent) else colorResource(R.color.mobile_color_on_surface)
    Row(
        modifier = Modifier.fillMaxHeight().horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            val shape = RoundedCornerShape(22.dp)
            val bringIntoView = remember { BringIntoViewRequester() }
            LaunchedEffect(active) {
                if (active) bringIntoView.bringIntoView()
            }
            Text(
                text = label,
                modifier = Modifier
                    .height(36.dp)
                    .bringIntoViewRequester(bringIntoView)
                    .clip(shape)
                    .then(
                        if (active) Modifier
                            .background(colorResource(R.color.meetube_glass_selected))
                            .border(BorderStroke(1.dp, colorResource(R.color.meetube_glass_stroke)), shape)
                        else Modifier
                    )
                    .clickable { onPicked(index) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                color = if (active) selectedTint else colorResource(R.color.mobile_color_on_surface),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
