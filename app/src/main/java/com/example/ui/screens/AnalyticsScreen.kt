package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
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

@Composable
fun AnalyticsScreen(
    profile: UserStudioProfile?,
    projects: List<VideoProject>,
    onRefreshMetrics: () -> Unit,
    onConnectYouTube: () -> Unit
) {
    val uploadedVideos = projects.filter {
        it.status == ProjectStatus.UPLOADED.name || !it.youtubeVideoId.isNullOrBlank()
    }
    val totalViewsTracked = uploadedVideos.sumOf { it.views }
    val totalLikesTracked = uploadedVideos.sumOf { it.likes }
    val totalCommentsTracked = uploadedVideos.sumOf { it.comments }
    val bestVideo = uploadedVideos.maxByOrNull { it.views }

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
                        text = "CHANNEL ANALYTICS",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Live performance fetched directly from YouTube Data API v3.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftGray
                    )
                }
                OutlinedButton(
                    onClick = onRefreshMetrics,
                    modifier = Modifier.testTag("refresh_analytics_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh metrics", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sync")
                }
            }
        }

        // Channel Summary Card
        item {
            GlowSurfaceCard(accentColor = if (profile?.youtubeConnected == true) EmeraldSuccess else AmberWarning) {
                if (profile?.youtubeConnected == true) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!profile.youtubeAvatarUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = profile.youtubeAvatarUrl,
                                    contentDescription = "YouTube Channel Avatar",
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, CyanHighlight, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.youtubeChannelName ?: "YouTube Channel",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Channel ID: ${profile.youtubeChannelId ?: "-"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SoftGray
                                )
                            }
                            StatusPill(label = "CONNECTED", color = EmeraldSuccess)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            ChannelMetric("Subscribers", "${profile.youtubeSubscribers}", CyanHighlight)
                            ChannelMetric("Channel Views", "${profile.youtubeTotalViews}", ElectricBlue)
                            ChannelMetric("Videos", "${profile.youtubeVideoCount}", VioletAccent)
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "YouTube Channel Not Connected",
                            style = MaterialTheme.typography.titleMedium,
                            color = AmberWarning
                        )
                        Text(
                            text = "Connect your YouTube channel via Google OAuth to view real channel subscribers, views, likes, and comments. No fake metrics are shown.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftGray
                        )
                        Button(
                            onClick = onConnectYouTube,
                            colors = ButtonDefaults.buttonColors(containerColor = CyanHighlight, contentColor = DeepNavyBg),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Connect YouTube Channel", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Studio Tracked Video Totals
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlowSurfaceCard(modifier = Modifier.weight(1f), accentColor = CyanHighlight) {
                    Column {
                        Text("$totalViewsTracked", style = MaterialTheme.typography.headlineSmall, color = CyanHighlight)
                        Text("Studio Views", style = MaterialTheme.typography.bodySmall, color = SoftGray)
                    }
                }
                GlowSurfaceCard(modifier = Modifier.weight(1f), accentColor = EmeraldSuccess) {
                    Column {
                        Text("$totalLikesTracked", style = MaterialTheme.typography.headlineSmall, color = EmeraldSuccess)
                        Text("Likes", style = MaterialTheme.typography.bodySmall, color = SoftGray)
                    }
                }
                GlowSurfaceCard(modifier = Modifier.weight(1f), accentColor = VioletAccent) {
                    Column {
                        Text("$totalCommentsTracked", style = MaterialTheme.typography.headlineSmall, color = VioletAccent)
                        Text("Comments", style = MaterialTheme.typography.bodySmall, color = SoftGray)
                    }
                }
            }
        }

        // Views Bar Chart
        item {
            GlowSurfaceCard(accentColor = ElectricBlue) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.BarChart, contentDescription = null, tint = CyanHighlight)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("UPLOADED VIDEOS PERFORMANCE CHART", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                    }
                    if (uploadedVideos.isEmpty()) {
                        Text(
                            text = "Upload your first approved Short to chart real YouTube views and engagement.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftGray
                        )
                    } else {
                        val chartVideos = uploadedVideos.take(8)
                        val maxVal = (chartVideos.maxOfOrNull { it.views } ?: 1L).coerceAtLeast(1L).toFloat()
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                        ) {
                            val barCount = chartVideos.size
                            val slotW = size.width / barCount
                            val barW = (slotW * 0.55f).coerceAtLeast(12f)
                            val bottomPad = 14f
                            val usableH = (size.height - bottomPad).coerceAtLeast(20f)

                            // Baseline
                            drawLine(
                                color = Color(0xFF283B66),
                                start = Offset(0f, usableH),
                                end = Offset(size.width, usableH),
                                strokeWidth = 2f
                            )

                            chartVideos.forEachIndexed { idx, vid ->
                                val ratio = (vid.views.toFloat() / maxVal).coerceIn(0.05f, 1f)
                                val barH = usableH * ratio
                                val x = idx * slotW + (slotW - barW) / 2f
                                val y = usableH - barH
                                drawRoundRect(
                                    brush = Brush.verticalGradient(listOf(CyanHighlight, ElectricBlue)),
                                    topLeft = Offset(x, y),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(10f, 10f)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            chartVideos.forEachIndexed { idx, vid ->
                                Text(
                                    text = "#${idx + 1}: ${vid.views}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SoftGray
                                )
                            }
                        }
                        if (bestVideo != null) {
                            Text(
                                text = "Top Video: '${bestVideo.title}' (${bestVideo.views} views)",
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldSuccess
                            )
                        }
                    }
                }
            }
        }

        // Uploaded Videos Table
        item {
            Text(
                text = "UPLOADED VIDEOS (${uploadedVideos.size})",
                style = MaterialTheme.typography.labelMedium,
                color = SoftGray
            )
        }
        items(uploadedVideos, key = { it.id }) { vid ->
            GlowSurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = vid.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPill(
                            label = vid.youtubePrivacy.uppercase(),
                            color = if (vid.youtubePrivacy == "public") EmeraldSuccess else CyanHighlight
                        )
                    }
                    Text(
                        text = "YouTube ID: ${vid.youtubeVideoId ?: "-"} • ${vid.niche}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftGray
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        StatBadge(Icons.Default.Visibility, "${vid.views} views", CyanHighlight)
                        StatBadge(Icons.Default.ThumbUp, "${vid.likes} likes", EmeraldSuccess)
                        StatBadge(Icons.Default.Comment, "${vid.comments} comments", VioletAccent)
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun ChannelMetric(label: String, value: String, color: Color) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = SoftGray)
    }
}

@Composable
private fun StatBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}
