package com.tgk.studio.integrations.youtube

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.interaction.ChatModerationAction
import com.tgk.studio.domain.interaction.ChatPlatformSource
import com.tgk.studio.domain.interaction.ChatPollPage
import com.tgk.studio.domain.interaction.LiveChatPlatformProvider
import com.tgk.studio.domain.interaction.UnifiedChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Official YouTube Live Chat API v3 provider (`liveChatMessages.list`, `liveChatMessages.delete`,
 * `liveChatBans.insert`).
 *
 * Security & Honesty:
 * - Uses OAuth 2.0 Bearer header exclusively (never logs tokens).
 * - Never fabricates or simulates viewer chat messages.
 */
@Singleton
class YouTubeLiveChatProvider @Inject constructor(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = OFFICIAL_YOUTUBE_API_BASE_URL,
) : LiveChatPlatformProvider {

    override val platform: ChatPlatformSource = ChatPlatformSource.YOUTUBE
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun pollMessages(
        accessToken: String,
        liveResourceId: String,
        pageToken: String?,
    ): TgkResult<ChatPollPage> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || liveResourceId.isBlank()) {
            return@withContext TgkResult.Failure(
                TgkError.Authorization(
                    code = "YOUTUBE_CHAT_AUTH_REQUIRED",
                    userMessage = "Authorize a YouTube account and bind an active liveChatId before polling chat.",
                ),
            )
        }

        val urlBuilder = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("liveChat/messages")
            .addQueryParameter("liveChatId", liveResourceId)
            .addQueryParameter("part", "id,snippet,authorDetails")
        if (!pageToken.isNullOrBlank()) {
            urlBuilder.addQueryParameter("pageToken", pageToken)
        }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .get()
            .build()

        executeJson(request) { json ->
            val nextToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
            val pollingMs = json.optLong("pollingIntervalMillis", 5_000L).coerceAtLeast(2_000L)
            val items = json.optJSONArray("items")
            val parsed = buildList {
                if (items != null) {
                    for (i in 0 until items.length()) {
                        val obj = items.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val snippet = obj.optJSONObject("snippet") ?: continue
                        val author = obj.optJSONObject("authorDetails") ?: continue
                        val text = snippet.optString("displayMessage")
                        if (id.isBlank() || text.isBlank()) continue
                        val publishedIso = snippet.optString("publishedAt", Instant.now().toString())
                        val epochMs = runCatching { Instant.parse(publishedIso).toEpochMilli() }
                            .getOrDefault(System.currentTimeMillis())
                        add(
                            UnifiedChatMessage(
                                id = id,
                                platform = ChatPlatformSource.YOUTUBE,
                                platformAccountId = liveResourceId,
                                authorName = author.optString("displayName", "YouTube Viewer"),
                                authorChannelOrUserId = author.optString("channelId", ""),
                                text = text,
                                publishedAtIso = publishedIso,
                                publishedAtEpochMs = epochMs,
                                isModerator = author.optBoolean("isChatModerator", false),
                                isMemberOrSupporter = author.optBoolean("isChatSponsor", false),
                                isOwner = author.optBoolean("isChatOwner", false),
                            ),
                        )
                    }
                }
            }
            ChatPollPage(
                messages = parsed,
                nextPageToken = nextToken,
                pollingIntervalMillis = pollingMs,
            )
        }
    }

    override suspend fun moderateMessage(
        accessToken: String,
        liveResourceId: String,
        message: UnifiedChatMessage,
        action: ChatModerationAction,
    ): TgkResult<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || liveResourceId.isBlank()) {
            return@withContext TgkResult.Failure(
                TgkError.Authorization(
                    code = "YOUTUBE_MODERATION_AUTH_REQUIRED",
                    userMessage = "OAuth authorization and active liveChatId are required for YouTube moderation.",
                ),
            )
        }

        val request = when (action) {
            ChatModerationAction.DELETE_MESSAGE -> {
                val url = baseUrl.toHttpUrl().newBuilder()
                    .addPathSegments("liveChat/messages")
                    .addQueryParameter("id", message.id)
                    .build()
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .delete()
                    .build()
            }

            ChatModerationAction.TIMEOUT_USER_300S,
            ChatModerationAction.BAN_USER,
            -> {
                val url = baseUrl.toHttpUrl().newBuilder()
                    .addPathSegments("liveChat/bans")
                    .addQueryParameter("part", "snippet")
                    .build()
                val banType = if (action == ChatModerationAction.TIMEOUT_USER_300S) "temporary" else "permanent"
                val snippet = JSONObject().apply {
                    put("liveChatId", liveResourceId)
                    put("type", banType)
                    if (action == ChatModerationAction.TIMEOUT_USER_300S) {
                        put("banDurationSeconds", 300)
                    }
                    put(
                        "bannedUserDetails",
                        JSONObject().put("channelId", message.authorChannelOrUserId),
                    )
                }
                val body = JSONObject().put("snippet", snippet).toString().toRequestBody(jsonMediaType)
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .post(body)
                    .build()
            }

            ChatModerationAction.HIDE_COMMENT -> {
                return@withContext TgkResult.Failure(
                    TgkError.UnsupportedDevice(
                        code = "YOUTUBE_HIDE_UNSUPPORTED",
                        userMessage = "YouTube Live Chat uses Delete, Timeout, or Ban instead of Hide Comment.",
                    ),
                )
            }
        }

        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    TgkResult.Success(Unit)
                } else {
                    TgkResult.Failure(
                        TgkError.Network(
                            code = "YOUTUBE_MODERATION_HTTP_${response.code}",
                            userMessage = "YouTube Live Chat moderation rejected (HTTP ${response.code}). Verify moderator scope.",
                            retryable = response.code >= 500,
                        ),
                    )
                }
            }
        } catch (e: IOException) {
            TgkResult.Failure(
                TgkError.Network(
                    code = "YOUTUBE_MODERATION_IO",
                    userMessage = "Network failure while invoking YouTube Live Chat moderation.",
                    retryable = true,
                    cause = e,
                ),
            )
        }
    }

    private fun <T> executeJson(request: Request, parser: (JSONObject) -> T): TgkResult<T> {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return TgkResult.Failure(
                        TgkError.Network(
                            code = "YOUTUBE_CHAT_HTTP_${response.code}",
                            userMessage = "YouTube Live Chat API returned HTTP ${response.code}.",
                            retryable = response.code == 429 || response.code >= 500,
                        ),
                    )
                }
                TgkResult.Success(parser(JSONObject(raw.ifBlank { "{}" })))
            }
        } catch (e: IOException) {
            TgkResult.Failure(
                TgkError.Network(
                    code = "YOUTUBE_CHAT_IO",
                    userMessage = "Network error while polling YouTube Live Chat.",
                    retryable = true,
                    cause = e,
                ),
            )
        }
    }
}
