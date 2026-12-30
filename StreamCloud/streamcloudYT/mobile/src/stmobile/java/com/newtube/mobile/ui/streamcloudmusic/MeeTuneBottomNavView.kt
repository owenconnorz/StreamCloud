package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.Role
import com.liskovsoft.smartyoutubetv2.tv.R

/** Compose tab contents hosted inside the existing glass/nav-lens shell. */
class MeeTuneBottomNavView(context: Context) : FrameLayout(context) {
    fun interface OnSelected {
        fun onSelected(id: Int)
    }

    data class Destination(
        val id: Int,
        val label: String,
        val icon: Int,
        val selectedIcon: Int,
    ) {
        constructor(id: Int, label: String, icon: Int) : this(id, label, icon, icon)
    }

    private val composeView = ComposeView(context)
    @get:JvmName("getComposeDestinations")
    @set:JvmName("setComposeDestinations")
    private var destinations by mutableStateOf(emptyList<Destination>())
    @get:JvmName("getComposeSelectedId")
    @set:JvmName("setComposeSelectedId")
    private var selectedId by mutableIntStateOf(-1)
    private var accent by mutableIntStateOf(0)
    private var listener: OnSelected? = null

    init {
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        addView(
            composeView,
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        composeView.setContent {
            BottomNavContent(destinations, selectedId, accent) { id -> listener?.onSelected(id) }
        }
    }

    fun setDestinations(values: List<Destination>) {
        destinations = values.toList()
    }

    fun setSelectedId(id: Int) {
        selectedId = id
    }

    fun setAccentColor(color: Int) {
        accent = color
    }

    fun setOnSelected(value: OnSelected?) {
        listener = value
    }
}

@Composable
private fun BottomNavContent(
    destinations: List<MeeTuneBottomNavView.Destination>,
    selectedId: Int,
    accent: Int,
    onSelected: (Int) -> Unit,
) {
    val inactive = colorResource(R.color.mobile_color_on_surface_secondary)
    Row(verticalAlignment = Alignment.CenterVertically) {
        destinations.forEach { destination ->
            val selected = destination.id == selectedId
            val tint = if (selected && accent != 0) Color(accent) else if (selected) {
                colorResource(R.color.mobile_color_on_surface)
            } else inactive
            Column(
                modifier = Modifier
                    .widthIn(min = 62.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(role = Role.Tab) { onSelected(destination.id) }
                    .padding(horizontal = 5.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painter = painterResource(if (selected) destination.selectedIcon else destination.icon),
                    contentDescription = null,
                    tint = tint,
                )
                Text(
                    text = destination.label,
                    modifier = Modifier.padding(top = 2.dp),
                    color = tint,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
