package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.serialization.Serializable

enum class AiProviderType(val displayName: String, val badge: String) {
    GEMINI("Google Gemini (Firebase AI)", "PRIMARY • KEYLESS"),
    GROQ("Groq Cloud API", "FAST LPU • FREE TIER"),
    OPENROUTER("OpenRouter Free Models", "FALLBACK • :FREE"),
    NONE("Disabled", "NO BACKUP");

    companion object {
        fun fromRaw(raw: String?): AiProviderType =
            entries.firstOrNull { it.name == raw } ?: GEMINI

        fun backupFromRaw(raw: String?): AiProviderType =
            entries.firstOrNull { it.name == raw } ?: GROQ
    }
}

enum class StudioLanguage(val displayName: String, val bcp47: String) {
    ENGLISH("English", "en-US"),
    URDU("Urdu", "ur-PK"),
    HINDI("Hindi", "hi-IN");

    companion object {
        fun fromRaw(raw: String?): StudioLanguage =
            entries.firstOrNull { it.name == raw } ?: ENGLISH
    }
}

enum class ProjectStatus(val label: String) {
    DRAFT("Draft"),
    SCRIPT_READY("Script Ready"),
    RENDERING("Rendering"),
    READY_FOR_REVIEW("Waiting Review"),
    APPROVED("Approved"),
    SCHEDULED("Scheduled"),
    UPLOADING("Uploading"),
    UPLOADED("Uploaded"),
    FAILED("Failed"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String?): ProjectStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

enum class JobStatus(val label: String) {
    PENDING("Pending"),
    RUNNING("Running"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): JobStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class LogSeverity {
    INFO, SUCCESS, WARNING, ERROR;

    companion object {
        fun fromRaw(raw: String?): LogSeverity =
            entries.firstOrNull { it.name == raw } ?: INFO
    }
}

enum class LogType {
    GENERATION, RENDER, REVIEW, UPLOAD, SCHEDULER, API_TEST, AUTOMATION, ERROR;

    companion object {
        fun fromRaw(raw: String?): LogType =
            entries.firstOrNull { it.name == raw } ?: INFO_DEFAULT
        private val INFO_DEFAULT = GENERATION
    }
}

@Keep
@IgnoreExtraProperties
data class UserStudioProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Creator",
    val email: String? = null,
    val photoUrl: String? = null,
    val firstVideoApproved: Boolean = false,
    val autoModeEnabled: Boolean = false,
    val automationPaused: Boolean = false,
    val primaryAiProvider: String = AiProviderType.GEMINI.name,
    val backupAiProvider: String = AiProviderType.GROQ.name,
    val defaultNiche: String = "Technology",
    val defaultLanguage: String = StudioLanguage.ENGLISH.name,
    val defaultDurationSec: Long = 45L,
    val defaultResolution: String = "1080x1920",
    val subtitlesEnabled: Boolean = true,
    val ttsVoiceName: String = "",
    val ttsSpeed: Double = 1.0,
    val musicTrackId: String = "cyber_pulse",
    val musicVolume: Double = 0.22,
    val defaultTimezone: String = "Asia/Karachi",
    val dailyUploadLimit: Long = 2L,
    val scheduleHour: Long = 18L,
    val scheduleMinute: Long = 0L,
    val selectedDays: List<String> = listOf("MON", "WED", "FRI"),
    val youtubeConnected: Boolean = false,
    val youtubeChannelId: String? = null,
    val youtubeChannelName: String? = null,
    val youtubeAvatarUrl: String? = null,
    val youtubeSubscribers: Long = 0L,
    val youtubeVideoCount: Long = 0L,
    val youtubeTotalViews: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VideoProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val description: String = "",
    val tags: List<String> = emptyList(),
    val hashtags: List<String> = emptyList(),
    val niche: String = "Technology",
    val language: String = StudioLanguage.ENGLISH.name,
    val durationSec: Long = 45L,
    val style: String = "Fast Facts",
    val audience: String = "Curious Minds",
    val tone: String = "Energetic",
    val topic: String = "",
    val topicNormalized: String = "",
    val hook: String = "",
    val scriptText: String = "",
    val voiceoverText: String = "",
    val scenesJson: String = "[]",
    val thumbnailConcept: String = "",
    val thumbnailText: String = "",
    val thumbnailLocalPath: String? = null,
    val videoLocalPath: String? = null,
    val status: String = ProjectStatus.DRAFT.name,
    val lastCompletedStep: Long = 0L,
    val errorMessage: String? = null,
    val youtubeVideoId: String? = null,
    val youtubePrivacy: String = "private",
    val views: Long = 0L,
    val likes: Long = 0L,
    val comments: Long = 0L,
    val scheduledAtMillis: Long = 0L,
    val aiProviderUsed: String = AiProviderType.GEMINI.name,
    val stockSourceSummary: String = "",
    val musicTrackName: String = "Cyber Pulse",
    val approvedByOwner: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TopicHistoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val topic: String = "",
    val topicNormalized: String = "",
    val niche: String = "Technology",
    val language: String = StudioLanguage.ENGLISH.name,
    val projectId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScheduledJob(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val projectTitle: String = "",
    val scheduledAtMillis: Long = 0L,
    val timezone: String = "Asia/Karachi",
    val status: String = JobStatus.PENDING.name,
    val attemptCount: Long = 0L,
    val lastError: String? = null,
    val workRequestId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ActivityLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val type: String = LogType.GENERATION.name,
    val title: String = "",
    val message: String = "",
    val severity: String = LogSeverity.INFO.name,
    val projectId: String? = null,
    val recoverable: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Serializable
data class SceneItem(
    val sceneIndex: Int = 1,
    val durationSeconds: Int = 6,
    val visualQuery: String = "",
    val narration: String = "",
    val subtitleText: String = "",
    val imageUrl: String? = null,
    val localMediaPath: String? = null,
    val sourceName: String = "",
    val sourceAttribution: String = ""
)

@Serializable
data class ScriptGenerationResult(
    val topic: String,
    val hook: String,
    val scriptText: String,
    val voiceoverText: String,
    val scenes: List<SceneItem>,
    val title: String,
    val description: String,
    val tags: List<String>,
    val hashtags: List<String>,
    val thumbnailConcept: String,
    val thumbnailHeadline: String,
    val providerUsed: String = AiProviderType.GEMINI.name
)

data class ProviderConnectionStatus(
    val provider: AiProviderType,
    val connected: Boolean = false,
    val testing: Boolean = false,
    val statusMessage: String = "Not tested",
    val quotaInfo: String = "Free tier",
    val latencyMs: Long? = null,
    val maskedKey: String = ""
)

data class StockAsset(
    val id: String,
    val provider: String, // "Pexels" or "Pixabay"
    val mediaType: String, // "image" or "video"
    val previewUrl: String,
    val downloadUrl: String,
    val width: Int,
    val height: Int,
    val author: String,
    val licenseNote: String
)

data class MusicTrack(
    val id: String,
    val name: String,
    val mood: String,
    val bpm: Int,
    val license: String,
    val customUriString: String? = null
)

data class TopicDuplicateCheckResult(
    val duplicateFound: Boolean,
    val similarityScore: Double,
    val matchedTopic: String?
)

data class PipelineProgressState(
    val running: Boolean = false,
    val projectId: String? = null,
    val currentStep: Int = 0,
    val totalSteps: Int = 10,
    val stepTitle: String = "",
    val percent: Int = 0,
    val errorMessage: String? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
