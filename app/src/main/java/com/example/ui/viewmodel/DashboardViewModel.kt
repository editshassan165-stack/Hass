package com.example.ui.viewmodel

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiProviderService
import com.example.data.firebase.StudioRepository
import com.example.data.firebase.TopicDuplicateChecker
import com.example.data.media.MusicLibrary
import com.example.data.media.PipelineOrchestrator
import com.example.data.media.StockMediaService
import com.example.data.media.StockTestResult
import com.example.data.media.ThumbnailGenerator
import com.example.data.media.VoiceGenerationEngine
import com.example.data.media.VoiceOption
import com.example.data.model.ActivityLog
import com.example.data.model.AiProviderType
import com.example.data.model.JobStatus
import com.example.data.model.LogSeverity
import com.example.data.model.LogType
import com.example.data.model.MusicTrack
import com.example.data.model.PipelineProgressState
import com.example.data.model.ProjectStatus
import com.example.data.model.ProviderConnectionStatus
import com.example.data.model.ScheduledJob
import com.example.data.model.ScriptGenerationResult
import com.example.data.model.StudioLanguage
import com.example.data.model.TopicDuplicateCheckResult
import com.example.data.model.TopicHistoryEntry
import com.example.data.model.UiState
import com.example.data.model.UserStudioProfile
import com.example.data.model.VideoProject
import com.example.data.security.EncryptedVault
import com.example.data.security.EncryptedVault.SecretKeyId
import com.example.data.youtube.YouTubeAuthOutcome
import com.example.data.youtube.YouTubeService
import com.example.worker.AutomationScheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

private const val TAG = "DashboardViewModel"

class DashboardViewModel(
    private val currentUserId: String,
    private val repository: StudioRepository,
    private val vault: EncryptedVault,
    private val aiService: AiProviderService,
    private val stockMediaService: StockMediaService,
    private val voiceEngine: VoiceGenerationEngine,
    val musicLibrary: MusicLibrary,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val pipelineOrchestrator: PipelineOrchestrator,
    private val youTubeService: YouTubeService,
    private val scheduler: AutomationScheduler
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }

    val profileState: StateFlow<UiState<UserStudioProfile>> = repository.observeProfile(currentUserId)
        .map<UserStudioProfile?, UiState<UserStudioProfile>> { profile ->
            if (profile != null) UiState.Success(profile)
            else UiState.Loading
        }
        .catch { error -> emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load studio profile"))) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val projectsState: StateFlow<UiState<List<VideoProject>>> = repository.observeProjects(currentUserId)
        .map<List<VideoProject>, UiState<List<VideoProject>>> { UiState.Success(it) }
        .catch { error -> emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to observe video projects"))) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val topicHistoryState: StateFlow<List<TopicHistoryEntry>> = repository.observeTopicHistory(currentUserId)
        .catch { error ->
            if (error is CancellationException && !hasFirestoreCause(error)) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val scheduledJobsState: StateFlow<List<ScheduledJob>> = repository.observeScheduledJobs(currentUserId)
        .catch { error ->
            if (error is CancellationException && !hasFirestoreCause(error)) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activityLogsState: StateFlow<List<ActivityLog>> = repository.observeActivityLogs(currentUserId)
        .catch { error ->
            if (error is CancellationException && !hasFirestoreCause(error)) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _providerStatuses = MutableStateFlow(
        mapOf(
            AiProviderType.GEMINI to ProviderConnectionStatus(
                provider = AiProviderType.GEMINI,
                connected = true,
                statusMessage = "Ready via Firebase AI Logic",
                quotaInfo = "Free Tier • App Check Attested"
            ),
            AiProviderType.GROQ to ProviderConnectionStatus(
                provider = AiProviderType.GROQ,
                connected = vault.hasSecret(SecretKeyId.GROQ_API_KEY),
                statusMessage = if (vault.hasSecret(SecretKeyId.GROQ_API_KEY)) "Key saved (tap Test)" else "Key not configured",
                maskedKey = vault.getMaskedPreview(SecretKeyId.GROQ_API_KEY)
            ),
            AiProviderType.OPENROUTER to ProviderConnectionStatus(
                provider = AiProviderType.OPENROUTER,
                connected = vault.hasSecret(SecretKeyId.OPENROUTER_API_KEY),
                statusMessage = if (vault.hasSecret(SecretKeyId.OPENROUTER_API_KEY)) "Key saved (tap Test)" else "Key not configured",
                maskedKey = vault.getMaskedPreview(SecretKeyId.OPENROUTER_API_KEY)
            )
        )
    )
    val providerStatuses: StateFlow<Map<AiProviderType, ProviderConnectionStatus>> = _providerStatuses.asStateFlow()

    private val _stockStatuses = MutableStateFlow(
        mapOf(
            "Pexels" to StockTestResult(
                "Pexels",
                vault.hasSecret(SecretKeyId.PEXELS_API_KEY),
                if (vault.hasSecret(SecretKeyId.PEXELS_API_KEY)) "Key saved (tap Test)" else "Key not configured",
                vault.getMaskedPreview(SecretKeyId.PEXELS_API_KEY)
            ),
            "Pixabay" to StockTestResult(
                "Pixabay",
                vault.hasSecret(SecretKeyId.PIXABAY_API_KEY),
                if (vault.hasSecret(SecretKeyId.PIXABAY_API_KEY)) "Key saved (tap Test)" else "Key not configured",
                vault.getMaskedPreview(SecretKeyId.PIXABAY_API_KEY)
            )
        )
    )
    val stockStatuses: StateFlow<Map<String, StockTestResult>> = _stockStatuses.asStateFlow()

    private val _scriptGenState = MutableStateFlow<UiState<ScriptGenerationResult>?>(null)
    val scriptGenState: StateFlow<UiState<ScriptGenerationResult>?> = _scriptGenState.asStateFlow()

    private val _duplicateCheck = MutableStateFlow<TopicDuplicateCheckResult?>(null)
    val duplicateCheck: StateFlow<TopicDuplicateCheckResult?> = _duplicateCheck.asStateFlow()

    private val _pipelineState = MutableStateFlow(PipelineProgressState())
    val pipelineState: StateFlow<PipelineProgressState> = _pipelineState.asStateFlow()

    private val _uploadProgress = MutableStateFlow<Pair<String, Int>?>(null)
    val uploadProgress: StateFlow<Pair<String, Int>?> = _uploadProgress.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private val _voiceStatusMessage = MutableStateFlow<String?>(null)
    val voiceStatusMessage: StateFlow<String?> = _voiceStatusMessage.asStateFlow()

    private val _bannerMessage = MutableStateFlow<Pair<String, Boolean>?>(null) // msg, isError
    val bannerMessage: StateFlow<Pair<String, Boolean>?> = _bannerMessage.asStateFlow()

    private val _selectedReviewProjectId = MutableStateFlow<String?>(null)
    val selectedReviewProjectId: StateFlow<String?> = _selectedReviewProjectId.asStateFlow()

    private val _profileSyncError = MutableStateFlow<String?>(null)
    val profileSyncError: StateFlow<String?> = _profileSyncError.asStateFlow()

    init {
        viewModelScope.launch {
            ensureProfileInitialized()
            loadVoicesFor(StudioLanguage.ENGLISH)
        }
    }

    fun retryProfileSync() {
        viewModelScope.launch {
            ensureProfileInitialized()
        }
    }

    private suspend fun ensureProfileInitialized() {
        val user = Firebase.auth.currentUser
        repository.ensureUserProfileExists(
            userId = currentUserId,
            displayName = user?.displayName ?: "Hassan Creator",
            email = user?.email,
            photoUrl = user?.photoUrl?.toString()
        ).onSuccess {
            _profileSyncError.value = null
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "Failed syncing studio profile with Firestore."
            _profileSyncError.value = msg
            postBanner(msg, true)
        }
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun showNotice(message: String, isError: Boolean = false) {
        postBanner(message, isError)
    }

    fun selectProjectForReview(projectId: String?) {
        _selectedReviewProjectId.value = projectId
    }

    fun checkTopicDuplicate(topic: String) {
        _duplicateCheck.value = TopicDuplicateChecker.checkDuplicate(topic, topicHistoryState.value)
    }

    fun discoverFreshTopic(niche: String, language: StudioLanguage, onTopicFound: (String) -> Unit) {
        val profile = (profileState.value as? UiState.Success)?.data ?: UserStudioProfile(userId = currentUserId)
        viewModelScope.launch {
            val result = aiService.discoverFreshTopic(
                niche = niche,
                language = language,
                avoidTopics = topicHistoryState.value.map { it.topic },
                primary = AiProviderType.fromRaw(profile.primaryAiProvider),
                backup = AiProviderType.backupFromRaw(profile.backupAiProvider)
            )
            result.onSuccess { topic ->
                checkTopicDuplicate(topic)
                onTopicFound(topic)
            }.onFailure { err ->
                postBanner(err.localizedMessage ?: "Topic discovery failed.", true)
            }
        }
    }

    fun generateScriptAndSaveProject(
        niche: String,
        language: StudioLanguage,
        durationSec: Int,
        style: String,
        audience: String,
        tone: String,
        topic: String,
        onProjectCreated: (String) -> Unit
    ) {
        val profile = (profileState.value as? UiState.Success)?.data ?: UserStudioProfile(userId = currentUserId)
        viewModelScope.launch {
            _scriptGenState.value = UiState.Loading
            val dupCheck = if (topic.isNotBlank()) {
                TopicDuplicateChecker.checkDuplicate(topic, topicHistoryState.value)
            } else null
            if (dupCheck?.duplicateFound == true) {
                _duplicateCheck.value = dupCheck
            }

            val res = aiService.generateVideoScript(
                niche = niche,
                language = language,
                durationSec = durationSec,
                style = style,
                audience = audience,
                tone = tone,
                topic = topic,
                avoidTopics = topicHistoryState.value.map { it.topic },
                primary = AiProviderType.fromRaw(profile.primaryAiProvider),
                backup = AiProviderType.backupFromRaw(profile.backupAiProvider),
                onProviderSwitchNotice = { msg -> postBanner(msg, false) }
            )

            res.onSuccess { generated ->
                _scriptGenState.value = UiState.Success(generated)
                val project = VideoProject(
                    userId = currentUserId,
                    title = generated.title,
                    description = generated.description,
                    tags = generated.tags,
                    hashtags = generated.hashtags,
                    niche = niche,
                    language = language.name,
                    durationSec = durationSec.toLong(),
                    style = style,
                    audience = audience,
                    tone = tone,
                    topic = generated.topic,
                    hook = generated.hook,
                    scriptText = generated.scriptText,
                    voiceoverText = generated.voiceoverText,
                    scenesJson = json.encodeToString(generated.scenes),
                    thumbnailConcept = generated.thumbnailConcept,
                    thumbnailText = generated.thumbnailHeadline,
                    status = ProjectStatus.SCRIPT_READY.name,
                    aiProviderUsed = generated.providerUsed,
                    musicTrackName = musicLibrary.builtInTracks.firstOrNull { it.id == profile.musicTrackId }?.name ?: "Cyber Pulse",
                    approvedByOwner = false
                )
                repository.createProject(project).onSuccess { newId ->
                    repository.logActivity(
                        type = LogType.GENERATION,
                        title = "Script Generated (${generated.providerUsed})",
                        message = "Created '${generated.title}' in ${language.displayName}.",
                        severity = LogSeverity.SUCCESS,
                        projectId = newId
                    )
                    _selectedReviewProjectId.value = newId
                    onProjectCreated(newId)
                }.onFailure { err ->
                    postBanner(err.localizedMessage ?: "Failed saving script to Firestore", true)
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "AI script generation failed."
                _scriptGenState.value = UiState.Error(msg)
                repository.logActivity(LogType.ERROR, "Script Generation Failed", msg, LogSeverity.ERROR, recoverable = true)
            }
        }
    }

    fun renderProjectVideo(projectId: String) {
        val profile = (profileState.value as? UiState.Success)?.data ?: UserStudioProfile(userId = currentUserId)
        viewModelScope.launch {
            _pipelineState.value = PipelineProgressState(
                running = true,
                projectId = projectId,
                currentStep = 1,
                totalSteps = 10,
                stepTitle = "Step 1/10: Initializing render pipeline",
                percent = 5
            )
            val result = pipelineOrchestrator.runRenderPipeline(projectId, profile) { step, pct, title ->
                _pipelineState.value = PipelineProgressState(
                    running = true,
                    projectId = projectId,
                    currentStep = step,
                    totalSteps = 10,
                    stepTitle = title,
                    percent = pct
                )
            }
            result.onSuccess { proj ->
                _pipelineState.value = PipelineProgressState(running = false, projectId = projectId, currentStep = 10, percent = 100, stepTitle = "Render Complete")
                _selectedReviewProjectId.value = proj.id
                postBanner("Video '${proj.title}' is ready for review!", false)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Render pipeline failed."
                _pipelineState.value = PipelineProgressState(running = false, projectId = projectId, errorMessage = msg)
                postBanner(msg, true)
            }
        }
    }

    fun regenerateThumbnail(project: VideoProject, headlineOverride: String) {
        if (project.status == ProjectStatus.UPLOADED.name) {
            postBanner("Uploaded videos are locked on YouTube and cannot be modified here.", true)
            return
        }
        viewModelScope.launch {
            postBanner("Generating AI thumbnail with Gemini Nano Banana 2.1...", false)
            val res = thumbnailGenerator.generateThumbnail(
                projectId = project.id,
                conceptPrompt = project.thumbnailConcept.ifBlank { project.title },
                headlineText = headlineOverride.ifBlank { project.thumbnailText }
            )
            res.onSuccess { file ->
                repository.updateProject(
                    project.id,
                    mapOf(
                        "thumbnailLocalPath" to file.absolutePath,
                        "thumbnailText" to headlineOverride.take(120)
                    )
                )
                postBanner("Thumbnail updated!", false)
            }.onFailure { err ->
                postBanner("Thumbnail failed: ${err.localizedMessage}", true)
                repository.logActivity(
                    type = LogType.ERROR,
                    title = "Thumbnail Generation Failed",
                    message = err.localizedMessage ?: "Provider error",
                    severity = LogSeverity.ERROR,
                    projectId = project.id,
                    recoverable = true
                )
            }
        }
    }

    fun applyHeadlineToExistingThumbnail(project: VideoProject, newHeadline: String) {
        if (project.status == ProjectStatus.UPLOADED.name) {
            postBanner("Uploaded videos are locked on YouTube and cannot be modified here.", true)
            return
        }
        val path = project.thumbnailLocalPath ?: return
        val file = File(path)
        if (!file.exists()) return
        viewModelScope.launch {
            val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return@launch
            thumbnailGenerator.saveWithHeadlineOverlay(project.id, bmp, newHeadline)
                .onSuccess { updatedFile ->
                    repository.updateProject(
                        project.id,
                        mapOf(
                            "thumbnailLocalPath" to updatedFile.absolutePath,
                            "thumbnailText" to newHeadline.take(120)
                        )
                    )
                    postBanner("Updated thumbnail overlay text.", false)
                }
        }
    }

    fun updateProjectMetadata(projectId: String, title: String, description: String, tagsCsv: String, voiceoverText: String) {
        val currentProj = (projectsState.value as? UiState.Success)?.data?.firstOrNull { it.id == projectId }
        if (currentProj?.status == ProjectStatus.UPLOADED.name) {
            postBanner("Uploaded videos are locked and only live analytics can update.", true)
            return
        }
        viewModelScope.launch {
            val tags = tagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.take(30)
            repository.updateProject(
                projectId,
                mapOf(
                    "title" to title.trim().take(120),
                    "description" to description.take(5000),
                    "tags" to tags,
                    "voiceoverText" to voiceoverText.take(12000)
                )
            ).onSuccess {
                postBanner("Project metadata saved.", false)
            }.onFailure {
                postBanner(it.localizedMessage ?: "Failed to update project", true)
            }
        }
    }

    fun approveFirstVideoAndEnableAutoMode(project: VideoProject) {
        viewModelScope.launch {
            repository.updateProject(
                project.id,
                mapOf(
                    "approvedByOwner" to true,
                    "status" to ProjectStatus.APPROVED.name
                )
            ).onFailure {
                postBanner(it.localizedMessage ?: "Approval update failed", true)
                return@launch
            }
            repository.updateProfileFields(
                mapOf(
                    "firstVideoApproved" to true,
                    "autoModeEnabled" to true,
                    "automationPaused" to false
                )
            ).onSuccess {
                repository.logActivity(
                    type = LogType.REVIEW,
                    title = "First Video Approved & Auto Mode Enabled",
                    message = "Owner explicitly approved '${project.title}'. Automation is now unlocked.",
                    severity = LogSeverity.SUCCESS,
                    projectId = project.id
                )
                postBanner("Approved! Auto Mode is now enabled.", false)
            }.onFailure {
                postBanner(it.localizedMessage ?: "Failed enabling Auto Mode", true)
            }
        }
    }

    fun rejectAndRegenerateProject(project: VideoProject) {
        viewModelScope.launch {
            repository.updateProject(
                project.id,
                mapOf(
                    "approvedByOwner" to false,
                    "status" to ProjectStatus.REJECTED.name,
                    "lastCompletedStep" to 0L
                )
            )
            repository.logActivity(
                type = LogType.REVIEW,
                title = "Video Rejected — Regenerating",
                message = "Owner rejected '${project.title}'. Generating a fresh alternative.",
                severity = LogSeverity.WARNING,
                projectId = project.id,
                recoverable = true
            )
            generateScriptAndSaveProject(
                niche = project.niche,
                language = StudioLanguage.fromRaw(project.language),
                durationSec = project.durationSec.toInt(),
                style = project.style,
                audience = project.audience,
                tone = project.tone,
                topic = "",
                onProjectCreated = { newId -> renderProjectVideo(newId) }
            )
        }
    }

    fun uploadProjectNow(project: VideoProject, privacy: String = "private") {
        val profile = (profileState.value as? UiState.Success)?.data
        if (profile != null && !profile.firstVideoApproved && !project.approvedByOwner) {
            postBanner("Review and approve your first video before uploading.", true)
            return
        }
        val videoFile = project.videoLocalPath?.let { File(it) }
        if (videoFile == null || !videoFile.exists()) {
            postBanner("Render the MP4 video before uploading to YouTube.", true)
            return
        }
        viewModelScope.launch {
            repository.updateProject(project.id, mapOf("status" to ProjectStatus.UPLOADING.name))
            _uploadProgress.value = project.id to 5
            val thumbFile = project.thumbnailLocalPath?.let { File(it) }?.takeIf { it.exists() }
            val result = youTubeService.uploadVideoResumable(
                videoFile = videoFile,
                title = project.title,
                description = buildString {
                    append(project.description)
                    if (project.hashtags.isNotEmpty()) append("\n\n${project.hashtags.joinToString(" ")}")
                },
                tags = project.tags,
                privacyStatus = privacy,
                thumbnailFile = thumbFile
            ) { pct ->
                _uploadProgress.value = project.id to pct
            }
            _uploadProgress.value = null
            result.onSuccess { ytId ->
                repository.updateProject(
                    project.id,
                    mapOf(
                        "status" to ProjectStatus.UPLOADED.name,
                        "youtubeVideoId" to ytId,
                        "youtubePrivacy" to privacy,
                        "errorMessage" to ""
                    )
                )
                repository.logActivity(
                    type = LogType.UPLOAD,
                    title = "Uploaded to YouTube",
                    message = "'${project.title}' uploaded (ID: $ytId, Privacy: $privacy).",
                    severity = LogSeverity.SUCCESS,
                    projectId = project.id
                )
                postBanner("Uploaded to YouTube! Video ID: $ytId", false)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "YouTube upload failed."
                repository.updateProject(
                    project.id,
                    mapOf("status" to ProjectStatus.FAILED.name, "errorMessage" to msg.take(900))
                )
                repository.logActivity(
                    type = LogType.ERROR,
                    title = "YouTube Upload Failed",
                    message = msg,
                    severity = LogSeverity.ERROR,
                    projectId = project.id,
                    recoverable = true
                )
                postBanner(msg, true)
            }
        }
    }

    fun toggleAutoMode(enable: Boolean) {
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        if (enable && !profile.firstVideoApproved) {
            postBanner("You must review and approve your first video before enabling Auto Mode.", true)
            return
        }
        viewModelScope.launch {
            repository.updateProfileFields(
                mapOf(
                    "autoModeEnabled" to enable,
                    "automationPaused" to false
                )
            ).onSuccess {
                repository.logActivity(
                    type = LogType.AUTOMATION,
                    title = if (enable) "Auto Mode Enabled" else "Auto Mode Disabled",
                    message = if (enable) "Automated video production and scheduling active." else "Automation turned off by owner.",
                    severity = LogSeverity.INFO
                )
            }
        }
    }

    fun setAutomationPaused(paused: Boolean) {
        viewModelScope.launch {
            repository.updateProfileFields(mapOf("automationPaused" to paused)).onSuccess {
                repository.logActivity(
                    type = LogType.AUTOMATION,
                    title = if (paused) "Automation Paused" else "Automation Resumed",
                    message = if (paused) "Pending automated jobs paused by owner." else "Automation resumed.",
                    severity = if (paused) LogSeverity.WARNING else LogSeverity.SUCCESS
                )
            }
        }
    }

    fun generateNextAutoVideoNow() {
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        if (!profile.firstVideoApproved) {
            postBanner("Approve your first video before running Auto Production.", true)
            return
        }
        viewModelScope.launch {
            _pipelineState.value = PipelineProgressState(
                running = true,
                currentStep = 1,
                totalSteps = 10,
                stepTitle = "Auto-discovering fresh non-duplicate topic...",
                percent = 8
            )
            val res = pipelineOrchestrator.generateNextAutoVideo(profile) { step, pct, title ->
                _pipelineState.value = PipelineProgressState(
                    running = true,
                    currentStep = step,
                    totalSteps = 10,
                    stepTitle = title,
                    percent = pct
                )
            }
            _pipelineState.value = PipelineProgressState(running = false)
            res.onSuccess { proj ->
                postBanner("Auto-generated '${proj.title}'!", false)
            }.onFailure { err ->
                postBanner(err.localizedMessage ?: "Auto generation failed.", true)
            }
        }
    }

    fun scheduleProjectUpload(project: VideoProject, scheduledAtMillis: Long, timezone: String) {
        val profile = (profileState.value as? UiState.Success)?.data
        if (profile != null && !profile.firstVideoApproved && !project.approvedByOwner) {
            postBanner("Approve your first video before scheduling uploads.", true)
            return
        }
        if (scheduledAtMillis <= System.currentTimeMillis() - 60_000L) {
            postBanner("Scheduled upload time must be in the future.", true)
            return
        }
        viewModelScope.launch {
            val res = repository.createScheduledJob(
                projectId = project.id,
                projectTitle = project.title,
                scheduledAtMillis = scheduledAtMillis,
                timezone = timezone,
                workRequestId = null
            )
            res.onSuccess { jobId ->
                val workId = scheduler.enqueueScheduledUpload(jobId, project.id, scheduledAtMillis)
                repository.updateScheduledJob(jobId, mapOf("workRequestId" to workId.toString()))
                repository.logActivity(
                    type = LogType.SCHEDULER,
                    title = "Upload Scheduled",
                    message = "'${project.title}' queued for $timezone.",
                    severity = LogSeverity.INFO,
                    projectId = project.id
                )
                postBanner("Scheduled '${project.title}' in persistent queue.", false)
            }.onFailure { err ->
                postBanner(err.localizedMessage ?: "Could not schedule job", true)
            }
        }
    }

    fun updateScheduledJobTime(job: ScheduledJob, newMillis: Long) {
        if (newMillis <= System.currentTimeMillis() - 60_000L) {
            postBanner("New schedule time must be in the future.", true)
            return
        }
        viewModelScope.launch {
            scheduler.cancelWorkById(job.workRequestId)
            val newWorkId = scheduler.enqueueScheduledUpload(job.id, job.projectId, newMillis)
            repository.updateScheduledJob(
                job.id,
                mapOf(
                    "scheduledAtMillis" to newMillis,
                    "status" to JobStatus.PENDING.name,
                    "workRequestId" to newWorkId.toString(),
                    "lastError" to ""
                )
            )
            repository.updateProject(job.projectId, mapOf("scheduledAtMillis" to newMillis))
            postBanner("Updated schedule for '${job.projectTitle}'.", false)
        }
    }

    fun cancelScheduledJob(job: ScheduledJob) {
        viewModelScope.launch {
            scheduler.cancelWorkById(job.workRequestId)
            repository.updateScheduledJob(job.id, mapOf("status" to JobStatus.CANCELLED.name))
            val proj = (projectsState.value as? UiState.Success)?.data?.firstOrNull { it.id == job.projectId }
            val restoredStatus = if (proj?.approvedByOwner == true) {
                ProjectStatus.APPROVED.name
            } else {
                ProjectStatus.READY_FOR_REVIEW.name
            }
            repository.updateProject(job.projectId, mapOf("status" to restoredStatus, "scheduledAtMillis" to 0L))
            postBanner("Cancelled scheduled upload for '${job.projectTitle}'.", false)
        }
    }

    fun stopAllPendingJobs() {
        viewModelScope.launch {
            scheduler.cancelAllPendingUploads()
            val jobs = scheduledJobsState.value.filter { it.status == JobStatus.PENDING.name || it.status == JobStatus.RUNNING.name }
            jobs.forEach { job ->
                repository.updateScheduledJob(job.id, mapOf("status" to JobStatus.CANCELLED.name))
            }
            repository.updateProfileFields(mapOf("automationPaused" to true))
            repository.logActivity(
                type = LogType.AUTOMATION,
                title = "All Pending Jobs Stopped",
                message = "Cancelled ${jobs.size} pending job(s) and paused automation.",
                severity = LogSeverity.WARNING
            )
            postBanner("Stopped ${jobs.size} pending job(s).", false)
        }
    }

    // --- Settings, Secrets, AI & Stock Connection Tests ---

    fun saveApiKey(secretId: SecretKeyId, value: String) {
        vault.saveSecret(secretId, value)
        refreshKeyMaskStatuses()
        postBanner("${secretId.label} saved securely in Android Keystore vault.", false)
    }

    fun testAiConnection(provider: AiProviderType) {
        viewModelScope.launch {
            _providerStatuses.value = _providerStatuses.value.toMutableMap().apply {
                put(provider, (this[provider] ?: ProviderConnectionStatus(provider)).copy(testing = true))
            }
            val result = aiService.testConnection(provider)
            _providerStatuses.value = _providerStatuses.value.toMutableMap().apply {
                put(provider, result)
            }
            repository.logActivity(
                type = LogType.API_TEST,
                title = "${provider.displayName} Test",
                message = result.statusMessage,
                severity = if (result.connected) LogSeverity.SUCCESS else LogSeverity.ERROR,
                recoverable = !result.connected
            )
        }
    }

    fun testStockConnection(providerName: String) {
        viewModelScope.launch {
            val res = if (providerName == "Pexels") {
                stockMediaService.testPexelsConnection()
            } else {
                stockMediaService.testPixabayConnection()
            }
            _stockStatuses.value = _stockStatuses.value.toMutableMap().apply {
                put(providerName, res)
            }
            repository.logActivity(
                type = LogType.API_TEST,
                title = "$providerName API Test",
                message = res.message,
                severity = if (res.connected) LogSeverity.SUCCESS else LogSeverity.ERROR,
                recoverable = !res.connected
            )
        }
    }

    fun saveStudioSettings(updates: Map<String, Any?>) {
        viewModelScope.launch {
            repository.updateProfileFields(updates).onSuccess {
                postBanner("Studio settings saved.", false)
            }.onFailure { err ->
                postBanner(err.localizedMessage ?: "Failed saving settings", true)
            }
        }
    }

    fun loadVoicesFor(language: StudioLanguage) {
        viewModelScope.launch {
            voiceEngine.getAvailableVoices(language)
                .onSuccess { list ->
                    _availableVoices.value = list
                    _voiceStatusMessage.value = if (list.isEmpty()) {
                        "Default ${language.displayName} engine ready"
                    } else {
                        "${list.size} ${language.displayName} voice(s) available"
                    }
                }
                .onFailure { err ->
                    _availableVoices.value = emptyList()
                    _voiceStatusMessage.value = err.localizedMessage
                }
        }
    }

    fun previewVoice(sampleText: String, language: StudioLanguage, voiceName: String, speed: Float) {
        viewModelScope.launch {
            voiceEngine.previewVoice(sampleText, language, voiceName, speed)
                .onFailure { err -> postBanner(err.localizedMessage ?: "Voice preview unavailable", true) }
        }
    }

    fun previewMusic(track: MusicTrack, customUri: Uri? = null) {
        viewModelScope.launch {
            musicLibrary.previewTrack(track.id, customUri)
        }
    }

    fun stopAudioPreviews() {
        voiceEngine.stopPreview()
        musicLibrary.stopPreview()
    }

    // --- YouTube OAuth & Analytics Sync ---

    fun connectYouTube(activity: Activity, onNeedConsent: (android.app.PendingIntent) -> Unit) {
        viewModelScope.launch {
            when (val outcome = youTubeService.requestYouTubeAuthorization(activity)) {
                is YouTubeAuthOutcome.Authorized -> syncYouTubeChannel(outcome.accessToken)
                is YouTubeAuthOutcome.NeedsUserConsent -> onNeedConsent(outcome.pendingIntent)
                is YouTubeAuthOutcome.Failed -> postBanner(outcome.message, true)
            }
        }
    }

    fun handleYouTubeConsentResult(data: Intent?) {
        viewModelScope.launch {
            youTubeService.handleAuthorizationActivityResult(data)
                .onSuccess { token -> syncYouTubeChannel(token) }
                .onFailure { err -> postBanner(err.localizedMessage ?: "YouTube OAuth failed", true) }
        }
    }

    fun refreshYouTubeAnalytics() {
        viewModelScope.launch {
            val token = youTubeService.getStoredAccessToken() ?: youTubeService.trySilentRefreshToken()
            if (token.isNullOrBlank()) {
                postBanner("Connect your YouTube channel in Settings first.", true)
                return@launch
            }
            syncYouTubeChannel(token)
            val uploadedProjects = (projectsState.value as? UiState.Success)?.data
                ?.filter { !it.youtubeVideoId.isNullOrBlank() } ?: emptyList()
            val ids = uploadedProjects.mapNotNull { it.youtubeVideoId }
            if (ids.isNotEmpty()) {
                youTubeService.fetchVideosMetrics(ids).onSuccess { metricsList ->
                    metricsList.forEach { m ->
                        val proj = uploadedProjects.firstOrNull { it.youtubeVideoId == m.videoId }
                        if (proj != null) {
                            repository.updateProject(
                                proj.id,
                                mapOf(
                                    "views" to m.viewCount,
                                    "likes" to m.likeCount,
                                    "comments" to m.commentCount,
                                    "youtubePrivacy" to m.privacyStatus
                                )
                            )
                        }
                    }
                    postBanner("Refreshed live YouTube metrics for ${metricsList.size} video(s).", false)
                }.onFailure { err ->
                    postBanner(err.localizedMessage ?: "Failed fetching video stats", true)
                }
            }
        }
    }

    fun disconnectYouTube() {
        viewModelScope.launch {
            youTubeService.disconnect()
            repository.clearYouTubeConnection()
            repository.logActivity(
                type = LogType.API_TEST,
                title = "YouTube Disconnected",
                message = "Revoked local YouTube OAuth token.",
                severity = LogSeverity.INFO
            )
            postBanner("YouTube channel disconnected.", false)
        }
    }

    private suspend fun syncYouTubeChannel(token: String) {
        youTubeService.fetchConnectedChannel(token)
            .onSuccess { ch ->
                repository.updateProfileFields(
                    mapOf(
                        "youtubeConnected" to true,
                        "youtubeChannelId" to ch.channelId,
                        "youtubeChannelName" to ch.title,
                        "youtubeAvatarUrl" to ch.avatarUrl,
                        "youtubeSubscribers" to ch.subscriberCount,
                        "youtubeVideoCount" to ch.videoCount,
                        "youtubeTotalViews" to ch.viewCount
                    )
                )
                repository.logActivity(
                    type = LogType.API_TEST,
                    title = "YouTube Channel Connected",
                    message = "Connected '${ch.title}' (${ch.subscriberCount} subscribers).",
                    severity = LogSeverity.SUCCESS
                )
                postBanner("Connected YouTube channel: ${ch.title}", false)
            }
            .onFailure { err ->
                postBanner(err.localizedMessage ?: "Failed loading YouTube channel info", true)
            }
    }

    private fun refreshKeyMaskStatuses() {
        _providerStatuses.value = _providerStatuses.value.toMutableMap().apply {
            val groqHas = vault.hasSecret(SecretKeyId.GROQ_API_KEY)
            put(
                AiProviderType.GROQ,
                (this[AiProviderType.GROQ] ?: ProviderConnectionStatus(AiProviderType.GROQ)).copy(
                    connected = groqHas,
                    maskedKey = vault.getMaskedPreview(SecretKeyId.GROQ_API_KEY),
                    statusMessage = if (groqHas) "Key saved (tap Test)" else "Key not configured"
                )
            )
            val orHas = vault.hasSecret(SecretKeyId.OPENROUTER_API_KEY)
            put(
                AiProviderType.OPENROUTER,
                (this[AiProviderType.OPENROUTER] ?: ProviderConnectionStatus(AiProviderType.OPENROUTER)).copy(
                    connected = orHas,
                    maskedKey = vault.getMaskedPreview(SecretKeyId.OPENROUTER_API_KEY),
                    statusMessage = if (orHas) "Key saved (tap Test)" else "Key not configured"
                )
            )
        }
        _stockStatuses.value = mapOf(
            "Pexels" to StockTestResult(
                "Pexels",
                vault.hasSecret(SecretKeyId.PEXELS_API_KEY),
                if (vault.hasSecret(SecretKeyId.PEXELS_API_KEY)) "Key saved (tap Test)" else "Key not configured",
                vault.getMaskedPreview(SecretKeyId.PEXELS_API_KEY)
            ),
            "Pixabay" to StockTestResult(
                "Pixabay",
                vault.hasSecret(SecretKeyId.PIXABAY_API_KEY),
                if (vault.hasSecret(SecretKeyId.PIXABAY_API_KEY)) "Key saved (tap Test)" else "Key not configured",
                vault.getMaskedPreview(SecretKeyId.PIXABAY_API_KEY)
            )
        )
    }

    private fun postBanner(message: String, isError: Boolean) {
        _bannerMessage.value = message to isError
    }

    private fun hasFirestoreCause(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.any { it is FirebaseFirestoreException }

    private fun unwrapFirestoreMessage(error: Throwable, fallback: String): String {
        val fe = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fe == null && error is CancellationException) throw error
        Log.w(TAG, fallback, fe ?: error)
        return (fe ?: error).message ?: fallback
    }

    override fun onCleared() {
        super.onCleared()
        voiceEngine.release()
        musicLibrary.stopPreview()
    }
}
