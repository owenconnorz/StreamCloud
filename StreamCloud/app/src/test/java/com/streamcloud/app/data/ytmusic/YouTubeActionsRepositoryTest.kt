package com.streamcloud.app.data.ytmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class YouTubeActionsRepositoryTest {
    @Test
    fun mapsVideoRatingsToInnerTubeActionEndpoints() {
        assertEquals("like/like", YouTubeActionsRepository.endpointForRating(YouTubeVideoRating.Like))
        assertEquals("like/dislike", YouTubeActionsRepository.endpointForRating(YouTubeVideoRating.Dislike))
        assertEquals("like/removelike", YouTubeActionsRepository.endpointForRating(YouTubeVideoRating.None))
    }

    @Test
    fun parsesSubscribedChannelStatus() {
        val response = Json.parseToJsonElement(
            """{"status":[{"channelId":"UCexample123","subscribed":true}]}""",
        ).jsonObject

        assertEquals(true, YouTubeActionsRepository.parseSubscriptionState(response, "UCexample123"))
    }

    @Test
    fun parsesUnsubscribedChannelStatus() {
        val response = Json.parseToJsonElement(
            """{"status":[{"channelId":"UCexample123","subscribed":false}]}""",
        ).jsonObject

        assertEquals(false, YouTubeActionsRepository.parseSubscriptionState(response, "UCexample123"))
    }

    @Test
    fun doesNotApplyAnotherChannelsSubscriptionState() {
        val response = Json.parseToJsonElement(
            """{"status":[{"channelId":"UCotherchannel","subscribed":true}]}""",
        ).jsonObject

        assertNull(YouTubeActionsRepository.parseSubscriptionState(response, "UCexample123"))
    }
}
