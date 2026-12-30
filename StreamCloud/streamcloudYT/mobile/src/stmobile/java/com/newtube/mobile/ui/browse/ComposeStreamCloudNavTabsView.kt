package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose rendering for StreamCloud's Music, Movies, and Library destinations in Browse's nav pill. */
class ComposeStreamCloudNavTabsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    data class Destination(
        val label: String,
        val iconResource: Int,
        val route: String,
    )

    fun interface OnDestinationClick {
        fun onClick(route: String)
    }

    private var destinations by mutableStateOf<List<Destination>>(emptyList())
    private var tabScaleState by mutableFloatStateOf(1f)
    private var onDestinationClick: OnDestinationClick? = null

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            StreamCloudNavTabs(
                destinations = destinations,
                scale = tabScaleState,
                onClick = { route -> onDestinationClick?.onClick(route) },
            )
        }
    }

    fun setDestinations(
        items: List<Destination>,
        clickListener: OnDestinationClick,
    ) {
        destinations = items.toList()
        onDestinationClick = clickListener
    }

    fun setTabScale(scale: Float) {
        tabScaleState = scale.coerceAtLeast(0.5f)
    }
}

@Composable
private fun StreamCloudNavTabs(
    destinations: List<ComposeStreamCloudNavTabsView.Destination>,
    scale: Float,
    onClick: (String) -> Unit,
) {
    val inactive = colorResource(R.color.streamcloud_nav_inactive)
    Row(verticalAlignment = Alignment.CenterVertically) {
        destinations.forEach { destination ->
            NavTab(
                destination = destination,
                scale = scale,
                inactiveColor = inactive,
                onClick = { onClick(destination.route) },
            )
        }
    }
}

@Composable
private fun NavTab(
    destination: ComposeStreamCloudNavTabsView.Destination,
    scale: Float,
    inactiveColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(68.dp * scale)
            .heightIn(min = 56.dp * scale)
            .clickable(role = Role.Button, onClick = onClick)
            .focusable()
            .semantics {
                contentDescription = destination.label
                role = Role.Button
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(destination.iconResource),
            contentDescription = null,
            tint = inactiveColor,
            modifier = Modifier.size(24.dp * scale),
        )
        Text(
            text = destination.label,
            modifier = Modifier.padding(top = 4.dp * scale),
            color = inactiveColor,
            fontSize = 12.sp * scale,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
