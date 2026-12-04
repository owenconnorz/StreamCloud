package com.streamcloud.app.data.ytmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeActionsRepositoryTest {
    @Test
    fun mapsVideoRatingsToInnerTubeActionEndpoints() {
        assertEquals("like/like", YouTubeActionsRepository.endpointForRating(YouTubeVideoRating.Like))
        assertEquals("like/dislike", YouTubeActionsRepository.endpointForRating(YouTubeVideoRating.Dislike))
        assertEquals("like/removelike", YouTubeActionsRepository.endpointForRating(YouTubeVideoRating.None))
    }
}
