package com.streamcloud.app.data.updater

enum class UpdateInstallMethod(val id: String, val label: String) {
    SYSTEM("system", "Android-managed"),
    ROOT("root", "Root"),
    SHIZUKU("shizuku", "Shizuku");

    companion object {
        fun fromId(value: String?): UpdateInstallMethod =
            entries.firstOrNull { it.id == value?.trim()?.lowercase() } ?: SYSTEM
    }
}

enum class PrivilegedAccess {
    GRANTED,
    UNAVAILABLE,
    DENIED,
}

internal fun shouldRequestNoUserAction(
    apiLevel: Int,
    canRequestPackageInstalls: Boolean,
    ownsUpdates: Boolean,
): Boolean = apiLevel >= 31 && canRequestPackageInstalls && ownsUpdates

internal fun buildPrivilegedInstallCommand(packageName: String, apkSize: Long): String? {
    if (!packageName.matches(Regex("[A-Za-z0-9_.]+")) || apkSize <= 0) return null
    return "pm install -r -i $packageName -S $apkSize"
}
