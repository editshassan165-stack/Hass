package com.example.data.media

import android.content.Context
import com.example.data.ai.AiProviderService
import com.example.data.firebase.StudioRepository
import com.example.data.model.AiProviderType
import com.example.data.model.LogSeverity
import com.example.data.model.LogType
import com.example.data.model.ProjectStatus
import com.example.data.model.SceneItem
import com.example.data.model.StudioLanguage
import com.example.data.model.UserStudioProfile
import com.example.data.model.VideoProject
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class PipelineOrchestrator(
    private val context: Context,
    private val repository: StudioRepository,
    private val aiService: AiProviderService,
    private val stockMediaService: StockMediaService,
    private val voiceEngine: VoiceGenerationEngine,
    private val musicLibrary: MusicLibrary,
    private val videoEngine: VideoCompositionEngine,
    private val thumbnailGenerator: ThumbnailGenerator
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Executes the 10-step video generation pipeline with step checkpoints so
     * failed runs can resume cleanly without repeating completed work.
     */
    suspend fun runRenderPipeline(
        projectId: String,
        profile: UserStudioProfile,
        onStepProgress: suspend (step: Int, percent: Int, title: String) -> Unit
    ): Result<VideoProject> {
        val initial = repository.getProject(projectId).getOrElse {
            return Result.failure(it)
        } ?: return Result.failure(IllegalStateException("Video project not found."))

        var project = initial
        var completedStep = project.lastCompletedStep.toInt()
        val workDir = File(context.applicationContext.filesDir, "work/$projectId").apply { mkdirs() }

        return try {
            repository.updateProject(
                projectId,
                mapOf("status" to ProjectStatus.RENDERING.name, "errorMessage" to "")
            )

            // Step 1-2: Parse scenes
            onStepProgress(2, 12, "Step 2/10: Validating script & scene breakdown")
            var scenes: List<SceneItem> = try {
                json.decodeFromString<List<SceneItem>>(project.scenesJson)
            } catch (_: Exception) {
                emptyList()
            }
            if (scenes.isEmpty()) {
                scenes = listOf(
                    SceneItem(
                        sceneIndex = 1,
                        durationSeconds = project.durationSec.toInt().coerceIn(10, 60),
                        visualQuery = project.niche,
                        narration = project.voiceoverText.ifBlank { project.scriptText },
                        subtitleText = project.hook.ifBlank { project.title }
                    )
                )
            }
            if (completedStep < 2) {
                completedStep = 2
                repository.updateProject(projectId, mapOf("lastCompletedStep" to 2L))
            }

            // Step 3: Find & download stock footage/images
            if (completedStep < 3) {
                onStepProgress(3, 25, "Step 3/10: Fetching licensed portrait stock media")
                val attributions = mutableListOf<String>()
                scenes = scenes.mapIndexed { idx, scene ->
                    val asset = stockMediaService.searchPortraitAsset(scene.visualQuery)
                    if (asset != null) {
                        val dest = File(workDir, "scene_${idx + 1}.jpg")
                        val ok = stockMediaService.downloadAssetToFile(asset, dest)
                        if (ok) {
                            attributions.add("${asset.provider}: ${asset.author} (${asset.licenseNote})")
                            scene.copy(
                                imageUrl = asset.previewUrl,
                                localMediaPath = dest.absolutePath,
                                sourceName = asset.provider,
                                sourceAttribution = asset.licenseNote
                            )
                        } else scene
                    } else scene
                }
                val summary = if (attributions.isEmpty()) {
                    "AI Cyber Scene Cards (configure Pexels/Pixabay keys in Settings for stock photography)"
                } else {
                    attributions.distinct().joinToString(" | ").take(900)
                }
                val updatedJson = json.encodeToString(scenes)
                repository.updateProject(
                    projectId,
                    mapOf(
                        "scenesJson" to updatedJson,
                        "stockSourceSummary" to summary,
                        "lastCompletedStep" to 3L
                    )
                )
                project = project.copy(scenesJson = updatedJson, stockSourceSummary = summary)
                completedStep = 3
            }

            // Step 4-5: Synthesize voiceover WAV
            val voiceWav = File(workDir, "voiceover.wav")
            if (completedStep < 5 || !voiceWav.exists()) {
                onStepProgress(4, 42, "Step 4/10: Synthesizing ${StudioLanguage.fromRaw(project.language).displayName} voiceover")
                val lang = StudioLanguage.fromRaw(project.language)
                val narration = project.voiceoverText.ifBlank { project.scriptText }
                val synthResult = voiceEngine.synthesizeToWav(
                    text = narration,
                    language = lang,
                    voiceName = profile.ttsVoiceName,
                    speed = profile.ttsSpeed.toFloat(),
                    outputFile = voiceWav
                )
                if (synthResult.isFailure) {
                    val err = synthResult.exceptionOrNull()?.message ?: "Voice generation failed"
                    markFailed(projectId, err)
                    return Result.failure(IllegalStateException(err))
                }
                completedStep = 5
                repository.updateProject(projectId, mapOf("lastCompletedStep" to 5L))
            }

            // Step 6-7: Background music + automatic audio ducking
            val mixedWav = File(workDir, "mixed_audio.wav")
            if (completedStep < 7 || !mixedWav.exists()) {
                onStepProgress(7, 56, "Step 7/10: Mixing background music with speech ducking")
                val musicFile = musicLibrary.getOrCreateTrackWav(
                    trackId = profile.musicTrackId,
                    durationSeconds = project.durationSec.toInt()
                )
                musicLibrary.mixVoiceAndMusicWav(
                    voiceWav = voiceWav,
                    musicWav = musicFile,
                    musicVolume = profile.musicVolume.toFloat(),
                    outputWav = mixedWav
                )
                completedStep = 7
                repository.updateProject(projectId, mapOf("lastCompletedStep" to 7L))
            }

            // Step 8: Render vertical MP4
            val existingVideoPath = project.videoLocalPath
            val needsRender = completedStep < 8 || existingVideoPath.isNullOrBlank() || !File(existingVideoPath).exists()
            var renderedVideoFile = existingVideoPath?.let { File(it) }
            if (needsRender) {
                onStepProgress(8, 65, "Step 8/10: Encoding vertical 9:16 MP4 video")
                val resParts = profile.defaultResolution.split("x")
                val w = resParts.getOrNull(0)?.toIntOrNull() ?: 1080
                val h = resParts.getOrNull(1)?.toIntOrNull() ?: 1920
                val renderRes = videoEngine.composeVerticalMp4(
                    VideoCompositionEngine.RenderOptions(
                        projectId = projectId,
                        title = project.title,
                        scenes = scenes,
                        mixedAudioWav = mixedWav,
                        width = w,
                        height = h,
                        subtitlesEnabled = profile.subtitlesEnabled
                    )
                ) { pct, msg ->
                    onStepProgress(8, pct, msg)
                }
                renderedVideoFile = renderRes.getOrElse {
                    val err = it.message ?: "MP4 video rendering failed"
                    markFailed(projectId, err)
                    return Result.failure(it)
                }
                completedStep = 8
                repository.updateProject(
                    projectId,
                    mapOf(
                        "videoLocalPath" to renderedVideoFile.absolutePath,
                        "lastCompletedStep" to 8L
                    )
                )
            }

            // Step 9: Thumbnail generation via Gemini Nano Banana 2.1 (never fake if provider fails!)
            var thumbPath = project.thumbnailLocalPath
            if (completedStep < 9) {
                onStepProgress(9, 92, "Step 9/10: Generating AI thumbnail")
                val thumbRes = thumbnailGenerator.generateThumbnail(
                    projectId = projectId,
                    conceptPrompt = project.thumbnailConcept.ifBlank { project.title },
                    headlineText = project.thumbnailText.ifBlank { project.title.take(24) }
                )
                if (thumbRes.isSuccess) {
                    thumbPath = thumbRes.getOrNull()?.absolutePath
                } else {
                    // Log clear notice without claiming a thumbnail was generated
                    repository.logActivity(
                        type = LogType.RENDER,
                        title = "Thumbnail Provider Notice",
                        message = "Video rendered, but AI thumbnail generation failed (${thumbRes.exceptionOrNull()?.message}). You can retry thumbnail generation in Review.",
                        severity = LogSeverity.WARNING,
                        projectId = projectId,
                        recoverable = true
                    )
                }
                completedStep = 9
            }

            // Step 10: Save finished video for review
            onStepProgress(10, 100, "Step 10/10: Ready for owner review")
            val nextStatus = if (profile.firstVideoApproved && profile.autoModeEnabled && project.approvedByOwner) {
                ProjectStatus.APPROVED.name
            } else {
                ProjectStatus.READY_FOR_REVIEW.name
            }
            repository.updateProject(
                projectId,
                mapOf(
                    "thumbnailLocalPath" to thumbPath,
                    "status" to nextStatus,
                    "lastCompletedStep" to 10L,
                    "errorMessage" to ""
                )
            )
            repository.logActivity(
                type = LogType.RENDER,
                title = "Video Ready for Review",
                message = "${project.title} rendered cleanly in 9:16 MP4.",
                severity = LogSeverity.SUCCESS,
                projectId = projectId,
                recoverable = false
            )
            val refreshed = repository.getProject(projectId).getOrNull() ?: project.copy(
                videoLocalPath = renderedVideoFile?.absolutePath,
                thumbnailLocalPath = thumbPath,
                status = nextStatus,
                lastCompletedStep = 10L
            )
            Result.success(refreshed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            markFailed(projectId, e.localizedMessage ?: "Pipeline error")
            Result.failure(e)
        }
    }

    private suspend fun markFailed(projectId: String, message: String) {
        repository.updateProject(
            projectId,
            mapOf(
                "status" to ProjectStatus.FAILED.name,
                "errorMessage" to message.take(900)
            )
        )
        repository.logActivity(
            type = LogType.ERROR,
            title = "Video Render Failed",
            message = message.take(900),
            severity = LogSeverity.ERROR,
            projectId = projectId,
            recoverable = true
        )
    }

    suspend fun generateNextAutoVideo(
        profile: UserStudioProfile,
        onStepProgress: suspend (step: Int, percent: Int, title: String) -> Unit = { _, _, _ -> }
    ): Result<VideoProject> {
        val history = repository.getTopicHistoryOnce()
        val lang = StudioLanguage.fromRaw(profile.defaultLanguage)
        val primary = AiProviderType.fromRaw(profile.primaryAiProvider)
        val backup = AiProviderType.backupFromRaw(profile.backupAiProvider)

        onStepProgress(1, 5, "Discovering fresh non-duplicate topic...")
        val topic = aiService.discoverFreshTopic(
            niche = profile.defaultNiche,
            language = lang,
            avoidTopics = history.map { it.topic },
            primary = primary,
            backup = backup
        ).getOrElse { return Result.failure(it) }

        onStepProgress(1, 10, "Generating AI script & SEO package...")
        val script = aiService.generateVideoScript(
            niche = profile.defaultNiche,
            language = lang,
            durationSec = profile.defaultDurationSec.toInt(),
            style = "Fast Facts",
            audience = "YouTube Shorts Viewers",
            tone = "Engaging",
            topic = topic,
            avoidTopics = history.map { it.topic },
            primary = primary,
            backup = backup
        ).getOrElse { return Result.failure(it) }

        val project = VideoProject(
            userId = profile.userId,
            title = script.title,
            description = script.description,
            tags = script.tags,
            hashtags = script.hashtags,
            niche = profile.defaultNiche,
            language = lang.name,
            durationSec = profile.defaultDurationSec,
            topic = script.topic,
            hook = script.hook,
            scriptText = script.scriptText,
            voiceoverText = script.voiceoverText,
            scenesJson = json.encodeToString(script.scenes),
            thumbnailConcept = script.thumbnailConcept,
            thumbnailText = script.thumbnailHeadline,
            status = ProjectStatus.SCRIPT_READY.name,
            aiProviderUsed = script.providerUsed,
            musicTrackName = musicLibrary.builtInTracks.firstOrNull { it.id == profile.musicTrackId }?.name ?: "Cyber Pulse",
            approvedByOwner = profile.firstVideoApproved && profile.autoModeEnabled
        )
        val newId = repository.createProject(project).getOrElse { return Result.failure(it) }
        return runRenderPipeline(newId, profile, onStepProgress)
    }
}
