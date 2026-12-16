package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class MoviePlaybackMemoryPolicyTest {
    @Test
    fun tvUsesBoundedMediaBuffer() {
        val policy = moviePlaybackMemoryPolicy(isTv = true, isLowRamDevice = false)

        assertEquals(16 * 1024 * 1024, policy.targetBufferBytes)
        assertEquals(30_000, policy.maxBufferMs)
    }

    @Test
    fun lowRamMobileAlsoUsesBoundedMediaBuffer() {
        val policy = moviePlaybackMemoryPolicy(isTv = false, isLowRamDevice = true)

        assertEquals(8 * 1024 * 1024, policy.targetBufferBytes)
        assertEquals(20_000, policy.maxBufferMs)
    }

    @Test
    fun regularMobileAlsoUsesBoundedMediaBuffer() {
        val policy = moviePlaybackMemoryPolicy(isTv = false, isLowRamDevice = false)

        assertEquals(16 * 1024 * 1024, policy.targetBufferBytes)
        assertEquals(30_000, policy.maxBufferMs)
    }
}
