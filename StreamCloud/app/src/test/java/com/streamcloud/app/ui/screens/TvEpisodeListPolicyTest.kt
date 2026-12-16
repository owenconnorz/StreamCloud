package com.streamcloud.app.ui.screens

import com.streamcloud.app.data.api.TmdbEpisode
import org.junit.Assert.assertEquals
import org.junit.Test

class TvEpisodeListPolicyTest {
    @Test
    fun removesDuplicateEpisodeNumbersWithinTheSameSeason() {
        val firstEpisode = TmdbEpisode(seasonNumber = 1, episodeNumber = 1, name = "Pilot")
        val duplicateEpisode = TmdbEpisode(seasonNumber = 1, episodeNumber = 1, name = "Pilot copy")
        val nextEpisode = TmdbEpisode(seasonNumber = 1, episodeNumber = 2, name = "Second")
        val nextSeasonEpisode = TmdbEpisode(seasonNumber = 2, episodeNumber = 1, name = "Season two")

        val result = distinctTvEpisodesByNumber(
            listOf(firstEpisode, duplicateEpisode, nextEpisode, nextSeasonEpisode),
        )

        assertEquals(
            listOf(firstEpisode, nextEpisode, nextSeasonEpisode),
            result,
        )
    }
}
