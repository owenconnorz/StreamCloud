package com.streamcloud.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MovieArtworkTest {
    @Test
    fun `blank primary uses fallback`() {
        assertEquals(
            listOf("https://example.test/backdrop.jpg"),
            movieArtworkUrls("  ", " https://example.test/backdrop.jpg "),
        )
    }

    @Test
    fun `primary and fallback retain retry order`() {
        assertEquals(
            listOf(
                "https://example.test/poster.jpg",
                "https://example.test/backdrop.jpg",
            ),
            movieArtworkUrls(
                "https://example.test/poster.jpg",
                "https://example.test/backdrop.jpg",
            ),
        )
    }

    @Test
    fun `duplicate fallback is not retried`() {
        assertEquals(
            listOf("https://example.test/poster.jpg"),
            movieArtworkUrls(
                "https://example.test/poster.jpg",
                "https://example.test/poster.jpg",
            ),
        )
    }

    @Test
    fun `missing urls produce no request`() {
        assertEquals(emptyList<String>(), movieArtworkUrls(null, "\t"))
    }

    @Test
    fun `tv posters use the Nuvio sized TMDB poster`() {
        assertEquals(
            "https://image.tmdb.org/t/p/w500/poster.jpg",
            tvTmdbArtworkUrl("https://image.tmdb.org/t/p/w500/poster.jpg"),
        )
    }

    @Test
    fun `tv backdrops keep the Nuvio sized TMDB backdrop`() {
        assertEquals(
            "https://image.tmdb.org/t/p/w1280/backdrop.jpg",
            tvTmdbArtworkUrl("https://image.tmdb.org/t/p/w1280/backdrop.jpg"),
        )
    }

    @Test
    fun `small tv posters are raised only to the Nuvio poster size`() {
        assertEquals(
            "https://image.tmdb.org/t/p/w500/poster.jpg",
            tvTmdbArtworkUrl("https://image.tmdb.org/t/p/w342/poster.jpg"),
        )
    }

    @Test
    fun `already larger or original tv artwork is not upgraded further`() {
        assertEquals(
            "https://image.tmdb.org/t/p/w780/poster.jpg",
            tvTmdbArtworkUrl("https://image.tmdb.org/t/p/w780/poster.jpg"),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/original/backdrop.jpg",
            tvTmdbArtworkUrl("https://image.tmdb.org/t/p/original/backdrop.jpg"),
        )
    }

    @Test
    fun `tv artwork sizing leaves other image hosts unchanged`() {
        assertEquals(
            "https://images.example.test/w500/poster.jpg",
            tvTmdbArtworkUrl("https://images.example.test/w500/poster.jpg"),
        )
    }
}