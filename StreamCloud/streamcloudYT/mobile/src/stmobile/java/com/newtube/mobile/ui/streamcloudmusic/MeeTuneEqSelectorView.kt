package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.ThemeMode

/** Compose selector for the equalizer's mode and preset lists. */
class MeeTuneEqSelectorView(
    context: Context,
    private val labels: List<String>,
    initialSelection: Int,
    private val fixedWidth: Boolean,
) : ComposeView(context) {
    fun interface OnPicked {
        fun onPicked(index: Int)
    }

    @get:JvmName("getComposeSelectedIndex")
    @set:JvmName("setComposeSelectedIndex")
    private var selected by mutableIntStateOf(
        initialSelection.coerceIn(0, (labels.size - 1).coerceAtLeast(0)),
    )
    private var listener: OnPicked? = null
    private val lightTheme = ThemeMode.isLight(context)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            EqSelector(
                labels = labels,
                selected = selected,
                fixedWidth = fixedWidth,
                lightTheme = lightTheme,
                onSelected = { index ->
                    if (index != selected) {
                        selected = index
                        Haptics.click(this@MeeTuneEqSelectorView)
                        listener?.onPicked(index)
                    }
                },
            )
        }
    }

    fun setOnPicked(onPicked: OnPicked?) {
        listener = onPicked
    }

    fun setSelected(index: Int) {
        selected = index.coerceIn(0, (labels.size - 1).coerceAtLeast(0))
    }
}

@Composable
private fun EqSelector(
    labels: List<String>,
    selected: Int,
    fixedWidth: Boolean,
    lightTheme: Boolean,
    onSelected: (Int) -> Unit,
) {
    val trackShape = RoundedCornerShape(50)
    val trackColor = if (lightTheme) Color.Black.copy(alpha = 0.08f)
    else Color.White.copy(alpha = 0.10f)
    val unselectedText = if (lightTheme) Color(0xFF3A3A3C) else Color.White
    val context = androidx.compose.ui.platform.LocalContext.current
    val fontFamily = remember(context) { FontFamily(AppFont.medium(context)) }
    val requesters = remember(labels) { List(labels.size) { BringIntoViewRequester() } }
    val chipBounds = remember(labels) { arrayOfNulls<Rect>(labels.size) }
    LaunchedEffect(selected) {
        if (!fixedWidth) requesters.getOrNull(selected)?.bringIntoView()
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 14.dp,
                top = if (fixedWidth) 8.dp else 4.dp,
                end = 14.dp,
                bottom = if (fixedWidth) 8.dp else 8.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .then(if (fixedWidth) Modifier.width(240.dp) else Modifier.fillMaxWidth())
                .height(if (fixedWidth) 38.dp else 44.dp)
                .clip(trackShape)
                .background(trackColor)
                .padding(4.dp)
                .selectableGroup()
                .then(if (fixedWidth) Modifier else Modifier.horizontalScroll(rememberScrollState())),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            labels.forEachIndexed { index, label ->
                val selectedColor by animateColorAsState(
                    targetValue = if (index == selected) Color.White.copy(alpha = 0.95f)
                    else Color.Transparent,
                    animationSpec = tween(durationMillis = 170),
                    label = "eq_selector_chip",
                )
                val textColor = if (index == selected) Color.Black else unselectedText
                Box(
                    modifier = Modifier
                        .then(if (fixedWidth) Modifier.weight(1f) else Modifier)
                        .height(36.dp)
                        .bringIntoViewRequester(requesters[index])
                        .onGloballyPositioned { coordinates ->
                            val origin = coordinates.positionInRoot()
                            chipBounds[index] = Rect(
                                origin.x,
                                origin.y,
                                origin.x + coordinates.size.width,
                                origin.y + coordinates.size.height,
                            )
                        }
                        .clip(trackShape)
                        .background(selectedColor)
                        .selectable(
                            selected = index == selected,
                            role = Role.RadioButton,
                            onClick = { onSelected(index) },
                        )
                        .pointerInput(index, selected, labels) {
                            if (index == selected) {
                                var hover = index
                                detectDragGestures(
                                    onDragStart = { hover = index },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val chip = chipBounds.getOrNull(index)
                                        if (chip != null) {
                                            val origin = chip.topLeft
                                            val point = origin + change.position
                                            val target = chipBounds.indexOfFirst { it?.contains(point) == true }
                                            if (target >= 0) hover = target
                                        }
                                    },
                                    onDragEnd = { if (hover != selected) onSelected(hover) },
                                    onDragCancel = {},
                                )
                            }
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = textColor,
                        fontFamily = fontFamily,
                        fontSize = 14.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
