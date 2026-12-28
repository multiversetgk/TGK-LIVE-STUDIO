package com.tgk.studio.integrations.youtube

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.interaction.ChatModerationAction
import com.tgk.studio.domain.interaction.ChatPlatformSource
import com.tgk.studio.domain.interaction.ChatPollPage
import com.tgk.studio.domain.interaction.ChatStreamPage
import com.tgk.studio.domain.interaction.LiveChatPlatformProvider
import com.tgk.studio.domain.interaction.UnifiedChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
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
    private val baseUrl: String = YouTubeDataApiClient.OFFICIAL_YOUTUBE_API_BASE_URL,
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
                TgkError.Authentication(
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
            val parsed = parseMessages(json, liveResourceId)
            ChatPollPage(
                messages = parsed,
                nextPageToken = nextToken,
                pollingIntervalMillis = pollingMs,
            )
        }
    }

    override suspend fun streamMessages(
        accessToken: String,
        liveResourceId: String,
        pageToken: String?,
        onPage: suspend (ChatStreamPage) -> Unit,
    ): TgkResult<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || liveResourceId.isBlank()) {
            return@withContext TgkResult.Failure(
                TgkError.Authentication(
                    code = "YOUTUBE_CHAT_AUTH_REQUIRED",
                    userMessage = "Authorize a YouTube account and bind an active liveChatId before reading chat.",
                ),
            )
        }
        val urlBuilder = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("liveChat/messages/stream")
            .addQueryParameter("liveChatId", liveResourceId)
            .addQueryParameter("part", "id,snippet,authorDetails")
        if (!pageToken.isNullOrBlank()) urlBuilder.addQueryParameter("pageToken", pageToken)
        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .get()
            .build()
        // The server closes each stream after ~10-30 s; reconnect promptly on quiet/stalled sockets.
        val client = httpClient.newBuilder().readTimeout(35, java.util.concurrent.TimeUnit.SECONDS).build()
        val call = client.newCall(request)
        coroutineScope {
        // When the caller cancels, close the socket so the blocking read returns immediately.
        val watcher = launch { try { awaitCancellation() } finally { call.cancel() } }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    return@coroutineScope TgkResult.Failure(
                        TgkError.Network(
                            code = "YOUTUBE_CHAT_STREAM_HTTP_${response.code}",
                            userMessage = "YouTube chat stream returned HTTP ${response.code}.",
                            httpStatus = response.code,
                        ),
                    )
                }
                val source = response.body?.source()
                    ?: return@coroutineScope TgkResult.Failure(
                        TgkError.Network(code = "YOUTUBE_CHAT_STREAM_EMPTY", userMessage = "YouTube chat stream had no body."),
                    )
                val splitter = JsonObjectStreamSplitter()
                val buf = ByteArray(8 * 1024)
                while (true) {
                    val n = source.read(buf)
                    if (n < 0) break
                    for (objText in splitter.feed(buf, n)) {
                        val json = runCatching { JSONObject(objText) }.getOrNull() ?: continue
                        if (json.has("error")) {
                            return@coroutineScope TgkResult.Failure(
                                TgkError.Network(
                                    code = "YOUTUBE_CHAT_STREAM_ERROR",
                                    userMessage = json.optJSONObject("error")?.optString("message").orEmpty()
                                        .ifBlank { "YouTube chat stream error." },
                                ),
                            )
                        }
                        onPage(
                            ChatStreamPage(
                                messages = parseMessages(json, liveResourceId),
                                nextPageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() },
                            ),
                        )
                    }
                }
            }
            TgkResult.Success(Unit)
        } catch (e: IOException) {
            if (!currentCoroutineContext().isActive) throw kotlinx.coroutines.CancellationException("chat stream cancelled")
            TgkResult.Failure(
                TgkError.Network(code = "YOUTUBE_CHAT_STREAM_IO", userMessage = "Chat stream connection dropped."),
            )
        } finally {
            watcher.cancel()
        }
        }
    }

    private fun parseMessages(json: JSONObject, liveResourceId: String): List<UnifiedChatMessage> {
        val items = json.optJSONArray("items") ?: return emptyList()
        return buildList {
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

    override suspend fun moderateMessage(
        accessToken: String,
        liveResourceId: String,
        message: UnifiedChatMessage,
        action: ChatModerationAction,
    ): TgkResult<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || liveResourceId.isBlank()) {
            return@withContext TgkResult.Failure(
                TgkError.Authentication(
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
                    TgkError.Validation(
                        code = "YOUTUBE_HIDE_UNSUPPORTED",
                        userMessage = "YouTube Live Chat uses Delete, Timeout, or Ban instead of Hide Comment.",
                        field = "action",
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
                            httpStatus = response.code,
                        ),
                    )
                }
            }
        } catch (e: IOException) {
            TgkResult.Failure(
                TgkError.Network(
                    code = "YOUTUBE_MODERATION_IO",
                    userMessage = "Network failure while invoking YouTube Live Chat moderation.",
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
                            httpStatus = response.code,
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
                ),
            )
        }
    }
}
