package com.streamcloud.app.ui.screens

import android.content.Intent
import android.media.AudioManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.streamcloud.app.BuildConfig
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.updater.PrivilegedAccess
import com.streamcloud.app.data.updater.UpdateChecker
import com.streamcloud.app.data.updater.UpdateInfo
import com.streamcloud.app.data.updater.UpdateInstallEvents
import com.streamcloud.app.data.updater.UpdateInstallMethod
import com.streamcloud.app.data.updater.UpdateInstallResult
import com.streamcloud.app.data.updater.UpdateInstaller
import com.streamcloud.app.data.updater.formatReleaseNotes
import com.streamcloud.app.audio.PlaybackBus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
@OptIn(androidx.media3.common.util.UnstableApi::class)
fun SystemUpdateDetailsContent(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { ServiceLocator.get(context.applicationContext).settings }
    val checker = remember { UpdateChecker(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val selectedMethodId by settings.updateInstallMethod.collectAsState(initial = UpdateInstallMethod.SYSTEM.id)
    val nightlyBuilds by settings.updateNightlyBuilds.collectAsState(initial = false)
    val autoInstall by settings.updateAutoInstall.collectAsState(initial = false)
    val installEvent by UpdateInstallEvents.state.collectAsState()
    val selectedMethod = UpdateInstallMethod.fromId(selectedMethodId)

    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    var checking by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0f) }
    var downloadedPath by remember { mutableStateOf<String?>(null) }
    var activeSessionId by remember { mutableStateOf<Int?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var privilegedConfirmation by remember { mutableStateOf<UpdateInstallMethod?>(null) }
    var pendingConfirmationIntent by remember { mutableStateOf<Intent?>(null) }
    var autoInstallRequested by remember { mutableStateOf(false) }

    fun checkForUpdate() {
        scope.launch {
            checking = true
            errorMessage = null
            statusMessage = null
            downloadedPath = null
            activeSessionId = null
            try {
                update = checker.fetchLatest(includeOlder = false, includePrereleases = nightlyBuilds)
                if (update == null) statusMessage = "You’re on the latest build."
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                errorMessage = failure.localizedMessage ?: "Could not check for updates."
            } finally {
                checking = false
            }
        }
    }

    fun downloadUpdate() {
        val release = update ?: return
        scope.launch {
            downloading = true
            downloadProgress = 0f
            statusMessage = null
            errorMessage = null
            try {
                val apk = checker.downloadApk(release) { progress ->
                    scope.launch { downloadProgress = progress }
                }
                downloadedPath = apk.absolutePath
                statusMessage = if (autoInstall) {
                    "Download complete. Installing automatically…"
                } else {
                    "Download complete. Review the install method, then install."
                }
                autoInstallRequested = autoInstall
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                errorMessage = failure.localizedMessage ?: "The update download failed."
            } finally {
                downloading = false
            }
        }
    }

    fun handleAndroidInstallResult(result: UpdateInstallResult) {
        when (result) {
            is UpdateInstallResult.SessionStarted -> {
                activeSessionId = result.sessionId
                pendingConfirmationIntent = null
                installing = true
                statusMessage = "Android is preparing the update."
                errorMessage = null
            }
            UpdateInstallResult.InstalledPrivileged -> {
                installing = false
                downloadedPath = null
                statusMessage = "The update installed. StreamCloud may restart."
            }
            UpdateInstallResult.NeedsInstallPermission -> {
                installing = false
                statusMessage = "Allow StreamCloud to install updates, then return here and tap Install."
                val intent = UpdateInstaller.installPermissionSettingsIntent(context)
                runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { errorMessage = "Could not open Android’s install-permission settings." }
            }
            is UpdateInstallResult.Failed -> {
                installing = false
                errorMessage = result.message
            }
        }
    }

    fun installWithAndroid(apk: File) {
        scope.launch {
            installing = true
            handleAndroidInstallResult(UpdateInstaller.installWithAndroid(context, apk))
        }
    }

    fun installSelectedMethod() {
        val apk = downloadedPath?.let(::File)?.takeIf { it.isFile }
        if (apk == null) {
            downloadedPath = null
            errorMessage = "Download the update again before installing."
            return
        }
        errorMessage = null
        if (selectedMethod == UpdateInstallMethod.SYSTEM) {
            installWithAndroid(apk)
        } else {
            privilegedConfirmation = selectedMethod
        }
    }

    fun runPrivilegedInstall(method: UpdateInstallMethod) {
        val apk = downloadedPath?.let(::File)?.takeIf { it.isFile }
        if (apk == null) {
            downloadedPath = null
            errorMessage = "Download the update again before installing."
            return
        }
        scope.launch {
            installing = true
            statusMessage = "Requesting ${method.label} permission…"
            val access = try {
                UpdateInstaller.requestPrivilegedAccess(context, method)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                PrivilegedAccess.UNAVAILABLE
            }

            if (access == PrivilegedAccess.GRANTED) {
                val installed = try {
                    UpdateInstaller.installPrivileged(context, apk, method)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    false
                }
                if (installed) {
                    handleAndroidInstallResult(UpdateInstallResult.InstalledPrivileged)
                    return@launch
                }
            }

            statusMessage = when (access) {
                PrivilegedAccess.UNAVAILABLE -> "${method.label} isn’t available. Continuing with Android confirmation."
                PrivilegedAccess.DENIED -> "${method.label} permission wasn’t granted. Continuing with Android confirmation."
                PrivilegedAccess.GRANTED -> "${method.label} couldn’t complete the install. Continuing with Android confirmation."
            }
            installWithAndroid(apk)
        }
    }

    LaunchedEffect(nightlyBuilds) { checkForUpdate() }

    LaunchedEffect(autoInstallRequested, downloadedPath, downloading, installing, autoInstall) {
        if (!autoInstallRequested || !autoInstall || downloading || installing) return@LaunchedEffect
        val apk = downloadedPath?.let(::File)?.takeIf { it.isFile } ?: return@LaunchedEffect
        val audioManager = context.getSystemService(AudioManager::class.java)
        while (autoInstall && audioManager?.isMusicActive == true) {
            statusMessage = "Waiting for playback to stop before installing."
            delay(3_000)
        }
        if (!autoInstall) return@LaunchedEffect
        autoInstallRequested = false
        if (selectedMethod == UpdateInstallMethod.SYSTEM) {
            installWithAndroid(apk)
        } else {
            runPrivilegedInstall(selectedMethod)
        }
    }

    LaunchedEffect(installEvent, activeSessionId) {
        val event = installEvent ?: return@LaunchedEffect
        if (event.sessionId != activeSessionId) return@LaunchedEffect
        when (event.status) {
            android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                installing = false
                pendingConfirmationIntent = event.confirmationIntent
                statusMessage = "Android needs your confirmation to finish installing."
            }
            android.content.pm.PackageInstaller.STATUS_SUCCESS -> {
                installing = false
                downloadedPath = null
                pendingConfirmationIntent = null
                statusMessage = "The update installed. StreamCloud may restart."
                errorMessage = null
            }
            else -> {
                installing = false
                pendingConfirmationIntent = null
                errorMessage = event.message?.takeIf(String::isNotBlank)
                    ?: "Android could not install the update."
            }
        }
    }

    val downloadedApk = downloadedPath?.let(::File)?.takeIf { it.isFile }
    val release = update
    val miniPlayerVisible by PlaybackBus.nowPlayingMediaId.collectAsState(initial = null)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "App update",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (checking && release == null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("Checking for the latest release…", color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            } else if (release != null) {
                UpdateReleaseCard(release)

                if (downloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Downloading update… ${(downloadProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (installing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                statusMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                errorMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                pendingConfirmationIntent?.let { confirmation ->
                    OutlinedUpdateButton(
                        label = "Open Android confirmation",
                        enabled = !installing,
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure { errorMessage = "Could not open the Android confirmation screen." }
                        },
                    )
                }
            } else {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "StreamCloud ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        statusMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        errorMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        Button(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = if (miniPlayerVisible != null) 88.dp else 16.dp,
                ),
            enabled = !checking && !downloading && !installing,
            onClick = when {
                release == null -> ::checkForUpdate
                downloadedApk == null -> ::downloadUpdate
                else -> ::installSelectedMethod
            },
        ) {
            Text(
                when {
                    checking -> "Checking…"
                    downloading -> "Downloading…"
                    installing -> "Installing…"
                    errorMessage != null && release == null -> "Try again"
                    release == null -> "Check for updates"
                    downloadedApk == null -> "Download"
                    else -> "Install"
                },
                modifier = Modifier.padding(vertical = 10.dp),
            )
        }
    }

    privilegedConfirmation?.let { method ->
        AlertDialog(
            onDismissRequest = { privilegedConfirmation = null },
            title = { Text("Use ${method.label} for this update?") },
            text = {
                Text(
                    "StreamCloud will request ${method.label} access to install this verified update. " +
                        "If that access is unavailable or denied, Android’s confirmation flow will be used instead.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        privilegedConfirmation = null
                        runPrivilegedInstall(method)
                    },
                ) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { privilegedConfirmation = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun UpdateReleaseCard(release: UpdateInfo) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Pending update",
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("StreamCloud version", style = MaterialTheme.typography.bodyLarge)
                Text(release.tagName, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            UpdateMetadataCard(
                title = "Update size",
                value = formatBytes(release.sizeBytes),
                modifier = Modifier.weight(1f),
            )
            UpdateMetadataCard(
                title = "Date",
                value = formatReleaseDate(release.publishedAt),
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (release.notes.isNotBlank()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Changelog",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                formatReleaseNotes(release.notes),
                modifier = Modifier
                    .fillMaxWidth(),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Composable
private fun UpdateMetadataCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun OutlinedUpdateButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        enabled = enabled,
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(label)
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "Unknown"
    val megabytes = bytes / (1024f * 1024f)
    return if (megabytes >= 1f) "${"%.1f".format(Locale.getDefault(), megabytes)} MB" else "${bytes / 1024} KB"
}

private fun formatReleaseDate(value: String?): String {
    if (value.isNullOrBlank()) return "Unknown"
    val parsed = runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse(value)
    }.getOrNull() ?: return value.take(10)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(parsed.time))
}
