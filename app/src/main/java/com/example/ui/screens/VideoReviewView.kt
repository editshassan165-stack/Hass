package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.rememberAsyncImagePainter
import com.example.data.model.PipelineProgressState
import com.example.data.model.ProjectStatus
import com.example.data.model.UserStudioProfile
import com.example.data.model.VideoProject
import com.example.ui.components.GlowSurfaceCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanHighlight
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.SoftGray
import com.example.ui.theme.VioletAccent
import java.io.File

@Composable
fun VideoReviewView(
    project: VideoProject,
    profile: UserStudioProfile?,
    pipelineState: PipelineProgressState,
    uploadProgress: Pair<String, Int>? = null,
    onRenderOrRetry: () -> Unit,
    onApproveAndEnableAuto: () -> Unit,
    onRejectAndRegenerate: () -> Unit,
    onSaveMeta: (title: String, description: String, tagsCsv: String, voiceoverText: String) -> Unit,
    onRegenerateThumbnail: (headline: String) -> Unit,
    onApplyHeadlineOverlay: (headline: String) -> Unit,
    onUploadNow: (privacy: String) -> Unit
) {
    var title by remember(project.id, project.title) { mutableStateOf(project.title) }
    var description by remember(project.id, project.description) { mutableStateOf(project.description) }
    var tagsCsv by remember(project.id, project.tags) { mutableStateOf(project.tags.joinToString(", ")) }
    var voiceoverText by remember(project.id, project.voiceoverText) { mutableStateOf(project.voiceoverText) }
    var thumbHeadline by remember(project.id, project.thumbnailText) { mutableStateOf(project.thumbnailText) }
    var privacy by remember(project.id) { mutableStateOf(project.youtubePrivacy.ifBlank { "private" }) }

    val videoFile = project.videoLocalPath?.let { File(it) }?.takeIf { it.exists() }
    val thumbFile = project.thumbnailLocalPath?.let { File(it) }?.takeIf { it.exists() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavyBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "VIDEO REVIEW & APPROVAL",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "AI Provider: ${project.aiProviderUsed} • ${project.language} • ${project.durationSec}s",
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftGray
                    )
                }
                StatusPill(
                    label = ProjectStatus.fromRaw(project.status).label.uppercase(),
                    color = when (ProjectStatus.fromRaw(project.status)) {
                        ProjectStatus.APPROVED, ProjectStatus.UPLOADED -> EmeraldSuccess
                        ProjectStatus.READY_FOR_REVIEW -> AmberWarning
                        ProjectStatus.FAILED, ProjectStatus.REJECTED -> CoralError
                        else -> CyanHighlight
                    }
                )
            }
        }

        // Render Progress or Render Trigger
        if (pipelineState.running && pipelineState.projectId == project.id) {
            item {
                GlowSurfaceCard(accentColor = CyanHighlight) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(pipelineState.stepTitle, style = MaterialTheme.typography.titleSmall, color = CyanHighlight)
                        LinearProgressIndicator(
                            progress = { pipelineState.percent / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        } else if (videoFile == null || project.status == ProjectStatus.FAILED.name || project.status == ProjectStatus.SCRIPT_READY.name) {
            item {
                GlowSurfaceCard(accentColor = ElectricBlue) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (project.status == ProjectStatus.FAILED.name) {
                                "Render Failed at Step ${project.lastCompletedStep}/10"
                            } else {
                                "Ready to Render 9:16 Vertical MP4"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (project.status == ProjectStatus.FAILED.name) CoralError else CyanHighlight
                        )
                        if (!project.errorMessage.isNullOrBlank()) {
                            Text(
                                text = project.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralError
                            )
                        }
                        Button(
                            onClick = onRenderOrRetry,
                            colors = ButtonDefaults.buttonColors(containerColor = CyanHighlight, contentColor = DeepNavyBg),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("render_video_button")
                        ) {
                            Icon(Icons.Default.Movie, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (project.lastCompletedStep > 0) "Resume Render from Step ${project.lastCompletedStep}" else "Render 9:16 Video Now",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Real ExoPlayer Vertical Video Preview
        if (videoFile != null) {
            item {
                GlowSurfaceCard(accentColor = CyanHighlight) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("VERTICAL 9:16 VIDEO PREVIEW", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                        VideoPreviewPlayer(
                            videoFile = videoFile,
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .aspectRatio(9f / 16f)
                                .align(Alignment.CenterHorizontally)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, CyanHighlight.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        )
                        if (project.stockSourceSummary.isNotBlank()) {
                            Text(
                                text = "Sources: ${project.stockSourceSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftGray
                            )
                        }
                        Text(
                            text = "Music: ${project.musicTrackName} (Speech-Ducked)",
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftGray
                        )
                    }
                }
            }
        }

        // First Video Approval & Auto Mode Unlock Gate
        if (project.status != ProjectStatus.UPLOADED.name) {
            item {
                GlowSurfaceCard(accentColor = EmeraldSuccess) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (profile?.firstVideoApproved == true) "OWNER APPROVAL GATE" else "FIRST VIDEO APPROVAL REQUIRED",
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldSuccess
                        )
                        Text(
                            text = "Inspect narration, subtitles, stock visuals, title, description, and thumbnail above before approving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftGray
                        )
                        Button(
                            onClick = onApproveAndEnableAuto,
                            enabled = videoFile != null,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess, contentColor = DeepNavyBg),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("approve_enable_auto_button")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (profile?.firstVideoApproved == true) "APPROVE VIDEO" else "APPROVE & ENABLE AUTO MODE",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = onRejectAndRegenerate,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralError),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("reject_regenerate_button")
                        ) {
                            Icon(Icons.Default.ThumbDown, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("REJECT & REGENERATE", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        val isLockedUploaded = project.status == ProjectStatus.UPLOADED.name

        // Thumbnail Studio
        item {
            GlowSurfaceCard(accentColor = VioletAccent) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("THUMBNAIL STUDIO", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                    Text(
                        text = "Concept: ${project.thumbnailConcept}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftGray
                    )
                    if (thumbFile != null) {
                        Image(
                            painter = rememberAsyncImagePainter(thumbFile),
                            contentDescription = "Generated Video Thumbnail",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth(0.6f)
                                .aspectRatio(9f / 16f)
                                .align(Alignment.CenterHorizontally)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DeepNavyBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No AI thumbnail generated yet. Tap Generate below.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftGray
                            )
                        }
                    }
                    OutlinedTextField(
                        value = thumbHeadline,
                        onValueChange = { if (!isLockedUploaded) thumbHeadline = it },
                        enabled = !isLockedUploaded,
                        label = { Text("Thumbnail Headline Text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!isLockedUploaded) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onRegenerateThumbnail(thumbHeadline) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("regenerate_thumbnail_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("AI Thumbnail")
                            }
                            if (thumbFile != null) {
                                OutlinedButton(
                                    onClick = { onApplyHeadlineOverlay(thumbHeadline) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Update Text")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Editable Metadata & Script
        item {
            GlowSurfaceCard(accentColor = ElectricBlue) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isLockedUploaded) "SEO METADATA & NARRATION (UPLOADED LOCK)" else "SEO METADATA & NARRATION",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanHighlight
                    )
                    if (isLockedUploaded) {
                        Text(
                            text = "This video is already uploaded to YouTube (ID: ${project.youtubeVideoId ?: "-"}). Metadata edits are locked to protect live analytics.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldSuccess
                        )
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { if (!isLockedUploaded) title = it },
                        enabled = !isLockedUploaded,
                        label = { Text("YouTube Title") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (!isLockedUploaded) description = it },
                        enabled = !isLockedUploaded,
                        label = { Text("SEO Description") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tagsCsv,
                        onValueChange = { if (!isLockedUploaded) tagsCsv = it },
                        enabled = !isLockedUploaded,
                        label = { Text("Tags (comma separated)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = voiceoverText,
                        onValueChange = { if (!isLockedUploaded) voiceoverText = it },
                        enabled = !isLockedUploaded,
                        label = { Text("Voiceover Script") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!isLockedUploaded) {
                        OutlinedButton(
                            onClick = { onSaveMeta(title, description, tagsCsv, voiceoverText) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_metadata_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Edits")
                        }
                    }
                }
            }
        }

        // Direct YouTube Upload Section
        if (videoFile != null && project.status != ProjectStatus.UPLOADED.name) {
            item {
                GlowSurfaceCard(accentColor = CyanHighlight) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("UPLOAD TO YOUTUBE", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("private", "unlisted", "public").forEach { p ->
                                FilterChip(
                                    selected = privacy == p,
                                    onClick = { privacy = p },
                                    label = { Text(p.uppercase()) }
                                )
                            }
                        }
                        val isUploadingThis = uploadProgress?.first == project.id
                        if (isUploadingThis && uploadProgress != null) {
                            LinearProgressIndicator(
                                progress = { uploadProgress.second / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = ElectricBlue
                            )
                            Text(
                                text = "Uploading MP4 & thumbnail (${uploadProgress.second}%)...",
                                style = MaterialTheme.typography.bodySmall,
                                color = CyanHighlight
                            )
                        }
                        Button(
                            onClick = { onUploadNow(privacy) },
                            enabled = !isUploadingThis && (profile?.firstVideoApproved == true || project.approvedByOwner),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("review_upload_now_button")
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isUploadingThis -> "Uploading to YouTube..."
                                    profile?.firstVideoApproved == true || project.approvedByOwner -> "Upload to YouTube ($privacy)"
                                    else -> "Approve Video Above Before Uploading"
                                }
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun VideoPreviewPlayer(videoFile: File, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(videoFile.absolutePath, videoFile.lastModified()) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            prepare()
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
            }
        },
        modifier = modifier
    )
}
