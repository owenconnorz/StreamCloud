package com.newtube.mobile.ui.playback

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.newtube.mobile.ui.streamcloudmusic.MeeTuneLyricLineView
import kotlinx.coroutines.launch

/** Compose lyrics scroller retaining the existing Compose lyric-line controls. */
class MeeTuneLyricsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    private val lines = mutableStateListOf<MeeTuneLyricLineView>()
    private var bottomPaddingPx by mutableIntStateOf(0)
    private var footPx by mutableIntStateOf(-1)
    private var touchCallback by mutableStateOf<(() -> Unit)?>(null)
    private var backgroundClick by mutableStateOf<(() -> Unit)?>(null)
    private var scrollToLineAction: ((Int, Int) -> Unit)? = null
    private var pendingScroll: Pair<Int, Int>? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            LyricsList(
                lines = lines,
                bottomPaddingPx = bottomPaddingPx,
                currentFoot = { footPx },
                onTouch = touchCallback,
                onBackgroundClick = backgroundClick,
                onScrollAction = { action ->
                    scrollToLineAction = action
                    pendingScroll?.let { pending ->
                        pendingScroll = null
                        action(pending.first, pending.second)
                    }
                },
            )
        }
    }

    fun setLines(items: List<MeeTuneLyricLineView>) {
        lines.clear()
        lines.addAll(items)
    }

    fun lineCount(): Int = lines.size

    fun lineAt(index: Int): MeeTuneLyricLineView = lines[index]

    fun setBottomPadding(pixels: Int) {
        val next = pixels.coerceAtLeast(0)
        if (bottomPaddingPx != next) bottomPaddingPx = next
    }

    fun setFoot(foot: Int) {
        val next = if (foot >= height) -1 else foot
        if (footPx != next) footPx = next
    }

    fun room(): Int = if (footPx >= 0) footPx else height

    fun setOnUserTouchListener(action: Runnable?) {
        touchCallback = action?.let { callback -> { callback.run() } }
    }

    fun setOnBackgroundClickListener(action: Runnable?) {
        backgroundClick = action?.let { callback -> { callback.run() } }
    }

    fun scrollToLine(index: Int, room: Int) {
        if (index !in lines.indices) return
        val action = scrollToLineAction
        if (action == null) pendingScroll = index to room else action(index, room)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LyricsList(
    lines: List<MeeTuneLyricLineView>,
    bottomPaddingPx: Int,
    currentFoot: () -> Int,
    onTouch: (() -> Unit)?,
    onBackgroundClick: (() -> Unit)?,
    onScrollAction: (((Int, Int) -> Unit) -> Unit),
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val backgroundInteraction = remember { MutableInteractionSource() }
    val density = LocalDensity.current
    val fadePx = with(density) { 64.dp.toPx() }

    SideEffect {
        onScrollAction { index, room ->
            scope.launch {
                listState.animateScrollToItem(index, scrollOffset = -(room / 3).coerceAtLeast(0))
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = backgroundInteraction,
                indication = null,
                enabled = onBackgroundClick != null,
            ) { onBackgroundClick?.invoke() }
            .pointerInput(onTouch) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onTouch?.invoke()
                    var released = false
                    while (!released) {
                        val event = awaitPointerEvent()
                        released = event.changes.none { it.pressed }
                    }
                }
            }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val requestedFoot = currentFoot()
                val foot = when {
                    requestedFoot >= 0 -> requestedFoot.toFloat()
                    listState.canScrollForward -> size.height
                    else -> -1f
                }
                if (foot >= 0f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startY = foot - fadePx,
                            endY = foot,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
                if (listState.canScrollBackward) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                            startY = 0f,
                            endY = fadePx,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 22.dp,
                top = 28.dp,
                end = 22.dp,
                bottom = with(density) { 28.dp + bottomPaddingPx.toDp() },
            ),
        ) {
            itemsIndexed(lines, key = { _, line -> System.identityHashCode(line) }) { _, line ->
                AndroidView(
                    factory = { line },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
