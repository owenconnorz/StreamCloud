package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SourceQualityFilterTest {
    private val sources = listOf(
        PlayerSource("uhd", "https://example.com/uhd", "UHD WEB-DL", "Provider"),
        PlayerSource("1080", "https://example.com/1080", "Movie 1080p", "Provider"),
        PlayerSource("720", "https://example.com/720", "HD", "Provider"),
        PlayerSource("tag-wins", "https://example.com/tag-wins", "Movie 4K", "Provider", qualityTag = "720p"),
        PlayerSource("unknown", "https://example.com/unknown", "Fast stream", "Provider"),
        PlayerSource("360", "https://example.com/360", "360p stream", "Provider"),
        PlayerSource("hd-360", "https://example.com/hd-360", "HD 360p", "Provider"),
        PlayerSource("unknown-360", "https://example.com/unknown-360", "Provider mirror", "Provider", qualityTag = "360p"),
    )

    @Test
    fun disabledFilterKeepsEverySource() {
        assertEquals(sources, SourceQualityFilter.filter(sources, false, setOf("4K")))
    }

    @Test
    fun enabledFilterKeepsOnlySelectedQualityBuckets() {
        val filtered = SourceQualityFilter.filter(sources, true, setOf("4K", "1080p"))
        assertEquals(listOf("uhd", "1080"), filtered.map { it.id })
    }

    @Test
    fun unknownQualityCanBeSelectedExplicitly() {
        val filtered = SourceQualityFilter.filter(sources, true, setOf("Unknown"))
        assertEquals(listOf("unknown"), filtered.map { it.id })
    }

    @Test
    fun explicitQualityMetadataTakesPrecedenceOverTitles() {
        assertEquals("720p", SourceQualityFilter.bucket(sources[3]))
    }

    @Test
    fun explicit360pWinsOverGenericHdLabels() {
        assertEquals("360p", SourceQualityFilter.bucket(sources[5]))
        assertEquals("360p", SourceQualityFilter.bucket(sources[6]))
        assertEquals("360p", SourceQualityFilter.bucket(sources[7]))
        assertEquals("360p", SourceQualityFilter.detectQualityTag("HD 360p"))
        assertEquals("HD", SourceQualityFilter.normalizeQualityTag("HD"))
    }

    @Test
    fun excluding360pAlsoExcludesSourcesWith360pInTheirMetadata() {
        val filtered = SourceQualityFilter.filter(
            sources,
            enabled = true,
            selectedQualities = setOf("4K", "1440p", "1080p", "720p", "480p", "Unknown"),
        )
        assertFalse(filtered.any { it.id in setOf("360", "hd-360", "unknown-360") })
    }
}
