package com.example.data.media

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import com.example.data.model.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class MusicLibrary(context: Context) {

    private val appContext = context.applicationContext
    private var mediaPlayer: MediaPlayer? = null

    val builtInTracks: List<MusicTrack> = listOf(
        MusicTrack(
            id = "cyber_pulse",
            name = "Cyber Pulse",
            mood = "Futuristic Tech",
            bpm = 116,
            license = "Hassan Studio CC0 Synth Bed"
        ),
        MusicTrack(
            id = "deep_focus",
            name = "Deep Focus Pad",
            mood = "Calm Documentary",
            bpm = 88,
            license = "Hassan Studio CC0 Synth Bed"
        ),
        MusicTrack(
            id = "quantum_horizon",
            name = "Quantum Horizon",
            mood = "Epic Science",
            bpm = 104,
            license = "Hassan Studio CC0 Synth Bed"
        ),
        MusicTrack(
            id = "none",
            name = "No Background Music",
            mood = "Voiceover Only",
            bpm = 0,
            license = "N/A"
        )
    )

    suspend fun getOrCreateTrackWav(trackId: String, durationSeconds: Int): File? = withContext(Dispatchers.IO) {
        if (trackId == "none") return@withContext null
        val dir = File(appContext.filesDir, "music").apply { mkdirs() }
        val file = File(dir, "${trackId}_${durationSeconds}s.wav")
        if (file.exists() && file.length() > 1000) return@withContext file

        val sampleRate = 22050
        val totalSamples = sampleRate * durationSeconds.coerceIn(5, 180)
        val pcm = ShortArray(totalSamples)

        val (rootHz, fifthHz, pulseHz) = when (trackId) {
            "deep_focus" -> Triple(110.0, 164.81, 0.5)
            "quantum_horizon" -> Triple(130.81, 196.0, 1.5)
            else -> Triple(146.83, 220.0, 2.0) // cyber_pulse
        }

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate
            val pad = 0.45 * sin(2.0 * PI * rootHz * t) +
                0.30 * sin(2.0 * PI * fifthHz * t) +
                0.15 * sin(2.0 * PI * (rootHz * 2.0) * t)
            val lfo = 0.65 + 0.35 * sin(2.0 * PI * pulseHz * t)
            val fadeIn = (t / 1.5).coerceIn(0.0, 1.0)
            val fadeOut = ((durationSeconds - t) / 1.5).coerceIn(0.0, 1.0)
            val sample = (pad * lfo * fadeIn * fadeOut * 9500.0).toInt().coerceIn(-32767, 32767)
            pcm[i] = sample.toShort()
        }

        writeMonoWav(file, sampleRate, pcm)
        file
    }

    suspend fun previewTrack(trackId: String, customUri: Uri? = null) {
        stopPreview()
        val file = if (customUri != null) null else getOrCreateTrackWav(trackId, 12)
        withContext(Dispatchers.Main) {
            try {
                val player = MediaPlayer().apply {
                    if (customUri != null) {
                        setDataSource(appContext, customUri)
                    } else if (file != null) {
                        setDataSource(file.absolutePath)
                    } else return@withContext
                    prepare()
                    start()
                }
                mediaPlayer = player
            } catch (_: Exception) {
            }
        }
    }

    fun stopPreview() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }
    }

    /**
     * Mixes voiceover WAV with optional background music WAV, automatically ducking
     * music volume down to 28% whenever speech energy is active.
     */
    suspend fun mixVoiceAndMusicWav(
        voiceWav: File,
        musicWav: File?,
        musicVolume: Float,
        outputWav: File
    ): WavInfo = withContext(Dispatchers.IO) {
        val voice = readWavAsMonoPcm(voiceWav)
        val targetRate = voice.sampleRate
        val outSamples = ShortArray(voice.samples.size)

        val musicResampled: ShortArray? = if (musicWav != null && musicWav.exists() && musicVolume > 0.01f) {
            val m = readWavAsMonoPcm(musicWav)
            resample(m.samples, m.sampleRate, targetRate, voice.samples.size)
        } else null

        val windowSize = (targetRate / 20).coerceAtLeast(1) // 50ms envelope window
        var speechEnvelope = 0.0
        val vol = musicVolume.coerceIn(0f, 1f).toDouble()

        for (i in voice.samples.indices) {
            val v = voice.samples[i].toDouble()
            val absV = abs(v)
            speechEnvelope = speechEnvelope * 0.995 + absV * 0.005
            val isSpeaking = speechEnvelope > 420.0 || (i % windowSize == 0 && absV > 600.0)
            val duckFactor = if (isSpeaking) 0.25 else 1.0
            val mVal = if (musicResampled != null) musicResampled[i].toDouble() * vol * duckFactor else 0.0
            val mixed = (v + mVal).toInt().coerceIn(-32767, 32767)
            outSamples[i] = mixed.toShort()
        }

        outputWav.parentFile?.mkdirs()
        writeMonoWav(outputWav, targetRate, outSamples)
        WavInfo(
            sampleRate = targetRate,
            samples = outSamples,
            durationMs = (outSamples.size * 1000L) / targetRate.coerceAtLeast(1)
        )
    }

    data class WavInfo(
        val sampleRate: Int,
        val samples: ShortArray,
        val durationMs: Long
    )

    private fun readWavAsMonoPcm(file: File): WavInfo {
        val bytes = file.readBytes()
        if (bytes.size < 44) {
            return WavInfo(22050, ShortArray(0), 0L)
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val channels = buf.getShort(22).toInt().coerceAtLeast(1)
        val sampleRate = buf.getInt(24).coerceAtLeast(8000)
        // Find "data" chunk
        var offset = 12
        var dataStart = 44
        var dataSize = bytes.size - 44
        while (offset + 8 <= bytes.size) {
            val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(offset + 4)
            if (chunkId == "data") {
                dataStart = offset + 8
                dataSize = chunkSize.coerceAtMost(bytes.size - dataStart)
                break
            }
            offset += 8 + chunkSize
        }

        val frameCount = (dataSize / (2 * channels)).coerceAtLeast(0)
        val mono = ShortArray(frameCount)
        var pos = dataStart
        for (i in 0 until frameCount) {
            var sum = 0
            for (c in 0 until channels) {
                if (pos + 1 < bytes.size) {
                    val s = ((bytes[pos + 1].toInt() shl 8) or (bytes[pos].toInt() and 0xFF)).toShort()
                    sum += s
                }
                pos += 2
            }
            mono[i] = (sum / channels).toShort()
        }
        return WavInfo(sampleRate, mono, (frameCount * 1000L) / sampleRate)
    }

    private fun resample(src: ShortArray, srcRate: Int, dstRate: Int, dstLength: Int): ShortArray {
        if (src.isEmpty()) return ShortArray(dstLength)
        val out = ShortArray(dstLength)
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        for (i in 0 until dstLength) {
            val srcIdx = ((i * ratio).toInt()) % src.size
            out[i] = src[srcIdx]
        }
        return out
    }

    private fun writeMonoWav(file: File, sampleRate: Int, samples: ShortArray) {
        val dataSize = samples.size * 2
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(0)
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(36 + dataSize)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1.toShort())
                putShort(1.toShort())
                putInt(sampleRate)
                putInt(sampleRate * 2)
                putShort(2.toShort())
                putShort(16.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataSize)
            }
            raf.write(header.array())
            val pcmBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) pcmBuf.putShort(s)
            raf.write(pcmBuf.array())
        }
    }
}
