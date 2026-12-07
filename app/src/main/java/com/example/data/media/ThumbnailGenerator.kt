package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import com.example.data.ai.AiProviderService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ThumbnailGenerator(
    private val context: Context,
    private val aiProviderService: AiProviderService
) {
    private val thumbDir: File
        get() = File(context.applicationContext.filesDir, "thumbnails").apply { mkdirs() }

    suspend fun generateThumbnail(
        projectId: String,
        conceptPrompt: String,
        headlineText: String
    ): Result<File> {
        val baseResult = aiProviderService.generateThumbnailImage(conceptPrompt)
        val baseBitmap = baseResult.getOrElse { return Result.failure(it) }
        return saveWithHeadlineOverlay(projectId, baseBitmap, headlineText)
    }

    suspend fun saveWithHeadlineOverlay(
        projectId: String,
        baseBitmap: Bitmap,
        headlineText: String
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val width = 1080
            val height = 1920
            val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)

            // Center-crop base image to 1080x1920
            val srcRect = calculateCenterCropRect(baseBitmap.width, baseBitmap.height, width, height)
            val dstRect = Rect(0, 0, width, height)
            canvas.drawBitmap(baseBitmap, srcRect, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

            // High-contrast top & bottom readability gradient scrim
            val scrimPaint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, height.toFloat(),
                    intArrayOf(
                        Color.argb(170, 6, 10, 20),
                        Color.argb(20, 6, 10, 20),
                        Color.argb(215, 6, 10, 20)
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

            // Bold headline typography
            val cleanHeadline = headlineText.trim().uppercase().take(48)
            if (cleanHeadline.isNotEmpty()) {
                val words = cleanHeadline.split(" ")
                val lines = mutableListOf<String>()
                var current = ""
                for (w in words) {
                    val candidate = if (current.isEmpty()) w else "$current $w"
                    if (candidate.length <= 13) {
                        current = candidate
                    } else {
                        if (current.isNotEmpty()) lines.add(current)
                        current = w
                    }
                }
                if (current.isNotEmpty()) lines.add(current)

                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(6, 10, 20)
                    textSize = 112f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                    style = Paint.Style.STROKE
                    strokeWidth = 18f
                }
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 112f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val accentPaint = Paint(fillPaint).apply {
                    color = Color.rgb(0, 229, 255) // Cyan highlight on final line
                }

                val startY = height * 0.72f - ((lines.size - 1) * 62f)
                lines.forEachIndexed { idx, line ->
                    val y = startY + idx * 128f
                    canvas.drawText(line, width / 2f, y, strokePaint)
                    val paintToUse = if (idx == lines.lastIndex) accentPaint else fillPaint
                    canvas.drawText(line, width / 2f, y, paintToUse)
                }
            }

            val outFile = File(thumbDir, "thumb_${projectId}_${System.currentTimeMillis()}.png")
            FileOutputStream(outFile).use { fos ->
                output.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getThumbnailHistory(projectId: String): List<File> {
        return thumbDir.listFiles()
            ?.filter { it.name.startsWith("thumb_${projectId}_") && it.extension == "png" }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    private fun calculateCenterCropRect(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Rect {
        val srcAspect = srcW.toFloat() / srcH.toFloat()
        val dstAspect = dstW.toFloat() / dstH.toFloat()
        return if (srcAspect > dstAspect) {
            val cropW = (srcH * dstAspect).toInt()
            val left = (srcW - cropW) / 2
            Rect(left, 0, left + cropW, srcH)
        } else {
            val cropH = (srcW / dstAspect).toInt()
            val top = (srcH - cropH) / 2
            Rect(0, top, srcW, top + cropH)
        }
    }
}
