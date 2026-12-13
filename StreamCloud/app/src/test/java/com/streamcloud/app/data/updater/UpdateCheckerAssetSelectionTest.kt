package com.streamcloud.app.data.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateCheckerAssetSelectionTest {
    private val tvUniversal = "StreamCloud-tv-release.apk"
    private val tvArm64 = "StreamCloud-tv-arm64-v8a-release.apk"
    private val tvArm32 = "StreamCloud-tv-armeabi-v7a-release.apk"
    private val mobile = "StreamCloud-mobile-release.apk"
    private val wear = "StreamCloud-wear-release.apk"

    private fun release(tag: String, vararg assets: String) = GhRelease(
        tagName = tag,
        htmlUrl = "https://example.test/releases/$tag",
        assets = assets.map { GhAsset(name = it, downloadUrl = "https://example.test/$it") },
    )

    @Test
    fun stableChannelExcludesNightlyReleases() {
        val stable = release("V2774", mobile)
        val nightly = release("V2775-nightly", mobile).copy(prerelease = true)

        assertEquals(listOf(stable), releasesForChannel(listOf(nightly, stable), nightlyBuilds = false))
    }

    @Test
    fun nightlyChannelOnlyReturnsPrereleases() {
        val stable = release("V2774", mobile)
        val nightly = release("V2775-nightly", mobile).copy(prerelease = true)

        assertEquals(listOf(nightly), releasesForChannel(listOf(nightly, stable), nightlyBuilds = true))
    }

    @Test
    fun tvPrefersArm64SplitEvenWhenUniversalComesFirst() {
        assertEquals(
            tvArm64,
            selectReleaseApkAssetName(
                assetNames = listOf(tvUniversal, tvArm32, tvArm64),
                isTv = true,
                supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            ),
        )
    }

    @Test
    fun tvUsesArm32SplitOn32BitDevices() {
        assertEquals(
            tvArm32,
            selectReleaseApkAssetName(
                assetNames = listOf(tvUniversal, tvArm32, tvArm64),
                isTv = true,
                supportedAbis = listOf("armeabi-v7a"),
            ),
        )
    }

    @Test
    fun tvFallsBackToUniversalForOlderReleases() {
        assertEquals(
            tvUniversal,
            selectReleaseApkAssetName(
                assetNames = listOf(tvUniversal, mobile),
                isTv = true,
                supportedAbis = listOf("arm64-v8a"),
            ),
        )
    }

    @Test
    fun mobileContinuesToUseMobileUniversalApk() {
        assertEquals(
            mobile,
            selectReleaseApkAssetName(
                assetNames = listOf(tvArm64, mobile, tvUniversal),
                isTv = false,
                supportedAbis = listOf("arm64-v8a"),
            ),
        )
    }

    @Test
    fun tvDoesNotAccidentallySelectMobileWhenNoTvAssetExists() {
        assertNull(
            selectReleaseApkAssetName(
                assetNames = listOf(mobile),
                isTv = true,
                supportedAbis = listOf("arm64-v8a"),
            ),
        )
    }

    @Test
    fun tvPrefersLatestEndpointWhenReleaseListIsStale() {
        val selected = selectCompatibleRelease(
            latest = release("V2677", tvUniversal, tvArm64),
            releases = listOf(release("V2674", tvUniversal, tvArm64)),
            isTv = true,
            supportedAbis = listOf("arm64-v8a"),
        )

        assertEquals("V2677", selected?.tagName)
    }

    @Test
    fun tvFallsBackToLatestCompatibleReleaseWhenLatestIsWearOnly() {
        val selected = selectCompatibleRelease(
            latest = release("V2678", wear),
            releases = listOf(
                release("V2677", tvUniversal, tvArm64),
                release("V2674", tvUniversal, tvArm64),
            ),
            isTv = true,
            supportedAbis = listOf("arm64-v8a"),
        )

        assertEquals("V2677", selected?.tagName)
    }
}
