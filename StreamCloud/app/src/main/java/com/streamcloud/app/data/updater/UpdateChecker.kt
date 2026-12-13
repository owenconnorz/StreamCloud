package com.streamcloud.app.data.updater

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import com.streamcloud.app.BuildConfig
import com.streamcloud.app.data.network.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class UpdateDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val bytesPerSecond: Long,
    val etaSeconds: Long?,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Serializable
internal data class GhAsset(
    val name: String,
    @SerialName("browser_download_url") val downloadUrl: String,
    val size: Long = 0,
    val digest: String? = null,
)

@Serializable
internal data class GhRelease(
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String,
    @SerialName("published_at") val publishedAt: String? = null,
    val prerelease: Boolean = false,
    val assets: List<GhAsset> = emptyList(),
)

data class UpdateInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val publishedAt: String?,
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256Digest: String?,
    val isNewerThanInstalled: Boolean,
    val isPrerelease: Boolean = false,
)

internal fun normalizeSha256Digest(value: String?): String? {
    val digest = value?.trim()?.removePrefix("sha256:")?.lowercase() ?: return null
    return digest.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
}

internal fun formatReleaseNotes(markdown: String): String =
    markdown.lineSequence()
        .map { line ->
            val trimmed = line.trimEnd()
            when {
                trimmed.startsWith("### ") -> trimmed.removePrefix("### ")
                trimmed.startsWith("## ") -> trimmed.removePrefix("## ")
                trimmed.startsWith("# ") -> trimmed.removePrefix("# ")
                trimmed.startsWith("* ") -> "• ${trimmed.removePrefix("* ")}"
                trimmed.startsWith("- ") -> "• ${trimmed.removePrefix("- ")}"
                else -> trimmed
            }
        }
        .joinToString("\n")
        .trim()

internal fun selectReleaseApkAssetName(
    assetNames: List<String>,
    isTv: Boolean,
    supportedAbis: List<String>,
): String? {
    val suffixes = if (isTv) {
        supportedAbis.mapNotNull { abi ->
            when (abi) {
                "arm64-v8a" -> "-tv-arm64-v8a-release.apk"
                "armeabi-v7a" -> "-tv-armeabi-v7a-release.apk"
                else -> null
            }
        } + "-tv-release.apk"
    } else {
        listOf("-mobile-release.apk")
    }

    return suffixes.firstNotNullOfOrNull { suffix ->
        assetNames.firstOrNull { it.endsWith(suffix, ignoreCase = true) }
    }
}

internal fun selectCompatibleRelease(
    latest: GhRelease?,
    releases: List<GhRelease>,
    isTv: Boolean,
    supportedAbis: List<String>,
): GhRelease? {
    fun hasMatchingApk(release: GhRelease): Boolean =
        selectReleaseApkAssetName(
            assetNames = release.assets.map { it.name },
            isTv = isTv,
            supportedAbis = supportedAbis,
        ) != null

    return latest?.takeIf(::hasMatchingApk)
        ?: releases.firstOrNull(::hasMatchingApk)
}

internal fun releasesForChannel(releases: List<GhRelease>, nightlyBuilds: Boolean): List<GhRelease> =
    releases.filter { it.prerelease == nightlyBuilds }

class UpdateChecker(private val context: Context) {

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()


    suspend fun fetchLatest(
        includeOlder: Boolean = false,
        includePrereleases: Boolean = false,
    ): UpdateInfo? = withContext(Dispatchers.IO) {
        val owner = BuildConfig.GITHUB_OWNER
        val repo = BuildConfig.GITHUB_REPO
        val releasesUrl = "https://api.github.com/repos/$owner/$repo/releases"
        val isTv = BuildConfig.TV_BUILD ||
            (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_TELEVISION
        val supportedAbis = Build.SUPPORTED_ABIS.toList()
        val releases = if (includePrereleases) {
            val body = fetchGithubJson("$releasesUrl?per_page=100") ?: return@withContext null
            Net.json.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(GhRelease.serializer()),
                body,
            ).let { releasesForChannel(it, nightlyBuilds = true) }
        } else {
            emptyList()
        }
        val latestRelease = if (includePrereleases) {
            null
        } else {
            fetchGithubJson("$releasesUrl/latest")?.let { json ->
                Net.json.decodeFromString(GhRelease.serializer(), json)
            }
        }
        val latestHasCompatibleApk = latestRelease?.let { release ->
            selectReleaseApkAssetName(
                assetNames = release.assets.map { it.name },
                isTv = isTv,
                supportedAbis = supportedAbis,
            ) != null
        } == true
        val fallbackReleases = when {
            includePrereleases -> releases
            latestHasCompatibleApk -> emptyList()
            else -> {
                val body = fetchGithubJson("$releasesUrl?per_page=100")
                    ?: error(
                        "GitHub repo `$owner/$repo` has no releases yet, or is private.\n" +
                            "First push to GitHub triggers a build that publishes the first release."
                    )
                Net.json.decodeFromString(
                    kotlinx.serialization.builtins.ListSerializer(GhRelease.serializer()),
                    body,
                ).let { releasesForChannel(it, nightlyBuilds = false) }
            }
        }

        val latest = selectCompatibleRelease(
            latest = latestRelease?.takeUnless(GhRelease::prerelease),
            releases = fallbackReleases,
            isTv = isTv,
            supportedAbis = supportedAbis,
        ) ?: return@withContext null
        val info = releaseToUpdateInfo(latest) ?: return@withContext null
        if (!info.isNewerThanInstalled && !includeOlder) return@withContext null
        info
    }

    suspend fun fetchReleaseHistory(
        limit: Int = 12,
        includePrereleases: Boolean = false,
    ): List<UpdateInfo> = withContext(Dispatchers.IO) {
        require(limit > 0) { "Release history limit must be positive." }
        val owner = BuildConfig.GITHUB_OWNER
        val repo = BuildConfig.GITHUB_REPO
        val body = fetchGithubJson("https://api.github.com/repos/$owner/$repo/releases?per_page=100")
            ?: return@withContext emptyList()
        val isTv = BuildConfig.TV_BUILD ||
            (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_TELEVISION
        val supportedAbis = Build.SUPPORTED_ABIS.toList()
        val decoded = Net.json.decodeFromString(
            kotlinx.serialization.builtins.ListSerializer(GhRelease.serializer()),
            body,
        )
        releasesForChannel(decoded, nightlyBuilds = includePrereleases)
            .asSequence()
            .filter { release ->
                selectReleaseApkAssetName(
                    assetNames = release.assets.map { it.name },
                    isTv = isTv,
                    supportedAbis = supportedAbis,
                ) != null
            }
            .mapNotNull(::releaseToUpdateInfo)
            .take(limit)
            .toList()
    }

    private fun releaseToUpdateInfo(release: GhRelease): UpdateInfo? {
        val apk = pickBestApk(release.assets) ?: return null
        val tagBuildNumber = Regex("(\\d+)").find(release.tagName)?.value?.toIntOrNull() ?: 0
        return UpdateInfo(
            tagName = release.tagName,
            title = release.name ?: release.tagName,
            notes = release.body.orEmpty().take(20_000),
            htmlUrl = release.htmlUrl,
            publishedAt = release.publishedAt,
            apkUrl = apk.downloadUrl,
            sizeBytes = apk.size,
            sha256Digest = apk.digest,
            isNewerThanInstalled = tagBuildNumber > BuildConfig.VERSION_CODE,
            isPrerelease = release.prerelease,
        )
    }

    private fun fetchGithubJson(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "StreamCloud-Updater")
            .build()
        return http.newCall(req).execute().use { resp ->
            when (resp.code) {
                200 -> resp.body?.string().orEmpty()
                404 -> null
                403 -> error("GitHub API rate limit hit. Try again in a few minutes.")
                else -> error("GitHub API HTTP ${resp.code} ${resp.message}")
            }
        }
    }


    private fun pickBestApk(assets: List<GhAsset>): GhAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        val isTv = BuildConfig.TV_BUILD ||
            (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_TELEVISION
        val selectedName = selectReleaseApkAssetName(
            assetNames = apks.map { it.name },
            isTv = isTv,
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
        ) ?: return null
        return apks.firstOrNull { it.name.equals(selectedName, ignoreCase = true) }
    }


    suspend fun downloadApk(info: UpdateInfo, onProgress: (Float) -> Unit): File =
        downloadApkWithStats(info) { stats -> onProgress(stats.fraction) }

    suspend fun downloadApkWithStats(
        info: UpdateInfo,
        onProgress: (UpdateDownloadProgress) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val safeTag = info.tagName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(context.cacheDir, "update-$safeTag.apk").also {
            if (it.exists()) it.delete()
        }
        val req = Request.Builder().url(info.apkUrl).build()
        val call = http.newCall(req)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) error("Download HTTP ${resp.code}")
                val body = resp.body ?: error("Empty body")
                val total = body.contentLength().takeIf { it > 0 } ?: info.sizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var downloadedBytes = 0L
                val startElapsedMs = SystemClock.elapsedRealtime()
                var lastReportMs = 0L
                target.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf); if (n <= 0) break
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            downloadedBytes += n
                            val nowMs = SystemClock.elapsedRealtime()
                            if (nowMs - lastReportMs >= 120L || (total > 0 && downloadedBytes >= total)) {
                                lastReportMs = nowMs
                                val elapsedSec = ((nowMs - startElapsedMs).coerceAtLeast(1L)) / 1000.0
                                val bps = (downloadedBytes / elapsedSec).toLong().coerceAtLeast(0L)
                                val eta = if (total > 0 && bps > 0L) {
                                    ((total - downloadedBytes).coerceAtLeast(0L) + bps - 1L) / bps
                                } else {
                                    null
                                }
                                onProgress(
                                    UpdateDownloadProgress(
                                        downloadedBytes = downloadedBytes,
                                        totalBytes = total,
                                        bytesPerSecond = bps,
                                        etaSeconds = eta,
                                    ),
                                )
                            }
                        }
                    }
                }
                if (info.sizeBytes > 0 && downloadedBytes != info.sizeBytes) {
                    error("The update download was incomplete.")
                }
                info.sha256Digest?.let { declaredDigest ->
                    val expectedDigest = normalizeSha256Digest(declaredDigest)
                        ?: error("The release has an invalid SHA-256 checksum.")
                    val actualDigest = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualDigest != expectedDigest) error("The update checksum did not match.")
                }
                val finalTotal = total.takeIf { it > 0 } ?: downloadedBytes
                val totalElapsedSec = ((SystemClock.elapsedRealtime() - startElapsedMs).coerceAtLeast(1L)) / 1000.0
                onProgress(
                    UpdateDownloadProgress(
                        downloadedBytes = downloadedBytes,
                        totalBytes = finalTotal,
                        bytesPerSecond = (downloadedBytes / totalElapsedSec).toLong().coerceAtLeast(0L),
                        etaSeconds = 0L,
                    ),
                )
            }
            target
        } catch (failure: Throwable) {
            call.cancel()
            target.delete()
            throw failure
        }
    }


}
