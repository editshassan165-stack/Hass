package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.AiProviderType
import com.example.data.model.ProviderConnectionStatus
import com.example.data.model.SceneItem
import com.example.data.model.ScriptGenerationResult
import com.example.data.model.StudioLanguage
import com.example.data.security.EncryptedVault
import com.example.data.security.EncryptedVault.SecretKeyId
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "AiProviderService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

class AiProviderService(private val vault: EncryptedVault) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val scriptSchema = Schema.obj(
        properties = mapOf(
            "topic" to Schema.string(description = "Refined engaging Shorts topic"),
            "hook" to Schema.string(description = "Punchy 2-second opening hook"),
            "scriptText" to Schema.string(description = "Formatted script with scene cues"),
            "voiceoverText" to Schema.string(description = "Clean spoken narration text without stage directions"),
            "title" to Schema.string(description = "SEO-friendly YouTube Shorts title under 90 chars"),
            "description" to Schema.string(description = "SEO YouTube description with call to action"),
            "tags" to Schema.array(items = Schema.string(), description = "8 to 15 YouTube SEO tags"),
            "hashtags" to Schema.array(items = Schema.string(), description = "3 to 6 hashtags starting with #"),
            "thumbnailConcept" to Schema.string(description = "Detailed visual art direction for thumbnail"),
            "thumbnailHeadline" to Schema.string(description = "Short 2-4 word bold text overlay for thumbnail"),
            "scenes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "sceneIndex" to Schema.integer(description = "1-based scene number"),
                        "durationSeconds" to Schema.integer(description = "Scene length in seconds (4-10)"),
                        "visualQuery" to Schema.string(description = "2-4 word stock video/photo search query in English"),
                        "narration" to Schema.string(description = "Spoken sentence(s) for this scene"),
                        "subtitleText" to Schema.string(description = "Short 4-8 word subtitle chunk")
                    )
                ),
                description = "4 to 8 sequential vertical video scenes"
            )
        )
    )

    private fun scriptGenConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = scriptSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val geminiPrimaryScriptModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = scriptGenConfig(ThinkingLevel.LOW)
        )
    }

    private val geminiFallbackScriptModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = scriptGenConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val geminiPingModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = 64
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val geminiImageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(AspectRatio.PORTRAIT_9x16)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )
    }

    suspend fun testConnection(provider: AiProviderType): ProviderConnectionStatus {
        val start = System.currentTimeMillis()
        return when (provider) {
            AiProviderType.GEMINI -> testGemini(start)
            AiProviderType.GROQ -> testGroq(start)
            AiProviderType.OPENROUTER -> testOpenRouter(start)
            AiProviderType.NONE -> ProviderConnectionStatus(
                provider = AiProviderType.NONE,
                connected = false,
                statusMessage = "No backup provider selected"
            )
        }
    }

    private suspend fun testGemini(startMs: Long): ProviderConnectionStatus {
        return try {
            val reply = withTimeout(20_000L) {
                geminiPingModel.generateContent("Respond with exactly: ONLINE").text.orEmpty()
            }
            val elapsed = System.currentTimeMillis() - startMs
            if (reply.isNotBlank()) {
                ProviderConnectionStatus(
                    provider = AiProviderType.GEMINI,
                    connected = true,
                    statusMessage = "Connected via Firebase AI Logic + App Check",
                    quotaInfo = "Free Tier • gemini-4-hydrogen + 3.5-flash-lite failover",
                    latencyMs = elapsed
                )
            } else {
                ProviderConnectionStatus(
                    provider = AiProviderType.GEMINI,
                    connected = false,
                    statusMessage = "Gemini returned an empty ping response",
                    latencyMs = elapsed
                )
            }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                ProviderConnectionStatus(
                    provider = AiProviderType.GEMINI,
                    connected = false,
                    statusMessage = "Timed out after 20s"
                )
            } else throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini connection test failed", e)
            ProviderConnectionStatus(
                provider = AiProviderType.GEMINI,
                connected = false,
                statusMessage = e.localizedMessage ?: "Firebase AI Logic connection failed"
            )
        }
    }

    private suspend fun testGroq(startMs: Long): ProviderConnectionStatus = withContext(Dispatchers.IO) {
        val key = vault.getSecret(SecretKeyId.GROQ_API_KEY)
        if (key.isNullOrBlank()) {
            return@withContext ProviderConnectionStatus(
                provider = AiProviderType.GROQ,
                connected = false,
                statusMessage = "Groq API key not configured",
                quotaInfo = "Free tier: ~30 RPM / 14,400 RPD (requires key)"
            )
        }
        try {
            val req = Request.Builder()
                .url("https://api.groq.com/openai/v1/models")
                .addHeader("Authorization", "Bearer $key")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - startMs
                val remReq = resp.header("x-ratelimit-remaining-requests")
                val remTok = resp.header("x-ratelimit-remaining-tokens")
                val quotaText = if (remReq != null || remTok != null) {
                    "Remaining: ${remReq ?: "?"} req • ${remTok ?: "?"} tokens"
                } else {
                    "Free tier active (llama-3.3-70b-versatile)"
                }
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val count = JSONObject(body).optJSONArray("data")?.length() ?: 0
                    ProviderConnectionStatus(
                        provider = AiProviderType.GROQ,
                        connected = true,
                        statusMessage = "Connected ($count Groq models available)",
                        quotaInfo = quotaText,
                        latencyMs = elapsed,
                        maskedKey = EncryptedVault.maskSecret(key)
                    )
                } else {
                    ProviderConnectionStatus(
                        provider = AiProviderType.GROQ,
                        connected = false,
                        statusMessage = "Groq HTTP ${resp.code}: ${resp.message}",
                        quotaInfo = quotaText,
                        latencyMs = elapsed,
                        maskedKey = EncryptedVault.maskSecret(key)
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Groq connection test failed", e)
            ProviderConnectionStatus(
                provider = AiProviderType.GROQ,
                connected = false,
                statusMessage = e.localizedMessage ?: "Network error contacting Groq",
                maskedKey = EncryptedVault.maskSecret(key)
            )
        }
    }

    private suspend fun testOpenRouter(startMs: Long): ProviderConnectionStatus = withContext(Dispatchers.IO) {
        val key = vault.getSecret(SecretKeyId.OPENROUTER_API_KEY)
        if (key.isNullOrBlank()) {
            return@withContext ProviderConnectionStatus(
                provider = AiProviderType.OPENROUTER,
                connected = false,
                statusMessage = "OpenRouter API key not configured",
                quotaInfo = "Free :free models only (never switches to paid)"
            )
        }
        try {
            val req = Request.Builder()
                .url("https://openrouter.ai/api/v1/auth/key")
                .addHeader("Authorization", "Bearer $key")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - startMs
                if (resp.isSuccessful) {
                    val data = JSONObject(resp.body?.string().orEmpty()).optJSONObject("data")
                    val limitRemaining = data?.opt("limit_remaining")?.toString() ?: "Free tier"
                    val isFreeTier = data?.optBoolean("is_free_tier", true) ?: true
                    ProviderConnectionStatus(
                        provider = AiProviderType.OPENROUTER,
                        connected = true,
                        statusMessage = "Connected (Free-model guardrail active)",
                        quotaInfo = "Free tier=$isFreeTier • Remaining=$limitRemaining",
                        latencyMs = elapsed,
                        maskedKey = EncryptedVault.maskSecret(key)
                    )
                } else {
                    ProviderConnectionStatus(
                        provider = AiProviderType.OPENROUTER,
                        connected = false,
                        statusMessage = "OpenRouter HTTP ${resp.code}: ${resp.message}",
                        maskedKey = EncryptedVault.maskSecret(key)
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "OpenRouter connection test failed", e)
            ProviderConnectionStatus(
                provider = AiProviderType.OPENROUTER,
                connected = false,
                statusMessage = e.localizedMessage ?: "Network error contacting OpenRouter",
                maskedKey = EncryptedVault.maskSecret(key)
            )
        }
    }

    suspend fun discoverFreshTopic(
        niche: String,
        language: StudioLanguage,
        avoidTopics: List<String>,
        primary: AiProviderType,
        backup: AiProviderType
    ): Result<String> {
        val avoidBlock = if (avoidTopics.isEmpty()) "None yet." else avoidTopics.take(25).joinToString("; ")
        val prompt = """
            Suggest 1 fresh, high-retention YouTube Shorts topic for the "$niche" niche in ${language.displayName}.
            Rules:
            - Must be factually grounded, intriguing, and non-clickbait.
            - Must NOT overlap with these previous topics: $avoidBlock
            - Respond with ONLY the short topic title (max 12 words), no quotes or numbering.
        """.trimIndent()

        return try {
            val text = generateSimpleTextWithFailover(prompt, primary, backup)
            Result.success(text.trim().removeSurrounding("\"").take(140))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateVideoScript(
        niche: String,
        language: StudioLanguage,
        durationSec: Int,
        style: String,
        audience: String,
        tone: String,
        topic: String,
        avoidTopics: List<String>,
        primary: AiProviderType,
        backup: AiProviderType,
        onProviderSwitchNotice: (String) -> Unit = {}
    ): Result<ScriptGenerationResult> {
        val sceneCount = (durationSec / 7).coerceIn(4, 8)
        val avoidSummary = avoidTopics.take(15).joinToString(" | ").ifBlank { "none" }
        val prompt = buildScriptPrompt(
            niche = niche,
            language = language,
            durationSec = durationSec,
            sceneCount = sceneCount,
            style = style,
            audience = audience,
            tone = tone,
            topic = topic,
            avoidSummary = avoidSummary
        )

        val providers = buildList {
            add(primary)
            if (backup != AiProviderType.NONE && backup != primary) add(backup)
        }

        var lastError: Exception? = null
        for ((index, provider) in providers.withIndex()) {
            try {
                if (index > 0) {
                    onProviderSwitchNotice("Primary AI failed; automatically switching to backup: ${provider.displayName}")
                }
                val result = when (provider) {
                    AiProviderType.GEMINI -> generateScriptWithGemini(prompt)
                    AiProviderType.GROQ -> generateScriptWithGroq(prompt)
                    AiProviderType.OPENROUTER -> generateScriptWithOpenRouter(prompt)
                    AiProviderType.NONE -> throw IllegalStateException("No AI provider configured.")
                }
                return Result.success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Provider ${provider.name} script generation failed: ${e.message}", e)
                lastError = e
            }
        }
        return Result.failure(lastError ?: IllegalStateException("All configured AI providers failed."))
    }

    suspend fun generateThumbnailImage(conceptPrompt: String): Result<Bitmap> {
        return try {
            val bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
                val prompt = "High-contrast eye-catching YouTube Shorts vertical thumbnail background art, ultra sharp lighting, no text or watermarks: $conceptPrompt"
                val response = geminiImageModel.generateContent(prompt)
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }
            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("Gemini image model returned no image bytes."))
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Thumbnail image generation timed out after 60s."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Thumbnail image generation failed", e)
            Result.failure(e)
        }
    }

    private suspend fun generateSimpleTextWithFailover(
        prompt: String,
        primary: AiProviderType,
        backup: AiProviderType
    ): String {
        val order = buildList {
            add(primary)
            if (backup != AiProviderType.NONE && backup != primary) add(backup)
        }
        var lastError: Exception? = null
        for (provider in order) {
            try {
                return when (provider) {
                    AiProviderType.GEMINI -> runGeminiWithFallback(geminiPingModel, geminiPingModel) { model ->
                        model.generateContent(prompt).text.orEmpty()
                    }
                    AiProviderType.GROQ -> callOpenAiCompatibleChat(
                        url = "https://api.groq.com/openai/v1/chat/completions",
                        apiKey = vault.getSecret(SecretKeyId.GROQ_API_KEY)
                            ?: throw IllegalStateException("Groq API key missing"),
                        model = "llama-3.3-70b-versatile",
                        prompt = prompt,
                        jsonMode = false
                    )
                    AiProviderType.OPENROUTER -> callOpenAiCompatibleChat(
                        url = "https://openrouter.ai/api/v1/chat/completions",
                        apiKey = vault.getSecret(SecretKeyId.OPENROUTER_API_KEY)
                            ?: throw IllegalStateException("OpenRouter API key missing"),
                        model = "meta-llama/llama-3.3-70b-instruct:free",
                        prompt = prompt,
                        jsonMode = false
                    )
                    AiProviderType.NONE -> throw IllegalStateException("No provider")
                }.also { if (it.isBlank()) throw IllegalStateException("Empty AI response") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("All AI providers failed")
    }

    private suspend fun generateScriptWithGemini(prompt: String): ScriptGenerationResult {
        return runGeminiWithFallback(geminiPrimaryScriptModel, geminiFallbackScriptModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            val jsonText = buffer.toString()
            if (jsonText.isBlank()) throw IllegalStateException("Gemini returned empty script JSON.")
            parseScriptJson(jsonText, AiProviderType.GEMINI.name)
        }
    }

    private suspend fun generateScriptWithGroq(prompt: String): ScriptGenerationResult {
        val key = vault.getSecret(SecretKeyId.GROQ_API_KEY)
            ?: throw IllegalStateException("Groq API key not configured in Settings.")
        val raw = callOpenAiCompatibleChat(
            url = "https://api.groq.com/openai/v1/chat/completions",
            apiKey = key,
            model = "llama-3.3-70b-versatile",
            prompt = "$prompt\nReturn ONLY raw valid JSON matching the exact schema keys.",
            jsonMode = true
        )
        return parseScriptJson(raw, AiProviderType.GROQ.name)
    }

    private suspend fun generateScriptWithOpenRouter(prompt: String): ScriptGenerationResult {
        val key = vault.getSecret(SecretKeyId.OPENROUTER_API_KEY)
            ?: throw IllegalStateException("OpenRouter API key not configured in Settings.")
        // Strictly use :free model identifier; never silently switch to a paid model
        val raw = callOpenAiCompatibleChat(
            url = "https://openrouter.ai/api/v1/chat/completions",
            apiKey = key,
            model = "meta-llama/llama-3.3-70b-instruct:free",
            prompt = "$prompt\nReturn ONLY raw valid JSON matching the exact schema keys.",
            jsonMode = true
        )
        return parseScriptJson(raw, AiProviderType.OPENROUTER.name)
    }

    private suspend fun callOpenAiCompatibleChat(
        url: String,
        apiKey: String,
        model: String,
        prompt: String,
        jsonMode: Boolean
    ): String = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("model", model)
            put("temperature", 0.7)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", "You are Hassan AI, an expert YouTube Shorts producer. Be accurate, engaging, original, and avoid unsupported claims.")
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    })
                }
            )
            if (jsonMode) {
                put("response_format", JSONObject().apply { put("type", "json_object") })
            }
        }
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: ${bodyStr.take(240)}")
            }
            val root = JSONObject(bodyStr)
            root.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        }
    }

    private suspend fun <T> runGeminiWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Gemini primary model timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Gemini primary hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    internal fun parseScriptJson(rawJson: String, providerUsed: String): ScriptGenerationResult {
        val stripped = rawJson.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val firstBrace = stripped.indexOf('{')
        val lastBrace = stripped.lastIndexOf('}')
        val trimmed = if (firstBrace >= 0 && lastBrace > firstBrace) {
            stripped.substring(firstBrace, lastBrace + 1)
        } else {
            stripped
        }
        val obj = JSONObject(trimmed)
        val scenesArr = obj.optJSONArray("scenes") ?: JSONArray()
        val scenes = (0 until scenesArr.length()).map { idx ->
            val s = scenesArr.getJSONObject(idx)
            SceneItem(
                sceneIndex = s.optInt("sceneIndex", idx + 1),
                durationSeconds = s.optInt("durationSeconds", 6).coerceIn(3, 15),
                visualQuery = s.optString("visualQuery", "futuristic technology"),
                narration = s.optString("narration", ""),
                subtitleText = s.optString("subtitleText", "")
            )
        }
        val tagsArr = obj.optJSONArray("tags") ?: JSONArray()
        val tags = (0 until tagsArr.length()).mapNotNull { tagsArr.optString(it).takeIf { t -> t.isNotBlank() } }
        val hashArr = obj.optJSONArray("hashtags") ?: JSONArray()
        val hashtags = (0 until hashArr.length()).mapNotNull {
            hashArr.optString(it).takeIf { h -> h.isNotBlank() }?.let { h -> if (h.startsWith("#")) h else "#$h" }
        }

        return ScriptGenerationResult(
            topic = obj.optString("topic", "Generated Short"),
            hook = obj.optString("hook", ""),
            scriptText = obj.optString("scriptText", ""),
            voiceoverText = obj.optString("voiceoverText", obj.optString("scriptText", "")),
            scenes = scenes,
            title = obj.optString("title", "AI Short Video").take(100),
            description = obj.optString("description", ""),
            tags = tags.take(25),
            hashtags = hashtags.take(10),
            thumbnailConcept = obj.optString("thumbnailConcept", "Dramatic futuristic scene with neon highlights"),
            thumbnailHeadline = obj.optString("thumbnailHeadline", "WATCH THIS").take(40),
            providerUsed = providerUsed
        )
    }

    private fun buildScriptPrompt(
        niche: String,
        language: StudioLanguage,
        durationSec: Int,
        sceneCount: Int,
        style: String,
        audience: String,
        tone: String,
        topic: String,
        avoidSummary: String
    ): String {
        val topicInstruction = if (topic.isBlank()) {
            "Invent a completely original, high-retention topic inside '$niche' that does NOT repeat: [$avoidSummary]."
        } else {
            "Use this topic: '$topic'."
        }
        return """
            Create an original, accurate YouTube Shorts production package.
            Parameters:
            - Niche: $niche
            - Language: ${language.displayName} (Write narration, title, hook, and subtitles in ${language.displayName}. Keep visualQuery in English for stock search.)
            - Target Duration: $durationSec seconds across $sceneCount scenes
            - Style: $style
            - Target Audience: $audience
            - Tone: $tone
            - $topicInstruction
            
            Quality Rules:
            - Strong 2-second opening hook, clear structure, natural narration, memorable ending.
            - No fabricated facts, no misleading clickbait, no copied scripts.
            - Return JSON with keys: topic, hook, scriptText, voiceoverText, title, description, tags, hashtags, thumbnailConcept, thumbnailHeadline, scenes (each with sceneIndex, durationSeconds, visualQuery, narration, subtitleText).
        """.trimIndent()
    }
}
