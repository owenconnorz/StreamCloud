/*
 * Updates settings layout adapted from the Metrolist Project.
 * Source: https://github.com/MetrolistGroup/Metrolist/blob/e6d3deda9e29db75fd0b30dab70a06940ae23a2b/androidApp/src/main/kotlin/com/metrolist/android/ui/screens/settings/UpdatesScreen.kt
 * Original and adapted code are licensed under GPL-3.0; this file has been modified for StreamCloud.
 */
package com.streamcloud.app.ui.screens

import android.content.ClipData
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.updater.UpdateChecker
import com.streamcloud.app.data.updater.UpdateInfo
import com.streamcloud.app.data.updater.UpdateInstallMethod
import com.streamcloud.app.data.updater.formatReleaseNotes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun UpdatesSettingsContent(
    onOpenDetails: () -> Unit,
) {
    val context = LocalContext.current
    val settings = remember { ServiceLocator.get(context.applicationContext).settings }
    val checker = remember { UpdateChecker(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val autoCheck by settings.updateAutoCheck.collectAsState(initial = true)
    val nightlyBuilds by settings.updateNightlyBuilds.collectAsState(initial = false)
    val autoInstall by settings.updateAutoInstall.collectAsState(initial = false)
    val notifications by settings.updateNotifications.collectAsState(initial = true)
    val installMethodId by settings.updateInstallMethod.collectAsState(initial = UpdateInstallMethod.SYSTEM.id)
    val installMethod = UpdateInstallMethod.fromId(installMethodId)

    var latest by remember { mutableStateOf<UpdateInfo?>(null) }
    var releases by remember { mutableStateOf<List<UpdateInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var selectedRelease by remember { mutableStateOf<UpdateInfo?>(null) }
    var showInstallMethod by remember { mutableStateOf(false) }

    suspend fun loadReleases(useNightly: Boolean) {
        loading = true
        loadError = null
        try {
            latest = checker.fetchLatest(includeOlder = true, includePrereleases = useNightly)
            releases = checker.fetchReleaseHistory(limit = 12, includePrereleases = useNightly)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            loadError = failure.localizedMessage ?: "Could not load release information."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(nightlyBuilds) {
        loadReleases(nightlyBuilds)
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        UpdateStatusCard(
            loading = loading,
            latest = latest,
            error = loadError,
            nightlyBuilds = nightlyBuilds,
            onClick = onOpenDetails,
        )

        UpdateSettingsSection("General") {
            UpdateSwitchRow(
                title = "Automatically check for updates",
                checked = autoCheck,
                onCheckedChange = { enabled ->
                    scope.launch { settings.setUpdateAutoCheck(enabled) }
                },
            )
            UpdateSwitchRow(
                title = "Nightly builds",
                description = "Get a new build after every change. Nightly builds may be unstable.",
                checked = nightlyBuilds,
                onCheckedChange = { enabled ->
                    scope.launch { settings.setUpdateNightlyBuilds(enabled) }
                },
            )
            UpdatePreferenceRow(
                title = "Install updates with",
                description = when (installMethod) {
                    UpdateInstallMethod.SYSTEM -> "Android installer asks for confirmation when required."
                    UpdateInstallMethod.ROOT -> "Root installs directly when access is granted."
                    UpdateInstallMethod.SHIZUKU -> "Shizuku installs directly when access is granted."
                },
                onClick = { showInstallMethod = true },
            )
            UpdateSwitchRow(
                title = "Install updates automatically",
                description = "Install after downloading when nothing is playing. Needs Root, Shizuku, or Android install permission.",
                checked = autoInstall,
                onCheckedChange = { enabled ->
                    scope.launch { settings.setUpdateAutoInstall(enabled) }
                },
            )
            UpdateSwitchRow(
                title = "Update notifications",
                checked = notifications,
                onCheckedChange = { enabled ->
                    scope.launch { settings.setUpdateNotifications(enabled) }
                    if (enabled && !NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                        openAppNotificationSettings(context)
                    }
                },
            )
            UpdatePreferenceRow(
                title = "Android notification settings",
                description = "Choose which notifications Android allows for StreamCloud",
                onClick = { openAppNotificationSettings(context) },
            )
        }

        UpdateSettingsSection("Share app") {
            UpdatePreferenceRow(
                title = "Share app APK",
                description = "Share the installed app package as a file",
                onClick = {
                    runCatching { shareInstalledApk(context) }
                        .onFailure {
                            Toast.makeText(context, "Could not share the installed APK.", Toast.LENGTH_SHORT).show()
                        }
                },
            )
        }

        if (loading && releases.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        } else if (releases.isNotEmpty()) {
            UpdateSettingsSection("Changelogs") {
                releases.forEach { release ->
                    UpdatePreferenceRow(
                        title = release.tagName,
                        description = formatReleaseDate(release.publishedAt),
                        shape = RoundedCornerShape(6.dp),
                        onClick = { selectedRelease = release },
                    )
                }
            }
        }
    }

    if (showInstallMethod) {
        AlertDialog(
            onDismissRequest = { showInstallMethod = false },
            title = { Text("Install updates with") },
            text = {
                Column {
                    UpdateInstallMethod.entries.forEach { method ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    scope.launch { settings.setUpdateInstallMethod(method.id) }
                                    showInstallMethod = false
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = installMethod == method,
                                onClick = {
                                    scope.launch { settings.setUpdateInstallMethod(method.id) }
                                    showInstallMethod = false
                                },
                            )
                            Text(method.label, modifier = Modifier.padding(start = 8.dp))
                            if (installMethod == method) {
                                Spacer(Modifier.weight(1f))
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInstallMethod = false }) { Text("Close") }
            },
        )
    }

    selectedRelease?.let { release ->
        ModalBottomSheet(
            onDismissRequest = { selectedRelease = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 680.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    "Release notes · ${release.tagName}",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    text = formatReleaseNotes(release.notes).ifBlank { "No release notes were published." },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { selectedRelease = null },
                ) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
private fun UpdateStatusCard(
    loading: Boolean,
    latest: UpdateInfo?,
    error: String?,
    nightlyBuilds: Boolean,
    onClick: () -> Unit,
) {
    val status = when {
        loading && latest == null -> "Checking for updates…"
        latest?.isNewerThanInstalled == true -> "Update pending"
        error != null -> "Update check failed"
        latest == null && nightlyBuilds -> "No nightly build available"
        latest == null -> "You're on the latest build"
        else -> "You're on the latest build"
    }
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(11.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("App update", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Release notes and installation options",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    error ?: status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (latest?.isNewerThanInstalled == true) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun UpdateSettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        content()
    }
}

@Composable
private fun UpdateSwitchRow(
    title: String,
    description: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
                .padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                description?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun UpdatePreferenceRow(
    title: String,
    description: String? = null,
    shape: RoundedCornerShape = RoundedCornerShape(18.dp),
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                description?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun formatReleaseDate(value: String?): String {
    if (value.isNullOrBlank()) return "Release date unavailable"
    val date = runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse(value)
    }.getOrNull() ?: return value.substringBefore('T')
    val days = ((System.currentTimeMillis() - date.time).coerceAtLeast(0L) / 86_400_000L).toInt()
    val age = when (days) {
        0 -> "today"
        1 -> "1 day ago"
        else -> "$days days ago"
    }
    return "${SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(date)} ($age)"
}

private fun openAppNotificationSettings(context: android.content.Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun shareInstalledApk(context: android.content.Context) {
    val source = File(context.applicationInfo.sourceDir)
    check(source.isFile) { "Installed APK is unavailable." }
    val directory = File(context.cacheDir, "shared_apks").apply { mkdirs() }
    directory.listFiles()
        ?.filter { it.name.startsWith("streamcloud-") && System.currentTimeMillis() - it.lastModified() > 86_400_000L }
        ?.forEach(File::delete)
    val destination = File.createTempFile("streamcloud-", ".apk", directory)
    try {
        source.copyTo(destination, overwrite = true)
        val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destination)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, apkUri)
            clipData = ClipData.newUri(context.contentResolver, "StreamCloud APK", apkUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share app APK"))
    } catch (failure: Throwable) {
        destination.delete()
        throw failure
    }
}
