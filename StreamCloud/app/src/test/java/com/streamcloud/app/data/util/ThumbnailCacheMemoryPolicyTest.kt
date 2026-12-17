package com.streamcloud.app.data.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbnailCacheMemoryPolicyTest {
    @Test
    fun tvAndLowRamDevicesUseSmallerDecodedImageCache() {
        assertEquals(
            0.08,
            ThumbnailCache.memoryCachePercent(
                isTvBuild = true,
                isLowRamDevice = false,
                memoryClassMiB = 512,
            ),
            0.0,
        )
        assertEquals(
            0.08,
            ThumbnailCache.memoryCachePercent(
                isTvBuild = false,
                isLowRamDevice = true,
                memoryClassMiB = 512,
            ),
            0.0,
        )
    }

    @Test
    fun mobileWith256MiBHeapUsesSmallerDecodedImageCache() {
        assertEquals(
            0.06,
            ThumbnailCache.memoryCachePercent(
                isTvBuild = false,
                isLowRamDevice = false,
                memoryClassMiB = 256,
            ),
            0.0,
        )
    }

    @Test
    fun mobileWithLargerHeapUsesModerateDecodedImageCache() {
        assertEquals(
            0.14,
            ThumbnailCache.memoryCachePercent(
                isTvBuild = false,
                isLowRamDevice = false,
                memoryClassMiB = 512,
            ),
            0.0,
        )
    }
}
