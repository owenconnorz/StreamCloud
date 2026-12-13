package com.streamcloud.app.ui

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.streamcloud.app.BuildConfig
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.updater.UpdateChecker
import com.streamcloud.app.data.updater.UpdateDownloadProgress
import com.streamcloud.app.data.updater.UpdateInfo
import com.streamcloud.app.data.updater.UpdateInstallResult
import com.streamcloud.app.data.updater.UpdateInstaller
import com.streamcloud.app.data.updater.formatReleaseNotes
import com.streamcloud.app.ui.icons.AppIcons as Icons
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.tvFocusBorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

private sealed interface TvUpdateModalState {
    data object Available : TvUpdateModalState
    data class Downloading(val progress: UpdateDownloadProgress) : TvUpdateModalState
    data object Installing : TvUpdateModalState
    data class NeedsPermission(val apkFile: File) : TvUpdateModalState
    data class Failed(val message: String) : TvUpdateModalState
}

/**
 * Checks for a newer release after the first app surface is available and
 * presents it once per release. A failed network check is deliberately not
 * persisted so it can retry.
 */
@Composable
fun StartupUpdatePrompt(
    enabled: Boolean,
    onOpenUpdateScreen: () -> Unit,
) {
    val context = LocalContext.current
    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val sl = remember { ServiceLocator.get(context.applicationContext) }
    val checker = remember { UpdateChecker(context.applicationContext) }
    val dismissedTag by sl.settings.startupUpdatePromptDismissedTag.collectAsState(initial = "")
    val autoCheck by sl.settings.updateAutoCheck.collectAsState(initial = true)
    val nightlyBuilds by sl.settings.updateNightlyBuilds.collectAsState(initial = false)
    val notifications by sl.settings.updateNotifications.collectAsState(initial = true)
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    var checking by remember { mutableStateOf(false) }

    LaunchedEffect(enabled, autoCheck, nightlyBuilds, notifications) {
        if (!enabled || !autoCheck || !notifications) {
            update = null
            return@LaunchedEffect
        }
        if (checking || update != null) return@LaunchedEffect
        checking = true
        try {
            val info = checker.fetchLatest(includeOlder = false, includePrereleases = nightlyBuilds)
            if (info?.isNewerThanInstalled == true && info.tagName != dismissedTag) {
                update = info
            }
        } catch (_: Exception) {
            // Startup updates must never block the app when GitHub is unavailable.
        } finally {
            checking = false
        }
    }

    val info = update ?: return

    fun dismissForThisRelease() {
        scope.launch { sl.settings.setStartupUpdatePromptDismissedTag(info.tagName) }
        update = null
    }

    if (isTv) {
        TvStartupUpdateDialog(
            info = info,
            checker = checker,
            onDismissLater = ::dismissForThisRelease,
            onDismissCancelled = { update = null },
        )
        return
    }

    val installFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { installFocusRequester.requestFocus() }
    }

    fun openDetails() {
        scope.launch { sl.settings.setStartupUpdatePromptDismissedTag(info.tagName) }
        update = null
        onOpenUpdateScreen()
    }

    Dialog(
        onDismissRequest = ::dismissForThisRelease,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 24.dp),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 10.dp,
        ) {
            Column(Modifier.padding(26.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier.size(54.dp),
                        shape = RoundedCornerShape(17.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    ) {
                        Icon(
                            Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                    Spacer(Modifier.size(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Update available",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            info.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
                Text(
                    "StreamCloud ${info.tagName} is ready.",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    "You’re currently on v${BuildConfig.VERSION_NAME}. Review the release details before installing.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "${formatBytes(info.sizeBytes)}  •  ${info.tagName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )

                if (info.notes.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "What’s new",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        formatReleaseNotes(info.notes),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 120.dp)
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                RoundedCornerShape(12.dp),
                            )
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(22.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = ::dismissForThisRelease,
                        modifier = Modifier.tvFocusBorder(RoundedCornerShape(12.dp)),
                    ) {
                        Text("Later")
                    }
                    Button(
                        onClick = ::openDetails,
                        modifier = Modifier
                            .focusRequester(installFocusRequester)
                            .tvFocusBorder(RoundedCornerShape(12.dp)),
                    ) {
                        Text("View update")
                    }
                }
            }
        }
    }
}

@Composable
private fun TvStartupUpdateDialog(
    info: UpdateInfo,
    checker: UpdateChecker,
    onDismissLater: () -> Unit,
    onDismissCancelled: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var modalState by remember(info.tagName) { mutableStateOf<TvUpdateModalState>(TvUpdateModalState.Available) }
    var downloadJob by remember(info.tagName) { mutableStateOf<Job?>(null) }
    val primaryFocusRequester = remember { FocusRequester() }
    val bulletLines = remember(info.notes) { extractUpdateBullets(info.notes) }
    val currentVersionLabel = remember {
        val v = BuildConfig.VERSION_NAME.trim()
        if (v.startsWith("v", ignoreCase = true)) v else "v$v"
    }

    LaunchedEffect(modalState::class) {
        runCatching { primaryFocusRequester.requestFocus() }
    }

    fun launchInstaller(apkFile: File) {
        scope.launch {
            modalState = TvUpdateModalState.Installing
            when (val res = UpdateInstaller.launchSystemInstaller(context, apkFile)) {
                is UpdateInstallResult.SessionStarted,
                UpdateInstallResult.InstalledPrivileged -> {
                    onDismissCancelled()
                }
                UpdateInstallResult.NeedsInstallPermission -> {
                    modalState = TvUpdateModalState.NeedsPermission(apkFile)
                    runCatching {
                        context.startActivity(
                            UpdateInstaller.installPermissionSettingsIntent(context).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }
                }
                is UpdateInstallResult.Failed -> {
                    modalState = TvUpdateModalState.Failed(res.message)
                }
            }
        }
    }

    fun startUpdateDownload() {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            modalState = TvUpdateModalState.Downloading(
                UpdateDownloadProgress(
                    downloadedBytes = 0L,
                    totalBytes = info.sizeBytes,
                    bytesPerSecond = 0L,
                    etaSeconds = null,
                ),
            )
            try {
                val apkFile = checker.downloadApkWithStats(info) { progress ->
                    modalState = TvUpdateModalState.Downloading(progress)
                }
                launchInstaller(apkFile)
            } catch (_: CancellationException) {
                onDismissCancelled()
            } catch (failure: Exception) {
                modalState = TvUpdateModalState.Failed(
                    failure.localizedMessage ?: "Download failed. Please try again.",
                )
            }
        }
    }

    fun cancelDownloadAndClose() {
        downloadJob?.cancel()
        downloadJob = null
        onDismissCancelled()
    }

    Dialog(
        onDismissRequest = {
            if (modalState is TvUpdateModalState.Downloading) {
                cancelDownloadAndClose()
            } else {
                onDismissLater()
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB8050614)),
            contentAlignment = Alignment.Center,
        ) {
            val cardShape = RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(0.76f)
                    .drawBehind {
                        val pad = 6.dp.toPx()
                        val r = 28.dp.toPx()
                        drawRoundRect(
                            color = Color(0xFF9333EA).copy(alpha = 0.24f),
                            topLeft = Offset(-pad, -pad),
                            size = Size(size.width + pad * 2, size.height + pad * 2),
                            cornerRadius = CornerRadius(r, r),
                        )
                    }
                    .clip(cardShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xF7141028), Color(0xFA0C0A1B)),
                        ),
                    )
                    .border(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                Color(0xFFC084FC),
                                Color(0xFF7C3AED),
                                Color(0xFFA855F7),
                            ),
                        ),
                        shape = cardShape,
                    ),
            ) {
                // Top-right purple aurora wave matching the reference design
                Canvas(modifier = Modifier.matchParentSize()) {
                    val w = size.width
                    val h = size.height
                    val wavePath = Path().apply {
                        moveTo(w * 0.22f, 0f)
                        lineTo(w, 0f)
                        lineTo(w, h * 0.42f)
                        cubicTo(
                            w * 0.86f, h * 0.26f,
                            w * 0.72f, h * 0.34f,
                            w * 0.56f, h * 0.22f,
                        )
                        cubicTo(
                            w * 0.44f, h * 0.13f,
                            w * 0.34f, h * 0.08f,
                            w * 0.22f, 0f,
                        )
                        close()
                    }
                    drawPath(
                        path = wavePath,
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xAA9333EA),
                                Color(0x666D28D9),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.84f, h * 0.08f),
                            radius = w * 0.65f,
                        ),
                    )
                    val ridgePath = Path().apply {
                        moveTo(w * 0.38f, h * 0.22f)
                        cubicTo(
                            w * 0.62f, h * 0.30f,
                            w * 0.78f, h * 0.06f,
                            w, h * 0.09f,
                        )
                    }
                    drawPath(
                        path = ridgePath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0x88C084FC),
                                Color(0xCCE879F9),
                            ),
                            startX = w * 0.38f,
                            endX = w,
                        ),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 26.dp),
                ) {
                    // Brand row: purple cloud-play icon + StreamCloud
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = null,
                                tint = Color(0xFF9333EA),
                                modifier = Modifier.size(30.dp),
                            )
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = "StreamCloud",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    // Header row: Download icon box + Title + Subtitle + Version pills
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        val iconBoxShape = RoundedCornerShape(18.dp)
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .clip(iconBoxShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF281947), Color(0xFF17112E)),
                                    ),
                                )
                                .border(1.5.dp, Color(0xFFA855F7), iconBoxShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(38.dp),
                            )
                        }

                        Column(Modifier.weight(1f)) {
                            val heading = when (modalState) {
                                TvUpdateModalState.Available -> "Update Available"
                                is TvUpdateModalState.Downloading -> "Downloading Update"
                                TvUpdateModalState.Installing -> "Installing Update"
                                is TvUpdateModalState.NeedsPermission -> "Allow App Installs"
                                is TvUpdateModalState.Failed -> "Update Failed"
                            }
                            val subtitle = when (modalState) {
                                TvUpdateModalState.Available ->
                                    "A new version of StreamCloud is ready to install."
                                is TvUpdateModalState.Downloading ->
                                    "Please wait while the latest version is downloaded."
                                TvUpdateModalState.Installing ->
                                    "Verifying package and opening the Android installer…"
                                is TvUpdateModalState.NeedsPermission ->
                                    "Enable \"Install unknown apps\" for StreamCloud, then choose Install Now."
                                is TvUpdateModalState.Failed ->
                                    (modalState as TvUpdateModalState.Failed).message
                            }
                            Text(
                                text = heading,
                                color = Color.White,
                                fontSize = 30.sp,
                                lineHeight = 34.sp,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = subtitle,
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xFF28243E))
                                        .padding(horizontal = 14.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = "Current: $currentVersionLabel",
                                        color = Color.White.copy(alpha = 0.88f),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                Text(
                                    text = "→",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 16.sp,
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(Color(0xFF6B35D6), Color(0xFF4F24B8)),
                                            ),
                                        )
                                        .border(1.2.dp, Color(0xFFC084FC), CircleShape)
                                        .padding(horizontal = 14.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = "New: ${info.tagName}",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(22.dp))

                    when (val state = modalState) {
                        TvUpdateModalState.Available -> {
                            Text(
                                text = "What’s New?",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.height(10.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x7019162D))
                                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val lines = if (bulletLines.isNotEmpty()) {
                                    bulletLines
                                } else {
                                    listOf("Includes the latest improvements and stability fixes for Android TV.")
                                }
                                lines.forEach { line ->
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 6.dp)
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFFA855F7)),
                                        )
                                        Text(
                                            text = line,
                                            color = Color.White.copy(alpha = 0.88f),
                                            fontSize = 14.sp,
                                            lineHeight = 19.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(24.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TvUpdaterPillButton(
                                    label = "Update Now",
                                    icon = Icons.Default.Download,
                                    primary = true,
                                    focusRequester = primaryFocusRequester,
                                    modifier = Modifier.width(220.dp),
                                    onClick = ::startUpdateDownload,
                                )
                                TvUpdaterPillButton(
                                    label = "Later",
                                    primary = false,
                                    modifier = Modifier.width(180.dp),
                                    onClick = onDismissLater,
                                )
                            }
                        }

                        is TvUpdateModalState.Downloading -> {
                            val progress = state.progress
                            val percent = (progress.fraction * 100f).roundToInt().coerceIn(0, 100)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                TvGlowingProgressBar(
                                    fraction = progress.fraction,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(22.dp),
                                )
                                Text(
                                    text = "$percent%",
                                    color = Color.White,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }

                            Spacer(Modifier.height(18.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TvDownloadStatItem(
                                    icon = Icons.Default.Download,
                                    text = "${formatBytes(progress.downloadedBytes)} / ${formatBytes(progress.totalBytes)}",
                                )
                                Box(
                                    Modifier
                                        .width(1.dp)
                                        .height(20.dp)
                                        .background(Color.White.copy(alpha = 0.18f)),
                                )
                                TvDownloadStatItem(
                                    icon = Icons.Default.Speed,
                                    text = formatSpeed(progress.bytesPerSecond),
                                )
                                Box(
                                    Modifier
                                        .width(1.dp)
                                        .height(20.dp)
                                        .background(Color.White.copy(alpha = 0.18f)),
                                )
                                TvDownloadStatItem(
                                    icon = Icons.Default.Schedule,
                                    text = formatEta(progress.etaSeconds),
                                )
                            }

                            Spacer(Modifier.height(26.dp))
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                TvUpdaterPillButton(
                                    label = "Cancel",
                                    primary = false,
                                    focusRequester = primaryFocusRequester,
                                    modifier = Modifier.width(200.dp),
                                    onClick = ::cancelDownloadAndClose,
                                )
                            }
                        }

                        TvUpdateModalState.Installing -> {
                            TvGlowingProgressBar(
                                fraction = 1f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(22.dp),
                            )
                            Spacer(Modifier.height(22.dp))
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                TvUpdaterPillButton(
                                    label = "Close",
                                    primary = false,
                                    focusRequester = primaryFocusRequester,
                                    modifier = Modifier.width(180.dp),
                                    onClick = onDismissCancelled,
                                )
                            }
                        }

                        is TvUpdateModalState.NeedsPermission -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TvUpdaterPillButton(
                                    label = "Install Now",
                                    icon = Icons.Default.Download,
                                    primary = true,
                                    focusRequester = primaryFocusRequester,
                                    modifier = Modifier.width(220.dp),
                                    onClick = { launchInstaller(state.apkFile) },
                                )
                                TvUpdaterPillButton(
                                    label = "Later",
                                    primary = false,
                                    modifier = Modifier.width(180.dp),
                                    onClick = onDismissLater,
                                )
                            }
                        }

                        is TvUpdateModalState.Failed -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TvUpdaterPillButton(
                                    label = "Try Again",
                                    icon = Icons.Default.Download,
                                    primary = true,
                                    focusRequester = primaryFocusRequester,
                                    modifier = Modifier.width(220.dp),
                                    onClick = ::startUpdateDownload,
                                )
                                TvUpdaterPillButton(
                                    label = "Later",
                                    primary = false,
                                    modifier = Modifier.width(180.dp),
                                    onClick = onDismissLater,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvGlowingProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Canvas(modifier = modifier) {
        val trackHeight = 16.dp.toPx().coerceAtMost(size.height)
        val trackTop = (size.height - trackHeight) / 2f
        val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)

        // Unfilled dark glass track
        drawRoundRect(
            color = Color(0x881A1633),
            topLeft = Offset(0f, trackTop),
            size = Size(size.width, trackHeight),
            cornerRadius = radius,
        )
        drawRoundRect(
            color = Color(0xFF7C59B5).copy(alpha = 0.55f),
            topLeft = Offset(0f, trackTop),
            size = Size(size.width, trackHeight),
            cornerRadius = radius,
            style = Stroke(width = 1.2.dp.toPx()),
        )

        val fillWidth = (size.width * clamped).coerceAtLeast(if (clamped > 0f) trackHeight else 0f)
        if (fillWidth > 0f) {
            // Soft symmetrical neon halo behind filled bar
            drawRoundRect(
                color = Color(0xFFA855F7).copy(alpha = 0.36f),
                topLeft = Offset(0f, trackTop - 3.dp.toPx()),
                size = Size(fillWidth, trackHeight + 6.dp.toPx()),
                cornerRadius = CornerRadius((trackHeight + 6.dp.toPx()) / 2f, (trackHeight + 6.dp.toPx()) / 2f),
            )
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF7C3AED),
                        Color(0xFFA855F7),
                        Color(0xFFC084FC),
                    ),
                    startX = 0f,
                    endX = fillWidth.coerceAtLeast(1f),
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(fillWidth, trackHeight),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun TvDownloadStatItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.80f),
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun TvUpdaterPillButton(
    label: String,
    primary: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val highlighted = focused || primary
    Box(
        modifier = modifier
            .height(48.dp)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .drawBehind {
                if (highlighted) {
                    val pad = if (focused) 4.dp.toPx() else 2.dp.toPx()
                    val r = (size.height + pad * 2) / 2f
                    drawRoundRect(
                        color = Color(0xFFA855F7).copy(alpha = if (focused) 0.44f else 0.24f),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2, size.height + pad * 2),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            }
            .clip(CircleShape)
            .background(
                when {
                    focused && primary -> Brush.horizontalGradient(listOf(Color(0xFF7C3AED), Color(0xFF5B21B6)))
                    primary -> Brush.horizontalGradient(listOf(Color(0xFF4F2490), Color(0xFF36196A)))
                    focused -> Brush.horizontalGradient(listOf(Color(0xFF3B246C), Color(0xFF28194E)))
                    else -> Brush.horizontalGradient(listOf(Color(0xCC1E1A33), Color(0xCC19162B)))
                },
            )
            .border(
                width = when {
                    focused -> 2.dp
                    primary -> 1.5.dp
                    else -> 1.dp
                },
                color = when {
                    focused -> Color(0xFFEBD9FF)
                    primary -> Color(0xFFC084FC)
                    else -> Color.White.copy(alpha = 0.24f)
                },
                shape = CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = label,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = if (highlighted) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}

private fun extractUpdateBullets(markdown: String): List<String> {
    if (markdown.isBlank()) return emptyList()
    val bullets = mutableListOf<String>()
    var inValidationSection = false
    for (rawLine in markdown.lineSequence()) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) continue
        if (trimmed.startsWith("#")) {
            inValidationSection = trimmed.contains("Validation", ignoreCase = true)
            continue
        }
        if (inValidationSection) continue
        val cleaned = when {
            trimmed.startsWith("- ") -> trimmed.removePrefix("- ").trim()
            trimmed.startsWith("* ") -> trimmed.removePrefix("* ").trim()
            trimmed.startsWith("• ") -> trimmed.removePrefix("• ").trim()
            else -> trimmed
        }.replace("**", "")
        if (cleaned.isNotEmpty()) {
            bullets.add(cleaned)
            if (bullets.size >= 4) break
        }
    }
    return bullets
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes / (1024f * 1024f)
    return if (mb >= 1f) "${"%.1f".format(mb)} MB" else "${bytes / 1024} KB"
}

private fun formatSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "Starting…"
    val mbps = bytesPerSecond / (1024f * 1024f)
    return if (mbps >= 1f) "${"%.1f".format(mbps)} MB/s" else "${bytesPerSecond / 1024} KB/s"
}

private fun formatEta(etaSeconds: Long?): String {
    if (etaSeconds == null) return "Calculating…"
    if (etaSeconds <= 0L) return "Almost done"
    val minutes = etaSeconds / 60L
    val seconds = etaSeconds % 60L
    return if (minutes > 0L) "~ ${minutes}m ${seconds}s remaining" else "~ ${seconds}s remaining"
}
