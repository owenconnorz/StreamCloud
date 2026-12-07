package com.streamcloud.app.data.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbnailCacheMemoryPolicyTest {
    @Test
    fun tvAndLowRamDevicesUseSmallerDecodedImageCache() {
        assertEquals(0.08, ThumbnailCache.memoryCachePercent(isTvBuild = true, isLowRamDevice = false), 0.0)
        assertEquals(0.08, ThumbnailCache.memoryCachePercent(isTvBuild = false, isLowRamDevice = true), 0.0)
    }

    @Test
    fun regularMobileKeepsExistingCacheBudget() {
        assertEquals(0.20, ThumbnailCache.memoryCachePercent(isTvBuild = false, isLowRamDevice = false), 0.0)
    }
}
