package com.tgk.studio.integrations.facebook

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.interaction.ChatModerationAction
import com.tgk.studio.domain.interaction.ChatPlatformSource
import com.tgk.studio.domain.interaction.ChatPollPage
import com.tgk.studio.domain.interaction.LiveChatPlatformProvider
import com.tgk.studio.domain.interaction.UnifiedChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Official Meta Graph API Live Video Comments provider (`/{live-video-id}/comments`).
 *
 * Compliance & Honesty:
 * - Respects Meta App Review and Page permissions (`pages_read_engagement`, `pages_manage_engagement`).
 * - Never fabricates viewer comments or bypasses Page eligibility limits.
 */
@Singleton
class FacebookLiveChatProvider @Inject constructor(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = OFFICIAL_META_GRAPH_BASE_URL,
) : LiveChatPlatformProvider {

    override val platform: ChatPlatformSource = ChatPlatformSource.FACEBOOK_LIVE

    override suspend fun pollMessages(
        accessToken: String,
        liveResourceId: String,
        pageToken: String?,
    ): TgkResult<ChatPollPage> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || liveResourceId.isBlank()) {
            return@withContext TgkResult.Failure(
                TgkError.Authorization(
                    code = "FACEBOOK_CHAT_AUTH_REQUIRED",
                    userMessage = "Page access token with Meta App Review approval and active Live Video ID are required.",
                ),
            )
        }

        val urlBuilder = baseUrl.toHttpUrl().newBuilder()
            .addPathSegment(liveResourceId)
            .addPathSegment("comments")
            .addQueryParameter("fields", "id,message,created_time,from{id,name}")
            .addQueryParameter("order", "chronological")
            .addQueryParameter("limit", "50")
        if (!pageToken.isNullOrBlank()) {
            urlBuilder.addQueryParameter("after", pageToken)
        }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext TgkResult.Failure(
                        TgkError.Authorization(
                            code = "FACEBOOK_CHAT_HTTP_${response.code}",
                            userMessage = "Meta Graph Live Comments returned HTTP ${response.code}. Verify `pages_read_engagement` approval.",
                        ),
                    )
                }
                val json = JSONObject(raw.ifBlank { "{}" })
                val data = json.optJSONArray("data")
                val messages = buildList {
                    if (data != null) {
                        for (i in 0 until data.length()) {
                            val obj = data.optJSONObject(i) ?: continue
                            val id = obj.optString("id")
                            val text = obj.optString("message")
                            if (id.isBlank() || text.isBlank()) continue
                            val from = obj.optJSONObject("from")
                            val createdIso = obj.optString("created_time", Instant.now().toString())
                            val epochMs = runCatching { Instant.parse(createdIso).toEpochMilli() }
                                .getOrDefault(System.currentTimeMillis())
                            add(
                                UnifiedChatMessage(
                                    id = id,
                                    platform = ChatPlatformSource.FACEBOOK_LIVE,
                                    platformAccountId = liveResourceId,
                                    authorName = from?.optString("name", "Facebook Viewer") ?: "Facebook Viewer",
                                    authorChannelOrUserId = from?.optString("id", "") ?: "",
                                    text = text,
                                    publishedAtIso = createdIso,
                                    publishedAtEpochMs = epochMs,
                                ),
                            )
                        }
                    }
                }
                val nextCursor = json.optJSONObject("paging")
                    ?.optJSONObject("cursors")
                    ?.optString("after")
                    ?.takeIf { it.isNotBlank() }

                TgkResult.Success(
                    ChatPollPage(
                        messages = messages,
                        nextPageToken = nextCursor,
                        pollingIntervalMillis = 5_000L,
                    ),
                )
            }
        } catch (e: IOException) {
            TgkResult.Failure(
                TgkError.Network(
                    code = "FACEBOOK_CHAT_IO",
                    userMessage = "Network failure while reading Facebook Live comments.",
                    retryable = true,
                    cause = e,
                ),
            )
        }
    }

    override suspend fun moderateMessage(
        accessToken: String,
        liveResourceId: String,
        message: UnifiedChatMessage,
        action: ChatModerationAction,
    ): TgkResult<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) {
            return@withContext TgkResult.Failure(
                TgkError.Authorization(
                    code = "FACEBOOK_MODERATION_AUTH_REQUIRED",
                    userMessage = "Page token with `pages_manage_engagement` permission is required.",
                ),
            )
        }

        val request = when (action) {
            ChatModerationAction.HIDE_COMMENT -> {
                val url = baseUrl.toHttpUrl().newBuilder()
                    .addPathSegment(message.id)
                    .build()
                val form = FormBody.Builder()
                    .add("is_hidden", "true")
                    .build()
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .post(form)
                    .build()
            }

            ChatModerationAction.DELETE_MESSAGE -> {
                val url = baseUrl.toHttpUrl().newBuilder()
                    .addPathSegment(message.id)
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
                return@withContext TgkResult.Failure(
                    TgkError.UnsupportedDevice(
                        code = "FACEBOOK_MODERATION_UNSUPPORTED",
                        userMessage = "Meta Graph API supports Hide or Delete Comment on Page Live Videos; use Meta Business Suite for user bans.",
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
                        TgkError.Authorization(
                            code = "FACEBOOK_MODERATION_HTTP_${response.code}",
                            userMessage = "Facebook comment moderation returned HTTP ${response.code}. Verify `pages_manage_engagement`.",
                        ),
                    )
                }
            }
        } catch (e: IOException) {
            TgkResult.Failure(
                TgkError.Network(
                    code = "FACEBOOK_MODERATION_IO",
                    userMessage = "Network error while moderating Facebook Live comment.",
                    retryable = true,
                    cause = e,
                ),
            )
        }
    }
}
