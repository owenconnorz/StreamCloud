package com.streamcloud.app.data.stremio

import org.junit.Assert.assertEquals
import org.junit.Test

class StremioHomeCatalogTitleTest {
    @Test
    fun movieAndSeriesCatalogsIncludeTheirMediaType() {
        val movieRow = row(type = "movie")
        val seriesRow = row(type = "series")

        assertEquals("Netflix · Movies", movieRow.displayCatalogTitle())
        assertEquals("Netflix · TV Shows", seriesRow.displayCatalogTitle())
    }

    @Test
    fun doesNotRepeatAnExistingMediaTypeSuffix() {
        assertEquals(
            "Netflix Movies",
            row(type = "movie", catalogName = "Netflix Movies").displayCatalogTitle(),
        )
    }

    @Test
    fun cachedHomeRowsOnlyIncludeCurrentlyInstalledAddons() {
        val rows = listOf(
            row(type = "movie").copy(addonId = "installed"),
            row(type = "movie").copy(addonId = "removed"),
        )

        assertEquals(
            listOf("installed"),
            filterStremioHomeRowsForAddons(rows, setOf("installed")).map { it.addonId },
        )
    }

    @Test
    fun homeCacheIsFreshOnlyForTheSameAddonsWithinTheStaleWindow() {
        val savedAt = 1_000L
        val now = 5_000L

        assertEquals(
            true,
            isStremioHomeRowsCacheFresh(
                savedAtMillis = savedAt,
                cachedAddonIds = setOf("one"),
                installedAddonIds = setOf("one"),
                nowMillis = now,
                staleAfterMillis = 5_000L,
            ),
        )
        assertEquals(
            false,
            isStremioHomeRowsCacheFresh(
                savedAtMillis = savedAt,
                cachedAddonIds = setOf("one"),
                installedAddonIds = setOf("one", "two"),
                nowMillis = now,
                staleAfterMillis = 5_000L,
            ),
        )
    }

    private fun row(
        type: String,
        catalogName: String = "Netflix",
    ) = StremioHomeRow(
        addonId = "netflix",
        addonName = "Netflix",
        catalogId = "netflix",
        catalogName = catalogName,
        type = type,
        items = emptyList(),
    )
}
