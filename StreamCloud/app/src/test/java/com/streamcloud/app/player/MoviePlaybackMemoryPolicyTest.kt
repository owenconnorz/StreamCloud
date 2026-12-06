package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoviePlaybackMemoryPolicyTest {
    @Test
    fun tvUsesBoundedMediaBuffer() {
        val policy = moviePlaybackMemoryPolicy(isTv = true, isLowRamDevice = false)

        assertEquals(24 * 1024 * 1024, policy.targetBufferBytes)
        assertEquals(45_000, policy.maxBufferMs)
    }

    @Test
    fun lowRamMobileAlsoUsesBoundedMediaBuffer() {
        val policy = moviePlaybackMemoryPolicy(isTv = false, isLowRamDevice = true)

        assertEquals(24 * 1024 * 1024, policy.targetBufferBytes)
    }

    @Test
    fun regularMobileKeepsMedia3DefaultBufferBudget() {
        val policy = moviePlaybackMemoryPolicy(isTv = false, isLowRamDevice = false)

        assertNull(policy.targetBufferBytes)
        assertNull(policy.maxBufferMs)
    }
}
