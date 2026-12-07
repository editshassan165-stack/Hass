package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ActivityLog
import com.example.data.model.AiProviderType
import com.example.data.model.JobStatus
import com.example.data.model.LogSeverity
import com.example.data.model.PipelineProgressState
import com.example.data.model.ProjectStatus
import com.example.data.model.ProviderConnectionStatus
import com.example.data.model.ScheduledJob
import com.example.data.model.UiState
import com.example.data.model.UserStudioProfile
import com.example.data.model.VideoProject
import com.example.ui.components.GlowSurfaceCard
import com.example.ui.components.HassanAiLogo
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CharcoalSurfaceVariant
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanHighlight
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.OutlineGlow
import com.example.ui.theme.SoftGray
import com.example.ui.theme.VioletAccent

@Composable
fun HomeScreen(
    profileState: UiState<UserStudioProfile>,
    projectsState: UiState<List<VideoProject>>,
    profileSyncError: String? = null,
    jobs: List<ScheduledJob>,
    logs: List<ActivityLog>,
    providerStatuses: Map<AiProviderType, ProviderConnectionStatus>,
    pipelineState: PipelineProgressState,
    uploadProgress: Pair<String, Int>?,
    onCreateVideoClick: () -> Unit,
    onAutoControlClick: () -> Unit,
    onUploadNowClick: (VideoProject?) -> Unit,
    onScheduleClick: () -> Unit,
    onReviewVideosClick: (VideoProject?) -> Unit,
    onOpenNotifications: () -> Unit,
    onConnectYouTubeClick: () -> Unit,
    onRetrySync: () -> Unit = {}
) {
    val profile = (profileState as? UiState.Success)?.data
    val projects = (projectsState as? UiState.Success)?.data ?: emptyList()
    val syncErrorText = (profileState as? UiState.Error)?.message
        ?: (projectsState as? UiState.Error)?.message
        ?: profileSyncError

    val uploadedCount = projects.count { it.status == ProjectStatus.UPLOADED.name }
    val waitingReviewProjects = projects.filter { it.status == ProjectStatus.READY_FOR_REVIEW.name }
    val scheduledCount = jobs.count { it.status == JobStatus.PENDING.name || it.status == JobStatus.RUNNING.name }
    val generatedCount = projects.size
    val readyToUpload = projects.firstOrNull {
        it.status == ProjectStatus.APPROVED.name && !it.videoLocalPath.isNullOrBlank()
    }
    val unreadErrorCount = logs.count { it.severity == LogSeverity.ERROR.name }.coerceAtMost(99)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavyBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Header Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HassanAiLogo(compact = false)
                IconButton(
                    onClick = onOpenNotifications,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(CharcoalSurfaceVariant)
                        .border(1.dp, OutlineGlow, CircleShape)
                        .testTag("notifications_button")
                ) {
                    BadgedBox(
                        badge = {
                            if (unreadErrorCount > 0) {
                                Badge(containerColor = CoralError) {
                                    Text("$unreadErrorCount")
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = "Notifications & Activity Log",
                            tint = CyanHighlight
                        )
                    }
                }
            }
        }

        // Hero Command Status Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, CyanHighlight.copy(alpha = 0.4f), RoundedCornerShape(22.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hassan_hero_banner),
                    contentDescription = "Hassan AI Command Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.35f)
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    DeepNavyBg.copy(alpha = 0.94f),
                                    CharcoalSurfaceVariant.copy(alpha = 0.78f)
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val (autoLabel, autoColor) = when {
                            syncErrorText != null && profile == null -> "SYNC ERROR" to CoralError
                            profile == null -> "SYNCING..." to SoftGray
                            !profile.firstVideoApproved -> "APPROVAL GATE" to AmberWarning
                            profile.automationPaused -> "AUTO PAUSED" to AmberWarning
                            profile.autoModeEnabled -> "AUTO ACTIVE" to EmeraldSuccess
                            else -> "MANUAL MODE" to CyanHighlight
                        }
                        StatusPill(label = autoLabel, color = autoColor)

                        val ytConnected = profile?.youtubeConnected == true
                        StatusPill(
                            label = if (ytConnected) "YOUTUBE LIVE" else "YT DISCONNECTED",
                            color = if (ytConnected) EmeraldSuccess else CoralError
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (profile?.youtubeConnected == true && !profile.youtubeAvatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = profile.youtubeAvatarUrl,
                                contentDescription = "YouTube Channel Avatar",
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, CyanHighlight, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (profile?.youtubeConnected == true) {
                                    profile.youtubeChannelName ?: "Connected Channel"
                                } else {
                                    "Connect Your YouTube Channel"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (profile?.youtubeConnected == true) {
                                    "${profile.youtubeSubscribers} subs • ${profile.youtubeVideoCount} videos • ${profile.youtubeTotalViews} views"
                                } else {
                                    "Link Google OAuth in Settings to enable real YouTube Shorts uploads & analytics."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftGray
                            )
                        }
                        if (profile?.youtubeConnected != true) {
                            Button(
                                onClick = onConnectYouTubeClick,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricBlue,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("home_connect_youtube_button")
                            ) {
                                Text("Connect", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    if (profile != null && !profile.firstVideoApproved) {
                        Text(
                            text = "Safety Rule: Generate & review your first video before Auto Mode can unlock.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarning
                        )
                    }
                }
            }
        }

        if (syncErrorText != null) {
            item {
                GlowSurfaceCard(accentColor = CoralError) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "STUDIO SYNC ISSUE",
                            style = MaterialTheme.typography.labelMedium,
                            color = CoralError
                        )
                        Text(
                            text = syncErrorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Button(
                            onClick = onRetrySync,
                            colors = ButtonDefaults.buttonColors(containerColor = CoralError, contentColor = Color.White),
                            modifier = Modifier.testTag("retry_sync_button")
                        ) {
                            Text("Retry Sync")
                        }
                    }
                }
            }
        }

        // Active Pipeline or Upload Progress Banner
        if (pipelineState.running) {
            item {
                GlowSurfaceCard(accentColor = CyanHighlight) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "VIDEO PIPELINE RUNNING",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanHighlight
                            )
                            Text(
                                text = "${pipelineState.percent}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanHighlight
                            )
                        }
                        LinearProgressIndicator(
                            progress = { pipelineState.percent / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = CyanHighlight,
                            trackColor = DeepNavyBg
                        )
                        Text(
                            text = pipelineState.stepTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftGray
                        )
                    }
                }
            }
        }

        if (uploadProgress != null) {
            item {
                GlowSurfaceCard(accentColor = ElectricBlue) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "UPLOADING TO YOUTUBE (${uploadProgress.second}%)",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanHighlight
                        )
                        LinearProgressIndicator(
                            progress = { uploadProgress.second / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = ElectricBlue,
                            trackColor = DeepNavyBg
                        )
                    }
                }
            }
        }

        // Real-Time KPI Grid (2x2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiCard(
                        title = "Uploaded",
                        value = "$uploadedCount",
                        accent = EmeraldSuccess,
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        title = "Waiting Review",
                        value = "${waitingReviewProjects.size}",
                        accent = AmberWarning,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiCard(
                        title = "Scheduled",
                        value = "$scheduledCount",
                        accent = VioletAccent,
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        title = "Generated",
                        value = "$generatedCount",
                        accent = CyanHighlight,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 5 Main Action Control Cards
        item {
            Text(
                text = "STUDIO COMMANDS",
                style = MaterialTheme.typography.labelMedium,
                color = SoftGray
            )
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ControlActionCard(
                        title = "CREATE VIDEO",
                        subtitle = "AI Script & Render",
                        icon = Icons.Default.AutoAwesome,
                        accent = CyanHighlight,
                        testTag = "card_create_video",
                        onClick = onCreateVideoClick,
                        modifier = Modifier.weight(1f)
                    )
                    ControlActionCard(
                        title = "AUTO CONTROL",
                        subtitle = if (profile?.autoModeEnabled == true) "Auto Active" else "Configure Auto",
                        icon = Icons.Default.Bolt,
                        accent = VioletAccent,
                        testTag = "card_auto_control",
                        onClick = onAutoControlClick,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ControlActionCard(
                        title = "UPLOAD NOW",
                        subtitle = readyToUpload?.title?.take(18) ?: "Publish Ready Video",
                        icon = Icons.Default.CloudUpload,
                        accent = EmeraldSuccess,
                        testTag = "card_upload_now",
                        onClick = { onUploadNowClick(readyToUpload) },
                        modifier = Modifier.weight(1f)
                    )
                    ControlActionCard(
                        title = "SCHEDULE VIDEO",
                        subtitle = "Queue & Timezone",
                        icon = Icons.Default.Schedule,
                        accent = ElectricBlue,
                        testTag = "card_schedule_video",
                        onClick = onScheduleClick,
                        modifier = Modifier.weight(1f)
                    )
                }
                ControlActionCard(
                    title = "REVIEW VIDEOS (${waitingReviewProjects.size})",
                    subtitle = waitingReviewProjects.firstOrNull()?.title ?: "Inspect narration, subtitles, thumbnail & approve",
                    icon = Icons.Default.RateReview,
                    accent = AmberWarning,
                    testTag = "card_review_videos",
                    onClick = { onReviewVideosClick(waitingReviewProjects.firstOrNull() ?: projects.firstOrNull()) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // AI Provider Status & Quota Warnings
        item {
            GlowSurfaceCard(accentColor = ElectricBlue) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AI PROVIDER STATUS",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanHighlight
                        )
                        Text(
                            text = "Primary: ${profile?.primaryAiProvider ?: "GEMINI"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SoftGray
                        )
                    }
                    providerStatuses.values.forEach { st ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = st.provider.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${st.statusMessage} • ${st.quotaInfo}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SoftGray,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (st.testing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                StatusPill(
                                    label = if (st.connected) "ONLINE" else "OFFLINE",
                                    color = if (st.connected) EmeraldSuccess else AmberWarning
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Upload History
        item {
            Text(
                text = "RECENT PROJECTS & UPLOADS",
                style = MaterialTheme.typography.labelMedium,
                color = SoftGray
            )
        }
        if (projects.isEmpty()) {
            item {
                GlowSurfaceCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.img_studio_empty_video),
                            contentDescription = "Empty studio illustration",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "No videos generated yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Tap CREATE VIDEO to produce your first 9:16 AI Short for review.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftGray
                            )
                        }
                    }
                }
            }
        } else {
            items(projects.take(4), key = { it.id }) { proj ->
                GlowSurfaceCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onReviewVideosClick(proj) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (proj.status == ProjectStatus.UPLOADED.name) Icons.Default.PlayCircle else Icons.Default.VideoLibrary,
                            contentDescription = null,
                            tint = CyanHighlight,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = proj.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${proj.niche} • ${proj.language} • ${proj.durationSec}s",
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftGray
                            )
                        }
                        val statusColor = when (ProjectStatus.fromRaw(proj.status)) {
                            ProjectStatus.UPLOADED, ProjectStatus.APPROVED -> EmeraldSuccess
                            ProjectStatus.READY_FOR_REVIEW -> AmberWarning
                            ProjectStatus.FAILED, ProjectStatus.REJECTED -> CoralError
                            else -> CyanHighlight
                        }
                        StatusPill(label = ProjectStatus.fromRaw(proj.status).label.uppercase(), color = statusColor)
                    }
                }
            }
        }

        // Latest Automation Activity
        item {
            Text(
                text = "LATEST AUTOMATION ACTIVITY",
                style = MaterialTheme.typography.labelMedium,
                color = SoftGray
            )
        }
        items(logs.take(4), key = { it.id }) { log ->
            val sevColor = when (LogSeverity.fromRaw(log.severity)) {
                LogSeverity.SUCCESS -> EmeraldSuccess
                LogSeverity.WARNING -> AmberWarning
                LogSeverity.ERROR -> CoralError
                LogSeverity.INFO -> CyanHighlight
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CharcoalSurfaceVariant)
                    .border(1.dp, OutlineGlow.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(sevColor)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = log.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = log.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftGray,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlowSurfaceCard(modifier = modifier, accentColor = accent) {
        Column {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = accent
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = SoftGray
            )
        }
    }
}

@Composable
private fun ControlActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.16f), CharcoalSurfaceVariant)
                )
            )
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag(testTag)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = title, tint = accent)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SoftGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
