package com.example.data.media

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.data.model.StudioLanguage
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

data class VoiceOption(
    val name: String,
    val localeTag: String,
    val networkRequired: Boolean
)

class VoiceGenerationEngine(context: Context) {

    private val appContext = context.applicationContext
    private val initMutex = Mutex()
    private var tts: TextToSpeech? = null
    private var initialized = false

    private suspend fun ensureInitialized(): Result<TextToSpeech> = withContext(Dispatchers.Main) {
        initMutex.withLock {
            if (initialized && tts != null) {
                return@withLock Result.success(tts!!)
            }
            suspendCancellableCoroutine { cont ->
                var localTts: TextToSpeech? = null
                localTts = TextToSpeech(appContext) { status ->
                    val readyTts = localTts
                    if (status == TextToSpeech.SUCCESS && readyTts != null) {
                        tts = readyTts
                        initialized = true
                        if (cont.isActive) cont.resume(Result.success(readyTts))
                    } else {
                        if (cont.isActive) {
                            cont.resume(
                                Result.failure(
                                    IllegalStateException("Android Text-to-Speech engine unavailable on this device (status=$status).")
                                )
                            )
                        }
                    }
                }
                cont.invokeOnCancellation {
                    try {
                        localTts?.stop()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private fun localeFor(language: StudioLanguage): Locale = when (language) {
        StudioLanguage.ENGLISH -> Locale.US
        StudioLanguage.URDU -> Locale.forLanguageTag("ur-PK")
        StudioLanguage.HINDI -> Locale.forLanguageTag("hi-IN")
    }

    suspend fun getAvailableVoices(language: StudioLanguage): Result<List<VoiceOption>> {
        val engine = ensureInitialized().getOrElse { return Result.failure(it) }
        val targetLocale = localeFor(language)
        val availability = engine.isLanguageAvailable(targetLocale)
        if (availability == TextToSpeech.LANG_MISSING_DATA || availability == TextToSpeech.LANG_NOT_SUPPORTED) {
            return Result.failure(
                IllegalStateException("${language.displayName} (${language.bcp47}) TTS voice data is not installed on this device.")
            )
        }
        val voices: Set<Voice> = engine.voices ?: emptySet()
        val matching = voices.filter {
            it.locale.language.equals(targetLocale.language, ignoreCase = true)
        }.sortedBy { it.isNetworkConnectionRequired }
            .map {
                VoiceOption(
                    name = it.name,
                    localeTag = it.locale.toLanguageTag(),
                    networkRequired = it.isNetworkConnectionRequired
                )
            }
        return Result.success(matching)
    }

    suspend fun previewVoice(
        sampleText: String,
        language: StudioLanguage,
        voiceName: String,
        speed: Float
    ): Result<Unit> = withContext(Dispatchers.Main) {
        val engine = ensureInitialized().getOrElse { return@withContext Result.failure(it) }
        val locale = localeFor(language)
        val avail = engine.setLanguage(locale)
        if (avail == TextToSpeech.LANG_MISSING_DATA || avail == TextToSpeech.LANG_NOT_SUPPORTED) {
            return@withContext Result.failure(
                IllegalStateException("${language.displayName} voice pack is unavailable on this device.")
            )
        }
        applyVoice(engine, voiceName)
        engine.setSpeechRate(speed.coerceIn(0.5f, 2.0f))
        val textToSpeak = sampleText.trim().ifBlank { "Welcome to Hassan AI YouTube Automation Studio." }
        engine.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, null, "preview_${UUID.randomUUID()}")
        Result.success(Unit)
    }

    fun stopPreview() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    suspend fun synthesizeToWav(
        text: String,
        language: StudioLanguage,
        voiceName: String,
        speed: Float,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.Main) {
        val engine = ensureInitialized().getOrElse { return@withContext Result.failure(it) }
        val locale = localeFor(language)
        val avail = engine.setLanguage(locale)
        if (avail == TextToSpeech.LANG_MISSING_DATA || avail == TextToSpeech.LANG_NOT_SUPPORTED) {
            return@withContext Result.failure(
                IllegalStateException("${language.displayName} TTS voice pack is not available on this device. Install it in Android Speech Settings or switch language to English.")
            )
        }
        applyVoice(engine, voiceName)
        engine.setSpeechRate(speed.coerceIn(0.5f, 2.0f))
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val maxLen = TextToSpeech.getMaxSpeechInputLength().coerceIn(500, 3800)
        val cleanText = text.trim().take(maxLen)
        if (cleanText.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Voiceover script text is empty."))
        }

        val utteranceId = "synth_${UUID.randomUUID()}"
        suspendCancellableCoroutine { cont: CancellableContinuation<Result<File>> ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    if (id == utteranceId && cont.isActive) {
                        if (outputFile.exists() && outputFile.length() > 44) {
                            cont.resume(Result.success(outputFile))
                        } else {
                            cont.resume(Result.failure(IllegalStateException("TTS synthesized an empty audio file.")))
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId && cont.isActive) {
                        cont.resume(Result.failure(IllegalStateException("TTS synthesis failed.")))
                    }
                }

                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId && cont.isActive) {
                        cont.resume(Result.failure(IllegalStateException("TTS synthesis failed (code=$errorCode).")))
                    }
                }
            })

            val params = Bundle()
            val res = engine.synthesizeToFile(cleanText, params, outputFile, utteranceId)
            if (res != TextToSpeech.SUCCESS && cont.isActive) {
                cont.resume(Result.failure(IllegalStateException("TextToSpeech.synthesizeToFile returned error $res.")))
            }
        }
    }

    private fun applyVoice(engine: TextToSpeech, voiceName: String) {
        if (voiceName.isBlank()) return
        val match = engine.voices?.firstOrNull { it.name == voiceName }
        if (match != null) {
            engine.voice = match
        }
    }

    fun release() {
        try {
            tts?.stop()
            tts?.shutdown()
            tts = null
            initialized = false
        } catch (_: Exception) {
        }
    }
}
