package com.example.data.media

import android.content.Context
import android.util.Log
import com.example.data.model.StockAsset
import com.example.data.security.EncryptedVault
import com.example.data.security.EncryptedVault.SecretKeyId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "StockMediaService"

data class StockTestResult(
    val provider: String,
    val connected: Boolean,
    val message: String,
    val maskedKey: String
)

class StockMediaService(
    private val context: Context,
    private val vault: EncryptedVault
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val usedPrefs = context.applicationContext.getSharedPreferences(
        "hassan_ai_used_stock_assets",
        Context.MODE_PRIVATE
    )

    suspend fun testPexelsConnection(): StockTestResult = withContext(Dispatchers.IO) {
        val key = vault.getSecret(SecretKeyId.PEXELS_API_KEY)
        if (key.isNullOrBlank()) {
            return@withContext StockTestResult("Pexels", false, "Pexels API key not configured", "")
        }
        try {
            val req = Request.Builder()
                .url("https://api.pexels.com/v1/search?query=technology&per_page=1&orientation=portrait")
                .addHeader("Authorization", key)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val remaining = resp.header("X-Ratelimit-Remaining") ?: "active"
                    StockTestResult(
                        "Pexels",
                        true,
                        "Connected (Quota remaining: $remaining)",
                        EncryptedVault.maskSecret(key)
                    )
                } else {
                    StockTestResult(
                        "Pexels",
                        false,
                        "Pexels HTTP ${resp.code}: ${resp.message}",
                        EncryptedVault.maskSecret(key)
                    )
                }
            }
        } catch (e: Exception) {
            StockTestResult("Pexels", false, e.localizedMessage ?: "Network error", EncryptedVault.maskSecret(key))
        }
    }

    suspend fun testPixabayConnection(): StockTestResult = withContext(Dispatchers.IO) {
        val key = vault.getSecret(SecretKeyId.PIXABAY_API_KEY)
        if (key.isNullOrBlank()) {
            return@withContext StockTestResult("Pixabay", false, "Pixabay API key not configured", "")
        }
        try {
            val encodedKey = URLEncoder.encode(key, "UTF-8")
            val req = Request.Builder()
                .url("https://pixabay.com/api/?key=$encodedKey&q=technology&per_page=3&orientation=vertical")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val remaining = resp.header("X-RateLimit-Remaining") ?: "active"
                    StockTestResult(
                        "Pixabay",
                        true,
                        "Connected (Rate limit remaining: $remaining)",
                        EncryptedVault.maskSecret(key)
                    )
                } else {
                    StockTestResult(
                        "Pixabay",
                        false,
                        "Pixabay HTTP ${resp.code}: ${resp.message}",
                        EncryptedVault.maskSecret(key)
                    )
                }
            }
        } catch (e: Exception) {
            StockTestResult("Pixabay", false, e.localizedMessage ?: "Network error", EncryptedVault.maskSecret(key))
        }
    }

    suspend fun searchPortraitAsset(query: String): StockAsset? = withContext(Dispatchers.IO) {
        val usedIds = usedPrefs.getStringSet("used_ids", emptySet()) ?: emptySet()

        // 1. Try Pexels Portrait Photos first if key is configured
        val pexelsKey = vault.getSecret(SecretKeyId.PEXELS_API_KEY)
        if (!pexelsKey.isNullOrBlank()) {
            val fromPexels = searchPexels(query, pexelsKey, usedIds)
            if (fromPexels != null) {
                markAssetUsed(fromPexels.id)
                return@withContext fromPexels
            }
        }

        // 2. Try Pixabay Vertical Photos if key is configured
        val pixabayKey = vault.getSecret(SecretKeyId.PIXABAY_API_KEY)
        if (!pixabayKey.isNullOrBlank()) {
            val fromPixabay = searchPixabay(query, pixabayKey, usedIds)
            if (fromPixabay != null) {
                markAssetUsed(fromPixabay.id)
                return@withContext fromPixabay
            }
        }
        null
    }

    suspend fun downloadAssetToFile(asset: StockAsset, destFile: File): Boolean = withContext(Dispatchers.IO) {
        try {
            destFile.parentFile?.mkdirs()
            val req = Request.Builder().url(asset.downloadUrl).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext false
                val bytes = resp.body?.bytes() ?: return@withContext false
                destFile.writeBytes(bytes)
                true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed downloading stock asset ${asset.id}", e)
            false
        }
    }

    private fun searchPexels(query: String, apiKey: String, usedIds: Set<String>): StockAsset? {
        return try {
            val q = URLEncoder.encode(query.ifBlank { "abstract technology" }, "UTF-8")
            val req = Request.Builder()
                .url("https://api.pexels.com/v1/search?query=$q&orientation=portrait&per_page=8")
                .addHeader("Authorization", apiKey)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val photos = JSONObject(resp.body?.string().orEmpty()).optJSONArray("photos") ?: return null
                val candidates = (0 until photos.length()).map { photos.getJSONObject(it) }
                val picked = candidates.firstOrNull { "pexels_${it.optLong("id")}" !in usedIds }
                    ?: candidates.firstOrNull()
                    ?: return null
                val id = "pexels_${picked.optLong("id")}"
                val src = picked.getJSONObject("src")
                val url = src.optString("portrait").ifBlank { src.optString("large2x") }
                StockAsset(
                    id = id,
                    provider = "Pexels",
                    mediaType = "image",
                    previewUrl = src.optString("medium", url),
                    downloadUrl = url,
                    width = picked.optInt("width", 1080),
                    height = picked.optInt("height", 1920),
                    author = picked.optString("photographer", "Pexels Contributor"),
                    licenseNote = "Pexels Free License (Photo #${picked.optLong("id")})"
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Pexels search failed for '$query'", e)
            null
        }
    }

    private fun searchPixabay(query: String, apiKey: String, usedIds: Set<String>): StockAsset? {
        return try {
            val q = URLEncoder.encode(query.ifBlank { "technology" }, "UTF-8")
            val k = URLEncoder.encode(apiKey, "UTF-8")
            val req = Request.Builder()
                .url("https://pixabay.com/api/?key=$k&q=$q&orientation=vertical&image_type=photo&safesearch=true&per_page=8")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val hits = JSONObject(resp.body?.string().orEmpty()).optJSONArray("hits") ?: return null
                val candidates = (0 until hits.length()).map { hits.getJSONObject(it) }
                val picked = candidates.firstOrNull { "pixabay_${it.optLong("id")}" !in usedIds }
                    ?: candidates.firstOrNull()
                    ?: return null
                val id = "pixabay_${picked.optLong("id")}"
                val largeUrl = picked.optString("largeImageURL")
                StockAsset(
                    id = id,
                    provider = "Pixabay",
                    mediaType = "image",
                    previewUrl = picked.optString("webformatURL", largeUrl),
                    downloadUrl = largeUrl,
                    width = picked.optInt("imageWidth", 1080),
                    height = picked.optInt("imageHeight", 1920),
                    author = picked.optString("user", "Pixabay Contributor"),
                    licenseNote = "Pixabay Content License (ID #${picked.optLong("id")})"
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Pixabay search failed for '$query'", e)
            null
        }
    }

    private fun markAssetUsed(assetId: String) {
        val current = usedPrefs.getStringSet("used_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
        if (current.size > 300) current.clear()
        current.add(assetId)
        usedPrefs.edit().putStringSet("used_ids", current).apply()
    }
}
