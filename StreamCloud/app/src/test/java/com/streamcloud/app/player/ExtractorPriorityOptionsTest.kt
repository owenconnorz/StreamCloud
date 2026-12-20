package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ExtractorPriorityOptionsTest {
    @Test
    fun optionsAreTrimmedDeduplicatedSortedAndExcludePrioritizedNames() {
        val options = availableExtractorPriorityOptions(
            availableNames = listOf(" VidLink ", "DramaCool", "vid-link", "", "Zee"),
            prioritizedNames = listOf("DRAMA COOL"),
        )

        assertEquals(listOf("VidLink", "Zee"), options)
    }
}
