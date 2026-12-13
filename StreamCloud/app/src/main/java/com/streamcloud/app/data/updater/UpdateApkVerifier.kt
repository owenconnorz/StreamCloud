package com.streamcloud.app.data.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

internal fun verifyUpdateApk(context: Context, apkFile: File): Boolean {
    if (!apkFile.isFile || apkFile.length() <= 0) return false
    val appContext = context.applicationContext
    val managedApk = UpdateApkCleanup.resolveManagedApk(appContext.cacheDir, apkFile.name) ?: return false
    if (runCatching { managedApk.canonicalFile != apkFile.canonicalFile }.getOrDefault(true)) return false

    return runCatching {
        val packageManager = appContext.packageManager
        val archive = loadArchivePackageInfo(packageManager, apkFile.absolutePath) ?: return false
        if (archive.packageName != appContext.packageName) return false
        val installed = loadInstalledPackageInfo(packageManager, appContext.packageName) ?: return false
        signerDigestsMatch(
            installedCurrentSigners = installed.currentSignerBytes(),
            archiveCurrentSigners = archive.currentSignerBytes(),
            archiveSignerHistory = archive.signingHistoryBytes(),
        )
    }.getOrDefault(false)
}

internal fun chooseSignerBytes(
    apkContentsSigners: List<ByteArray>,
    signingHistory: List<ByteArray>,
    legacySignatures: List<ByteArray>,
): List<ByteArray> = when {
    apkContentsSigners.isNotEmpty() -> apkContentsSigners
    signingHistory.isNotEmpty() -> listOf(signingHistory.last())
    else -> legacySignatures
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

private fun loadArchivePackageInfo(packageManager: PackageManager, apkPath: String): PackageInfo? {
    @Suppress("DEPRECATION")
    val legacyFlag = PackageManager.GET_SIGNATURES
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val combined = packageManager.getPackageArchiveInfo(
            apkPath,
            PackageManager.GET_SIGNING_CERTIFICATES or legacyFlag,
        )
        if (combined != null && combined.currentSignerBytes().isNotEmpty()) return combined
        val modernOnly = packageManager.getPackageArchiveInfo(
            apkPath,
            PackageManager.GET_SIGNING_CERTIFICATES,
        )
        if (modernOnly != null && modernOnly.currentSignerBytes().isNotEmpty()) return modernOnly
    }
    return packageManager.getPackageArchiveInfo(apkPath, legacyFlag)
}

private fun loadInstalledPackageInfo(packageManager: PackageManager, packageName: String): PackageInfo? {
    @Suppress("DEPRECATION")
    val legacyFlag = PackageManager.GET_SIGNATURES
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val combined = runCatching {
            packageManager.getPackageInfo(
                packageName,
                PackageManager.GET_SIGNING_CERTIFICATES or legacyFlag,
            )
        }.getOrNull()
        if (combined != null && combined.currentSignerBytes().isNotEmpty()) return combined
        val modernOnly = runCatching {
            packageManager.getPackageInfo(
                packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        }.getOrNull()
        if (modernOnly != null && modernOnly.currentSignerBytes().isNotEmpty()) return modernOnly
    }
    return runCatching { packageManager.getPackageInfo(packageName, legacyFlag) }.getOrNull()
}

private fun PackageInfo.currentSignerBytes(): List<ByteArray> {
    @Suppress("DEPRECATION")
    val legacy = signatures.orEmpty().map { it.toByteArray() }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        chooseSignerBytes(
            apkContentsSigners = signingInfo?.apkContentsSigners.orEmpty().map { it.toByteArray() },
            signingHistory = signingInfo?.signingCertificateHistory.orEmpty().map { it.toByteArray() },
            legacySignatures = legacy,
        )
    } else {
        legacy
    }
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
