package com.streamcloud.app.data.ytmusic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class YouTubeCommentsRepositoryTest {
    @Test
    fun extractsCommentsContinuationFromWatchPageInitialData() {
        val html = """
            <html><body>
              <script>
                var ytInitialData = {
                  "engagementPanels": [{
                    "engagementPanelSectionListRenderer": {
                      "panelIdentifier": "engagement-panel-comments-section",
                      "content": {
                        "continuationItemRenderer": {
                          "continuationEndpoint": {
                            "continuationCommand": { "token": "comments-token" }
                          }
                        }
                      }
                    }
                  }]
                };
              </script>
            </body></html>
        """.trimIndent()

        val initialData = YouTubeCommentsRepository.extractInitialData(html)
        assertNotNull(initialData)
        assertEquals(
            "comments-token",
            YouTubeCommentsRepository.findCommentsContinuation(initialData!!),
        )
    }

    @Test
    fun parsesCommentTextAuthorAvatarAndContinuation() {
        val response = Json.parseToJsonElement(
            """
            {
              "engagementPanels": [
                {
                  "engagementPanelSectionListRenderer": {
                    "content": {
                      "sectionListRenderer": {
                        "contents": [
                          {
                            "itemSectionRenderer": {
                              "header": {
                                "commentsHeaderRenderer": {
                                    "countText": { "simpleText": "233" },
                                    "createRenderer": {
                                      "commentSimpleboxRenderer": {
                                        "submitButton": {
                                          "buttonRenderer": {
                                            "command": {
                                              "createCommentEndpoint": {
                                                "createCommentParams": "create-comment-params"
                                              }
                                            }
                                          }
                                        }
                                      }
                                    }
                                }
                              },
                              "contents": [
                                {
                                  "commentThreadRenderer": {
                                    "comment": {
                                      "commentRenderer": {
                                        "commentId": "comment-1",
                                        "authorText": { "simpleText": "Vince" },
                                        "authorThumbnail": {
                                          "thumbnails": [
                                            { "url": "https://example.com/avatar.jpg" }
                                          ]
                                        },
                                        "contentText": {
                                          "runs": [{ "text": "Happy Christmas Vince!" }]
                                        },
                                        "publishedTimeText": { "simpleText": "1 day ago" },
                                        "voteCount": { "simpleText": "12" }
                                      }
                                    }
                                  }
                                },
                                {
                                  "continuationItemRenderer": {
                                    "continuationEndpoint": {
                                      "continuationCommand": { "token": "next-comments" }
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
              ]
            }
            """.trimIndent(),
        ).jsonObject

        val page = YouTubeCommentsRepository.parsePage(response)

        assertEquals("233", page.countLabel)
        assertEquals("next-comments", page.continuation)
        assertEquals("create-comment-params", page.createCommentParams)
        assertEquals("Vince", page.comments.single().author)
        assertEquals("Happy Christmas Vince!", page.comments.single().text)
        assertEquals("https://example.com/avatar.jpg", page.comments.single().avatar)
        assertEquals("12", page.comments.single().likeLabel)
    }

    @Test
    fun extractsCommentReactionAndReplyActions() {
        val response = Json.parseToJsonElement(
            """
            {
              "commentThreadRenderer": {
                "comment": {
                  "commentRenderer": {
                    "commentId": "action-comment",
                    "authorText": { "simpleText": "Creator" },
                    "contentText": { "simpleText": "A comment" },
                    "actionButtons": {
                      "commentActionButtonsRenderer": {
                        "likeButton": {
                          "toggleButtonRenderer": {
                            "isToggled": true,
                            "defaultServiceEndpoint": {
                              "performCommentActionEndpoint": { "params": "like-action" }
                            },
                            "toggledServiceEndpoint": {
                              "performCommentActionEndpoint": { "params": "unlike-action" }
                            }
                          }
                        },
                        "replyButton": {
                          "buttonRenderer": {
                            "command": {
                              "createCommentReplyEndpoint": { "params": "reply-action" }
                            }
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val comment = YouTubeCommentsRepository.parsePage(response).comments.single()

        assertEquals("like-action", comment.likeActionParams)
        assertEquals("unlike-action", comment.unlikeActionParams)
        assertEquals("reply-action", comment.replyParams)
        assertEquals(true, comment.isLiked)
    }

    @Test
    fun parsesModernCommentViewModels() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "commentViewModel": {
                  "commentId": "modern-comment",
                  "authorText": { "content": "Modern author" },
                  "contentText": { "content": "A modern YouTube comment" },
                  "publishedTimeText": { "content": "2 hours ago" }
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val comment = YouTubeCommentsRepository.parsePage(response).comments.single()

        assertEquals("modern-comment", comment.id)
        assertEquals("Modern author", comment.author)
        assertEquals("A modern YouTube comment", comment.text)
        assertNotNull(comment.publishedLabel)
        assertEquals("2 hours ago", comment.publishedLabel)
    }

    @Test
    fun keepsVisitorDataForAuthenticatedCommentContinuation() {
        val response = Json.parseToJsonElement(
            """
            {
              "responseContext": { "visitorData": "visitor-session" },
              "contents": {
                "commentViewModel": {
                  "commentId": "visitor-comment",
                  "contentText": { "content": "A comment tied to the current session" }
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val page = YouTubeCommentsRepository.parsePage(response)

        assertEquals("visitor-session", page.visitorData)
        assertEquals("visitor-comment", page.comments.single().id)
    }
}
