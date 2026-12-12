package com.streamcloud.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import com.streamcloud.app.ui.theme.tvFocusBorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun SystemUpdateDetailsContent() {
    val context = LocalContext.current
    val settings = remember { ServiceLocator.get(context.applicationContext).settings }
    val checker = remember { UpdateChecker(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val selectedMethodId by settings.updateInstallMethod.collectAsState(initial = UpdateInstallMethod.SYSTEM.id)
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

    fun checkForUpdate() {
        scope.launch {
            checking = true
            errorMessage = null
            statusMessage = null
            downloadedPath = null
            activeSessionId = null
            try {
                update = checker.fetchLatest(includeOlder = false)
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
                statusMessage = "Download complete. Review the install method, then install."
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

    LaunchedEffect(Unit) { checkForUpdate() }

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

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
            UpdateInstallMethodPicker(
                selected = selectedMethod,
                onSelected = { method ->
                    scope.launch { settings.setUpdateInstallMethod(method.id) }
                },
            )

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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    enabled = !checking && !downloading && !installing,
                    onClick = ::checkForUpdate,
                ) {
                    Text("Check again")
                }
                Button(
                    modifier = Modifier.weight(1f),
                    enabled = !checking && !downloading && !installing,
                    onClick = if (downloadedApk == null) ::downloadUpdate else ::installSelectedMethod,
                ) {
                    Icon(
                        imageVector = if (downloadedApk == null) Icons.Default.Download else Icons.Default.SystemUpdate,
                        contentDescription = null,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(if (downloadedApk == null) "Download update" else "Install update")
                }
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
                    OutlinedUpdateButton("Check for updates", !checking, ::checkForUpdate)
                }
            }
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
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("StreamCloud version", style = MaterialTheme.typography.labelLarge)
                    Text(release.tagName, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
                    Text(release.title, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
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
            Text(
                "Current version  v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    .fillMaxWidth()
                    .heightIn(min = 72.dp, max = 320.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        RoundedCornerShape(16.dp),
                    )
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun UpdateInstallMethodPicker(
    selected: UpdateInstallMethod,
    onSelected: (UpdateInstallMethod) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Install method",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        UpdateInstallMethod.entries.forEach { method ->
            val description = when (method) {
                UpdateInstallMethod.SYSTEM -> "Android manages installation and asks for confirmation when required."
                UpdateInstallMethod.ROOT -> "Use root access for a direct install; Android confirmation is the fallback."
                UpdateInstallMethod.SHIZUKU -> "Use an authorized Shizuku service; Android confirmation is the fallback."
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusBorder(RoundedCornerShape(16.dp), showOutline = false)
                    .clickable { onSelected(method) }
                    .background(
                        if (selected == method) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        RoundedCornerShape(16.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected == method, onClick = { onSelected(method) })
                Column(Modifier.weight(1f).padding(start = 6.dp, end = 8.dp)) {
                    Text(
                        method.label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (selected == method) {
                    Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                }
            }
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
