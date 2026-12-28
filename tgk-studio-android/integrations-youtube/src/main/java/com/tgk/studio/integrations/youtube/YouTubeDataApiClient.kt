package com.tgk.studio.integrations.youtube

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
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import com.tgk.studio.domain.platform.PastBroadcast
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class YouTubeChannelProfile(
    val channelId: String,
    val title: String,
    val customUrl: String?,
    val longUploadsStatus: String?,
)

data class YouTubeRawBroadcast(
    val broadcastId: String,
    val title: String,
    val description: String,
    val privacy: BroadcastPrivacy,
    val lifecycleStatus: BroadcastLifecycleStatus,
    val boundStreamId: String?,
    val liveChatId: String?,
    val concurrentViewers: Long?,
)

data class YouTubeRawStream(
    val streamId: String,
    val ingestionAddress: String,
    val streamNameKey: String,
    val streamHealth: StreamIngestHealth,
    val healthIssues: List<String>,
) {
    override fun toString(): String =
        "YouTubeRawStream(streamId=$streamId, ingestionAddress=$ingestionAddress, " +
            "streamNameKey=[REDACTED], streamHealth=$streamHealth)"
}

/**
 * Official YouTube Data API v3 and YouTube Live Streaming API client.
 * Communicates exclusively with official Google API endpoints (`https://www.googleapis.com/youtube/v3`).
 */
@Singleton
class YouTubeDataApiClient @Inject constructor(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = OFFICIAL_YOUTUBE_API_BASE_URL,
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchAuthenticatedChannel(accessToken: String): TgkResult<YouTubeChannelProfile> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("channels")
            .addQueryParameter("part", "snippet,status")
            .addQueryParameter("mine", "true")
            .build()

        val json = when (val res = executeAuthorizedJson(Request.Builder().url(url).get(), accessToken)) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }
        val items = json.optJSONArray("items")
        if (items == null || items.length() == 0) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_NO_CHANNEL",
                    userMessage = "This Google account does not have an active YouTube channel.",
                    field = "accountId",
                ),
            )
        }
        val first = items.getJSONObject(0)
        val snippet = first.optJSONObject("snippet") ?: JSONObject()
        val status = first.optJSONObject("status") ?: JSONObject()
        return TgkResult.Success(
            YouTubeChannelProfile(
                channelId = first.getString("id"),
                title = snippet.optString("title", "YouTube Channel"),
                customUrl = snippet.optString("customUrl").takeIf { it.isNotBlank() },
                longUploadsStatus = status.optString("longUploadsStatus").takeIf { it.isNotBlank() },
            ),
        )
    }

    suspend fun createLiveBroadcast(
        accessToken: String,
        request: BroadcastCreateRequest,
    ): TgkResult<YouTubeRawBroadcast> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("liveBroadcasts")
            .addQueryParameter("part", "snippet,status,contentDetails")
            .build()

        val scheduledStart = request.scheduledStartTimeIso ?: Instant.now().toString()
        val body = JSONObject().apply {
            put(
                "snippet",
                JSONObject().apply {
                    put("title", request.title.trim())
                    put("description", request.description)
                    put("scheduledStartTime", scheduledStart)
                },
            )
            put(
                "status",
                JSONObject().apply {
                    put("privacyStatus", request.privacy.toYouTubePrivacy())
                    put("selfDeclaredMadeForKids", request.madeForKids)
                },
            )
            put(
                "contentDetails",
                JSONObject().apply {
                    put("enableDvr", request.enableDvr)
                    // YouTube allows "ultraLow" (~2-5s) only when DVR is disabled; with DVR on, use "low".
                    put(
                        "latencyPreference",
                        when {
                            request.lowLatency && !request.enableDvr -> "ultraLow"
                            request.lowLatency -> "low"
                            else -> "normal"
                        },
                    )
                    put("enableAutoStart", false)
                    put("enableAutoStop", false)
                    // No "test preview" step: the broadcast can go straight from ready to LIVE (faster, fewer failure points).
                    put("monitorStream", JSONObject().put("enableMonitorStream", false))
                },
            )
        }

        val req = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(jsonMediaType))
        return when (val res = executeAuthorizedJson(req, accessToken)) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> parseBroadcast(res.data)
        }
    }

    suspend fun createLiveStream(
        accessToken: String,
        title: String,
        resolutionLabel: String,
        frameRateLabel: String,
    ): TgkResult<YouTubeRawStream> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("liveStreams")
            .addQueryParameter("part", "snippet,cdn,contentDetails,status")
            .build()

        val normalizedRes = when (resolutionLabel.lowercase()) {
            "2160p", "4k" -> "2160p"
            "1440p" -> "1440p"
            "1080p" -> "1080p"
            "720p" -> "720p"
            else -> "variable"
        }
        val normalizedFps = when (frameRateLabel.lowercase()) {
            "60fps", "60" -> "60fps"
            "30fps", "30" -> "30fps"
            else -> "variable"
        }

        val body = JSONObject().apply {
            put("snippet", JSONObject().put("title", title.trim()))
            put(
                "cdn",
                JSONObject().apply {
                    put("ingestionType", "rtmp")
                    put("resolution", normalizedRes)
                    put("frameRate", normalizedFps)
                },
            )
            put("contentDetails", JSONObject().put("isReusable", false))
        }

        val req = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(jsonMediaType))
        return when (val res = executeAuthorizedJson(req, accessToken)) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> parseStream(res.data)
        }
    }

    suspend fun bindBroadcastToStream(
        accessToken: String,
        broadcastId: String,
        streamId: String,
    ): TgkResult<YouTubeRawBroadcast> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("liveBroadcasts/bind")
            .addQueryParameter("id", broadcastId)
            .addQueryParameter("streamId", streamId)
            .addQueryParameter("part", "id,snippet,contentDetails,status")
            .build()

        val req = Request.Builder()
            .url(url)
            .post("".toRequestBody(jsonMediaType))
        return when (val res = executeAuthorizedJson(req, accessToken)) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> parseBroadcast(res.data)
        }
    }

    /** Uploads a custom thumbnail (JPEG/PNG, max 2 MB) for a broadcast's video. */
    suspend fun setThumbnail(
        accessToken: String,
        videoId: String,
        bytes: ByteArray,
        mimeType: String,
    ): TgkResult<Unit> {
        val uploadBase = baseUrl.replace("/youtube/v3", "/upload/youtube/v3")
        val url = uploadBase.toHttpUrl().newBuilder()
            .addPathSegments("thumbnails/set")
            .addQueryParameter("videoId", videoId)
            .addQueryParameter("uploadType", "media")
            .build()
        val req = Request.Builder()
            .url(url)
            .post(bytes.toRequestBody(mimeType.toMediaType()))
        return when (val res = executeAuthorizedJson(req, accessToken)) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> TgkResult.Success(Unit)
        }
    }

    suspend fun updateBroadcastMetadata(
        accessToken: String,
        existing: YouTubeRawBroadcast,
        update: BroadcastMetadataUpdate,
    ): TgkResult<YouTubeRawBroadcast> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("liveBroadcasts")
            .addQueryParameter("part", "snippet,status")
            .build()

        val body = JSONObject().apply {
            put("id", existing.broadcastId)
            put(
                "snippet",
                JSONObject().apply {
                    put("title", (update.title ?: existing.title).trim())
                    put("description", update.description ?: existing.description)
                },
            )
            put(
                "status",
                JSONObject().apply {
                    put("privacyStatus", (update.privacy ?: existing.privacy).toYouTubePrivacy())
                },
            )
        }

        val req = Request.Builder()
            .url(url)
            .put(body.toString().toRequestBody(jsonMediaType))
        return when (val res = executeAuthorizedJson(req, accessToken)) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> parseBroadcast(res.data)
        }
    }

    /** The signed-in channel's finished broadcasts, newest first. */
    suspend fun listCompletedBroadcasts(
        accessToken: String,
        maxResults: Int,
    ): TgkResult<List<PastBroadcast>> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("liveBroadcasts")
            .addQueryParameter("part", "snippet,status")
            .addQueryParameter("mine", "true")
            .addQueryParameter("broadcastStatus", "completed")
            .addQueryParameter("maxResults", maxResults.coerceIn(1, 50).toString())
            .build()
        val json = when (val res = executeAuthorizedJson(Request.Builder().url(url).get(), accessToken)) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }
        val items = json.optJSONArray("items") ?: return TgkResult.Success(emptyList())
        val out = ArrayList<PastBroadcast>(items.length())
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isBlank()) continue
            val sn = o.optJSONObject("snippet") ?: continue
            val started = parseIsoMs(sn.optString("actualStartTime")) ?: parseIsoMs(sn.optString("scheduledStartTime"))
                ?: parseIsoMs(sn.optString("publishedAt")) ?: continue
            val thumbs = sn.optJSONObject("thumbnails")
            val thumb = listOf("medium", "high", "default")
                .firstNotNullOfOrNull { k -> thumbs?.optJSONObject(k)?.optString("url")?.takeIf { it.isNotBlank() } }
            out += PastBroadcast(
                broadcastId = id,
                platform = com.tgk.studio.domain.multioutput.DestinationPlatform.YOUTUBE,
                title = sn.optString("title"),
                startedAtEpochMs = started,
                endedAtEpochMs = parseIsoMs(sn.optString("actualEndTime")),
                thumbnailUrl = thumb,
                watchUrl = "https://www.youtube.com/watch?v=$id",
            )
        }
        return TgkResult.Success(out.sortedByDescending { it.startedAtEpochMs })
    }

    private fun parseIsoMs(value: String): Long? =
        value.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    suspend fun getBroadcast(
        accessToken: String,
        broadcastId: String,
    ): TgkResult<YouTubeRawBroadcast> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("liveBroadcasts")
            .addQueryParameter("part", "snippet,status,contentDetails,statistics")
            .addQueryParameter("id", broadcastId)
            .build()

        val json = when (val res = executeAuthorizedJson(Request.Builder().url(url).get(), accessToken)) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }
        val items = json.optJSONArray("items")
        if (items == null || items.length() == 0) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_BROADCAST_NOT_FOUND",
                    userMessage = "YouTube broadcast '$broadcastId' was not found.",
                    field = "broadcastId",
                ),
            )
        }
        return parseBroadcast(items.getJSONObject(0))
    }

    suspend fun getStream(
        accessToken: String,
        streamId: String,
    ): TgkResult<YouTubeRawStream> {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("liveStreams")
            .addQueryParameter("part", "cdn,status")
            .addQueryParameter("id", streamId)
            .build()

        val json = when (val res = executeAuthorizedJson(Request.Builder().url(url).get(), accessToken)) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }
        val items = json.optJSONArray("items")
        if (items == null || items.length() == 0) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_STREAM_NOT_FOUND",
                    userMessage = "YouTube liveStream '$streamId' was not found.",
                    field = "streamId",
                ),
            )
        }
        return parseStream(items.getJSONObject(0))
    }

    suspend fun transitionBroadcast(
        accessToken: String,
        broadcastId: String,
        targetStatus: BroadcastLifecycleStatus,
    ): TgkResult<YouTubeRawBroadcast> {
        val ytStatus = when (targetStatus) {
            BroadcastLifecycleStatus.TESTING -> "testing"
            BroadcastLifecycleStatus.LIVE -> "live"
            BroadcastLifecycleStatus.COMPLETE -> "complete"
            else -> return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_UNSUPPORTED_TRANSITION",
                    userMessage = "YouTube Live API only supports transitions to testing, live, or complete.",
                    field = "targetStatus",
                ),
            )
        }
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("liveBroadcasts/transition")
            .addQueryParameter("broadcastStatus", ytStatus)
            .addQueryParameter("id", broadcastId)
            .addQueryParameter("part", "id,snippet,contentDetails,status")
            .build()

        val req = Request.Builder()
            .url(url)
            .post("".toRequestBody(jsonMediaType))
        return when (val res = executeAuthorizedJson(req, accessToken)) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> parseBroadcast(res.data)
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
                    return@withContext TgkResult.Failure(mapYouTubeHttpError(response.code, rawBody))
                }
                val parsed = runCatching { JSONObject(rawBody) }.getOrNull()
                    ?: return@withContext TgkResult.Failure(
                        TgkError.Unexpected(userMessage = "Invalid JSON response from YouTube API."),
                    )
                TgkResult.Success(parsed)
            }
        } catch (io: IOException) {
            TgkResult.Failure(
                TgkError.Network(
                    code = "YOUTUBE_API_IO_ERROR",
                    userMessage = "Network error communicating with YouTube Data API: ${StreamKeyRedactor.redact(io.message.orEmpty())}",
                ),
            )
        }
    }

    private fun mapYouTubeHttpError(statusCode: Int, rawBody: String): TgkError {
        val root = runCatching { JSONObject(rawBody) }.getOrNull()
        val errorObj = root?.optJSONObject("error")
        val errorsArr = errorObj?.optJSONArray("errors")
        val firstReason = errorsArr?.optJSONObject(0)?.optString("reason").orEmpty()
        val safeMessage = StreamKeyRedactor.redact(errorObj?.optString("message").orEmpty())

        return when {
            statusCode == 401 -> TgkError.Authentication(
                code = "YOUTUBE_UNAUTHORIZED",
                userMessage = "YouTube access token expired or unauthorized.",
                requiresReauth = true,
            )
            firstReason == "liveStreamingNotEnabled" -> TgkError.Authentication(
                code = "YOUTUBE_LIVE_NOT_ENABLED",
                userMessage = "Live streaming is not enabled on this YouTube channel. Enable Live in YouTube Studio (24-hour verification may apply).",
                requiresReauth = false,
            )
            firstReason == "insufficientPermissions" || firstReason == "forbidden" -> TgkError.Authentication(
                code = "YOUTUBE_INSUFFICIENT_SCOPES",
                userMessage = "Missing required YouTube Live permissions. Re-authorize the channel.",
                requiresReauth = true,
            )
            firstReason == "quotaExceeded" || firstReason == "rateLimitExceeded" || statusCode == 429 -> TgkError.Network(
                code = "YOUTUBE_QUOTA_OR_RATE_LIMIT",
                userMessage = safeMessage.ifBlank { "YouTube API quota or rate limit reached." },
                httpStatus = if (statusCode == 429) 429 else 403,
            )
            statusCode in 500..599 -> TgkError.Network(
                code = "YOUTUBE_SERVER_ERROR",
                userMessage = "YouTube API temporary server error (HTTP $statusCode).",
                httpStatus = statusCode,
            )
            else -> TgkError.Validation(
                code = "YOUTUBE_API_${firstReason.uppercase().ifBlank { statusCode.toString() }}",
                userMessage = safeMessage.ifBlank { "YouTube API rejected request (HTTP $statusCode)." },
                field = "youtube_api",
            )
        }
    }

    private fun parseBroadcast(json: JSONObject): TgkResult<YouTubeRawBroadcast> {
        val id = json.optString("id")
        if (id.isBlank()) {
            return TgkResult.Failure(
                TgkError.Unexpected(userMessage = "YouTube liveBroadcast response missing id."),
            )
        }
        val snippet = json.optJSONObject("snippet") ?: JSONObject()
        val status = json.optJSONObject("status") ?: JSONObject()
        val contentDetails = json.optJSONObject("contentDetails") ?: JSONObject()
        val statistics = json.optJSONObject("statistics")

        val viewers = statistics?.optString("concurrentViewers")?.toLongOrNull()

        return TgkResult.Success(
            YouTubeRawBroadcast(
                broadcastId = id,
                title = snippet.optString("title"),
                description = snippet.optString("description"),
                privacy = parsePrivacy(status.optString("privacyStatus")),
                lifecycleStatus = parseLifecycleStatus(status.optString("lifeCycleStatus")),
                boundStreamId = contentDetails.optString("boundStreamId").takeIf { it.isNotBlank() },
                liveChatId = snippet.optString("liveChatId").takeIf { it.isNotBlank() },
                concurrentViewers = viewers,
            ),
        )
    }

    private fun parseStream(json: JSONObject): TgkResult<YouTubeRawStream> {
        val id = json.optString("id")
        val cdn = json.optJSONObject("cdn") ?: JSONObject()
        val ingestionInfo = cdn.optJSONObject("ingestionInfo") ?: JSONObject()
        val address = ingestionInfo.optString("rtmpsIngestionAddress")
            .ifBlank { ingestionInfo.optString("ingestionAddress") }
        val streamName = ingestionInfo.optString("streamName")

        if (id.isBlank() || address.isBlank() || streamName.isBlank()) {
            return TgkResult.Failure(
                TgkError.Unexpected(userMessage = "YouTube liveStream response missing ingestion target."),
            )
        }

        val statusObj = json.optJSONObject("status") ?: JSONObject()
        val healthObj = statusObj.optJSONObject("healthStatus") ?: JSONObject()
        val issuesArr = healthObj.optJSONArray("configurationIssues")
        val issues = buildList {
            if (issuesArr != null) {
                for (i in 0 until issuesArr.length()) {
                    val item = issuesArr.optJSONObject(i)
                    val desc = item?.optString("description").orEmpty()
                    if (desc.isNotBlank()) add(StreamKeyRedactor.redact(desc))
                }
            }
        }

        val health = when (statusObj.optString("streamStatus").lowercase()) {
            "active" -> when (healthObj.optString("status").lowercase()) {
                "bad", "revoked" -> StreamIngestHealth.DEGRADED
                else -> StreamIngestHealth.ACTIVE
            }
            "ready" -> StreamIngestHealth.READY
            "error" -> StreamIngestHealth.ERROR
            else -> StreamIngestHealth.INACTIVE
        }

        return TgkResult.Success(
            YouTubeRawStream(
                streamId = id,
                ingestionAddress = address,
                streamNameKey = streamName,
                streamHealth = health,
                healthIssues = issues,
            ),
        )
    }

    private fun BroadcastPrivacy.toYouTubePrivacy(): String = when (this) {
        BroadcastPrivacy.PUBLIC -> "public"
        BroadcastPrivacy.UNLISTED -> "unlisted"
        BroadcastPrivacy.PRIVATE -> "private"
    }

    private fun parsePrivacy(value: String): BroadcastPrivacy = when (value.lowercase()) {
        "public" -> BroadcastPrivacy.PUBLIC
        "private" -> BroadcastPrivacy.PRIVATE
        else -> BroadcastPrivacy.UNLISTED
    }

    private fun parseLifecycleStatus(value: String): BroadcastLifecycleStatus = when (value.lowercase()) {
        "created" -> BroadcastLifecycleStatus.CREATED
        "ready" -> BroadcastLifecycleStatus.READY
        "testing", "teststarting" -> BroadcastLifecycleStatus.TESTING
        "live", "livestarting" -> BroadcastLifecycleStatus.LIVE
        "complete" -> BroadcastLifecycleStatus.COMPLETE
        "revoked" -> BroadcastLifecycleStatus.REVOKED
        else -> BroadcastLifecycleStatus.ERROR
    }

    companion object {
        const val OFFICIAL_YOUTUBE_API_BASE_URL = "https://www.googleapis.com/youtube/v3/"
    }
}
