package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderSourcePreferenceTest {
    @Test
    fun preferredSourceMovesAheadAndPreservesFallbackOrder() {
        val sources = listOf(
            source("cs:streamplay", "VidLink", "vidlink-1"),
            source("cs:streamplay", "Vidsrc", "vidsrc"),
            source("cs:streamplay", "VIDLINK", "vidlink-2"),
        )

        val ordered = prioritizeProviderSource(sources, "VidLink")

        assertEquals(
            listOf("vidlink-1", "vidlink-2", "vidsrc"),
            ordered.map { it.url },
        )
    }

    @Test
    fun unavailablePreferenceLeavesFallbackOrderUnchanged() {
        val sources = listOf(
            source("stremio:addon", "Vidsrc", "vidsrc"),
            source("stremio:addon", "VidLink", "vidlink"),
        )

        assertEquals(
            sources,
            prioritizeProviderSource(sources, "Not Available"),
        )
    }

    @Test
    fun selectedLinkTriesItsProviderAlternativesBeforeOtherProviders() {
        val selected = source("nuvio:chosen", "Preferred host", "selected")
        val sameProviderFallback = source("nuvio:chosen", "Backup host", "same-provider")
        val otherProvider = source("stremio:other", "Other source", "other-provider")

        val ordered = prioritizeSelectedProviderSource(
            sources = listOf(otherProvider, selected, sameProviderFallback),
            selectedSource = selected,
        )

        assertEquals(
            listOf("selected", "same-provider", "other-provider"),
            ordered.map { it.url },
        )
    }

    @Test
    fun usesAvailableFallbackWhileRememberedSourceIsStillResolving() {
        val providerKey = "nuvio:provider"
        val preferred = source(providerKey, "VidLink", "vidlink")
        val fallback = source(providerKey, "Vidsrc", "vidsrc")
        val partialSources = mapOf(providerKey to listOf(fallback))
        val preferences = mapOf(providerKey to "VidLink")

        assertEquals(
            fallback,
            firstReadyProviderSource(
                providerOrder = listOf(providerKey),
                sourcesByProvider = partialSources,
                loadingProviders = setOf(providerKey),
                preferredSourceNames = preferences,
            ),
        )
        assertEquals(
            fallback,
            firstReadyProviderSource(
                providerOrder = listOf(providerKey),
                sourcesByProvider = partialSources,
                loadingProviders = emptySet(),
                preferredSourceNames = preferences,
            ),
        )
        assertEquals(
            null,
            firstReadyProviderSource(
                providerOrder = listOf(providerKey),
                sourcesByProvider = emptyMap(),
                loadingProviders = setOf(providerKey),
                preferredSourceNames = preferences,
            ),
        )
        assertEquals(
            preferred,
            firstReadyProviderSource(
                providerOrder = listOf(providerKey),
                sourcesByProvider = mapOf(providerKey to listOf(fallback, preferred)),
                loadingProviders = setOf(providerKey),
                preferredSourceNames = preferences,
            ),
        )
    }

    @Test
    fun fastResumeSkipsHigherPriorityProvidersThatHaveNotReturnedLinksYet() {
        val slowPreferredProvider = "cs:streamplay"
        val readyFallbackProvider = "nuvio:backup"
        val readySource = source(readyFallbackProvider, "VidLink", "ready")

        assertEquals(
            readySource,
            firstAvailableProviderSource(
                providerOrder = listOf(slowPreferredProvider, readyFallbackProvider),
                sourcesByProvider = mapOf(readyFallbackProvider to listOf(readySource)),
                preferredSourceNames = mapOf(slowPreferredProvider to "StreamPlay default"),
            ),
        )
    }

    @Test
    fun fastResumeKeepsRememberedSourcePriorityWithinTheReadyProvider() {
        val providerKey = "nuvio:provider"
        val fallback = source(providerKey, "Vidsrc", "fallback")
        val preferred = source(providerKey, "VidLink", "preferred")

        assertEquals(
            preferred,
            firstAvailableProviderSource(
                providerOrder = listOf(providerKey),
                sourcesByProvider = mapOf(providerKey to listOf(fallback, preferred)),
                preferredSourceNames = mapOf(providerKey to "VidLink"),
            ),
        )
    }

    private fun source(providerKey: String, sourceName: String, url: String) = PlayerSource(
        id = "$providerKey::$url",
        url = url,
        label = sourceName,
        addonName = providerKey,
        providerKey = providerKey,
        sourceName = sourceName,
    )
}
