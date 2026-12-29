package com.streamcloud.app.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.streamcloud.app.data.api.TmdbMovie

internal enum class SeekPreviewTab(val label: String) {
    CHAPTERS("Chapters"),
    RECOMMENDED("Recommended"),
    STATS("Stats"),
}

internal data class SeekPreviewStats(
    val resolution: String,
    val frameRate: String,
    val videoCodec: String,
    val videoBitrate: String,
    val audio: String,
    val subtitles: String,
    val status: String,
)

@Composable
internal fun SeekPreviewPanel(
    isTv: Boolean,
    selectedTab: SeekPreviewTab,
    pageIndex: Int,
    pageCount: Int,
    onTabSelected: (SeekPreviewTab) -> Unit,
    onPageSelected: (Int) -> Unit,
    frames: List<SeekPreviewFrame>,
    centerPositionMs: Long,
    framesLoading: Boolean,
    framesUnavailable: Boolean,
    recommendations: List<TmdbMovie>,
    recommendationsLoading: Boolean,
    stats: SeekPreviewStats,
    onFocusChanged: (Boolean) -> Unit,
    onSeek: (Long) -> Unit,
    onOpenRecommendation: (TmdbMovie) -> Unit,
    onClose: () -> Unit,
    durationMs: Long = 0L,
    initialFocusRequester: FocusRequester? = null,
    showTabs: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val panelShape = RoundedCornerShape(if (isTv) 24.dp else 20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(max = if (isTv) 680.dp else 500.dp)
            .clip(panelShape)
            .background(Color(0xF20D1120))
            .border(1.dp, Color.White.copy(alpha = 0.18f), panelShape)
            .padding(if (isTv) 24.dp else 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF282344)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Movie, null, tint = Color(0xFFD8C6FF), modifier = Modifier.size(20.dp))
                }
                Column {
                    Text(
                        "Preview",
                        color = Color.White,
                        fontSize = if (isTv) 24.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (selectedTab == SeekPreviewTab.CHAPTERS) {
                            formatPreviewTime(centerPositionMs)
                        } else {
                            "Playback details"
                        },
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            var closeFocused by remember { mutableStateOf(false) }
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (closeFocused) Color(0xFF453C60) else Color.White.copy(alpha = 0.08f))
                    .border(
                        if (closeFocused) 2.dp else 1.dp,
                        if (closeFocused) Color(0xFFE4D6FF) else Color.White.copy(alpha = 0.16f),
                        RoundedCornerShape(50),
                    )
                    .onFocusChanged {
                        closeFocused = it.isFocused
                        onFocusChanged(it.isFocused)
                    }
                    .clickable { onClose() }
                    .focusable(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Close, "Close Preview", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(if (isTv) 20.dp else 14.dp))
        if (showTabs) {
            SeekPreviewTabs(
                selectedTab = selectedTab,
                onTabSelected = onTabSelected,
                onFocusChanged = onFocusChanged,
                initialFocusRequester = initialFocusRequester,
            )
            Spacer(Modifier.height(if (isTv) 18.dp else 14.dp))
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = if (isTv) 410.dp else 360.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            when (selectedTab) {
                SeekPreviewTab.CHAPTERS -> Column {
                    SeekPreviewPager(
                        pageIndex = pageIndex,
                        pageCount = pageCount,
                        isTv = isTv,
                        onFocusChanged = onFocusChanged,
                        onPageSelected = onPageSelected,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (pageCount > 1) Spacer(Modifier.height(12.dp))
                    SeekPreviewGrid(
                        frames = frames,
                        centerPositionMs = centerPositionMs,
                        durationMs = durationMs,
                        pageIndex = pageIndex,
                        isLoading = framesLoading,
                        previewUnavailable = framesUnavailable,
                        isTv = isTv,
                        onFocusChanged = onFocusChanged,
                        onSeek = onSeek,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                SeekPreviewTab.RECOMMENDED -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isTv) 116.dp else 128.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                when {
                    recommendationsLoading -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFFD1B8FF),
                        )
                        Text(
                            "Loading recommendations…",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 13.sp,
                        )
                    }
                    recommendations.isEmpty() -> Text(
                        "Recommendations aren’t available for this title.",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                    )
                    else -> LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(end = 4.dp),
                    ) {
                        items(recommendations, key = { it.id }) { movie ->
                            var focused by remember(movie.id) { mutableStateOf(false) }
                            val recShape = RoundedCornerShape(12.dp)
                            Box(
                                modifier = Modifier
                                    .width(164.dp)
                                    .height(96.dp)
                                    .drawBehind {
                                        if (focused) {
                                            val pad = 4.dp.toPx()
                                            val radius = 14.dp.toPx()
                                            drawRoundRect(
                                            color = Color(0xFFBDA1FF).copy(alpha = 0.34f),
                                                topLeft = Offset(-pad, -pad),
                                                size = Size(size.width + pad * 2, size.height + pad * 2),
                                                cornerRadius = CornerRadius(radius, radius),
                                            )
                                        }
                                    }
                                    .clip(recShape)
                                    .background(Color(0xCC161C3B))
                                    .onFocusChanged {
                                        focused = it.isFocused
                                        onFocusChanged(it.isFocused)
                                    }
                                    .clickable { onOpenRecommendation(movie) }
                                    .focusable()
                                    .border(
                                        width = if (focused) 2.5.dp else 1.dp,
                                        color = if (focused) Color(0xFFE5D1FF) else Color.White.copy(alpha = 0.24f),
                                        shape = recShape,
                                    ),
                            ) {
                                AsyncImage(
                                    model = movie.backdropUrl ?: movie.posterUrl,
                                    contentDescription = movie.displayTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(38.dp)
                                        .background(
                                            Brush.verticalGradient(
                                        listOf(Color.Transparent, Color(0xE0090D19)),
                                            ),
                                        ),
                                    contentAlignment = Alignment.BottomStart,
                                ) {
                                    Text(
                                        movie.displayTitle,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                }
                SeekPreviewTab.STATS -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x99191D2B))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                        .padding(horizontal = if (isTv) 18.dp else 14.dp, vertical = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        val statColumns = if (isTv) 4 else 2
                        val statValues = listOf(
                            "Resolution" to stats.resolution,
                            "Frame rate" to stats.frameRate,
                            "Video" to stats.videoCodec,
                            "Bitrate" to stats.videoBitrate,
                            "Audio" to stats.audio,
                            "Subtitles" to stats.subtitles,
                            "Playback" to stats.status,
                        )
                        statValues.chunked(statColumns).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { (label, value) ->
                                    SeekStat(label, value, Modifier.weight(1f))
                                }
                                repeat(statColumns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SeekPreviewTabs(
    selectedTab: SeekPreviewTab,
    onTabSelected: (SeekPreviewTab) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    initialFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SeekPreviewTab.values().forEachIndexed { index, tab ->
            var focused by remember { mutableStateOf(false) }
            val selected = selectedTab == tab
            val tabShape = RoundedCornerShape(10.dp)
            val tabIcon = when (tab) {
                SeekPreviewTab.CHAPTERS -> Icons.Default.PlayArrow
                SeekPreviewTab.RECOMMENDED -> Icons.Default.AutoAwesome
                SeekPreviewTab.STATS -> Icons.Default.BarChart
            }
            val backgroundBrush = when {
                focused || selected -> Brush.horizontalGradient(
                    listOf(Color(0xFF8B5CF6), Color(0xFF5A32EA)),
                )
                else -> Brush.horizontalGradient(
                    listOf(Color(0xAA131938), Color(0xAA131938)),
                )
            }
            Box(
                modifier = Modifier
                    .then(
                        if (index == 0 && initialFocusRequester != null) {
                            Modifier.focusRequester(initialFocusRequester)
                        } else {
                            Modifier
                        },
                    )
                    .drawBehind {
                        if (focused || selected) {
                            val pad = if (focused) 3.dp.toPx() else 2.dp.toPx()
                            val radius = 12.dp.toPx()
                            drawRoundRect(
                                color = Color(0xFF8B5CF6).copy(alpha = if (focused) 0.42f else 0.24f),
                                topLeft = Offset(-pad, -pad),
                                size = Size(size.width + pad * 2, size.height + pad * 2),
                                cornerRadius = CornerRadius(radius, radius),
                            )
                        }
                    }
                    .clip(tabShape)
                    .background(backgroundBrush)
                    .border(
                        width = if (focused) 2.dp else 1.dp,
                        color = when {
                            focused -> Color(0xFFECDCFF)
                            selected -> Color(0xB8C7A8FF)
                            else -> Color.White.copy(alpha = 0.20f)
                        },
                        shape = tabShape,
                    )
                    .onFocusChanged {
                        focused = it.isFocused
                        onFocusChanged(it.isFocused)
                    }
                    .clickable(role = Role.Tab) { onTabSelected(tab) }
                    .focusable()
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = tabIcon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = tab.label,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeekStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = Color.White.copy(alpha = 0.58f), fontSize = 10.sp, maxLines = 1)
        Text(
            value,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
