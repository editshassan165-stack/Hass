package com.example.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.ai.AiProviderService
import com.example.data.firebase.StudioRepository
import com.example.data.media.MusicLibrary
import com.example.data.media.PipelineOrchestrator
import com.example.data.media.StockMediaService
import com.example.data.media.ThumbnailGenerator
import com.example.data.media.VideoCompositionEngine
import com.example.data.media.VoiceGenerationEngine
import com.example.data.model.JobStatus
import com.example.data.model.LogSeverity
import com.example.data.model.LogType
import com.example.data.model.ProjectStatus
import com.example.data.security.EncryptedVault
import com.example.data.youtube.YouTubeService
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.firstOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val TAG = "ScheduledUploadWorker"
private const val CHANNEL_ID = "hassan_ai_automation_alerts"

class ScheduledUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID) ?: return Result.failure()
        val projectId = inputData.getString(KEY_PROJECT_ID) ?: return Result.failure()
        val currentUser = Firebase.auth.currentUser
        if (currentUser == null) {
            Log.w(TAG, "Cannot execute scheduled upload: user signed out.")
            return Result.failure()
        }

        val repository = StudioRepository(applicationContext)
        val vault = EncryptedVault(applicationContext)
        val ytService = YouTubeService(applicationContext, vault)

        return try {
            val profile = repository.observeProfile(currentUser.uid).firstOrNull()
            if (profile != null && profile.automationPaused) {
                repository.updateScheduledJob(
                    jobId,
                    mapOf(
                        "status" to JobStatus.PENDING.name,
                        "lastError" to "Paused by owner; waiting for resume."
                    )
                )
                return Result.success()
            }

            repository.updateScheduledJob(
                jobId,
                mapOf(
                    "status" to JobStatus.RUNNING.name,
                    "attemptCount" to (runAttemptCount.toLong() + 1L),
                    "lastError" to ""
                )
            )

            var project = repository.getProject(projectId).getOrNull()
                ?: throw IllegalStateException("Scheduled video project not found.")

            // Never upload first video unless explicitly approved by owner
            if (profile != null && !profile.firstVideoApproved && !project.approvedByOwner) {
                throw IllegalStateException("Upload blocked: First video must be reviewed and approved by the owner.")
            }

            // If project failed or needs rendering first, finish pipeline
            if (project.videoLocalPath.isNullOrBlank() || !File(project.videoLocalPath!!).exists()) {
                if (profile == null) throw IllegalStateException("User studio profile unavailable.")
                val ai = AiProviderService(vault)
                val voice = VoiceGenerationEngine(applicationContext)
                val orchestrator = PipelineOrchestrator(
                    context = applicationContext,
                    repository = repository,
                    aiService = ai,
                    stockMediaService = StockMediaService(applicationContext, vault),
                    voiceEngine = voice,
                    musicLibrary = MusicLibrary(applicationContext),
                    videoEngine = VideoCompositionEngine(applicationContext),
                    thumbnailGenerator = ThumbnailGenerator(applicationContext, ai)
                )
                project = orchestrator.runRenderPipeline(projectId, profile) { _, _, _ -> }
                    .getOrElse { throw it }
                voice.release()
            }

            val videoFile = File(project.videoLocalPath ?: "")
            if (!videoFile.exists() || videoFile.length() < 1024) {
                throw IllegalStateException("Cannot upload incomplete or missing video file.")
            }

            repository.updateProject(projectId, mapOf("status" to ProjectStatus.UPLOADING.name))

            val privacy = if (profile?.autoModeEnabled == true && profile.firstVideoApproved) {
                "public"
            } else {
                "private"
            }
            val thumbFile = project.thumbnailLocalPath?.let { File(it) }?.takeIf { it.exists() }
            val ytId = ytService.uploadVideoResumable(
                videoFile = videoFile,
                title = project.title,
                description = buildString {
                    append(project.description)
                    if (project.hashtags.isNotEmpty()) {
                        append("\n\n")
                        append(project.hashtags.joinToString(" "))
                    }
                },
                tags = project.tags,
                privacyStatus = privacy,
                thumbnailFile = thumbFile,
                onProgress = {}
            ).getOrElse { throw it }

            repository.updateProject(
                projectId,
                mapOf(
                    "status" to ProjectStatus.UPLOADED.name,
                    "youtubeVideoId" to ytId,
                    "youtubePrivacy" to privacy,
                    "errorMessage" to ""
                )
            )
            repository.updateScheduledJob(
                jobId,
                mapOf("status" to JobStatus.COMPLETED.name, "lastError" to "")
            )
            repository.logActivity(
                type = LogType.UPLOAD,
                title = "Scheduled Upload Completed",
                message = "Published '${project.title}' to YouTube (ID: $ytId, Privacy: $privacy).",
                severity = LogSeverity.SUCCESS,
                projectId = projectId,
                recoverable = false
            )
            sendNotification(
                title = "YouTube Upload Complete",
                body = "${project.title} uploaded ($privacy)"
            )
            Result.success()
        } catch (e: Exception) {
            val err = e.localizedMessage ?: "Scheduled upload failed."
            Log.e(TAG, "Scheduled job $jobId failed", e)
            repository.updateScheduledJob(
                jobId,
                mapOf(
                    "status" to JobStatus.FAILED.name,
                    "lastError" to err.take(900)
                )
            )
            repository.updateProject(
                projectId,
                mapOf("status" to ProjectStatus.FAILED.name, "errorMessage" to err.take(900))
            )
            // Pause automation on critical error & notify owner
            repository.updateProfileFields(mapOf("automationPaused" to true))
            repository.logActivity(
                type = LogType.AUTOMATION,
                title = "Automation Paused (Upload Error)",
                message = err.take(900),
                severity = LogSeverity.ERROR,
                projectId = projectId,
                recoverable = true
            )
            sendNotification("Automation Paused", err.take(140))
            Result.failure()
        }
    }

    private fun sendNotification(title: String, body: String) {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Hassan AI Automation Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(ch)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        nm.notify(System.currentTimeMillis().toInt(), notif)
    }

    companion object {
        const val KEY_JOB_ID = "job_id"
        const val KEY_PROJECT_ID = "project_id"
    }
}

class AutomationScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    fun enqueueScheduledUpload(
        jobId: String,
        projectId: String,
        scheduledAtMillis: Long
    ): UUID {
        val delayMs = (scheduledAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val data = Data.Builder()
            .putString(ScheduledUploadWorker.KEY_JOB_ID, jobId)
            .putString(ScheduledUploadWorker.KEY_PROJECT_ID, projectId)
            .build()

        val request = OneTimeWorkRequestBuilder<ScheduledUploadWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(data)
            .addTag("hassan_upload_job")
            .build()

        workManager.enqueueUniqueWork(
            "upload_project_$projectId",
            ExistingWorkPolicy.REPLACE,
            request
        )
        return request.id
    }

    fun cancelWorkById(workRequestId: String?) {
        if (workRequestId.isNullOrBlank()) return
        try {
            workManager.cancelWorkById(UUID.fromString(workRequestId))
        } catch (_: Exception) {
        }
    }

    fun cancelAllPendingUploads() {
        workManager.cancelAllWorkByTag("hassan_upload_job")
    }
}
