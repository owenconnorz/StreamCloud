package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ExtractorPriorityOptionsTest {
    @Test
    fun observedNamesComeFromNuvioAndCloudStreamButNotOtherProviders() {
        val names = listOf(
            PlayerSource(
                id = "nuvio",
                url = "https://example.test/nuvio",
                label = "Title",
                addonName = "Nuvio provider",
                providerKey = "nuvio:provider",
                sourceName = "NuvioHost",
            ),
            PlayerSource(
                id = "streamplay",
                url = "https://example.test/streamplay",
                label = "StreamPlay title",
                addonName = "CloudStream · StreamPlay",
                providerKey = "cs:streamplay",
                sourceName = "VidLink",
            ),
            PlayerSource(
                id = "cs",
                url = "https://example.test/cloudstream",
                label = "CloudStream title",
                addonName = "CloudStream plugin",
                providerKey = "cs:plugin",
                sourceName = "FileMoon",
            ),
            PlayerSource(
                id = "stremio",
                url = "https://example.test/stremio",
                label = "Stremio source",
                addonName = "Stremio addon",
                providerKey = "stremio:addon",
                sourceName = "Not an extractor",
            ),
        ).observedExtractorNamesForPriorityPicker()

        assertEquals(listOf("NuvioHost", "VidLink", "FileMoon"), names)
    }

    @Test
    fun newlyObservedNamesAreDeduplicatedAndRetainedMostRecently() {
        val merged = mergeObservedExtractorNames(
            existingNames = listOf("FileMoon", "VidLink"),
            newlyObservedNames = listOf("VID-LINK", "DramaCool"),
            maxNames = 3,
        )

        assertEquals(listOf("FileMoon", "VID-LINK", "DramaCool"), merged)
    }

    @Test
    fun optionsAreTrimmedDeduplicatedSortedAndExcludePrioritizedNames() {
        val options = availableExtractorPriorityOptions(
            availableNames = listOf(" VidLink ", "DramaCool", "vid-link", "", "Zee"),
            prioritizedNames = listOf("DRAMA COOL"),
        )

        assertEquals(listOf("VidLink", "Zee"), options)
    }
}
