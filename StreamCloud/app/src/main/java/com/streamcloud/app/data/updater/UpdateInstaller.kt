package com.streamcloud.app.data.updater

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.net.Uri
import androidx.core.content.FileProvider
import rikka.shizuku.Shizuku
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.coroutines.resume

sealed interface UpdateInstallResult {
    data class SessionStarted(val sessionId: Int) : UpdateInstallResult
    data object InstalledPrivileged : UpdateInstallResult
    data object NeedsInstallPermission : UpdateInstallResult
    data class Failed(val message: String) : UpdateInstallResult
}

object UpdateInstaller {
    private const val SHIZUKU_PERMISSION_REQUEST = 1401
    private const val COMMAND_TIMEOUT_MILLIS = 5 * 60 * 1_000L

    fun canRequestPackageInstalls(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    fun installPermissionSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        )

    suspend fun requestPrivilegedAccess(
        context: Context,
        method: UpdateInstallMethod,
    ): PrivilegedAccess = when (method) {
        UpdateInstallMethod.SYSTEM -> PrivilegedAccess.GRANTED
        UpdateInstallMethod.ROOT -> withContext(Dispatchers.IO) {
            runCommand(method, "id -u")?.trim()?.let { if (it == "0") PrivilegedAccess.GRANTED else PrivilegedAccess.DENIED }
                ?: PrivilegedAccess.UNAVAILABLE
        }
        UpdateInstallMethod.SHIZUKU -> requestShizukuAccess(context)
    }

    suspend fun installPrivileged(
        context: Context,
        apkFile: File,
        method: UpdateInstallMethod,
    ): Boolean = withContext(Dispatchers.IO) {
        require(method != UpdateInstallMethod.SYSTEM) { "A privileged install method is required." }
        if (!verifyUpdateApk(context, apkFile)) return@withContext false
        val packageName = context.packageName
        val installCommand = buildPrivilegedInstallCommand(packageName, apkFile.length()) ?: return@withContext false
        UpdateApkCleanup.markPendingInstall(context, apkFile)
        val installed = runCatching {
            runCommand(method, "pm set-installer $packageName $packageName")
            runCommand(method, installCommand, apkFile)?.contains("Success", ignoreCase = true) == true
        }.getOrDefault(false)
        if (!installed) UpdateApkCleanup.clearPendingInstall(context)
        installed
    }

    suspend fun launchSystemInstaller(
        context: Context,
        apkFile: File,
    ): UpdateInstallResult = withContext(Dispatchers.IO) {
        if (!verifyUpdateApk(context, apkFile)) {
            return@withContext UpdateInstallResult.Failed("The downloaded APK failed identity or signature verification.")
        }
        if (!canRequestPackageInstalls(context)) return@withContext UpdateInstallResult.NeedsInstallPermission

        var markedPending = false
        try {
            val appContext = context.applicationContext
            val authority = "${appContext.packageName}.fileprovider"
            val uri: Uri = FileProvider.getUriForFile(appContext, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            UpdateApkCleanup.markPendingInstall(appContext, apkFile)
            markedPending = true
            appContext.startActivity(intent)
            UpdateInstallResult.SessionStarted(0)
        } catch (failure: CancellationException) {
            if (markedPending) UpdateApkCleanup.clearPendingInstall(context.applicationContext)
            throw failure
        } catch (failure: Exception) {
            if (markedPending) UpdateApkCleanup.clearPendingInstall(context.applicationContext)
            UpdateInstallResult.Failed(failure.localizedMessage ?: "Android could not open the package installer.")
        }
    }

    suspend fun installWithAndroid(
        context: Context,
        apkFile: File,
    ): UpdateInstallResult = withContext(Dispatchers.IO) {
        if (!verifyUpdateApk(context, apkFile)) {
            return@withContext UpdateInstallResult.Failed("The downloaded APK failed identity or signature verification.")
        }
        if (!canRequestPackageInstalls(context)) return@withContext UpdateInstallResult.NeedsInstallPermission

        val installer = context.packageManager.packageInstaller
        var sessionId = -1
        try {
            val staleSessions = installer.mySessions
                .filter { it.appPackageName == context.packageName }
                .map { it.sessionId }
            staleSessions.forEach { staleId -> runCatching { installer.abandonSession(staleId) } }

            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apkFile.length())
                if (
                    shouldRequestNoUserAction(
                        apiLevel = Build.VERSION.SDK_INT,
                        canRequestPackageInstalls = canRequestPackageInstalls(context),
                        ownsUpdates = ownsUpdates(context),
                    )
                ) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            sessionId = installer.createSession(params)
            UpdateApkCleanup.markPendingInstall(context, apkFile)
            installer.openSession(sessionId).use { session ->
                apkFile.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apkFile.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                val callback = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    Intent(context, UpdateInstallReceiver::class.java)
                        .setAction(UpdateInstallReceiver.ACTION_INSTALL_RESULT),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
                )
                session.commit(callback.intentSender)
            }
            UpdateInstallResult.SessionStarted(sessionId)
        } catch (failure: CancellationException) {
            if (sessionId >= 0) runCatching { installer.abandonSession(sessionId) }
            UpdateApkCleanup.clearPendingInstall(context)
            throw failure
        } catch (failure: Exception) {
            if (sessionId >= 0) runCatching { installer.abandonSession(sessionId) }
            UpdateApkCleanup.clearPendingInstall(context)
            UpdateInstallResult.Failed(failure.localizedMessage ?: "Android could not start the update.")
        }
    }

    private fun ownsUpdates(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        return runCatching {
            context.packageManager.getInstallSourceInfo(context.packageName)
                .updateOwnerPackageName
                .let { it == null || it == context.packageName }
        }.getOrDefault(false)
    }

    private suspend fun requestShizukuAccess(context: Context): PrivilegedAccess {
        val running = runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() }.getOrDefault(false)
        if (!running) return PrivilegedAccess.UNAVAILABLE
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (granted) return PrivilegedAccess.GRANTED
        val activity = context.findActivity() ?: return PrivilegedAccess.UNAVAILABLE

        return withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                val listener = object : Shizuku.OnRequestPermissionResultListener {
                    override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                        if (requestCode != SHIZUKU_PERMISSION_REQUEST) return
                        Shizuku.removeRequestPermissionResultListener(this)
                        if (continuation.isActive) {
                            continuation.resume(
                                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                                    PrivilegedAccess.GRANTED
                                } else {
                                    PrivilegedAccess.DENIED
                                },
                            )
                        }
                    }
                }
                Shizuku.addRequestPermissionResultListener(listener)
                continuation.invokeOnCancellation { Shizuku.removeRequestPermissionResultListener(listener) }
                runCatching {
                    activity.window.decorView.post { Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST) }
                }.onFailure {
                    Shizuku.removeRequestPermissionResultListener(listener)
                    if (continuation.isActive) continuation.resume(PrivilegedAccess.UNAVAILABLE)
                }
            }
        }
    }

    private fun runCommand(
        method: UpdateInstallMethod,
        command: String,
        input: File? = null,
    ): String? = runCatching {
        val process = when (method) {
            UpdateInstallMethod.ROOT ->
                ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
            UpdateInstallMethod.SHIZUKU -> {
                check(runCatching { Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
                    .getOrDefault(false)) { "Shizuku is unavailable." }
                val newProcess = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java,
                )
                newProcess.isAccessible = true
                newProcess.invoke(null, arrayOf("sh", "-c", "$command 2>&1"), null, null) as Process
            }
            UpdateInstallMethod.SYSTEM -> error("Android-managed installs do not use a shell.")
        }
        val watchdog = thread(isDaemon = true) {
            try {
                Thread.sleep(COMMAND_TIMEOUT_MILLIS)
                process.destroy()
            } catch (_: InterruptedException) {
            }
        }
        try {
            process.outputStream.use { output ->
                input?.inputStream()?.use { it.copyTo(output) }
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            output.takeIf { process.waitFor() == 0 }
        } finally {
            watchdog.interrupt()
            process.destroy()
        }
    }.getOrNull()

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
