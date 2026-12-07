package com.example.data.youtube

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.security.EncryptedVault
import com.example.data.security.EncryptedVault.SecretKeyId
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

private const val TAG = "YouTubeService"

data class YouTubeChannelInfo(
    val channelId: String,
    val title: String,
    val avatarUrl: String?,
    val subscriberCount: Long,
    val videoCount: Long,
    val viewCount: Long
)

data class YouTubeVideoMetrics(
    val videoId: String,
    val title: String,
    val viewCount: Long,
    val likeCount: Long,
    val commentCount: Long,
    val privacyStatus: String
)

sealed interface YouTubeAuthOutcome {
    data class Authorized(val accessToken: String) : YouTubeAuthOutcome
    data class NeedsUserConsent(val pendingIntent: android.app.PendingIntent) : YouTubeAuthOutcome
    data class Failed(val message: String) : YouTubeAuthOutcome
}

class YouTubeService(
    private val context: Context,
    private val vault: EncryptedVault
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private val requiredScopes = listOf(
        Scope("https://www.googleapis.com/auth/youtube.upload"),
        Scope("https://www.googleapis.com/auth/youtube.readonly"),
        Scope("https://www.googleapis.com/auth/yt-analytics.readonly")
    )

    suspend fun requestYouTubeAuthorization(activity: Activity): YouTubeAuthOutcome {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(requiredScopes)
                .build()
            val result: AuthorizationResult = Identity.getAuthorizationClient(activity)
                .authorize(request)
                .await()
            if (result.hasResolution()) {
                val pending = result.pendingIntent
                if (pending != null) {
                    YouTubeAuthOutcome.NeedsUserConsent(pending)
                } else {
                    YouTubeAuthOutcome.Failed("Google OAuth consent intent was null.")
                }
            } else {
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    vault.saveSecret(SecretKeyId.YOUTUBE_ACCESS_TOKEN, token)
                    YouTubeAuthOutcome.Authorized(token)
                } else {
                    YouTubeAuthOutcome.Failed("No access token returned by Google AuthorizationClient.")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "YouTube OAuth request failed", e)
            YouTubeAuthOutcome.Failed(e.localizedMessage ?: "YouTube OAuth authorization failed.")
        }
    }

    fun handleAuthorizationActivityResult(data: Intent?): Result<String> {
        return try {
            val result = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                vault.saveSecret(SecretKeyId.YOUTUBE_ACCESS_TOKEN, token)
                Result.success(token)
            } else {
                Result.failure(IllegalStateException("Google OAuth did not return an access token."))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed handling OAuth result", e)
            Result.failure(e)
        }
    }

    fun getStoredAccessToken(): String? = vault.getSecret(SecretKeyId.YOUTUBE_ACCESS_TOKEN)

    suspend fun trySilentRefreshToken(): String? {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(requiredScopes)
                .build()
            val result: AuthorizationResult = Identity.getAuthorizationClient(context.applicationContext)
                .authorize(request)
                .await()
            if (!result.hasResolution() && !result.accessToken.isNullOrBlank()) {
                val fresh = result.accessToken!!
                vault.saveSecret(SecretKeyId.YOUTUBE_ACCESS_TOKEN, fresh)
                fresh
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Silent OAuth token refresh unavailable: ${e.message}")
            null
        }
    }

    fun disconnect() {
        vault.clearYouTubeCredentials()
    }

    suspend fun fetchConnectedChannel(accessToken: String? = getStoredAccessToken()): Result<YouTubeChannelInfo> =
        withContext(Dispatchers.IO) {
            var token = accessToken
            if (token.isNullOrBlank()) {
                token = trySilentRefreshToken()
            }
            if (token.isNullOrBlank()) {
                return@withContext Result.failure(IllegalStateException("YouTube account is not connected."))
            }
            try {
                suspend fun executeCall(authToken: String): Pair<Int, String> {
                    val req = Request.Builder()
                        .url("https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics&mine=true")
                        .addHeader("Authorization", "Bearer $authToken")
                        .get()
                        .build()
                    return httpClient.newCall(req).execute().use { resp ->
                        resp.code to resp.body?.string().orEmpty()
                    }
                }
                var (code, body) = executeCall(token)
                if (code == 401) {
                    val refreshed = trySilentRefreshToken()
                    if (!refreshed.isNullOrBlank()) {
                        val retry = executeCall(refreshed)
                        code = retry.first
                        body = retry.second
                    }
                }
                if (code !in 200..299) {
                    return@withContext Result.failure(
                        IllegalStateException("YouTube API HTTP $code: ${extractGoogleError(body)}")
                    )
                }
                    val items = JSONObject(body).optJSONArray("items")
                    if (items == null || items.length() == 0) {
                        return@withContext Result.failure(
                            IllegalStateException("No YouTube channel found on this Google account.")
                        )
                    }
                    val ch = items.getJSONObject(0)
                    val snippet = ch.getJSONObject("snippet")
                    val stats = ch.getJSONObject("statistics")
                    val avatar = snippet.optJSONObject("thumbnails")
                        ?.optJSONObject("default")
                        ?.optString("url")
                    Result.success(
                        YouTubeChannelInfo(
                            channelId = ch.getString("id"),
                            title = snippet.optString("title", "YouTube Channel"),
                            avatarUrl = avatar,
                            subscriberCount = stats.optString("subscriberCount", "0").toLongOrNull() ?: 0L,
                            videoCount = stats.optString("videoCount", "0").toLongOrNull() ?: 0L,
                            viewCount = stats.optString("viewCount", "0").toLongOrNull() ?: 0L
                        )
                    )
            } catch (e: Exception) {
                Log.e(TAG, "fetchConnectedChannel failed", e)
                Result.failure(e)
            }
        }

    suspend fun fetchVideosMetrics(
        videoIds: List<String>,
        accessToken: String? = getStoredAccessToken()
    ): Result<List<YouTubeVideoMetrics>> = withContext(Dispatchers.IO) {
        var token = accessToken
        if (token.isNullOrBlank()) {
            token = trySilentRefreshToken()
        }
        if (token.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("YouTube OAuth token missing."))
        }
        val cleanIds = videoIds.filter { it.isNotBlank() }.take(25)
        if (cleanIds.isEmpty()) return@withContext Result.success(emptyList())

        try {
            val joined = cleanIds.joinToString(",")
            fun executeMetricsCall(authToken: String): Pair<Int, String> {
                val req = Request.Builder()
                    .url("https://www.googleapis.com/youtube/v3/videos?part=snippet,statistics,status&id=$joined")
                    .addHeader("Authorization", "Bearer $authToken")
                    .get()
                    .build()
                return httpClient.newCall(req).execute().use { resp ->
                    resp.code to resp.body?.string().orEmpty()
                }
            }

            var (code, body) = executeMetricsCall(token)
            if (code == 401) {
                val refreshed = trySilentRefreshToken()
                if (!refreshed.isNullOrBlank()) {
                    val retry = executeMetricsCall(refreshed)
                    code = retry.first
                    body = retry.second
                }
            }
            if (code !in 200..299) {
                return@withContext Result.failure(
                    IllegalStateException("YouTube Metrics HTTP $code: ${extractGoogleError(body)}")
                )
            }
            val items = JSONObject(body).optJSONArray("items") ?: JSONArray()
            val metrics = (0 until items.length()).map { i ->
                val item = items.getJSONObject(i)
                val snippet = item.optJSONObject("snippet")
                val stats = item.optJSONObject("statistics")
                val status = item.optJSONObject("status")
                YouTubeVideoMetrics(
                    videoId = item.getString("id"),
                    title = snippet?.optString("title", "") ?: "",
                    viewCount = stats?.optString("viewCount", "0")?.toLongOrNull() ?: 0L,
                    likeCount = stats?.optString("likeCount", "0")?.toLongOrNull() ?: 0L,
                    commentCount = stats?.optString("commentCount", "0")?.toLongOrNull() ?: 0L,
                    privacyStatus = status?.optString("privacyStatus", "private") ?: "private"
                )
            }
            Result.success(metrics)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadVideoResumable(
        videoFile: File,
        title: String,
        description: String,
        tags: List<String>,
        privacyStatus: String,
        thumbnailFile: File?,
        onProgress: suspend (Int) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        var token = getStoredAccessToken() ?: trySilentRefreshToken()
            ?: return@withContext Result.failure(IllegalStateException("YouTube is not connected. Connect your channel in Settings first."))
        if (!videoFile.exists() || videoFile.length() < 1024) {
            return@withContext Result.failure(IllegalStateException("Rendered MP4 file does not exist or is invalid."))
        }

        try {
            onProgress(10)
            val metadataJson = JSONObject().apply {
                put("snippet", JSONObject().apply {
                    put("title", title.take(100))
                    put("description", description.take(4900))
                    put("tags", JSONArray(tags.take(20)))
                    put("categoryId", "28") // Science & Technology default
                })
                put("status", JSONObject().apply {
                    put("privacyStatus", privacyStatus.ifBlank { "private" })
                    put("selfDeclaredMadeForKids", false)
                })
            }

            // 1. Initiate Resumable Upload Session (auto-refresh token once on 401)
            suspend fun initiateSession(authToken: String): Triple<Int, String?, String> {
                val initReq = Request.Builder()
                    .url("https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
                    .addHeader("Authorization", "Bearer $authToken")
                    .addHeader("X-Upload-Content-Length", videoFile.length().toString())
                    .addHeader("X-Upload-Content-Type", "video/mp4")
                    .post(metadataJson.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                    .build()
                return httpClient.newCall(initReq).execute().use { resp ->
                    Triple(resp.code, resp.header("Location"), resp.body?.string().orEmpty())
                }
            }

            var (initCode, initLoc, initBody) = initiateSession(token)
            if (initCode == 401) {
                val refreshed = trySilentRefreshToken()
                if (!refreshed.isNullOrBlank()) {
                    token = refreshed
                    val retry = initiateSession(token)
                    initCode = retry.first
                    initLoc = retry.second
                    initBody = retry.third
                }
            }
            if (initCode !in 200..299) {
                val err = extractGoogleError(initBody)
                return@withContext Result.failure(
                    IllegalStateException("YouTube upload init HTTP $initCode: $err")
                )
            }
            val uploadUrl: String = initLoc
                ?: return@withContext Result.failure(IllegalStateException("YouTube resumable upload URL missing."))

            onProgress(40)
            // 2. Upload MP4 payload
            val putReq = Request.Builder()
                .url(uploadUrl)
                .addHeader("Authorization", "Bearer $token")
                .put(videoFile.asRequestBody("video/mp4".toMediaType()))
                .build()

            val uploadedVideoId: String = httpClient.newCall(putReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("YouTube video upload HTTP ${resp.code}: ${extractGoogleError(body)}")
                    )
                }
                JSONObject(body).getString("id")
            }

            onProgress(85)
            // 3. Upload custom thumbnail if available
            if (thumbnailFile != null && thumbnailFile.exists()) {
                val thumbReq = Request.Builder()
                    .url("https://www.googleapis.com/upload/youtube/v3/thumbnails/set?videoId=$uploadedVideoId")
                    .addHeader("Authorization", "Bearer $token")
                    .post(thumbnailFile.asRequestBody("image/png".toMediaType()))
                    .build()
                httpClient.newCall(thumbReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(TAG, "Thumbnail upload warning HTTP ${resp.code} (channel may need phone verification for custom thumbnails)")
                    }
                }
            }

            onProgress(100)
            Result.success(uploadedVideoId)
        } catch (e: Exception) {
            Log.e(TAG, "YouTube upload failed", e)
            Result.failure(e)
        }
    }

    private fun extractGoogleError(raw: String): String {
        return try {
            val err = JSONObject(raw).optJSONObject("error")
            err?.optString("message") ?: raw.take(200)
        } catch (_: Exception) {
            raw.take(200)
        }
    }
}
