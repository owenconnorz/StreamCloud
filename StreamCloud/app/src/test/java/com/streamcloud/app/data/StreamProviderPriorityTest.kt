package com.streamcloud.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamProviderPriorityTest {
    @Test
    fun savedPriorityOverridesDefaultInstallOrderAndLeavesNewProvidersLast() {
        val entries = listOf(
            StreamProviderPriorityEntry("stremio:catalog", "Catalog", "Stremio add-on"),
            StreamProviderPriorityEntry("nuvio:play", "Play", "Nuvio provider"),
            StreamProviderPriorityEntry("cs:lime", "Lime", "CloudStream plugin"),
            StreamProviderPriorityEntry("cs:new", "New", "CloudStream plugin"),
        )

        val ordered = orderStreamProviderEntries(
            entries,
            savedOrder = listOf("cs:lime", "nuvio:play", "stale:provider"),
        )

        assertEquals(
            listOf("cs:lime", "nuvio:play", "stremio:catalog", "cs:new"),
            ordered.map { it.key },
        )
    }

    @Test
    fun emptySavedPriorityKeepsInstalledOrder() {
        val entries = listOf(
            StreamProviderPriorityEntry("stremio:catalog", "Catalog", "Stremio add-on"),
            StreamProviderPriorityEntry("cs:lime", "Lime", "CloudStream plugin"),
        )

        assertEquals(entries, orderStreamProviderEntries(entries, emptyList()))
    }

    @Test
    fun selectedProvidersMoveAheadOfFallbacksAndKeepTheirSelectedOrder() {
        val entries = listOf(
            StreamProviderPriorityEntry("stremio:catalog", "Catalog", "Stremio add-on"),
            StreamProviderPriorityEntry("nuvio:play", "Play", "Nuvio provider"),
            StreamProviderPriorityEntry("cs:lime", "Lime", "CloudStream plugin"),
            StreamProviderPriorityEntry("cs:new", "New", "CloudStream plugin"),
        )

        assertEquals(
            listOf("cs:new", "cs:lime", "nuvio:play", "stremio:catalog"),
            orderSelectedStreamProvidersFirst(
                entries = entries,
                selectedOrder = listOf("cs:new", "cs:lime"),
                fallbackOrder = listOf("nuvio:play", "stremio:catalog", "cs:lime"),
            ),
        )
    }

    @Test
    fun providerScansStartInSavedPriorityOrder() {
        val order = listOf("cs:streamplay", "nuvio:backup", "stremio:catalog")

        assertEquals(0L, providerScanStartDelayMs("cs:streamplay", order, 60L))
        assertEquals(60L, providerScanStartDelayMs("nuvio:backup", order, 60L))
        assertEquals(120L, providerScanStartDelayMs("stremio:catalog", order, 60L))
    }

    @Test
    fun fastestFirstStartsProviderScansWithoutPriorityStagger() {
        val order = listOf("cs:streamplay", "nuvio:backup", "stremio:catalog")

        assertEquals(
            0L,
            providerScanDelayForAutoplay(
                providerKey = "stremio:catalog",
                providerOrder = order,
                staggerMs = 60L,
                autoPlayEnabled = true,
                fastestFirst = true,
            ),
        )
        assertEquals(
            120L,
            providerScanDelayForAutoplay(
                providerKey = "stremio:catalog",
                providerOrder = order,
                staggerMs = 60L,
                autoPlayEnabled = true,
                fastestFirst = false,
            ),
        )
    }

    @Test
    fun streamPlayKeepsFirstExtractorLinkOrderWithoutChangingOtherProviders() {
        assertTrue(
            shouldPreserveFirstCloudStreamLinkOrder(
                providerKey = "cs:streamplay",
                providerName = "StreamPlay",
            ),
        )
        assertTrue(
            shouldPreserveFirstCloudStreamLinkOrder(
                providerKey = "cs:other",
                providerName = "Stream Play",
            ),
        )
        assertFalse(
            shouldPreserveFirstCloudStreamLinkOrder(
                providerKey = "nuvio:streamplay",
                providerName = "StreamPlay",
            ),
        )
    }

    @Test
    fun cloudStreamTabsAppearFirstAndAreClearlyLabeled() {
        val tabs = prioritizeStreamPickerTabs(
            listOf(
                "nuvio:play" to "Play",
                "stremio:catalog" to "Catalog",
                "cs:lime" to "Lime",
            ),
        )

        assertEquals(listOf("cs:lime", "nuvio:play", "stremio:catalog"), tabs.map { it.first })
        assertEquals("CloudStream · Lime", streamPickerTabLabel(tabs.first().first, tabs.first().second))
        assertEquals("Play", streamPickerTabLabel("nuvio:play", "Play"))
    }

    @Test
    fun sourcePickerShowsConfirmedEmptyProvidersOnlyWhenEveryProviderIsEmpty() {
        assertTrue(
            shouldKeepStreamPickerTab(
                isLoading = true,
                hasStreams = false,
                emptyResultConfirmed = false,
            ),
        )
        assertTrue(
            shouldKeepStreamPickerTab(
                isLoading = false,
                hasStreams = false,
                emptyResultConfirmed = false,
            ),
        )
        assertTrue(
            shouldKeepStreamPickerTab(
                isLoading = false,
                hasStreams = true,
                emptyResultConfirmed = true,
            ),
        )
        assertFalse(
            shouldKeepStreamPickerTab(
                isLoading = false,
                hasStreams = false,
                emptyResultConfirmed = true,
            ),
        )
        assertTrue(
            shouldKeepStreamPickerTab(
                isLoading = false,
                hasStreams = false,
                emptyResultConfirmed = true,
                showEmptyProviders = true,
            ),
        )
    }

    @Test
    fun autoPlayWaitsForEarlierProvidersBeforeUsingAvailableStreams() {
        assertEquals(
            null,
            firstReadyProviderItem(
                providerOrder = listOf("first", "second"),
                itemsByProvider = mapOf("second" to listOf("lower-priority")),
                loadingProviders = setOf("first"),
            ),
        )
        assertEquals(
            "second-choice",
            firstReadyProviderItem(
                providerOrder = listOf("first", "second", "third"),
                itemsByProvider = mapOf("second" to listOf("second-choice")),
                loadingProviders = setOf("third"),
            ),
        )
        assertEquals(
            "first-choice",
            firstReadyProviderItem(
                providerOrder = listOf("first", "second"),
                itemsByProvider = mapOf(
                    "first" to listOf("first-choice"),
                    "second" to listOf("second-choice"),
                ),
                loadingProviders = setOf("second"),
            ),
        )
    }

    @Test
    fun autoPlayUsesPreferredProviderPartialLinksWithoutWaitingForMore() {
        val partialResults = mapOf(
            "cs:streamplay" to listOf("streamplay-link"),
            "nuvio:backup" to listOf("backup-link"),
        )

        assertEquals(
            "streamplay-link",
            firstReadyProviderItem(
                providerOrder = listOf("cs:streamplay", "nuvio:backup"),
                itemsByProvider = partialResults,
                loadingProviders = setOf("cs:streamplay", "nuvio:backup"),
            ),
        )
        assertEquals(
            "streamplay-link",
            firstReadyProviderItem(
                providerOrder = listOf("cs:streamplay", "nuvio:backup"),
                itemsByProvider = partialResults,
                loadingProviders = setOf("nuvio:backup"),
            ),
        )
    }

        @Test
    fun autoPlayAppliesToSourceRoutesButDownloadsStayManual() {
        assertTrue(shouldAutoPlayBestStream(autoPlayEnabled = true, isDownloadRequest = false))
        assertFalse(shouldAutoPlayBestStream(autoPlayEnabled = true, isDownloadRequest = true))
        assertFalse(shouldAutoPlayBestStream(autoPlayEnabled = false, isDownloadRequest = false))
    }

    @Test
    fun autoPlayShowsResolvingStateUntilPlaybackCanStartOrNoSourcesRemain() {
        assertTrue(
            shouldShowAutoPlayResolvingState(
                autoPlayEnabled = true,
                isLoading = true,
                hasSources = false,
            ),
        )
        assertTrue(
            shouldShowAutoPlayResolvingState(
                autoPlayEnabled = true,
                isLoading = false,
                hasSources = true,
            ),
        )
        assertFalse(
            shouldShowAutoPlayResolvingState(
                autoPlayEnabled = true,
                isLoading = false,
                hasSources = false,
            ),
        )
        assertFalse(
            shouldShowAutoPlayResolvingState(
                autoPlayEnabled = false,
                isLoading = true,
                hasSources = false,
            ),
        )
    }
}