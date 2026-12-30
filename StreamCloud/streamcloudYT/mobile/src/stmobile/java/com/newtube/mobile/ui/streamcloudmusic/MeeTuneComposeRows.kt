package com.newtube.mobile.ui.streamcloudmusic

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.widget.ImageView
import android.widget.FrameLayout
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.material3.MaterialTheme
import com.bumptech.glide.Glide
import com.liskovsoft.smartyoutubetv2.tv.R
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Compose presentation for all data-backed phone Music rows. The Activity remains the owner of
 * navigation, API state, account state, and playback; UI actions route through its existing Host.
 */
class MeeTuneComposeRowView(context: Context) : FrameLayout(context) {
    private val composeView = ComposeView(context)

    init {
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        addView(
            composeView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
        )
    }

    fun bind(row: Any, host: Any, dynamicAccent: Int) {
        val typedRow = row as StreamCloudMusicAdapterBase.Row
        val typedHost = host as StreamCloudMusicAdapterBase.Host
        composeView.setContent {
            MeeTuneComposeRow(typedRow, typedHost, this, dynamicAccent)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MeeTuneComposeRow(
    row: StreamCloudMusicAdapterBase.Row,
    host: StreamCloudMusicAdapterBase.Host,
    anchor: View,
    dynamicAccent: Int,
) {
    when (row.type) {
        StreamCloudMusicAdapterBase.TITLE -> row.shelf?.let { shelf ->
            val playAll = shelf.moreBrowseId == null && shelf.items.size > 1 && shelf.allSongs()
            val action = when {
                playAll -> stringResource(R.string.mobile_playlist_play_all)
                shelf.moreBrowseId != null -> stringResource(R.string.streamcloud_music_show_all)
                else -> null
            }
            MeeTuneComposeShelfTitle(
                title = shelf.title.orEmpty(),
                strapline = shelf.strapline,
                actionLabel = action,
                titleColor = if (dynamicAccent != 0) Color(dynamicAccent) else colorResource(R.color.mobile_color_section_title),
                straplineColor = colorResource(R.color.mobile_color_on_surface_secondary),
                titleGlowColor = colorResource(R.color.mobile_color_on_surface),
                actionGlowColor = colorResource(R.color.mobile_color_on_surface_secondary),
                onAction = { if (playAll) host.playAll(shelf.items) else host.showAll(shelf) },
            )
        }
        StreamCloudMusicAdapterBase.SONG -> row.item?.let { item ->
            MeeTuneSongRow(
                item = item,
                number = item.number,
                host = host,
                anchor = anchor,
                onClick = { host.open(item, row.siblings.orEmpty()) },
            )
        }
        StreamCloudMusicAdapterBase.TOP -> row.item?.let { item ->
            MeeTuneTopResult(item, host, anchor) {
                host.open(item, row.siblings.orEmpty())
            }
        }
        StreamCloudMusicAdapterBase.HEADER -> row.item?.let { item ->
            MeeTunePageHeader(item, row.siblings.orEmpty(), host, anchor)
        }
        StreamCloudMusicAdapterBase.VIEW -> Unit
        else -> row.shelf?.let { shelf ->
            MeeTuneCarousel(shelf, row.style, host, anchor)
        }
    }
}

@Composable
private fun MeeTuneComposeShelfTitle(
    title: String,
    strapline: String?,
    actionLabel: String?,
    titleColor: Color,
    straplineColor: Color,
    titleGlowColor: Color,
    actionGlowColor: Color,
    onAction: () -> Unit,
) {
    val density = LocalDensity.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, top = 24.dp, end = 20.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (!strapline.isNullOrEmpty()) {
                Text(
                    text = strapline,
                    color = straplineColor,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = true)),
                )
            }
            Text(
                text = title,
                color = titleColor,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                    shadow = Shadow(color = titleGlowColor.copy(alpha = 0.35f), offset = Offset.Zero, blurRadius = with(density) { 10.dp.toPx() }),
                ),
            )
        }
        if (!actionLabel.isNullOrEmpty()) {
            Text(
                text = actionLabel,
                modifier = Modifier.padding(4.dp).clickable(onClick = onAction),
                color = titleColor,
                fontSize = 14.sp,
                maxLines = 1,
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                    shadow = Shadow(color = actionGlowColor.copy(alpha = 0.35f), offset = Offset.Zero, blurRadius = with(density) { 8.dp.toPx() }),
                ),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MeeTuneSongRow(
    item: MusicApi.Item,
    number: Int,
    host: StreamCloudMusicAdapterBase.Host,
    anchor: View,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val secondary = colorResource(R.color.mobile_color_on_surface_secondary)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = { host.songMenu(anchor, item) },
            )
            .padding(start = 20.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number > 0) {
            Text(number.toString(), Modifier.width(30.dp), color = secondary, fontSize = 17.sp)
        } else {
            MeeTuneArtwork(item, Modifier.size(48.dp), 6.dp, 48.dp)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.explicit) ExplicitBadge()
                Text(
                    text = item.title.orEmpty(),
                    color = colorResource(R.color.mobile_color_on_surface),
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!item.subtitle.isNullOrEmpty()) {
                Text(
                    text = item.subtitle,
                    Modifier.padding(top = 2.dp),
                    color = secondary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!item.duration.isNullOrEmpty()) {
            Text(item.duration, Modifier.padding(start = 8.dp), color = secondary, fontSize = 14.sp)
        }
        IconButton(onClick = { host.songMenu(anchor, item) }, modifier = Modifier.size(44.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_mobile_more_vert),
                contentDescription = stringResource(R.string.streamcloud_music_more),
                tint = secondary,
            )
        }
    }
}

@Composable
private fun MeeTuneTopResult(
    item: MusicApi.Item,
    host: StreamCloudMusicAdapterBase.Host,
    anchor: View,
    onClick: () -> Unit,
) {
    val primary = colorResource(R.color.mobile_color_on_surface)
    val secondary = colorResource(R.color.mobile_color_on_surface_secondary)
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MeeTuneArtwork(item, Modifier.size(96.dp), 8.dp, 96.dp)
            Column(Modifier.weight(1f).padding(start = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.explicit) ExplicitBadge()
                    Text(
                        item.title.orEmpty(),
                        color = primary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!item.subtitle.isNullOrEmpty()) {
                    Text(item.subtitle, Modifier.padding(top = 4.dp), color = secondary, fontSize = 15.sp, maxLines = 1)
                }
            }
            IconButton(onClick = { host.songMenu(anchor, item) }, modifier = Modifier.size(44.dp)) {
                Icon(painterResource(R.drawable.ic_mobile_more_vert), stringResource(R.string.streamcloud_music_more), tint = primary)
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onClick, modifier = Modifier.height(52.dp), shape = RoundedCornerShape(26.dp)) {
                Icon(painterResource(R.drawable.ic_streamcloud_music_play), null, Modifier.size(18.dp))
                Text(stringResource(R.string.streamcloud_music_play), Modifier.padding(start = 8.dp), fontSize = 16.sp)
            }
            OutlinedButton(
                onClick = { host.addToPlaylist(item) },
                modifier = Modifier.height(52.dp),
                shape = RoundedCornerShape(26.dp),
            ) {
                Icon(painterResource(R.drawable.ic_player_playlist_add), null, Modifier.size(18.dp))
                Text(stringResource(R.string.streamcloud_music_playlist), Modifier.padding(start = 8.dp), fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun MeeTunePageHeader(
    item: MusicApi.Item,
    songs: List<MusicApi.Item>,
    host: StreamCloudMusicAdapterBase.Host,
    anchor: View,
) {
    val primary = colorResource(R.color.mobile_color_on_surface)
    val secondary = colorResource(R.color.mobile_color_on_surface_secondary)
    val accent = colorResource(R.color.streamcloud_music_accent)
    var showFind by remember(item.browseId) { mutableStateOf(false) }
    var query by remember(item.browseId) { mutableStateOf("") }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val height = (maxWidth * 0.9f).coerceAtMost(LocalConfiguration.current.screenHeightDp.dp * 0.55f)
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MeeTuneArtwork(item, Modifier.fillMaxWidth().height(height), 0.dp, height)
            Text(
                item.title.orEmpty(),
                Modifier.padding(start = 24.dp, end = 24.dp, top = (-28).dp),
                color = primary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (!item.artist.isNullOrEmpty()) {
                Text(item.artist, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = accent, fontSize = 17.sp, maxLines = 1)
            }
            if (!item.meta.isNullOrEmpty()) {
                Text(
                    item.meta.uppercase(Locale.getDefault()),
                    Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    color = secondary,
                    fontSize = 12.sp,
                    letterSpacing = 0.7.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
            if (songs.isNotEmpty()) {
                Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (item.saveId != null || item.phoneSave) {
                        AndroidView(
                            modifier = Modifier.size(50.dp),
                            factory = { ctx -> ImageView(ctx).apply { setPadding(14, 14, 14, 14) } },
                            update = { icon ->
                                icon.setImageResource(if (item.saved) R.drawable.ic_mobile_check else R.drawable.ic_mobile_add)
                                icon.setOnClickListener { host.save(item, icon) }
                            },
                        )
                    }
                    IconButton(onClick = {
                        val shuffled = songs.shuffled()
                        shuffled.firstOrNull { it.playable() }?.let { host.open(it, shuffled) }
                    }) {
                        Icon(painterResource(R.drawable.ic_streamcloud_music_shuffle), stringResource(R.string.streamcloud_music_shuffle), tint = primary)
                    }
                    Button(
                        onClick = { songs.firstOrNull { it.playable() }?.let { host.open(it, songs) } },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                    ) {
                        Icon(painterResource(R.drawable.ic_streamcloud_music_play), null, Modifier.size(20.dp))
                        Text(stringResource(R.string.streamcloud_music_play), Modifier.padding(start = 6.dp))
                    }
                    IconButton(onClick = { showFind = !showFind }) {
                        Icon(painterResource(R.drawable.ic_mobile_search), stringResource(R.string.streamcloud_music_find), tint = primary)
                    }
                    IconButton(onClick = { host.pageMenu(anchor, item, songs) }) {
                        Icon(painterResource(R.drawable.ic_streamcloud_music_more), stringResource(R.string.streamcloud_music_more), tint = primary)
                    }
                }
                if (showFind) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it; host.find(it) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(colorResource(R.color.mobile_color_field))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = primary),
                        cursorBrush = SolidColor(accent),
                        decorationBox = { field ->
                            if (query.isEmpty()) Text(stringResource(R.string.streamcloud_music_find), color = secondary)
                            field()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MeeTuneCarousel(
    shelf: MusicApi.Shelf,
    style: Int,
    host: StreamCloudMusicAdapterBase.Host,
    anchor: View,
) {
    val songs = shelf.items
    when (style) {
        StreamCloudMusicAdapterBase.COLUMNS -> {
            val pageWidth = (LocalConfiguration.current.screenWidthDp - 46).coerceAtLeast(250).dp
            LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(songs.chunked(4)) { _, page ->
                    Column(Modifier.width(pageWidth)) {
                        page.forEach { item ->
                             MeeTuneSongRow(
                                 item = item,
                                 number = item.number,
                                 host = host,
                                 anchor = anchor,
                                 onClick = { host.open(item, songs) },
                             )
                        }
                    }
                }
            }
        }
        StreamCloudMusicAdapterBase.GRID, StreamCloudMusicAdapterBase.SHORTCUTS -> {
            val columns = if (style == StreamCloudMusicAdapterBase.SHORTCUTS) 2 else 3
            val width = ((LocalConfiguration.current.screenWidthDp - 40) / columns).dp
            Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp)) {
                songs.chunked(columns).forEach { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        line.forEach { item ->
                            if (style == StreamCloudMusicAdapterBase.SHORTCUTS) {
                                MeeTuneShortcut(item, width, host, anchor) { host.open(item, songs) }
                            } else {
                                MeeTuneTile(item, width, host, anchor) { host.open(item, songs) }
                            }
                        }
                        repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }
        }
        else -> {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(songs, key = { index, item -> item.videoId ?: item.browseId ?: "${item.title}-$index" }) { index, item ->
                    when (style) {
                        StreamCloudMusicAdapterBase.BIG -> MeeTuneBigCard(item, host, anchor) { host.open(item, songs) }
                        StreamCloudMusicAdapterBase.WIDE -> MeeTuneWideCard(item, host, anchor) { host.open(item, songs) }
                        StreamCloudMusicAdapterBase.MOODS -> MeeTuneMoodCard(item, index, host, anchor) {
                            host.open(item, songs)
                        }
                        else -> MeeTuneTile(item, 152.dp, host, anchor) { host.open(item, songs) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MeeTuneTile(
    item: MusicApi.Item,
    width: Dp,
    host: StreamCloudMusicAdapterBase.Host,
    anchor: View,
    onClick: () -> Unit,
) {
    Column(
        Modifier.width(width).combinedClickable(
            onClick = onClick,
            onLongClick = { if (item.playable()) host.songMenu(anchor, item) else host.cardMenu(anchor, item) },
        ),
    ) {
        MeeTuneArtwork(item, Modifier.size(width), 12.dp, width)
        Text(
            item.title.orEmpty(),
            Modifier.fillMaxWidth().padding(top = 8.dp),
            color = colorResource(R.color.mobile_color_on_surface),
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!item.subtitle.isNullOrEmpty()) {
            Text(item.subtitle, Modifier.fillMaxWidth(), color = colorResource(R.color.mobile_color_on_surface_secondary), fontSize = 13.sp, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MeeTuneBigCard(
    item: MusicApi.Item,
    host: StreamCloudMusicAdapterBase.Host,
    anchor: View,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(236.dp, 320.dp).clip(RoundedCornerShape(18.dp)).combinedClickable(
            onClick = onClick,
            onLongClick = { if (item.playable()) host.songMenu(anchor, item) else host.cardMenu(anchor, item) },
        ),
    ) {
        MeeTuneArtwork(item, Modifier.fillMaxSize(), 18.dp, 236.dp)
        Box(
            Modifier.fillMaxWidth().height(170.dp).align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.title.orEmpty(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!item.subtitle.isNullOrEmpty()) Text(item.subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MeeTuneWideCard(
    item: MusicApi.Item,
    host: StreamCloudMusicAdapterBase.Host,
    anchor: View,
    onClick: () -> Unit,
) {
    Box(
        Modifier.width((LocalConfiguration.current.screenWidthDp - 40).dp).aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp)).combinedClickable(
                onClick = onClick,
                onLongClick = { if (item.playable()) host.songMenu(anchor, item) else host.cardMenu(anchor, item) },
            ),
    ) {
        MeeTuneArtwork(item, Modifier.fillMaxSize(), 16.dp, 320.dp)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(item.title.orEmpty(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (!item.subtitle.isNullOrEmpty()) Text(item.subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
        }
    }
}

@Composable
private fun MeeTuneMoodCard(
    item: MusicApi.Item,
    index: Int,
    host: StreamCloudMusicAdapterBase.Host,
    anchor: View,
    onClick: () -> Unit,
) {
    val fallback = listOf(Color(0xFF1DB954), Color(0xFF2D9CDB), Color(0xFF3F51B5), Color(0xFFE91E63), Color(0xFFFF9800))
    val color = if (item.color != 0) Color(item.color or 0xFF000000.toInt()) else fallback[index % fallback.size]
    val key = "${item.browseId}|${item.params}"
    var covers by remember(key) { mutableStateOf(MeeTuneMoodCovers.cached[key]) }
    val context = LocalContext.current
    LaunchedEffect(key) {
        val activity = context.findActivity()
        if (covers == null && activity != null && item.browseId != null
            && MeeTuneMoodCovers.loading.putIfAbsent(key, true) == null
        ) {
            StreamCloudMusic.run(
                activity,
                {
                    val found = ArrayList<String>()
                    for (shelf in MusicApi.browse(activity, item.browseId, item.params)) {
                        if (shelf.header) continue
                        for (song in shelf.items) {
                            if (song.art != null && found.size < 3 && !found.contains(song.art)) found.add(song.art)
                        }
                    }
                    found
                },
                { found, _ ->
                    MeeTuneMoodCovers.loading.remove(key)
                    if (found != null) {
                        MeeTuneMoodCovers.cached[key] = found
                        covers = found
                    }
                },
            )
        }
    }
    val artBehind = item.withArt(covers?.getOrNull(1) ?: item.art)
    val artMiddle = item.withArt(covers?.getOrNull(2) ?: item.art)
    Box(
        Modifier.width(152.dp).height(172.dp).combinedClickable(
            onClick = onClick,
            onLongClick = { host.cardMenu(anchor, item) },
        ),
    ) {
        MeeTuneArtwork(artBehind, Modifier.size(140.dp).align(Alignment.TopEnd).offset(x = (-8).dp, y = 8.dp), 18.dp, 140.dp, color)
        MeeTuneArtwork(artMiddle, Modifier.size(142.dp).align(Alignment.TopCenter).offset(y = 4.dp), 18.dp, 142.dp, color)
        MeeTuneArtwork(item, Modifier.size(144.dp).align(Alignment.TopStart), 18.dp, 144.dp, color)
        Text(
            item.title.orEmpty(),
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 4.dp),
            color = colorResource(R.color.mobile_color_on_surface),
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private object MeeTuneMoodCovers {
    val cached = ConcurrentHashMap<String, List<String>>()
    val loading = ConcurrentHashMap<String, Boolean>()
}

private fun MusicApi.Item.withArt(art: String?): MusicApi.Item = MusicApi.Item().also {
    it.title = title
    it.art = art
    it.color = color
}

private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return context as? Activity
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MeeTuneShortcut(
    item: MusicApi.Item,
    width: Dp,
    host: StreamCloudMusicAdapterBase.Host,
    anchor: View,
    onClick: () -> Unit,
) {
    Row(
        Modifier.width(width).height(76.dp).clip(RoundedCornerShape(12.dp))
            .background(colorResource(R.color.mobile_color_card)).combinedClickable(
                onClick = onClick,
                onLongClick = { host.cardMenu(anchor, item) },
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MeeTuneArtwork(item, Modifier.size(36.dp), 9.dp, 36.dp)
        Column(Modifier.padding(start = 9.dp)) {
            Text(item.title.orEmpty(), color = colorResource(R.color.mobile_color_on_surface), fontSize = 13.sp, maxLines = 1)
            if (!item.subtitle.isNullOrEmpty()) Text(item.subtitle, color = colorResource(R.color.mobile_color_on_surface_secondary), fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun MeeTuneArtwork(
    item: MusicApi.Item,
    modifier: Modifier,
    corner: Dp,
    targetSizeDp: Dp,
    baseColor: Color = colorResource(R.color.mobile_color_card),
) {
    val context = LocalContext.current
    val targetPx = with(LocalDensity.current) { targetSizeDp.roundToPx() }
    val shape = if (item.round) CircleShape else RoundedCornerShape(corner)
    Box(modifier.clip(shape).background(baseColor)) {
        AndroidView(
            modifier = Modifier.fillMaxSize().then(if (item.downloadPercent >= 0) Modifier.blur(5.dp) else Modifier),
            factory = { ctx ->
                ImageView(ctx).apply {
                    id = R.id.streamcloud_music_art
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    contentDescription = null
                }
            },
            update = { image ->
                val url = item.art?.let { art ->
                    val smallArt = with(image.resources.displayMetrics) { 120f * density }.toInt()
                    if (targetPx in 1 until smallArt) MusicApi.sized(art, targetPx) else art
                }
                image.foreground = StreamCloudMusicPlaying.on(image.context, item.videoId)
                val key = if (item.icon != 0) "glyph:${item.icon}" else url ?: "placeholder:${item.title}"
                if (image.tag != key) {
                    image.tag = key
                    if (item.icon != 0) {
                        Glide.with(image).clear(image)
                        image.setImageDrawable(StreamCloudMusicGlyphCard(context, item.icon))
                    } else {
                        Glide.with(image).load(url).placeholder(StreamCloudMusicCover(item.title)).into(image)
                    }
                }
            },
        )
        if (item.downloadPercent >= 0) {
            Box(Modifier.fillMaxSize().background(Color(0x59000000)), contentAlignment = Alignment.Center) {
                Text(
                    item.downloadSpeed?.let { "${item.downloadPercent}%\n$it" } ?: "${item.downloadPercent}%",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
            Box(Modifier.fillMaxWidth().height(3.dp).align(Alignment.BottomStart).background(Color.White.copy(alpha = 0.35f))) {
                Box(Modifier.fillMaxWidth(item.downloadPercent.coerceIn(0, 100) / 100f).fillMaxHeight().background(Color.White))
            }
        }
    }
}

@Composable
private fun ExplicitBadge() {
    Text(
        "E",
        Modifier.padding(end = 4.dp).clip(RoundedCornerShape(3.dp))
            .background(colorResource(R.color.mobile_color_field)).padding(horizontal = 4.dp, vertical = 1.dp),
        color = colorResource(R.color.mobile_color_on_surface_secondary),
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
    )
}
