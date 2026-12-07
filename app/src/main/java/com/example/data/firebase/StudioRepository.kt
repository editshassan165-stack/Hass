package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.ActivityLog
import com.example.data.model.JobStatus
import com.example.data.model.LogSeverity
import com.example.data.model.LogType
import com.example.data.model.ProjectStatus
import com.example.data.model.ScheduledJob
import com.example.data.model.TopicDuplicateCheckResult
import com.example.data.model.TopicHistoryEntry
import com.example.data.model.UserStudioProfile
import com.example.data.model.VideoProject
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

object TopicDuplicateChecker {
    private val STOP_WORDS = setOf(
        "the", "a", "an", "and", "or", "of", "to", "in", "on", "for", "with", "is", "are",
        "how", "why", "what", "when", "top", "best", "about", "you", "your", "this", "that"
    )

    fun normalizeTopic(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\u0600-\\u06FF\\u0900-\\u097F\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(200)
    }

    fun checkDuplicate(candidate: String, history: List<TopicHistoryEntry>): TopicDuplicateCheckResult {
        val normCandidate = normalizeTopic(candidate)
        if (normCandidate.isBlank() || history.isEmpty()) {
            return TopicDuplicateCheckResult(false, 0.0, null)
        }
        val candTokens = tokenize(normCandidate)
        var bestScore = 0.0
        var bestMatch: String? = null

        for (entry in history) {
            val normExisting = entry.topicNormalized.ifBlank { normalizeTopic(entry.topic) }
            if (normExisting == normCandidate) {
                return TopicDuplicateCheckResult(true, 1.0, entry.topic)
            }
            val existingTokens = tokenize(normExisting)
            if (candTokens.isNotEmpty() && existingTokens.isNotEmpty()) {
                val intersection = candTokens.intersect(existingTokens).size.toDouble()
                val union = candTokens.union(existingTokens).size.toDouble()
                val jaccard = if (union > 0) intersection / union else 0.0
                if (jaccard > bestScore) {
                    bestScore = jaccard
                    bestMatch = entry.topic
                }
            }
        }
        return TopicDuplicateCheckResult(
            duplicateFound = bestScore >= 0.62,
            similarityScore = bestScore,
            matchedTopic = bestMatch
        )
    }

    private fun tokenize(normalized: String): Set<String> {
        return normalized.split(" ")
            .map { it.trim() }
            .filter { it.length > 1 && it !in STOP_WORDS }
            .toSet()
    }
}

class StudioRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    suspend fun ensureUserProfileExists(
        userId: String,
        displayName: String,
        email: String?,
        photoUrl: String?
    ): Result<UserStudioProfile> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(
                    UserStudioProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserStudioProfile(userId = uid, displayName = displayName.ifBlank { "Creator" })
                Result.success(existing)
            } else {
                val safeName = displayName.trim().ifBlank { "Hassan Creator" }.take(100)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to email?.take(150),
                    "photoUrl" to photoUrl?.take(500),
                    "firstVideoApproved" to false,
                    "autoModeEnabled" to false,
                    "automationPaused" to false,
                    "primaryAiProvider" to "GEMINI",
                    "backupAiProvider" to "GROQ",
                    "defaultNiche" to "Technology",
                    "defaultLanguage" to "ENGLISH",
                    "defaultDurationSec" to 45L,
                    "defaultResolution" to "1080x1920",
                    "subtitlesEnabled" to true,
                    "ttsVoiceName" to "",
                    "ttsSpeed" to 1.0,
                    "musicTrackId" to "cyber_pulse",
                    "musicVolume" to 0.22,
                    "defaultTimezone" to "Asia/Karachi",
                    "dailyUploadLimit" to 2L,
                    "scheduleHour" to 18L,
                    "scheduleMinute" to 0L,
                    "selectedDays" to listOf("MON", "WED", "FRI"),
                    "youtubeConnected" to false,
                    "youtubeSubscribers" to 0L,
                    "youtubeVideoCount" to 0L,
                    "youtubeTotalViews" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
                val created = docRef.get().await().toObject(
                    UserStudioProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserStudioProfile(userId = uid, displayName = safeName)
                Result.success(created)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeProfile(userId: String): Flow<UserStudioProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            UserStudioProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.GET, docRef.path, uid)
                    throw error
                }
        )
    }

    fun observeProjects(userId: String): Flow<List<VideoProject>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/projects"
        emitAll(
            db.collection("users").document(uid).collection("projects")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        VideoProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeTopicHistory(userId: String): Flow<List<TopicHistoryEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/topics"
        emitAll(
            db.collection("users").document(uid).collection("topics")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        TopicHistoryEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeScheduledJobs(userId: String): Flow<List<ScheduledJob>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/scheduled_jobs"
        emitAll(
            db.collection("users").document(uid).collection("scheduled_jobs")
                .orderBy("scheduledAtMillis", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        ScheduledJob::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeActivityLogs(userId: String): Flow<List<ActivityLog>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/activity_logs"
        emitAll(
            db.collection("users").document(uid).collection("activity_logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(60)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        ActivityLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun updateProfileFields(fields: Map<String, Any?>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docPath = "users/$uid"
        return try {
            val payload = fields.toMutableMap().apply {
                this["updatedAt"] = FieldValue.serverTimestamp()
            }.filterValues { it != null } as Map<String, Any>
            db.document(docPath).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearYouTubeConnection(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docPath = "users/$uid"
        return try {
            db.document(docPath).update(
                mapOf(
                    "youtubeConnected" to false,
                    "youtubeChannelId" to FieldValue.delete(),
                    "youtubeChannelName" to FieldValue.delete(),
                    "youtubeAvatarUrl" to FieldValue.delete(),
                    "youtubeSubscribers" to 0L,
                    "youtubeVideoCount" to 0L,
                    "youtubeTotalViews" to 0L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createProject(project: VideoProject): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val colRef = db.collection("users").document(uid).collection("projects")
        val docRef = colRef.document()
        return try {
            val norm = TopicDuplicateChecker.normalizeTopic(project.topic)
                .ifBlank { "untitled_${System.currentTimeMillis()}" }
            val payload = mapOf(
                "userId" to uid,
                "title" to project.title.trim().ifBlank { "Untitled Short" }.take(120),
                "description" to project.description.take(5000),
                "tags" to project.tags.take(30),
                "hashtags" to project.hashtags.take(15),
                "niche" to project.niche.ifBlank { "Technology" }.take(60),
                "language" to project.language,
                "durationSec" to project.durationSec.coerceIn(15L, 180L),
                "style" to project.style.take(60),
                "audience" to project.audience.take(80),
                "tone" to project.tone.take(60),
                "topic" to project.topic.trim().ifBlank { project.title }.take(200),
                "topicNormalized" to norm,
                "hook" to project.hook.take(500),
                "scriptText" to project.scriptText.take(12000),
                "voiceoverText" to project.voiceoverText.take(12000),
                "scenesJson" to project.scenesJson.take(20000),
                "thumbnailConcept" to project.thumbnailConcept.take(1000),
                "thumbnailText" to project.thumbnailText.take(120),
                "thumbnailLocalPath" to project.thumbnailLocalPath?.take(500),
                "videoLocalPath" to project.videoLocalPath?.take(500),
                "status" to project.status,
                "lastCompletedStep" to project.lastCompletedStep.coerceIn(0L, 10L),
                "errorMessage" to project.errorMessage?.take(1000),
                "youtubeVideoId" to project.youtubeVideoId?.take(64),
                "youtubePrivacy" to project.youtubePrivacy,
                "views" to project.views.coerceAtLeast(0L),
                "likes" to project.likes.coerceAtLeast(0L),
                "comments" to project.comments.coerceAtLeast(0L),
                "scheduledAtMillis" to project.scheduledAtMillis.coerceAtLeast(0L),
                "aiProviderUsed" to project.aiProviderUsed.take(40),
                "stockSourceSummary" to project.stockSourceSummary.take(1000),
                "musicTrackName" to project.musicTrackName.take(120),
                "approvedByOwner" to project.approvedByOwner,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()

            // Save topic history entry for duplicate prevention
            val topicRef = db.collection("users").document(uid).collection("topics").document()
            topicRef.set(
                mapOf(
                    "userId" to uid,
                    "topic" to project.topic.trim().ifBlank { project.title }.take(200),
                    "topicNormalized" to norm,
                    "niche" to project.niche.ifBlank { "Technology" }.take(60),
                    "language" to project.language,
                    "projectId" to docRef.id,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateProject(projectId: String, updates: Map<String, Any?>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docPath = "users/$uid/projects/$projectId"
        return try {
            require(projectId.isNotBlank())
            val payload = updates.toMutableMap().apply {
                this["updatedAt"] = FieldValue.serverTimestamp()
            }.filterValues { it != null } as Map<String, Any>
            db.document(docPath).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun getProject(projectId: String): Result<VideoProject?> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docPath = "users/$uid/projects/$projectId"
        return try {
            val snap = db.document(docPath).get().await()
            val project = snap.toObject(
                VideoProject::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(project)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun getTopicHistoryOnce(): List<TopicHistoryEntry> {
        val uid = auth.currentUser?.uid ?: return emptyList()
        return try {
            db.collection("users").document(uid).collection("topics")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .get()
                .await()
                .toObjects(
                    TopicHistoryEntry::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users/$uid/topics")
            emptyList()
        }
    }

    suspend fun createScheduledJob(
        projectId: String,
        projectTitle: String,
        scheduledAtMillis: Long,
        timezone: String,
        workRequestId: String?
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val colRef = db.collection("users").document(uid).collection("scheduled_jobs")
        val docRef = colRef.document()
        return try {
            // Prevent duplicate PENDING/RUNNING jobs for the same project
            val existingPending = colRef
                .whereEqualTo("projectId", projectId)
                .whereIn("status", listOf(JobStatus.PENDING.name, JobStatus.RUNNING.name))
                .get()
                .await()
            if (!existingPending.isEmpty) {
                return Result.failure(IllegalStateException("A scheduled upload job already exists for this video."))
            }

            val payload = mapOf(
                "userId" to uid,
                "projectId" to projectId,
                "projectTitle" to projectTitle.trim().ifBlank { "Scheduled Short" }.take(120),
                "scheduledAtMillis" to scheduledAtMillis,
                "timezone" to timezone.ifBlank { "Asia/Karachi" }.take(60),
                "status" to JobStatus.PENDING.name,
                "attemptCount" to 0L,
                "workRequestId" to workRequestId?.take(100),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()

            updateProject(
                projectId,
                mapOf(
                    "status" to ProjectStatus.SCHEDULED.name,
                    "scheduledAtMillis" to scheduledAtMillis
                )
            )
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateScheduledJob(jobId: String, updates: Map<String, Any?>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docPath = "users/$uid/scheduled_jobs/$jobId"
        return try {
            val payload = updates.toMutableMap().apply {
                this["updatedAt"] = FieldValue.serverTimestamp()
            }.filterValues { it != null } as Map<String, Any>
            db.document(docPath).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun logActivity(
        type: LogType,
        title: String,
        message: String,
        severity: LogSeverity,
        projectId: String? = null,
        recoverable: Boolean = false
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("users").document(uid).collection("activity_logs").document()
        return try {
            val payload = mapOf(
                "userId" to uid,
                "type" to type.name,
                "title" to title.trim().ifBlank { type.name }.take(120),
                "message" to message.trim().ifBlank { "-" }.take(1000),
                "severity" to severity.name,
                "projectId" to projectId?.take(128),
                "recoverable" to recoverable,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docPath = "users/$uid/projects/$projectId"
        return try {
            db.document(docPath).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun unwrapAndLog(error: Throwable, op: OperationType, path: String, expectedUid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
        Log.w("StudioRepo", "Stream error on $path", firestoreError ?: error)
    }
}
