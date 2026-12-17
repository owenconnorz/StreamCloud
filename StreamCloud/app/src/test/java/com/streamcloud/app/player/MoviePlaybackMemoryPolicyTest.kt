package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class MoviePlaybackMemoryPolicyTest {
    @Test
    fun lowRamDevicesUseABoundedButUsableMediaBuffer() {
        val policy = moviePlaybackMemoryPolicy(
            isTv = false,
            isLowRamDevice = true,
            memoryClassMiB = 512,
        )

        assertEquals(12 * 1024 * 1024, policy.targetBufferBytes)
        assertEquals(30_000, policy.maxBufferMs)
        assertEquals(2_500, policy.bufferForPlaybackAfterRebufferMs)
    }

    @Test
    fun devicesWith256MiBHeapGetAConservativeBuffer() {
        val policy = moviePlaybackMemoryPolicy(
            isTv = false,
            isLowRamDevice = false,
            memoryClassMiB = 256,
        )

        assertEquals(12 * 1024 * 1024, policy.targetBufferBytes)
        assertEquals(12_000, policy.minBufferMs)
        assertEquals(30_000, policy.maxBufferMs)
        assertEquals(3_500, policy.bufferForPlaybackAfterRebufferMs)
    }

    @Test
    fun higherMemoryTvDevicesGetMoreBufferWithoutMobileDefaults() {
        val policy = moviePlaybackMemoryPolicy(
            isTv = true,
            isLowRamDevice = false,
            memoryClassMiB = 384,
        )

        assertEquals(24 * 1024 * 1024, policy.targetBufferBytes)
        assertEquals(50_000, policy.maxBufferMs)
        assertEquals(4_000, policy.bufferForPlaybackAfterRebufferMs)
    }

    @Test
    fun higherMemoryMobileDevicesGetTheLargestBoundedBuffer() {
        val policy = moviePlaybackMemoryPolicy(
            isTv = false,
            isLowRamDevice = false,
            memoryClassMiB = 512,
        )

        assertEquals(32 * 1024 * 1024, policy.targetBufferBytes)
        assertEquals(60_000, policy.maxBufferMs)
        assertEquals(5_000, policy.bufferForPlaybackAfterRebufferMs)
    }
}
