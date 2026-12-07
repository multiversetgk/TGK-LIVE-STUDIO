package com.tgk.studio.integrations.facebook

import com.tgk.studio.core.logging.StreamKeyRedactor
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.platform.BroadcastCreateRequest
import com.tgk.studio.domain.platform.BroadcastLifecycleStatus
import com.tgk.studio.domain.platform.BroadcastMetadataUpdate
import com.tgk.studio.domain.platform.BroadcastPrivacy
import com.tgk.studio.domain.platform.StreamIngestHealth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class FacebookAuthorizedPage(
    val pageId: String,
    val name: String,
    val pageAccessToken: String,
    val tasks: Set<String>,
    val followersCount: Int?,
) {
    override fun toString(): String =
        "FacebookAuthorizedPage(pageId=$pageId, name=$name, pageAccessToken=[REDACTED], tasks=$tasks)"
}

data class FacebookRawLiveVideo(
    val liveVideoId: String,
    val title: String,
    val description: String,
    val secureStreamUrl: String?,
    val status: BroadcastLifecycleStatus,
    val streamHealth: StreamIngestHealth,
    val permalinkUrl: String?,
    val liveViews: Long?,
) {
    override fun toString(): String =
        "FacebookRawLiveVideo(liveVideoId=$liveVideoId, title=$title, secureStreamUrl=[REDACTED], status=$status)"
}

/**
 * Official Meta Graph API (v21.0) client for Facebook Live Pages.
 *
 * Security & Compliance:
 * - Communicates exclusively with official `https://graph.facebook.com/v21.0/`.
 * - Passes OAuth Bearer tokens via `Authorization` header (never query strings).
 * - Checks granted permissions & Page eligibility honestly without bypassing App Review.
 */
@Singleton
class MetaGraphApiClient @Inject constructor(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = OFFICIAL_META_GRAPH_BASE_URL,
) {

    suspend fun fetchGrantedPermissions(accessToken: String): TgkResult<Set<String>> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("me/permissions")
            .build()

        val json = when (val res = executeAuthorizedJson(Request.Builder().url(url).get(), accessToken)) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }
        val data = json.optJSONArray("data") ?: return TgkResult.Success(emptySet())
        val granted = buildSet {
            for (i in 0 until data.length()) {
                val entry = data.optJSONObject(i) ?: continue
                if (entry.optString("status").equals("granted", ignoreCase = true)) {
                    val perm = entry.optString("permission")
                    if (perm.isNotBlank()) add(perm)
                }
            }
        }
        return TgkResult.Success(granted)
    }

    suspend fun fetchAuthorizedPages(userAccessToken: String): TgkResult<List<FacebookAuthorizedPage>> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("me/accounts")
            .addQueryParameter("fields", "id,name,access_token,tasks,followers_count")
            .build()

        val json = when (val res = executeAuthorizedJson(Request.Builder().url(url).get(), userAccessToken)) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }
        val data = json.optJSONArray("data") ?: return TgkResult.Success(emptyList())
        val pages = buildList {
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val token = obj.optString("access_token")
                if (id.isBlank() || token.isBlank()) continue
                val tasksJson = obj.optJSONArray("tasks")
                val tasks = buildSet {
                    if (tasksJson != null) {
                        for (t in 0 until tasksJson.length()) {
                            add(tasksJson.getString(t))
                        }
                    }
                }
                val followers = if (obj.has("followers_count")) obj.optInt("followers_count") else null
                add(
                    FacebookAuthorizedPage(
                        pageId = id,
                        name = obj.optString("name", "Facebook Page"),
                        pageAccessToken = token,
                        tasks = tasks,
                        followersCount = followers,
                    ),
                )
            }
        }
        return TgkResult.Success(pages)
    }

    suspend fun createPageLiveVideo(
        pageAccessToken: String,
        pageId: String,
        request: BroadcastCreateRequest,
    ): TgkResult<FacebookRawLiveVideo> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegment(pageId)
            .addPathSegment("live_videos")
            .build()

        val form = FormBody.Builder()
            .add("status", "UNPUBLISHED")
            .add("title", request.title.trim())
            .add("description", request.description)
            .apply {
                if (request.privacy != BroadcastPrivacy.PUBLIC) {
                    add("privacy", """{"value":"SELF"}""")
                }
            }
            .build()

        val json = when (val res = executeAuthorizedJson(Request.Builder().url(url).post(form), pageAccessToken)) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }
        val id = json.optString("id")
        val secureUrl = json.optString("secure_stream_url").takeIf { it.isNotBlank() }
        if (id.isBlank() || secureUrl == null) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_MISSING_SECURE_STREAM_URL",
                    userMessage = "Meta Graph API did not return an encrypted RTMPS secure_stream_url.",
                    field = "secure_stream_url",
                ),
            )
        }
        if (!secureUrl.startsWith("rtmps://", ignoreCase = true)) {
            return TgkResult.Failure(
                TgkError.Security(
                    code = "FACEBOOK_NON_TLS_STREAM_URL",
                    userMessage = "Rejected non-TLS Facebook stream URL. RTMPS is required.",
                ),
            )
        }
        return TgkResult.Success(
            FacebookRawLiveVideo(
                liveVideoId = id,
                title = request.title.trim(),
                description = request.description,
                secureStreamUrl = secureUrl,
                status = BroadcastLifecycleStatus.READY,
                streamHealth = StreamIngestHealth.READY,
                permalinkUrl = json.optString("permalink_url").takeIf { it.isNotBlank() },
                liveViews = null,
            ),
        )
    }

    suspend fun getLiveVideoStatus(
        pageAccessToken: String,
        liveVideoId: String,
    ): TgkResult<FacebookRawLiveVideo> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegment(liveVideoId)
            .addQueryParameter("fields", "id,status,title,description,permalink_url,live_views")
            .build()

        val json = when (val res = executeAuthorizedJson(Request.Builder().url(url).get(), pageAccessToken)) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }
        val rawStatus = json.optString("status").uppercase()
        val lifecycle = when (rawStatus) {
            "LIVE" -> BroadcastLifecycleStatus.LIVE
            "UNPUBLISHED", "SCHEDULED_UNPUBLISHED" -> BroadcastLifecycleStatus.READY
            "VOD", "LIVE_STOPPED", "PROCESSING" -> BroadcastLifecycleStatus.COMPLETE
            else -> BroadcastLifecycleStatus.CREATED
        }
        val health = when (lifecycle) {
            BroadcastLifecycleStatus.LIVE -> StreamIngestHealth.ACTIVE
            BroadcastLifecycleStatus.READY -> StreamIngestHealth.READY
            else -> StreamIngestHealth.INACTIVE
        }
        return TgkResult.Success(
            FacebookRawLiveVideo(
                liveVideoId = json.optString("id", liveVideoId),
                title = json.optString("title"),
                description = json.optString("description"),
                secureStreamUrl = null,
                status = lifecycle,
                streamHealth = health,
                permalinkUrl = json.optString("permalink_url").takeIf { it.isNotBlank() },
                liveViews = if (json.has("live_views")) json.optLong("live_views") else null,
            ),
        )
    }

    suspend fun updateLiveVideo(
        pageAccessToken: String,
        liveVideoId: String,
        update: BroadcastMetadataUpdate? = null,
        transitionStatus: String? = null,
        endLiveVideo: Boolean = false,
    ): TgkResult<Unit> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegment(liveVideoId)
            .build()

        val formBuilder = FormBody.Builder()
        update?.title?.let { formBuilder.add("title", it.trim()) }
        update?.description?.let { formBuilder.add("description", it) }
        if (!transitionStatus.isNullOrBlank()) {
            formBuilder.add("status", transitionStatus)
        }
        if (endLiveVideo) {
            formBuilder.add("end_live_video", "true")
        }

        return when (val res = executeAuthorizedJson(Request.Builder().url(url).post(formBuilder.build()), pageAccessToken)) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> TgkResult.Success(Unit)
        }
    }

    suspend fun revokePermissions(accessToken: String): TgkResult<Unit> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("me/permissions")
            .build()
        return when (val res = executeAuthorizedJson(Request.Builder().url(url).delete(), accessToken)) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> TgkResult.Success(Unit)
        }
    }

    private suspend fun executeAuthorizedJson(
        requestBuilder: Request.Builder,
        accessToken: String,
    ): TgkResult<JSONObject> = withContext(Dispatchers.IO) {
        val request = requestBuilder
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext TgkResult.Failure(mapMetaGraphError(response.code, rawBody))
                }
                val parsed = runCatching { JSONObject(rawBody) }.getOrNull()
                    ?: return@withContext TgkResult.Failure(
                        TgkError.Unexpected(userMessage = "Malformed JSON response from Meta Graph API."),
                    )
                TgkResult.Success(parsed)
            }
        } catch (io: IOException) {
            TgkResult.Failure(
                TgkError.Network(
                    code = "FACEBOOK_GRAPH_IO_ERROR",
                    userMessage = "Network error communicating with Meta Graph API: ${StreamKeyRedactor.redact(io.message.orEmpty())}",
                ),
            )
        }
    }

    private fun mapMetaGraphError(httpStatus: Int, rawBody: String): TgkError {
        val root = runCatching { JSONObject(rawBody) }.getOrNull()
        val errObj = root?.optJSONObject("error")
        val fbCode = errObj?.optInt("code", -1) ?: -1
        val fbSubcode = errObj?.optInt("error_subcode", -1) ?: -1
        val message = StreamKeyRedactor.redact(errObj?.optString("message").orEmpty())

        return when {
            fbCode == 190 || httpStatus == 401 -> TgkError.Authentication(
                code = "FACEBOOK_TOKEN_EXPIRED_OR_REVOKED",
                userMessage = "Facebook Page authorization expired or was revoked (code 190). Please sign in again.",
                requiresReauth = true,
            )
            fbCode == 10 || fbCode == 200 -> TgkError.Authentication(
                code = "FACEBOOK_PERMISSION_OR_APP_REVIEW_REQUIRED",
                userMessage = message.ifBlank {
                    "Meta Graph API denied access. Ensure publish_video and Page permissions are granted and approved by Meta App Review."
                },
                requiresReauth = true,
            )
            fbSubcode == 2069032 || message.contains("100 followers", ignoreCase = true) ||
                message.contains("60 days", ignoreCase = true) -> TgkError.Validation(
                code = "FACEBOOK_PAGE_ELIGIBILITY_REQUIRED",
                userMessage = message.ifBlank {
                    "This Facebook Page does not currently meet Meta Live Video eligibility requirements (minimum Page age and follower threshold)."
                },
                field = "pageId",
            )
            fbCode in setOf(4, 17, 32, 613) || httpStatus == 429 -> TgkError.Network(
                code = "FACEBOOK_RATE_LIMITED",
                userMessage = "Meta Graph API rate limit reached. Retrying with backoff.",
                httpStatus = 429,
            )
            httpStatus in 500..599 -> TgkError.Network(
                code = "FACEBOOK_SERVER_ERROR",
                userMessage = "Meta Graph API temporary server error (HTTP $httpStatus).",
                httpStatus = httpStatus,
            )
            else -> TgkError.Validation(
                code = "FACEBOOK_GRAPH_ERR_$fbCode",
                userMessage = message.ifBlank { "Meta Graph API rejected request (HTTP $httpStatus)." },
                field = "facebook_graph",
            )
        }
    }

    companion object {
        const val OFFICIAL_META_GRAPH_BASE_URL = "https://graph.facebook.com/v21.0/"

        val REQUIRED_PAGE_PERMISSIONS: Set<String> = setOf(
            "pages_show_list",
            "pages_read_engagement",
            "publish_video",
        )

        const val MINIMUM_PAGE_FOLLOWERS_GUIDANCE = 100
    }
}
