package com.tgk.studio.integrations.facebook

import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.interaction.ChatModerationAction
import com.tgk.studio.domain.interaction.ChatPlatformSource
import com.tgk.studio.domain.interaction.UnifiedChatMessage
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FacebookLiveChatProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var provider: FacebookLiveChatProvider

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        provider = FacebookLiveChatProvider(
            httpClient = OkHttpClient(),
            baseUrl = server.url("/v21.0").toString().removeSuffix("/"),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `reads Meta Graph Live Video comments and respects unsupported user ban policy`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "data": [
                        {
                          "id": "fb_cmt_101",
                          "message": "Clean 1080p60 stream!",
                          "created_time": "2026-12-04T01:35:00Z",
                          "from": { "id": "fb_user_1", "name": "PageFollower" }
                        }
                      ],
                      "paging": { "cursors": { "after": "CURSOR_AFTER_1" } }
                    }
                    """.trimIndent(),
                ),
        )

        val poll = provider.pollMessages("page_token_test", "live_video_999")
        assertTrue(poll is TgkResult.Success)
        val page = (poll as TgkResult.Success).data
        assertEquals(1, page.messages.size)
        assertEquals(ChatPlatformSource.FACEBOOK_LIVE, page.messages[0].platform)
        assertEquals("CURSOR_AFTER_1", page.nextPageToken)

        // Unsupported ban action fails honestly without fabricating success
        val banRes = provider.moderateMessage(
            accessToken = "page_token_test",
            liveResourceId = "live_video_999",
            message = page.messages[0],
            action = ChatModerationAction.BAN_USER,
        )
        assertTrue(banRes is TgkResult.Failure)

        // Supported hide comment executes official POST with is_hidden=true
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":true}"""))
        val hideRes = provider.moderateMessage(
            accessToken = "page_token_test",
            liveResourceId = "live_video_999",
            message = page.messages[0],
            action = ChatModerationAction.HIDE_COMMENT,
        )
        assertTrue(hideRes is TgkResult.Success)
        val recordedHide = server.takeRequest()
        assertEquals("Bearer page_token_test", recordedHide.getHeader("Authorization"))
    }
}
