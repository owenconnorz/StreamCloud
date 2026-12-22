package com.streamcloud.app.data.ytmusic

import com.streamcloud.app.data.newpipe.YtTrack
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeHomeRepositoryTest {
    @Test
    fun accountFeedWinsWhenGeneralFallbackFinishesFirst() {
        val accountPage = pageWithVideo("Recommended for you", "account001")
        val generalPage = pageWithVideo("Trending video", "trending001")

        val selected = YouTubeHomeRepository.preferAccountFeed(accountPage, generalPage)

        assertEquals("Recommended for you", selected.singleVideoTitle())
    }

    @Test
    fun generalFallbackIsUsedWhenAccountFeedHasNoVideos() {
        val accountPage = YouTubeFeedPage(failureReason = "Account feed unavailable")
        val generalPage = pageWithVideo("Trending video", "trending001")

        val selected = YouTubeHomeRepository.preferAccountFeed(accountPage, generalPage)

        assertEquals("Trending video", selected.singleVideoTitle())
    }

    @Test
    fun authenticationHttpFailuresSuggestReconnectingWithoutHidingStatus() {
        assertTrue(YouTubeHomeRepository.httpFailureReason(401).contains("HTTP 401"))
        assertTrue(YouTubeHomeRepository.httpFailureReason(401).contains("reconnect it in Settings"))
        assertTrue(YouTubeHomeRepository.httpFailureReason(403).contains("HTTP 403"))
    }

    @Test
    fun fallsBackToShortsFilteredSearchWhenDedicatedBrowseIsRejected() {
        val browsePage = YouTubeFeedPage(failureReason = "YouTube couldn't load this feed (HTTP 400).")
        val searchPage = pageWithVideo("Short clip", "shortclip01").copy(continuation = "next-search")

        val selected = YouTubeHomeRepository.preferShortsPage(browsePage, searchPage)

        val shelf = selected.blocks.single() as YouTubeFeedBlock.Shelf
        assertEquals(YouTubeShelfKind.Shorts, shelf.kind)
        assertEquals("Short clip", shelf.items.single().track.title)
        assertEquals("search", selected.continuationEndpoint)
        assertEquals("next-search", selected.continuation)
    }

    @Test
    fun parsesVideoCardsAndContinuationFromHomeGrid() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "richGridRenderer": {
                  "contents": [
                    {
                      "richItemRenderer": {
                        "content": {
                          "videoRenderer": {
                            "videoId": "abcdefghijk",
                            "title": { "runs": [{ "text": "A recommended video" }] },
                            "ownerText": {
                              "runs": [{
                                "text": "Creator",
                                "navigationEndpoint": {
                                  "browseEndpoint": { "browseId": "UC123creator" }
                                }
                              }]
                            },
                            "lengthText": { "simpleText": "18:44" },
                            "viewCountText": { "simpleText": "1.2M views" },
                            "publishedTimeText": { "simpleText": "1 day ago" },
                            "thumbnail": {
                              "thumbnails": [
                                { "url": "https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg" }
                              ]
                            }
                          }
                        }
                      }
                    },
                    {
                      "continuationItemRenderer": {
                        "continuationEndpoint": {
                          "continuationCommand": { "token": "next-page-token" }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val page = YouTubeHomeRepository.parseFeed(response)
        val block = page.blocks.single() as YouTubeFeedBlock.Video

        assertEquals("A recommended video", block.item.track.title)
        assertEquals("Creator", block.item.track.uploader)
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", block.item.track.url)
        assertEquals("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg", block.item.track.thumbnail)
        assertEquals(1_200_000L, block.item.track.viewCount)
        assertEquals(1_124L, block.item.track.durationSec)
        assertEquals("1 day ago", block.item.publishedLabel)
        assertEquals("UC123creator", block.item.channelId)
        assertEquals("next-page-token", page.continuation)
    }

    @Test
    fun parsesSignedInVideoPlaylistsFromTheLibraryPage() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "gridPlaylistRenderer": {
                        "playlistId": "PLplaylist123",
                        "title": { "simpleText": "My video playlist" },
                        "videoCountText": { "simpleText": "8 videos" },
                        "thumbnail": {
                          "thumbnails": [
                            { "url": "https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg" }
                          ]
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val playlist = YouTubeHomeRepository.parseFeed(response).blocks
            .single() as YouTubeFeedBlock.Playlist

        assertEquals("PLplaylist123", playlist.playlist.playlistId)
        assertEquals("My video playlist", playlist.playlist.title)
        assertEquals("8 videos", playlist.playlist.videoCountLabel)
        assertEquals(
            "https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg",
            playlist.playlist.thumbnail,
        )
    }

    @Test
    fun recognizesChannelsInTheSignedInSubscriptionsFeed() {
        val page = pageWithVideo("A subscribed upload", "subscribed01").let { base ->
            base.copy(
                blocks = listOf(
                    YouTubeFeedBlock.Video(
                        YouTubeFeedVideo(
                            track = (base.blocks.single() as YouTubeFeedBlock.Video).item.track,
                            uploaderAvatar = null,
                            viewLabel = "",
                            publishedLabel = "",
                            channelId = "UC123creator",
                        ),
                    ),
                ),
            )
        }

        assertEquals(
            true,
            YouTubeHomeRepository.accountFeedContainsChannel(page, "UC123creator"),
        )
        assertEquals(
            null,
            YouTubeHomeRepository.accountFeedContainsChannel(page, "UCanother"),
        )
    }

    @Test
    fun extractsGoogleAccountChannelIdsFromTheSubscriptionsChannelsPage() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "channelRenderer": {
                        "channelId": "UCsubscribed123",
                        "title": { "simpleText": "Subscribed creator" }
                      }
                    },
                    {
                      "gridChannelRenderer": {
                        "navigationEndpoint": {
                          "browseEndpoint": { "browseId": "UCsubscribed456" }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        assertEquals(
            setOf("UCsubscribed123", "UCsubscribed456"),
            YouTubeHomeRepository.parseSubscriptionChannelIds(response),
        )
    }

    @Test
    fun parsesNamesAndAvatarsForTheSubscriptionsChannelShelf() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "channelRenderer": {
                        "channelId": "UCsubscribed123",
                        "title": { "simpleText": "Subscribed creator" },
                        "thumbnail": {
                          "thumbnails": [
                            { "url": "https://yt3.ggpht.com/avatar.jpg" }
                          ]
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val channel = YouTubeHomeRepository.parseSubscriptionChannels(response).single()

        assertEquals("UCsubscribed123", channel.channelId)
        assertEquals("Subscribed creator", channel.title)
        assertEquals("https://yt3.ggpht.com/avatar.jpg", channel.avatar)
    }

    @Test
    fun buildsCanonicalMaxResolutionThumbnailUrlsOnlyForValidIds() {
        assertEquals(
            "https://i.ytimg.com/vi/abcdefghijk/maxresdefault.jpg",
            YouTubeHomeRepository.preferredVideoThumbnail("abcdefghijk"),
        )
        assertEquals(null, YouTubeHomeRepository.preferredVideoThumbnail("not-a-video-id"))
    }

    @Test
    fun parsesCommunityPostReactionStateAndActions() {
        val response = Json.parseToJsonElement(
            """
            {
              "backstagePostRenderer": {
                "postId": "post-123",
                "authorText": { "simpleText": "Creator" },
                "contentText": { "simpleText": "A community update" },
                "voteCount": { "simpleText": "42" },
                "commentCount": { "simpleText": "8" },
                "actionButtons": {
                  "likeButton": {
                    "toggleButtonRenderer": {
                      "isToggled": true,
                      "defaultServiceEndpoint": {
                        "performCommentActionEndpoint": { "params": "like-post" }
                      },
                      "toggledServiceEndpoint": {
                        "performCommentActionEndpoint": { "params": "unlike-post" }
                      }
                    }
                  }
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val post = (YouTubeHomeRepository.parseFeed(response).blocks.single() as YouTubeFeedBlock.Community).post

        assertEquals("post-123", post.postId)
        assertEquals("42", post.likeLabel)
        assertEquals("8", post.commentLabel)
        assertEquals("like-post", post.likeActionParams)
        assertEquals("unlike-post", post.unlikeActionParams)
        assertTrue(post.isLiked)
    }

    @Test
    fun parsesModernVideoViewModelCardsFromHomeGrid() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "richGridRenderer": {
                  "contents": [
                    {
                      "richItemRenderer": {
                        "content": {
                          "videoViewModel": {
                            "videoId": "modernvid01",
                            "title": { "content": "A modern recommended video" },
                            "shortBylineText": { "simpleText": "Modern Creator" },
                            "thumbnail": {
                              "sources": [
                                { "url": "https://i.ytimg.com/vi/modernvid01/hqdefault.jpg" }
                              ]
                            }
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val page = YouTubeHomeRepository.parseFeed(response)
        val video = page.blocks.single() as YouTubeFeedBlock.Video

        assertEquals("A modern recommended video", video.item.track.title)
        assertEquals("Modern Creator", video.item.track.uploader)
        assertEquals("https://www.youtube.com/watch?v=modernvid01", video.item.track.url)
    }

    @Test
    fun parsesGridVideoCardsFromSubscriptionsFeed() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "itemSectionRenderer": {
                              "contents": [{
                                "gridVideoRenderer": {
                                  "videoId": "subscrib001",
                                  "title": { "simpleText": "Subscribed channel upload" },
                                  "shortBylineText": { "simpleText": "Subscribed Creator" },
                                  "thumbnail": {
                                    "thumbnails": [
                                      { "url": "https://i.ytimg.com/vi/subscrib001/hqdefault.jpg" }
                                    ]
                                  }
                                }
                              }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val video = YouTubeHomeRepository.parseFeed(response)
            .blocks.filterIsInstance<YouTubeFeedBlock.Video>().single()

        assertEquals("Subscribed channel upload", video.item.track.title)
        assertEquals("Subscribed Creator", video.item.track.uploader)
        assertEquals("https://www.youtube.com/watch?v=subscrib001", video.item.track.url)
    }

    @Test
    fun extractsInitialDataFromSubscriptionsHtml() {
        val html = """
            <html><body><script>
              var ytInitialData = {
                "contents": {
                  "twoColumnBrowseResultsRenderer": {
                    "tabs": [{
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [{
                              "itemSectionRenderer": {
                                "contents": [{
                                  "gridVideoRenderer": {
                                    "videoId": "subscrib001",
                                    "title": { "simpleText": "A subscribed video" },
                                    "ownerText": { "simpleText": "Creator" }
                                  }
                                }]
                              }
                            }]
                          }
                        }
                      }
                    }]
                  }
                }
              };
            </script></body></html>
        """.trimIndent()

        val initialData = YouTubeHomeRepository.extractInitialData(html)
        val video = YouTubeHomeRepository.parseFeed(initialData!!)
            .blocks.filterIsInstance<YouTubeFeedBlock.Video>().single()

        assertEquals("A subscribed video", video.item.track.title)
        assertEquals("https://www.youtube.com/watch?v=subscrib001", video.item.track.url)
    }

    @Test
    fun prefersRealChannelNameWhenFeedContainsGenericCreatorLabel() {
        val response = Json.parseToJsonElement(
            """
            {
              "videoRenderer": {
                "videoId": "channelvid01",
                "title": { "simpleText": "A recommended video" },
                "ownerText": { "simpleText": "YouTube creator" },
                "bylineText": { "runs": [{ "text": "Actual Channel Name" }] }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val video = YouTubeHomeRepository.parseFeed(response)
            .blocks.filterIsInstance<YouTubeFeedBlock.Video>().single()

        assertEquals("Actual Channel Name", video.item.track.uploader)
    }

    @Test
    fun detectsGenericCreatorLabelsForMetadataFallback() {
        assertTrue(YouTubeHomeRepository.isPlaceholderCreator("YouTube creator"))
        assertTrue(YouTubeHomeRepository.isPlaceholderCreator(" "))
        assertTrue(!YouTubeHomeRepository.isPlaceholderCreator("Mark McCann"))
    }

    @Test
    fun parsesVideoHistoryFromBrowseResponseOutsideHomeGrid() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "itemSectionRenderer": {
                              "contents": [{
                                "videoRenderer": {
                                  "videoId": "historyvid01",
                                  "title": { "simpleText": "Recently watched video" },
                                  "ownerText": { "runs": [{ "text": "History Creator" }] },
                                  "thumbnail": {
                                    "thumbnails": [
                                      { "url": "https://i.ytimg.com/vi/historyvid01/hqdefault.jpg" }
                                    ]
                                  }
                                }
                              }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val page = YouTubeHomeRepository.parseFeed(response)
        val video = page.blocks.filterIsInstance<YouTubeFeedBlock.Video>().single()

        assertEquals("Recently watched video", video.item.track.title)
        assertEquals("History Creator", video.item.track.uploader)
        assertEquals("https://www.youtube.com/watch?v=historyvid01", video.item.track.url)
    }

    @Test
    fun parsesVideoLockupViewModelCards() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "richGridRenderer": {
                  "contents": [
                    {
                      "lockupViewModel": {
                        "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                        "contentId": "lockupvid01",
                        "metadata": {
                          "lockupMetadataViewModel": {
                            "title": { "content": "A video lockup card" },
                            "metadata": {
                              "contentMetadataViewModel": {
                                "metadataRows": [
                                  { "metadataParts": [{ "text": { "content": "Lockup Creator" } }] }
                                ]
                              }
                            }
                          }
                        },
                        "contentImage": {
                          "thumbnailViewModel": {
                            "image": {
                              "sources": [
                                { "url": "https://i.ytimg.com/vi/lockupvid01/hqdefault.jpg" }
                              ]
                            }
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val page = YouTubeHomeRepository.parseFeed(response)
        val video = page.blocks.single() as YouTubeFeedBlock.Video

        assertEquals("A video lockup card", video.item.track.title)
        assertEquals("https://www.youtube.com/watch?v=lockupvid01", video.item.track.url)
    }

    @Test
    fun reportsRendererTypesWhenNoFeedItemsAreSupported() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "richGridRenderer": {
                  "contents": [
                    { "newLayoutRenderer": { "contentId": "unknown01" } }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val page = YouTubeHomeRepository.parseFeed(response)

        assertTrue(page.failureReason.orEmpty().contains("newLayoutRenderer"))
    }

    @Test
    fun parsesVideoResultsFromNativeSearchResponse() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnSearchResultsRenderer": {
                  "primaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "itemSectionRenderer": {
                            "contents": [
                              {
                                "videoRenderer": {
                                  "videoId": "searchvid01",
                                  "title": { "runs": [{ "text": "Trending video" }] },
                                  "shortBylineText": { "runs": [{ "text": "Creator" }] },
                                  "thumbnail": {
                                    "thumbnails": [
                                      { "url": "https://i.ytimg.com/vi/searchvid01/hqdefault.jpg" }
                                    ]
                                  }
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val page = YouTubeHomeRepository.parseFeed(response)
        val video = page.blocks.single() as YouTubeFeedBlock.Video

        assertEquals("Trending video", video.item.track.title)
        assertEquals("Creator", video.item.track.uploader)
        assertEquals("https://www.youtube.com/watch?v=searchvid01", video.item.track.url)
    }

    @Test
    fun parsesShortsShelfAsNativePlayableVideos() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "richGridRenderer": {
                  "contents": [
                    {
                      "richSectionRenderer": {
                        "content": {
                          "richShelfRenderer": {
                            "title": { "simpleText": "Shorts" },
                            "contents": [
                              {
                                "reelItemRenderer": {
                                  "headline": { "simpleText": "Short clip" },
                                  "onTap": {
                                    "innertubeCommand": {
                                      "reelWatchEndpoint": { "videoId": "shortvideo1" }
                                    }
                                  },
                                  "thumbnail": {
                                    "thumbnails": [
                                      { "url": "https://i.ytimg.com/vi/shortvideo1/hqdefault.jpg" }
                                    ]
                                  }
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val page = YouTubeHomeRepository.parseFeed(response)
        val shelf = page.blocks.single() as YouTubeFeedBlock.Shelf

        assertEquals(YouTubeShelfKind.Shorts, shelf.kind)
        assertEquals("Shorts", shelf.title)
        assertEquals("Short clip", shelf.items.single().track.title)
        assertEquals("https://www.youtube.com/watch?v=shortvideo1", shelf.items.single().track.url)
        assertTrue(shelf.items.single().track.isVideo)
    }

    @Test
    fun keepsPlayablesAndCommunityPostsAsNativeFeedBlocks() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "richGridRenderer": {
                  "contents": [
                    {
                      "richSectionRenderer": {
                        "content": {
                          "richShelfRenderer": {
                            "title": { "simpleText": "Playables" },
                            "contents": [
                              {
                                "gameCardRenderer": {
                                  "title": { "simpleText": "Save The Pets" },
                                  "subtitle": { "simpleText": "40m" },
                                  "thumbnail": {
                                    "thumbnails": [
                                      { "url": "https://i.ytimg.com/vi/playable001/hqdefault.jpg" }
                                    ]
                                  }
                                }
                              }
                            ]
                          }
                        }
                      }
                    },
                    {
                      "richItemRenderer": {
                        "content": {
                          "backstagePostRenderer": {
                            "authorText": { "simpleText": "@Creator" },
                            "contentText": { "runs": [{ "text": "A community update" }] },
                            "publishedTimeText": { "simpleText": "1 day ago" }
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val page = YouTubeHomeRepository.parseFeed(response)
        val playable = page.blocks.filterIsInstance<YouTubeFeedBlock.Playables>().single()
        val post = page.blocks.filterIsInstance<YouTubeFeedBlock.Community>().single()

        assertEquals("Save The Pets", playable.items.single().title)
        assertEquals("40m", playable.items.single().subtitle)
        assertEquals("@Creator", post.post.author)
        assertEquals("A community update", post.post.text)
    }

    private fun pageWithVideo(title: String, videoId: String) =
        YouTubeFeedPage(
            blocks = listOf(
                YouTubeFeedBlock.Video(
                    YouTubeFeedVideo(
                        track = YtTrack(
                            title = title,
                            uploader = "Creator",
                            durationSec = 60,
                            url = "https://www.youtube.com/watch?v=$videoId",
                            thumbnail = null,
                            isVideo = true,
                        ),
                        uploaderAvatar = null,
                        viewLabel = "",
                        publishedLabel = "",
                    ),
                ),
            ),
        )

    private fun YouTubeFeedPage.singleVideoTitle() =
        (blocks.single() as YouTubeFeedBlock.Video).item.track.title
}
