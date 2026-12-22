package com.streamcloud.app.data.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeSearchFiltersTest {
    @Test
    fun encodesQuickFiltersForYouTubeSearch() {
        assertNull(YouTubeSearchFilters().toParams())
        assertEquals(
            "EgIQAQ%3D%3D",
            YouTubeSearchFilters(type = YouTubeSearchFilters.Type.Videos).toParams(),
        )
        assertEquals(
            "EgIQAg%3D%3D",
            YouTubeSearchFilters(type = YouTubeSearchFilters.Type.Channels).toParams(),
        )
        assertEquals(
            "EgIQAw%3D%3D",
            YouTubeSearchFilters(type = YouTubeSearchFilters.Type.Playlists).toParams(),
        )
        assertEquals(
            "EgIQBA%3D%3D",
            YouTubeSearchFilters(type = YouTubeSearchFilters.Type.Movies).toParams(),
        )
        assertEquals(
            "EgIQCQ%3D%3D",
            YouTubeSearchFilters(type = YouTubeSearchFilters.Type.Shorts).toParams(),
        )
        assertEquals("EgJAAQ%3D%3D", YouTubeSearchFilters(live = true).toParams())
        assertEquals(
            "EgIIAw%3D%3D",
            YouTubeSearchFilters(uploadDate = YouTubeSearchFilters.UploadDate.ThisWeek).toParams(),
        )
        assertEquals("EgJ4AQ%3D%3D", YouTubeSearchFilters(threeSixty = true).toParams())
        assertEquals("EgI4AQ%3D%3D", YouTubeSearchFilters(threeD = true).toParams())
        assertEquals("EgJIAQ%3D%3D", YouTubeSearchFilters(purchased = true).toParams())
        assertEquals("EgO4AQE%3D", YouTubeSearchFilters(location = true).toParams())
        assertEquals("EgPQAQE%3D", YouTubeSearchFilters(vr180 = true).toParams())
        assertEquals("EgIgAQ%3D%3D", YouTubeSearchFilters(hd = true).toParams())
        assertEquals("EgIoAQ%3D%3D", YouTubeSearchFilters(subtitles = true).toParams())
        assertEquals("EgIwAQ%3D%3D", YouTubeSearchFilters(creativeCommons = true).toParams())
        assertEquals("EgPIAQE%3D", YouTubeSearchFilters(hdr = true).toParams())
        assertEquals("CAM%3D", YouTubeSearchFilters(sortByViews = true).toParams())
    }

    @Test
    fun combinesDateDurationAndSortFilters() {
        assertEquals(
            "CAMSBAgDGAI%3D",
            YouTubeSearchFilters(
                uploadDate = YouTubeSearchFilters.UploadDate.ThisWeek,
                duration = YouTubeSearchFilters.Duration.OverTwentyMinutes,
                sortByViews = true,
            ).toParams(),
        )
    }
}
