package com.streamcloud.app.data.updater

import android.content.Context
import java.io.File
import java.io.IOException

internal object UpdateApkCleanup {
    private const val UPDATE_APK_PREFIX = "update-"
    private const val UPDATE_APK_SUFFIX = ".apk"
    private const val PENDING_MARKER_NAME = "pending-update-apk"
    private const val TEMP_MARKER_NAME = "pending-update-apk.tmp"

    @Synchronized
    fun markPendingInstall(context: Context, apkFile: File) {
        val managedApk = resolveManagedApk(context.cacheDir, apkFile.name)
        if (managedApk == null || managedApk.canonicalFile != apkFile.canonicalFile || !apkFile.isFile) {
            throw IOException("The update APK is outside the updater cache.")
        }

        val marker = File(context.noBackupFilesDir, PENDING_MARKER_NAME)
        val temporaryMarker = File(context.noBackupFilesDir, TEMP_MARKER_NAME)
        temporaryMarker.writeText(managedApk.name)
        if (marker.exists() && !marker.delete()) {
            temporaryMarker.delete()
            throw IOException("Could not replace the pending update marker.")
        }
        if (!temporaryMarker.renameTo(marker)) {
            temporaryMarker.delete()
            throw IOException("Could not save the pending update marker.")
        }
    }

    @Synchronized
    fun clearPendingInstall(context: Context) {
        File(context.noBackupFilesDir, PENDING_MARKER_NAME).delete()
        File(context.noBackupFilesDir, TEMP_MARKER_NAME).delete()
    }

    @Synchronized
    fun cleanupAbandonedDownloadsOnStartup(context: Context) {
        val marker = File(context.noBackupFilesDir, PENDING_MARKER_NAME)
        val pendingName = runCatching { marker.takeIf { it.isFile }?.readText()?.trim() }
            .getOrNull()
        deleteManagedApks(context.cacheDir, keepName = pendingName)
        File(context.noBackupFilesDir, TEMP_MARKER_NAME).delete()
    }

    /**
     * Called only after the app returns to the foreground. At that point the
     * external package installer has either completed or been dismissed.
     */
    @Synchronized
    fun cleanupAfterInstallerReturns(context: Context) {
        val marker = File(context.noBackupFilesDir, PENDING_MARKER_NAME)
        if (!marker.isFile) return
        val pendingName = runCatching { marker.takeIf { it.isFile }?.readText()?.trim() }
            .getOrNull()
        pendingName?.let { resolveManagedApk(context.cacheDir, it)?.delete() }
        marker.delete()
        File(context.noBackupFilesDir, TEMP_MARKER_NAME).delete()
        deleteManagedApks(context.cacheDir)
    }

    internal fun isManagedApkName(name: String): Boolean =
        name.startsWith(UPDATE_APK_PREFIX, ignoreCase = true) &&
            name.endsWith(UPDATE_APK_SUFFIX, ignoreCase = true) &&
            '/' !in name &&
            '\\' !in name

    internal fun resolveManagedApk(cacheDir: File, name: String): File? {
        if (!isManagedApkName(name)) return null
        val root = runCatching { cacheDir.canonicalFile }.getOrNull() ?: return null
        val candidate = runCatching { File(root, name).canonicalFile }.getOrNull() ?: return null
        return candidate.takeIf { it.parentFile == root }
    }

    internal fun deleteManagedApks(cacheDir: File, keepName: String? = null): Int {
        return cacheDir.listFiles()
            .orEmpty()
            .filter { file ->
                file.isFile && isManagedApkName(file.name) && file.name != keepName
            }
            .count { it.delete() }
    }
}
