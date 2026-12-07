package com.tgk.studio.integrations.youtube

import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.interaction.ChatModerationAction
import com.tgk.studio.domain.interaction.ChatPlatformSource
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class YouTubeLiveChatProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var provider: YouTubeLiveChatProvider

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        provider = YouTubeLiveChatProvider(
            httpClient = OkHttpClient(),
            baseUrl = server.url("/youtube/v3").toString().removeSuffix("/"),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `polls official liveChatMessages payload and parses viewer metadata honestly`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "nextPageToken": "NEXT_PAGE_42",
                      "pollingIntervalMillis": 4500,
                      "items": [
                        {
                          "id": "LCC.12345",
                          "snippet": {
                            "displayMessage": "Ready for the finals!",
                            "publishedAt": "2026-12-04T01:30:00Z"
                          },
                          "authorDetails": {
                            "channelId": "UC_TEST_VIEWER",
                            "displayName": "BroadcastMod",
                            "isChatModerator": true,
                            "isChatSponsor": true,
                            "isChatOwner": false
                          }
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val res = provider.pollMessages(accessToken = "ya29.test", liveResourceId = "LIVE_CHAT_1")
        assertTrue(res is TgkResult.Success)
        val page = (res as TgkResult.Success).data
        assertEquals("NEXT_PAGE_42", page.nextPageToken)
        assertEquals(4500L, page.pollingIntervalMillis)
        assertEquals(1, page.messages.size)
        assertEquals(ChatPlatformSource.YOUTUBE, page.messages[0].platform)
        assertEquals("BroadcastMod", page.messages[0].authorName)
        assertTrue(page.messages[0].isModerator)

        val recorded = server.takeRequest()
        assertEquals("Bearer ya29.test", recorded.getHeader("Authorization"))
        assertTrue(recorded.path!!.contains("liveChat/messages"))
        assertTrue(recorded.path!!.contains("liveChatId=LIVE_CHAT_1"))
    }

    @Test
    fun `executes official liveChatBans timeout moderation call`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"ban-1"}"""))
        val dummyMsg = com.tgk.studio.domain.interaction.UnifiedChatMessage(
            id = "LCC.99",
            platform = ChatPlatformSource.YOUTUBE,
            platformAccountId = "LIVE_CHAT_1",
            authorName = "SpamUser",
            authorChannelOrUserId = "UC_SPAM_99",
            text = "link",
            publishedAtIso = "2026-12-04T01:30:00Z",
            publishedAtEpochMs = 1_796_376_600_000L,
        )

        val res = provider.moderateMessage(
            accessToken = "ya29.test",
            liveResourceId = "LIVE_CHAT_1",
            message = dummyMsg,
            action = ChatModerationAction.TIMEOUT_USER_300S,
        )
        assertTrue(res is TgkResult.Success)
        val req = server.takeRequest()
        assertTrue(req.path!!.contains("liveChat/bans"))
        assertTrue(req.body.readUtf8().contains("temporary"))
    }
}
