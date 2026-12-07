package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import com.example.data.model.SceneItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

private const val TAG = "VideoCompositionEngine"

class VideoCompositionEngine(private val context: Context) {

    data class RenderOptions(
        val projectId: String,
        val title: String,
        val scenes: List<SceneItem>,
        val mixedAudioWav: File,
        val width: Int = 1080,
        val height: Int = 1920,
        val fps: Int = 24,
        val subtitlesEnabled: Boolean = true
    )

    private data class PendingSample(
        val isVideo: Boolean,
        val data: ByteArray,
        val info: MediaCodec.BufferInfo
    )

    suspend fun composeVerticalMp4(
        options: RenderOptions,
        onProgress: suspend (Int, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val primary = composeWithDimensions(options, onProgress)
        if (primary.isSuccess || options.width <= 720) {
            return@withContext primary
        }
        Log.w(TAG, "Primary ${options.width}x${options.height} render failed; falling back to 720x1280.", primary.exceptionOrNull())
        onProgress(12, "Retrying hardware encode at 720x1280 for device compatibility...")
        composeWithDimensions(options.copy(width = 720, height = 1280), onProgress)
    }

    private suspend fun composeWithDimensions(
        options: RenderOptions,
        onProgress: suspend (Int, String) -> Unit
    ): Result<File> {
        val outDir = File(context.applicationContext.filesDir, "videos").apply { mkdirs() }
        val outFile = File(outDir, "hassan_short_${options.projectId}.mp4")
        if (outFile.exists()) outFile.delete()

        var videoEncoder: MediaCodec? = null
        var audioEncoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            onProgress(10, "Preparing scene visuals (${options.scenes.size} scenes)...")
            val loadedBitmaps = options.scenes.map { scene ->
                scene.localMediaPath?.let { path ->
                    val f = File(path)
                    if (f.exists()) decodeSampledBitmap(f, options.width, options.height) else null
                }
            }

            val wavHeader = readWavMeta(options.mixedAudioWav)
            val totalDurationMs = wavHeader.durationMs.coerceAtLeast(4000L)
            val totalFrames = ((totalDurationMs / 1000.0) * options.fps).toInt().coerceAtLeast(options.fps * 3)

            // Allocate scene timeline proportionally
            val sceneWeights = options.scenes.map { it.durationSeconds.coerceAtLeast(3) }
            val totalWeight = sceneWeights.sum().coerceAtLeast(1)
            val sceneEndFrames = mutableListOf<Int>()
            var acc = 0
            for (idx in sceneWeights.indices) {
                acc += sceneWeights[idx]
                val endFrame = if (idx == sceneWeights.lastIndex) totalFrames else (totalFrames * acc) / totalWeight
                sceneEndFrames.add(endFrame)
            }

            // Configure Video Encoder (H.264)
            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, options.width, options.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, if (options.width >= 1080) 4_200_000 else 2_400_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, options.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = videoEncoder.createInputSurface()
            videoEncoder.start()

            // Configure Audio Encoder (AAC)
            val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, wavHeader.sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            audioEncoder.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            audioEncoder.start()

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val videoBufferInfo = MediaCodec.BufferInfo()
            val audioBufferInfo = MediaCodec.BufferInfo()
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            val pendingSamples = mutableListOf<PendingSample>()

            val pcmBytes = wavHeader.pcmBytes
            var pcmOffset = 0
            var audioPtsUs = 0L
            var audioInputDone = false
            var audioOutputDone = false
            var videoOutputDone = false
            var frameIndex = 0
            var encodedVideoFrames = 0L
            val bytesPerSample = 2

            fun tryStartMuxerAndFlush() {
                if (!muxerStarted && videoTrackIndex >= 0 && audioTrackIndex >= 0) {
                    muxer.start()
                    muxerStarted = true
                    for (sample in pendingSamples) {
                        val trackIdx = if (sample.isVideo) videoTrackIndex else audioTrackIndex
                        muxer.writeSampleData(trackIdx, ByteBuffer.wrap(sample.data), sample.info)
                    }
                    pendingSamples.clear()
                }
            }

            while (!videoOutputDone || !audioOutputDone) {
                // 1. Feed next video frame onto Surface
                if (frameIndex < totalFrames) {
                    val sceneIdx = sceneEndFrames.indexOfFirst { frameIndex < it }.let { if (it < 0) options.scenes.lastIndex else it }
                    val sceneStart = if (sceneIdx == 0) 0 else sceneEndFrames[sceneIdx - 1]
                    val sceneLen = (sceneEndFrames[sceneIdx] - sceneStart).coerceAtLeast(1)
                    val sceneProgress = (frameIndex - sceneStart).toFloat() / sceneLen.toFloat()

                    val canvas = inputSurface.lockCanvas(null)
                    try {
                        drawVideoFrame(
                            canvas = canvas,
                            width = options.width,
                            height = options.height,
                            scene = options.scenes.getOrNull(sceneIdx),
                            bitmap = loadedBitmaps.getOrNull(sceneIdx),
                            sceneProgress = sceneProgress,
                            globalProgress = frameIndex.toFloat() / totalFrames.toFloat(),
                            subtitlesEnabled = options.subtitlesEnabled
                        )
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }
                    frameIndex++
                    if (frameIndex == totalFrames) {
                        videoEncoder.signalEndOfInputStream()
                    }
                    if (frameIndex % options.fps == 0 || frameIndex == totalFrames) {
                        val pct = 25 + ((frameIndex * 65) / totalFrames)
                        onProgress(pct.coerceIn(25, 90), "Rendering vertical MP4 frame $frameIndex / $totalFrames")
                    }
                }

                // 2. Feed audio PCM chunks (even-aligned for 16-bit PCM samples)
                if (!audioInputDone) {
                    val inIdx = audioEncoder.dequeueInputBuffer(2_000L)
                    if (inIdx >= 0) {
                        val inBuf = audioEncoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        val remaining = pcmBytes.size - pcmOffset
                        if (remaining < bytesPerSample) {
                            pcmOffset = pcmBytes.size
                            audioEncoder.queueInputBuffer(inIdx, 0, 0, audioPtsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            audioInputDone = true
                        } else {
                            val chunkLen = min(inBuf.capacity(), remaining) and 1.inv()
                            inBuf.put(pcmBytes, pcmOffset, chunkLen)
                            audioEncoder.queueInputBuffer(inIdx, 0, chunkLen, audioPtsUs, 0)
                            pcmOffset += chunkLen
                            val samplesFed = chunkLen / bytesPerSample
                            audioPtsUs += (samplesFed * 1_000_000L) / wavHeader.sampleRate
                        }
                    }
                }

                // 3. Drain Video Encoder safely (never leak output buffers while waiting for muxer start)
                while (!videoOutputDone) {
                    val outIdx = videoEncoder.dequeueOutputBuffer(videoBufferInfo, 2_000L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (videoTrackIndex == -1) {
                                videoTrackIndex = muxer.addTrack(videoEncoder.outputFormat)
                                tryStartMuxerAndFlush()
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = videoEncoder.getOutputBuffer(outIdx)
                            if (outBuf != null && (videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && videoBufferInfo.size > 0) {
                                outBuf.position(videoBufferInfo.offset)
                                outBuf.limit(videoBufferInfo.offset + videoBufferInfo.size)
                                // Deterministic frame timestamp synced to target fps
                                val deterministicPtsUs = (encodedVideoFrames * 1_000_000L) / options.fps
                                encodedVideoFrames++
                                val writeInfo = MediaCodec.BufferInfo().apply {
                                    set(0, videoBufferInfo.size, deterministicPtsUs, videoBufferInfo.flags)
                                }
                                if (muxerStarted) {
                                    muxer.writeSampleData(videoTrackIndex, outBuf, writeInfo)
                                } else {
                                    val copy = ByteArray(videoBufferInfo.size)
                                    outBuf.get(copy)
                                    pendingSamples.add(PendingSample(isVideo = true, data = copy, info = writeInfo))
                                }
                            }
                            videoEncoder.releaseOutputBuffer(outIdx, false)
                            if ((videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                videoOutputDone = true
                                break
                            }
                        }
                    }
                }

                // 4. Drain Audio Encoder safely
                while (!audioOutputDone) {
                    val outIdx = audioEncoder.dequeueOutputBuffer(audioBufferInfo, 2_000L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (audioTrackIndex == -1) {
                                audioTrackIndex = muxer.addTrack(audioEncoder.outputFormat)
                                tryStartMuxerAndFlush()
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = audioEncoder.getOutputBuffer(outIdx)
                            if (outBuf != null && (audioBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && audioBufferInfo.size > 0) {
                                outBuf.position(audioBufferInfo.offset)
                                outBuf.limit(audioBufferInfo.offset + audioBufferInfo.size)
                                val writeInfo = MediaCodec.BufferInfo().apply {
                                    set(0, audioBufferInfo.size, audioBufferInfo.presentationTimeUs, audioBufferInfo.flags)
                                }
                                if (muxerStarted) {
                                    muxer.writeSampleData(audioTrackIndex, outBuf, writeInfo)
                                } else {
                                    val copy = ByteArray(audioBufferInfo.size)
                                    outBuf.get(copy)
                                    pendingSamples.add(PendingSample(isVideo = false, data = copy, info = writeInfo))
                                }
                            }
                            audioEncoder.releaseOutputBuffer(outIdx, false)
                            if ((audioBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                audioOutputDone = true
                                break
                            }
                        }
                    }
                }
            }

            tryStartMuxerAndFlush()
            loadedBitmaps.forEach { it?.recycle() }
            onProgress(95, "Finalizing MP4 container...")
            if (!outFile.exists() || outFile.length() < 1024) {
                return Result.failure(IllegalStateException("Rendered MP4 file was empty."))
            }
            return Result.success(outFile)
        } catch (e: Exception) {
            Log.e(TAG, "Video composition failed", e)
            return Result.failure(e)
        } finally {
            try {
                videoEncoder?.stop()
                videoEncoder?.release()
            } catch (_: Exception) {
            }
            try {
                audioEncoder?.stop()
                audioEncoder?.release()
            } catch (_: Exception) {
            }
            try {
                if (muxerStarted) muxer?.stop()
                muxer?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun drawVideoFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        scene: SceneItem?,
        bitmap: Bitmap?,
        sceneProgress: Float,
        globalProgress: Float,
        subtitlesEnabled: Boolean
    ) {
        if (bitmap != null && !bitmap.isRecycled) {
            // Preserve 9:16 portrait aspect ratio via center-crop before applying Ken Burns zoom
            val dstAspect = width.toFloat() / height.toFloat()
            val bmpAspect = bitmap.width.toFloat() / bitmap.height.toFloat()
            val baseW: Int
            val baseH: Int
            if (bmpAspect > dstAspect) {
                baseH = bitmap.height
                baseW = (bitmap.height * dstAspect).toInt().coerceIn(1, bitmap.width)
            } else {
                baseW = bitmap.width
                baseH = (bitmap.width / dstAspect).toInt().coerceIn(1, bitmap.height)
            }
            val zoom = 1.0f + (sceneProgress * 0.12f)
            val srcW = (baseW / zoom).toInt().coerceAtLeast(1)
            val srcH = (baseH / zoom).toInt().coerceAtLeast(1)
            val maxShiftX = (bitmap.width - srcW).coerceAtLeast(0)
            val left = (maxShiftX * (0.35f + 0.3f * sceneProgress)).toInt().coerceIn(0, maxShiftX)
            val top = ((bitmap.height - srcH) / 2).coerceAtLeast(0)
            val src = Rect(left, top, left + srcW, top + srcH)
            val dst = Rect(0, 0, width, height)
            canvas.drawBitmap(bitmap, src, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

            // Dark vignette for subtitle readability
            val scrim = Paint().apply {
                shader = LinearGradient(
                    0f, height * 0.55f, 0f, height.toFloat(),
                    Color.TRANSPARENT, Color.argb(215, 6, 10, 20),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, height * 0.55f, width.toFloat(), height.toFloat(), scrim)
        } else {
            // Fallback JARVIS scene visual card when stock API keys are not configured
            val bgPaint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    intArrayOf(
                        Color.rgb(6, 12, 28),
                        Color.rgb(16, 30, 68),
                        Color.rgb(10, 16, 36)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

            // Futuristic grid lines
            val gridPaint = Paint().apply {
                color = Color.argb(36, 0, 229, 255)
                strokeWidth = 2f
            }
            val step = width / 8f
            for (i in 1..7) {
                canvas.drawLine(step * i, 0f, step * i, height.toFloat(), gridPaint)
            }

            // Visual cue label center
            val cuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(220, 0, 229, 255)
                textSize = (width * 0.048f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val cue = scene?.visualQuery?.uppercase()?.take(32) ?: "HASSAN AI STUDIO"
            canvas.drawText(cue, width / 2f, height * 0.42f, cuePaint)
        }

        // Top progress bar
        val barBg = Paint().apply { color = Color.argb(90, 255, 255, 255) }
        val barFg = Paint().apply { color = Color.rgb(0, 229, 255) }
        canvas.drawRect(0f, 0f, width.toFloat(), 10f, barBg)
        canvas.drawRect(0f, 0f, width * globalProgress.coerceIn(0f, 1f), 10f, barFg)

        // Subtitles
        if (subtitlesEnabled && scene != null) {
            val subText = scene.subtitleText.ifBlank { scene.narration }.trim().take(90)
            if (subText.isNotBlank()) {
                val words = subText.split(" ")
                val lines = mutableListOf<String>()
                var current = ""
                for (w in words) {
                    val next = if (current.isEmpty()) w else "$current $w"
                    if (next.length <= 24) current = next else {
                        if (current.isNotEmpty()) lines.add(current)
                        current = w
                    }
                }
                if (current.isNotEmpty()) lines.add(current)

                val textSizePx = width * 0.056f
                val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = textSizePx
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(195, 8, 14, 30)
                }
                val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(160, 0, 229, 255)
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                }

                val boxTop = height * 0.72f
                val boxBottom = boxTop + (lines.size * (textSizePx * 1.3f)) + 48f
                val boxRect = RectF(width * 0.08f, boxTop, width * 0.92f, boxBottom)
                canvas.drawRoundRect(boxRect, 28f, 28f, pillPaint)
                canvas.drawRoundRect(boxRect, 28f, 28f, pillBorder)

                lines.forEachIndexed { idx, line ->
                    val y = boxTop + 56f + idx * (textSizePx * 1.25f)
                    canvas.drawText(line, width / 2f, y, subPaint)
                }
            }
        }
    }

    private fun decodeSampledBitmap(file: File, reqW: Int, reqH: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        var inSampleSize = 1
        while (opts.outHeight / inSampleSize > reqH && opts.outWidth / inSampleSize > reqW) {
            inSampleSize *= 2
        }
        val finalOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return BitmapFactory.decodeFile(file.absolutePath, finalOpts)
    }

    private data class WavMeta(val sampleRate: Int, val durationMs: Long, val pcmBytes: ByteArray)

    private fun readWavMeta(file: File): WavMeta {
        val bytes = file.readBytes()
        if (bytes.size <= 44) return WavMeta(22050, 4000L, ByteArray(0))
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val channels = buf.getShort(22).toInt().coerceAtLeast(1)
        val sampleRate = buf.getInt(24).coerceAtLeast(8000)
        val pcm = bytes.copyOfRange(44, bytes.size)
        val totalSamples = pcm.size / (2 * channels)
        val durationMs = (totalSamples * 1000L) / sampleRate
        return WavMeta(sampleRate, durationMs, pcm)
    }
}
