package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.media.VoiceOption
import com.example.data.model.MusicTrack
import com.example.data.model.PipelineProgressState
import com.example.data.model.ProjectStatus
import com.example.data.model.ScriptGenerationResult
import com.example.data.model.StudioLanguage
import com.example.data.model.TopicDuplicateCheckResult
import com.example.data.model.UiState
import com.example.data.model.UserStudioProfile
import com.example.data.model.VideoProject
import com.example.ui.components.GlowSurfaceCard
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

private val NICHES = listOf(
    "Technology", "Facts", "History", "Educational", "Motivation",
    "Science", "Interesting Stories", "General Knowledge", "Entertainment"
)
private val STYLES = listOf("Fast Facts", "Storytelling", "Listicle", "Mini Documentary")
private val TONES = listOf("Energetic", "Mysterious", "Inspirational", "Authoritative")
private val DURATIONS = listOf(30, 45, 60, 90)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateScreen(
    profile: UserStudioProfile?,
    projects: List<VideoProject>,
    selectedReviewProjectId: String?,
    scriptGenState: UiState<ScriptGenerationResult>?,
    duplicateCheck: TopicDuplicateCheckResult?,
    pipelineState: PipelineProgressState,
    uploadProgress: Pair<String, Int>? = null,
    availableVoices: List<VoiceOption>,
    voiceStatusMessage: String?,
    musicTracks: List<MusicTrack>,
    onSelectReviewProject: (String?) -> Unit,
    onTopicChanged: (String) -> Unit,
    onDiscoverTopic: (String, StudioLanguage, (String) -> Unit) -> Unit,
    onGenerateScript: (String, StudioLanguage, Int, String, String, String, String) -> Unit,
    onRenderProject: (String) -> Unit,
    onLoadVoices: (StudioLanguage) -> Unit,
    onPreviewVoice: (String, StudioLanguage, String, Float) -> Unit,
    onPreviewMusic: (MusicTrack) -> Unit,
    onStopAudio: () -> Unit,
    onSaveVoiceMusicDefaults: (String, Float, String, Float) -> Unit,
    onApproveAndEnableAuto: (VideoProject) -> Unit,
    onRejectAndRegenerate: (VideoProject) -> Unit,
    onUpdateProjectMeta: (String, String, String, String, String) -> Unit,
    onRegenerateThumbnail: (VideoProject, String) -> Unit,
    onApplyThumbnailHeadline: (VideoProject, String) -> Unit,
    onUploadNow: (VideoProject, String) -> Unit
) {
    val activeReviewProject = projects.firstOrNull { it.id == selectedReviewProjectId }

    var showGeneratorMode by remember(selectedReviewProjectId) {
        mutableStateOf(activeReviewProject == null)
    }

    var niche by remember { mutableStateOf(profile?.defaultNiche ?: "Technology") }
    var language by remember { mutableStateOf(StudioLanguage.fromRaw(profile?.defaultLanguage)) }
    var durationSec by remember { mutableIntStateOf(profile?.defaultDurationSec?.toInt() ?: 45) }
    var style by remember { mutableStateOf(STYLES.first()) }
    var audience by remember { mutableStateOf("Curious YouTube Shorts Viewers") }
    var tone by remember { mutableStateOf(TONES.first()) }
    var topic by remember { mutableStateOf("") }

    var selectedVoice by remember { mutableStateOf(profile?.ttsVoiceName ?: "") }
    var ttsSpeed by remember { mutableFloatStateOf(profile?.ttsSpeed?.toFloat() ?: 1.0f) }
    var selectedTrackId by remember { mutableStateOf(profile?.musicTrackId ?: "cyber_pulse") }
    var musicVolume by remember { mutableFloatStateOf(profile?.musicVolume?.toFloat() ?: 0.22f) }

    LaunchedEffect(profile?.userId) {
        if (profile != null) {
            niche = profile.defaultNiche
            language = StudioLanguage.fromRaw(profile.defaultLanguage)
            durationSec = profile.defaultDurationSec.toInt()
            selectedVoice = profile.ttsVoiceName
            ttsSpeed = profile.ttsSpeed.toFloat()
            selectedTrackId = profile.musicTrackId
            musicVolume = profile.musicVolume.toFloat()
        }
    }

    LaunchedEffect(language) {
        onLoadVoices(language)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavyBg)
    ) {
        // Project Switcher & Mode Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = showGeneratorMode,
                onClick = {
                    showGeneratorMode = true
                    onSelectReviewProject(null)
                },
                label = { Text("+ New AI Short") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CyanHighlight,
                    selectedLabelColor = DeepNavyBg
                ),
                modifier = Modifier.testTag("tab_new_short")
            )
            projects.take(10).forEach { proj ->
                val selected = !showGeneratorMode && activeReviewProject?.id == proj.id
                FilterChip(
                    selected = selected,
                    onClick = {
                        onSelectReviewProject(proj.id)
                        showGeneratorMode = false
                    },
                    label = {
                        Text(
                            text = "${proj.title.take(16)} (${ProjectStatus.fromRaw(proj.status).label})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricBlue,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }

        if (!showGeneratorMode && activeReviewProject != null) {
            VideoReviewView(
                project = activeReviewProject,
                profile = profile,
                pipelineState = pipelineState,
                uploadProgress = uploadProgress,
                onRenderOrRetry = { onRenderProject(activeReviewProject.id) },
                onApproveAndEnableAuto = { onApproveAndEnableAuto(activeReviewProject) },
                onRejectAndRegenerate = { onRejectAndRegenerate(activeReviewProject) },
                onSaveMeta = { t, d, tags, vo ->
                    onUpdateProjectMeta(activeReviewProject.id, t, d, tags, vo)
                },
                onRegenerateThumbnail = { headline -> onRegenerateThumbnail(activeReviewProject, headline) },
                onApplyHeadlineOverlay = { headline -> onApplyThumbnailHeadline(activeReviewProject, headline) },
                onUploadNow = { privacy -> onUploadNow(activeReviewProject, privacy) }
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Text(
                        text = "AI SCRIPT & VIDEO STUDIO",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Configure topic, language, voiceover, and music. Every first video enters Review before Auto Mode unlocks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftGray
                    )
                }

                // Niche & Language
                item {
                    GlowSurfaceCard(accentColor = CyanHighlight) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("1. NICHE & LANGUAGE", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                NICHES.forEach { item ->
                                    FilterChip(
                                        selected = niche == item,
                                        onClick = { niche = item },
                                        label = { Text(item) }
                                    )
                                }
                            }

                            Text("Narration Language", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StudioLanguage.entries.forEach { lang ->
                                    FilterChip(
                                        selected = language == lang,
                                        onClick = { language = lang },
                                        label = { Text(lang.displayName) },
                                        modifier = Modifier.testTag("lang_chip_${lang.name.lowercase()}")
                                    )
                                }
                            }

                            Text("Target Duration", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DURATIONS.forEach { d ->
                                    FilterChip(
                                        selected = durationSec == d,
                                        onClick = { durationSec = d },
                                        label = { Text("${d}s") }
                                    )
                                }
                            }
                        }
                    }
                }

                // Topic, Style, Audience, Tone
                item {
                    GlowSurfaceCard(accentColor = ElectricBlue) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("2. TOPIC & CREATIVE BRIEF", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                                OutlinedButton(
                                    onClick = {
                                        onDiscoverTopic(niche, language) { discovered ->
                                            topic = discovered
                                        }
                                    },
                                    modifier = Modifier.testTag("discover_topic_button")
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = "Discover topic", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("AI Idea")
                                }
                            }

                            OutlinedTextField(
                                value = topic,
                                onValueChange = {
                                    topic = it
                                    onTopicChanged(it)
                                },
                                label = { Text("Video Topic (leave blank for AI auto-idea)") },
                                placeholder = { Text("e.g. Why quantum computers break classic encryption") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("topic_input")
                            )

                            if (duplicateCheck?.duplicateFound == true) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(AmberWarning.copy(alpha = 0.14f))
                                        .border(1.dp, AmberWarning, RoundedCornerShape(10.dp))
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = "Duplicate topic warning", tint = AmberWarning)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Similar topic detected (${(duplicateCheck.similarityScore * 100).toInt()}%): \"${duplicateCheck.matchedTopic}\". Consider tapping AI Idea for a fresh angle.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AmberWarning
                                    )
                                }
                            }

                            Text("Style", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                STYLES.forEach { s ->
                                    FilterChip(selected = style == s, onClick = { style = s }, label = { Text(s) })
                                }
                            }

                            Text("Tone", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TONES.forEach { t ->
                                    FilterChip(selected = tone == t, onClick = { tone = t }, label = { Text(t) })
                                }
                            }

                            OutlinedTextField(
                                value = audience,
                                onValueChange = { audience = it },
                                label = { Text("Target Audience") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Voice & Background Music Controls
                item {
                    GlowSurfaceCard(accentColor = VioletAccent) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("3. VOICEOVER & MUSIC DUCKING", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                                IconButton(
                                    onClick = onStopAudio,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = "Stop audio preview", tint = CoralError)
                                }
                            }

                            Text(
                                text = voiceStatusMessage ?: "Checking device TTS voices...",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (voiceStatusMessage?.contains("not available", true) == true) AmberWarning else SoftGray
                            )

                            if (availableVoices.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    availableVoices.take(6).forEach { v ->
                                        FilterChip(
                                            selected = selectedVoice == v.name,
                                            onClick = { selectedVoice = v.name },
                                            label = { Text(v.name.takeLast(14)) }
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Speed: ${"%.2f".format(ttsSpeed)}x", style = MaterialTheme.typography.bodySmall, color = SoftGray)
                                Spacer(modifier = Modifier.width(12.dp))
                                Slider(
                                    value = ttsSpeed,
                                    onValueChange = { ttsSpeed = it },
                                    valueRange = 0.75f..1.45f,
                                    colors = SliderDefaults.colors(thumbColor = CyanHighlight, activeTrackColor = CyanHighlight),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = {
                                        onPreviewVoice(
                                            "Hassan AI voice check at ${"%.1f".format(ttsSpeed)}x speed.",
                                            language,
                                            selectedVoice,
                                            ttsSpeed
                                        )
                                    },
                                    modifier = Modifier.testTag("preview_voice_button")
                                ) {
                                    Icon(Icons.Default.GraphicEq, contentDescription = "Preview voice", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Preview")
                                }
                            }

                            Text("Background Music (Auto-Ducked Under Speech)", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                musicTracks.forEach { tr ->
                                    val isSel = selectedTrackId == tr.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSel) ElectricBlue.copy(alpha = 0.2f) else CharcoalSurfaceVariant)
                                            .border(1.dp, if (isSel) CyanHighlight else OutlineGlow.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                            .clickable { selectedTrackId = tr.id }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = CyanHighlight, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(tr.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                                Text("${tr.mood} • ${tr.license}", style = MaterialTheme.typography.bodySmall, color = SoftGray)
                                            }
                                        }
                                        if (tr.id != "none") {
                                            IconButton(onClick = { onPreviewMusic(tr) }) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = "Preview music ${tr.name}", tint = CyanHighlight)
                                            }
                                        }
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Music Vol: ${(musicVolume * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = SoftGray)
                                Spacer(modifier = Modifier.width(12.dp))
                                Slider(
                                    value = musicVolume,
                                    onValueChange = { musicVolume = it },
                                    valueRange = 0f..0.6f,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Generate Script + Render Video Buttons
                item {
                    val generatingScript = scriptGenState is UiState.Loading
                    Button(
                        onClick = {
                            onSaveVoiceMusicDefaults(selectedVoice, ttsSpeed, selectedTrackId, musicVolume)
                            onGenerateScript(niche, language, durationSec, style, audience, tone, topic)
                        },
                        enabled = !generatingScript && !pipelineState.running,
                        colors = ButtonDefaults.buttonColors(containerColor = CyanHighlight, contentColor = DeepNavyBg),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("generate_script_button")
                    ) {
                        if (generatingScript) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = DeepNavyBg, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Generating AI Script & SEO Metadata...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.MovieCreation, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Generate Script & Open Studio", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (scriptGenState is UiState.Error) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CoralError.copy(alpha = 0.14f))
                                .border(1.dp, CoralError, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Text(scriptGenState.message, style = MaterialTheme.typography.bodySmall, color = CoralError)
                        }
                    }

                    if (pipelineState.running) {
                        Spacer(modifier = Modifier.height(12.dp))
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
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }
}
