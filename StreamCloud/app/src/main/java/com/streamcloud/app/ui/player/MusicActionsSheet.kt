package com.streamcloud.app.ui.player

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BedtimeOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import com.streamcloud.app.audio.AudioFx
import com.streamcloud.app.audio.SystemEqualizerPanel
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.streamcloud.app.ui.theme.AlbumArtThemeBus
import com.streamcloud.app.data.downloads.MusicDownloader
import com.streamcloud.app.data.library.LibraryDb
import com.streamcloud.app.data.listentogether.ListenTogetherRepository
import com.streamcloud.app.data.listentogether.LtConnectionState
import com.streamcloud.app.ui.haptics.performSystemClickHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun MusicActionsSheet(
    controller: Player,
    currentMediaId: String?,
    currentTitle: String,
    currentArtist: String,
    spotifyTrackId: String?,
    isLiked: Boolean,
    isDownloaded: Boolean,
    sleepActive: Boolean = false,
    onSleep: () -> Unit = {},
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenArtistSearch: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val accentRaw  by AlbumArtThemeBus.accent.collectAsState()
    val sheetBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val sheetAccent by animateColorAsState(accentRaw, animationSpec = tween(700), label = "sheetAccent")

    var showDetails by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }






    val mm = controller.mediaMetadata
    var videoId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(currentMediaId, mm) {
        videoId = mm.extras?.getString("videoId")
            ?: extractYouTubeVideoId(mm.extras?.getString("watchUrl"))
            ?: extractYouTubeVideoId(currentMediaId)
            ?: extractYouTubeVideoId(controller.currentMediaItem?.requestMetadata?.mediaUri?.toString())

            ?: runCatching {
                val recent = com.streamcloud.app.data.library.LibraryDb
                    .get(context.applicationContext).tracks().recent().first().firstOrNull()
                extractYouTubeVideoId(recent?.url)
            }.getOrNull()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        scrimColor = Color.Black.copy(alpha = 0.55f),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {

            VolumeRow(context, accentColor = sheetAccent)

            Divider(Modifier.padding(vertical = 12.dp))

            ActionRow(
                icon = if (sleepActive) Icons.Default.BedtimeOff else Icons.Default.Bedtime,
                title = if (sleepActive) "Cancel sleep timer" else "Sleep timer",
                subtitle = if (sleepActive) "Tap to cancel" else "Stop playback after a set time",
            ) { onSleep() }

            Divider(Modifier.padding(vertical = 12.dp))


            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChipPill(
                    icon = Icons.Default.Podcasts, label = "Radio",
                    modifier = Modifier.weight(1f),
                ) {
                    val seedId = currentMediaId
                    if (seedId.isNullOrBlank()) {
                        toast(context, "No song to start radio from")
                    } else {
                        scope.launch {
                            runCatching {
                                com.streamcloud.app.data.ytmusic.YtPlayback
                                    .startRadioFromCurrent(context, seedId)
                            }.onFailure { toast(context, "Radio failed: ${it.message}") }
                                .onSuccess { toast(context, "Started radio") }
                        }
                        onDismiss()
                    }
                }
                ChipPill(
                    icon = Icons.Default.PlaylistAdd, label = "Add",
                    modifier = Modifier.weight(1f),
                ) {



                    if (spotifyTrackId.isNullOrBlank() && videoId.isNullOrBlank()) {
                        toast(context, "No song playing — start a track first")
                    } else {
                        showAddToPlaylist = true
                    }
                }
                ChipPill(
                    icon = Icons.Default.Share, label = "Share",
                    modifier = Modifier.weight(1f),
                ) {
                    val mid = currentMediaId
                    if (mid.isNullOrBlank()) toast(context, "Nothing to share")
                    else {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, currentTitle.ifBlank { "Music" })
                            putExtra(Intent.EXTRA_TEXT, "${currentTitle} — ${currentArtist}\n$mid")
                        }
                        context.startActivity(
                            Intent.createChooser(send, "Share song")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))


            ActionRow(
                icon = Icons.Default.Person,
                title = "View artist",
                subtitle = currentArtist.ifBlank { "Unknown artist" },
            ) {
                val a = currentArtist.trim()
                if (a.isBlank()) toast(context, "No artist on this track")
                else {
                    onDismiss()
                    onOpenArtistSearch(a)
                }
            }
            ActionRow(
                icon = Icons.Default.LibraryAdd,
                title = if (isLiked) "Remove from library" else "Add to library",
            ) {
                val mid = currentMediaId
                if (mid.isNullOrBlank()) toast(context, "Nothing playing")
                else scope.launch {
                    LibraryDb.get(context.applicationContext).tracks()
                        .setLikedAt(mid, if (isLiked) null else System.currentTimeMillis())
                    toast(context, if (isLiked) "Removed from library" else "Added to library")
                    onDismiss()
                }
            }
            ActionRow(
                icon = Icons.Default.Download,
                title = if (isDownloaded) "Downloaded" else "Download",
                enabled = !isDownloaded,
            ) {
                val mid = currentMediaId
                if (mid.isNullOrBlank()) toast(context, "Nothing playing")
                else {
                    toast(context, "Download started")
                    val vid = videoId
                    if (vid != null) {
                        com.streamcloud.app.data.ytmusic.YtPlayback.downloadSong(
                            context,
                            com.streamcloud.app.data.ytmusic.YtmSong(
                                videoId = vid,
                                title = currentTitle,
                                artist = currentArtist,
                                album = null,
                                thumbnail = null,
                                durationSeconds = null,
                                spotifyTrackId = spotifyTrackId,
                            ),
                        )
                    } else {
                        val req = androidx.media3.exoplayer.offline.DownloadRequest
                            .Builder(mid, android.net.Uri.parse(mid))
                            .setData(currentTitle.toByteArray(Charsets.UTF_8))
                            .setCustomCacheKey(mid)
                            .build()
                        androidx.media3.exoplayer.offline.DownloadService.sendAddDownload(
                            context,
                            com.streamcloud.app.data.downloads.MusicExoDownloadService::class.java,
                            req,
                            false,
                        )
                    }
                    onDismiss()
                }
            }
            ActionRow(
                icon = Icons.Default.Groups,
                title = "Listen Together",
                subtitle = "Sync playback with a friend (coming soon)",
            ) {
                toast(context, "Listen Together is coming soon")
            }
            ActionRow(
                icon = Icons.Default.Info,
                title = "Details",
                subtitle = "View the song's information",
            ) { showDetails = true }
            ActionRow(
                icon = Icons.Default.Equalizer,
                title = "Equalizer",
                subtitle = "Adjust the audio equalizer",
            ) {
                if (!openSystemEqualizer(context, controller)) {
                    onDismiss()
                    toast(context, "Start music playback first, or your device may not provide a system equalizer.")
                }
            }
            ActionRow(
                icon = Icons.Default.Tune,
                title = "Advanced",
                subtitle = "Change the song's tempo and pitch",
            ) { showAdvanced = true }
        }
    }

    if (showAddToPlaylist) {
        if (!spotifyTrackId.isNullOrBlank()) {
            SpotifyAddToPlaylistSheet(
                spotifyTrackId = spotifyTrackId,
                songTitle = currentTitle,
                onDismiss = { showAddToPlaylist = false },
            )
        } else {
            AddToPlaylistSheet(
                videoId = videoId,
                songTitle = currentTitle,
                onDismiss = { showAddToPlaylist = false },
            )
        }
    }
    if (showDetails) {
        DetailsDialog(
            title = currentTitle,
            artist = currentArtist,
            mediaId = currentMediaId,
            durationMs = controller.duration.coerceAtLeast(0L),
            onDismiss = { showDetails = false },
        )
    }
    if (showAdvanced) {
        AdvancedDialog(
            initial = controller.playbackParameters,
            onDismiss = { showAdvanced = false },
            onApply = { speed, pitch ->
                controller.playbackParameters = PlaybackParameters(speed, pitch)
                showAdvanced = false
                toast(context, "Tempo ${"%.2f".format(speed)}× · Pitch ${"%.2f".format(pitch)}×")
            },
        )
    }
}

@Composable
private fun VolumeRow(context: Context, accentColor: Color = Color(0xFFB8E0DA)) {
    val hapticView = LocalView.current
    val am = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var current by remember { mutableStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC)) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(750)
            current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when {
                current == 0 -> Icons.Default.VolumeOff
                current < maxVol / 2 -> Icons.Default.VolumeDown
                else -> Icons.Default.VolumeUp
            },
            contentDescription = "Volume",
            tint = accentColor,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Slider(
            value = current.toFloat(),
            valueRange = 0f..maxVol.toFloat(),
            steps = (maxVol - 1).coerceAtLeast(0),
            onValueChange = { v ->
                val i = v.toInt().coerceIn(0, maxVol)
                if (i != current) {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, i, 0)
                    current = i
                }
            },
            onValueChangeFinished = { hapticView.performSystemClickHaptic() },
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = Color.White.copy(alpha = 0.1f),
            ),
        )
    }
}

@Composable
private fun ChipPill(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val hapticView = LocalView.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.74f))
            .clickable {
                hapticView.performSystemClickHaptic()
                onClick()
            },
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val hapticView = LocalView.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.72f else 0.42f))
            .clickable(enabled = enabled) {
                hapticView.performSystemClickHaptic()
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon, contentDescription = title,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else 0.4f),
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Divider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Color.White.copy(alpha = 0.07f))
    )
}

@Composable
private fun DetailsDialog(
    title: String,
    artist: String,
    mediaId: String?,
    durationMs: Long,
    onDismiss: () -> Unit,
) {
    val hapticView = LocalView.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Details") },
        text = {
            Column {
                DetailLine("Title", title.ifBlank { "—" })
                DetailLine("Artist", artist.ifBlank { "—" })
                DetailLine("Duration", formatDur(durationMs))
                mediaId?.let { DetailLine("Source", it) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    hapticView.performSystemClickHaptic()
                    onDismiss()
                },
            ) { Text("Close") }
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AdvancedDialog(
    initial: PlaybackParameters,
    onDismiss: () -> Unit,
    onApply: (speed: Float, pitch: Float) -> Unit,
) {
    val hapticView = LocalView.current
    var speed by remember { mutableStateOf(initial.speed) }
    var pitch by remember { mutableStateOf(initial.pitch) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tempo & pitch") },
        text = {
            Column {
                Text("Speed: ${"%.2f".format(speed)}×", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = speed,
                    valueRange = 0.5f..2.0f,
                    onValueChange = { speed = (it * 20).toInt() / 20f },
                    onValueChangeFinished = { hapticView.performSystemClickHaptic() },
                )
                Spacer(Modifier.height(8.dp))
                Text("Pitch: ${"%.2f".format(pitch)}×", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = pitch,
                    valueRange = 0.5f..2.0f,
                    onValueChange = { pitch = (it * 20).toInt() / 20f },
                    onValueChangeFinished = { hapticView.performSystemClickHaptic() },
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = {
                            hapticView.performSystemClickHaptic()
                            speed = 1f
                            pitch = 1f
                        },
                    ) { Text("Reset") }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    hapticView.performSystemClickHaptic()
                    onApply(speed, pitch)
                },
            ) { Text("Apply") }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    hapticView.performSystemClickHaptic()
                    onDismiss()
                },
            ) { Text("Cancel") }
        },
    )
}

private fun toast(context: Context, msg: String) {
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}

private fun extractYouTubeVideoId(raw: String?): String? {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return null

    val bareIdRegex = Regex("^[A-Za-z0-9_-]{11}$")
    if (bareIdRegex.matches(s)) return s

    val vParam = Regex("[?&]v=([A-Za-z0-9_-]{11})").find(s)
    if (vParam != null) return vParam.groupValues[1]

    val shortLink = Regex("youtu\\.be/([A-Za-z0-9_-]{11})").find(s)
    if (shortLink != null) return shortLink.groupValues[1]
    return null
}

private fun formatDur(ms: Long): String {
    if (ms <= 0) return "—"
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

private fun openSystemEqualizer(context: Context, controller: Player): Boolean {
    val sessionId: Int? = AudioFx.activeAudioSessionId() ?: runCatching {
        val ex = controller as? androidx.media3.exoplayer.ExoPlayer
        ex?.audioSessionId?.takeIf { it > 0 }
    }.getOrNull()
    return SystemEqualizerPanel.open(context, sessionId)
}
