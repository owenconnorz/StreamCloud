package com.streamcloud.app.torrent

import org.junit.Assert.assertEquals
import org.junit.Test

class TorrentMemoryPolicyTest {
    @Test
    fun tvBuildUsesReducedMemoryCache() {
        assertEquals(32L * 1024L * 1024L, torrentMemoryCacheBytes(isTvBuild = true, isLowRamDevice = false))
    }

    @Test
    fun lowRamDeviceUsesSmallestMemoryCache() {
        assertEquals(16L * 1024L * 1024L, torrentMemoryCacheBytes(isTvBuild = true, isLowRamDevice = true))
        assertEquals(16L * 1024L * 1024L, torrentMemoryCacheBytes(isTvBuild = false, isLowRamDevice = true))
    }

    @Test
    fun regularMobileKeepsExistingMemoryCache() {
        assertEquals(64L * 1024L * 1024L, torrentMemoryCacheBytes(isTvBuild = false, isLowRamDevice = false))
    }
}
