package com.streamcloud.app.data.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

internal fun verifyUpdateApk(context: Context, apkFile: File): Boolean {
    if (!apkFile.isFile || apkFile.length() <= 0) return false
    val managedApk = UpdateApkCleanup.resolveManagedApk(context.cacheDir, apkFile.name) ?: return false
    if (runCatching { managedApk.canonicalFile != apkFile.canonicalFile }.getOrDefault(true)) return false

    return runCatching {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val packageManager = context.packageManager
        val archive = packageManager.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return false
        if (archive.packageName != context.packageName) return false
        val installed = packageManager.getPackageInfo(context.packageName, flags)
        signerDigestsMatch(
            installedCurrentSigners = installed.currentSignerBytes(),
            archiveCurrentSigners = archive.currentSignerBytes(),
            archiveSignerHistory = archive.signingHistoryBytes(),
        )
    }.getOrDefault(false)
}

internal fun signerDigestsMatch(
    installedCurrentSigners: List<ByteArray>,
    archiveCurrentSigners: List<ByteArray>,
    archiveSignerHistory: List<ByteArray>,
): Boolean {
    if (installedCurrentSigners.isEmpty() || archiveCurrentSigners.isEmpty()) return false
    val installed = installedCurrentSigners.mapTo(mutableSetOf(), ::sha256)
    val archive = archiveCurrentSigners.mapTo(mutableSetOf(), ::sha256)
    if (installed.size != 1 || archive.size != 1) return installed == archive
    return installed == archive || archiveSignerHistory.any { sha256(it) in installed }
}

private fun PackageInfo.currentSignerBytes(): List<ByteArray> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        signingInfo?.apkContentsSigners.orEmpty().map { it.toByteArray() }
    } else {
        @Suppress("DEPRECATION")
        signatures.orEmpty().map { it.toByteArray() }
    }

private fun PackageInfo.signingHistoryBytes(): List<ByteArray> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        signingInfo?.signingCertificateHistory.orEmpty().map { it.toByteArray() }
    } else {
        emptyList()
    }

private fun sha256(value: ByteArray): String =
    MessageDigest.getInstance("SHA-256")
        .digest(value)
        .joinToString("") { byte -> "%02x".format(byte) }
