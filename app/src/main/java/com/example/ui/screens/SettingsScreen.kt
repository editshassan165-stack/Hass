package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VideoSettings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.media.StockTestResult
import com.example.data.media.VoiceOption
import com.example.data.model.AiProviderType
import com.example.data.model.ProviderConnectionStatus
import com.example.data.model.StudioLanguage
import com.example.data.model.UserStudioProfile
import com.example.data.security.EncryptedVault.SecretKeyId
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    profile: UserStudioProfile?,
    providerStatuses: Map<AiProviderType, ProviderConnectionStatus>,
    stockStatuses: Map<String, StockTestResult>,
    availableVoices: List<VoiceOption>,
    onSaveApiKey: (SecretKeyId, String) -> Unit,
    onTestAiProvider: (AiProviderType) -> Unit,
    onTestStockProvider: (String) -> Unit,
    onSaveStudioSettings: (Map<String, Any?>) -> Unit,
    onConnectYouTube: () -> Unit,
    onDisconnectYouTube: () -> Unit,
    onPreviewVoice: (String, StudioLanguage, String, Float) -> Unit,
    onCacheCleared: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val context = LocalContext.current

    var groqKeyInput by remember { mutableStateOf("") }
    var openRouterKeyInput by remember { mutableStateOf("") }
    var pexelsKeyInput by remember { mutableStateOf("") }
    var pixabayKeyInput by remember { mutableStateOf("") }

    var primaryAi by remember(profile?.primaryAiProvider) {
        mutableStateOf(AiProviderType.fromRaw(profile?.primaryAiProvider))
    }
    var backupAi by remember(profile?.backupAiProvider) {
        mutableStateOf(AiProviderType.backupFromRaw(profile?.backupAiProvider))
    }

    var resolution by remember(profile?.defaultResolution) {
        mutableStateOf(profile?.defaultResolution ?: "1080x1920")
    }
    var defaultLang by remember(profile?.defaultLanguage) {
        mutableStateOf(StudioLanguage.fromRaw(profile?.defaultLanguage))
    }
    var defaultDuration by remember(profile?.defaultDurationSec) {
        mutableLongStateOf(profile?.defaultDurationSec ?: 45L)
    }
    var subtitlesEnabled by remember(profile?.subtitlesEnabled) {
        mutableStateOf(profile?.subtitlesEnabled ?: true)
    }
    var ttsSpeed by remember(profile?.ttsSpeed) {
        mutableFloatStateOf(profile?.ttsSpeed?.toFloat() ?: 1.0f)
    }
    var selectedVoice by remember(profile?.ttsVoiceName) {
        mutableStateOf(profile?.ttsVoiceName ?: "")
    }
    var defaultTimezone by remember(profile?.defaultTimezone) {
        mutableStateOf(profile?.defaultTimezone ?: "Asia/Karachi")
    }
    var dailyLimit by remember(profile?.dailyUploadLimit) {
        mutableLongStateOf(profile?.dailyUploadLimit ?: 2L)
    }

    var storageInfo by remember { mutableStateOf(computeStudioStorageMb(context.filesDir)) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavyBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "STUDIO SETTINGS & INTEGRATIONS",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "All user-supplied API keys are encrypted locally with Android Keystore AES-256-GCM and masked after saving.",
                style = MaterialTheme.typography.bodySmall,
                color = SoftGray
            )
        }

        // A. AI Settings
        item {
            GlowSurfaceCard(accentColor = CyanHighlight) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Key, contentDescription = null, tint = CyanHighlight)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("A. AI PROVIDERS & FAILOVER", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                    }

                    // Primary Gemini Card (Keyless via Firebase AI Logic)
                    val geminiStatus = providerStatuses[AiProviderType.GEMINI]
                    ProviderStatusRow(
                        title = "Google Gemini (Firebase AI Logic)",
                        subtitle = geminiStatus?.let { "${it.statusMessage} • ${it.quotaInfo}" } ?: "Ready",
                        connected = geminiStatus?.connected == true,
                        testing = geminiStatus?.testing == true,
                        onTest = { onTestAiProvider(AiProviderType.GEMINI) },
                        testTag = "test_gemini_button"
                    )

                    // Groq Key
                    val groqStatus = providerStatuses[AiProviderType.GROQ]
                    ApiSecretConfigBlock(
                        title = "Groq Cloud API (Secondary Fast LPU)",
                        maskedSaved = groqStatus?.maskedKey.orEmpty(),
                        statusMessage = groqStatus?.let { "${it.statusMessage} • ${it.quotaInfo}" } ?: "Free tier: 30 RPM",
                        connected = groqStatus?.connected == true,
                        testing = groqStatus?.testing == true,
                        inputValue = groqKeyInput,
                        onInputChange = { groqKeyInput = it },
                        onSave = {
                            onSaveApiKey(SecretKeyId.GROQ_API_KEY, groqKeyInput)
                            groqKeyInput = ""
                        },
                        onTest = { onTestAiProvider(AiProviderType.GROQ) },
                        fieldTag = "groq_key_input",
                        testBtnTag = "test_groq_button"
                    )

                    // OpenRouter Key
                    val orStatus = providerStatuses[AiProviderType.OPENROUTER]
                    ApiSecretConfigBlock(
                        title = "OpenRouter (:free Models Only Guardrail)",
                        maskedSaved = orStatus?.maskedKey.orEmpty(),
                        statusMessage = orStatus?.let { "${it.statusMessage} • ${it.quotaInfo}" } ?: "Never switches to paid models",
                        connected = orStatus?.connected == true,
                        testing = orStatus?.testing == true,
                        inputValue = openRouterKeyInput,
                        onInputChange = { openRouterKeyInput = it },
                        onSave = {
                            onSaveApiKey(SecretKeyId.OPENROUTER_API_KEY, openRouterKeyInput)
                            openRouterKeyInput = ""
                        },
                        onTest = { onTestAiProvider(AiProviderType.OPENROUTER) },
                        fieldTag = "openrouter_key_input",
                        testBtnTag = "test_openrouter_button"
                    )

                    Text("Primary Provider", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(AiProviderType.GEMINI, AiProviderType.GROQ, AiProviderType.OPENROUTER).forEach { p ->
                            FilterChip(
                                selected = primaryAi == p,
                                onClick = { primaryAi = p },
                                label = { Text(p.name) }
                            )
                        }
                    }

                    Text("Backup Provider (Auto-Failover)", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiProviderType.entries.forEach { p ->
                            FilterChip(
                                selected = backupAi == p,
                                onClick = { backupAi = p },
                                label = { Text(p.name) }
                            )
                        }
                    }

                    Button(
                        onClick = {
                            onSaveStudioSettings(
                                mapOf(
                                    "primaryAiProvider" to primaryAi.name,
                                    "backupAiProvider" to backupAi.name
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save AI Provider Routing")
                    }
                }
            }
        }

        // B. YouTube Settings
        item {
            GlowSurfaceCard(accentColor = ElectricBlue) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PlayCircle, contentDescription = null, tint = CyanHighlight)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("B. YOUTUBE CHANNEL CONNECTION", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                    }
                    if (profile?.youtubeConnected == true) {
                        Text(
                            text = "Connected: ${profile.youtubeChannelName} (${profile.youtubeSubscribers} subs)",
                            style = MaterialTheme.typography.titleSmall,
                            color = EmeraldSuccess
                        )
                        OutlinedButton(
                            onClick = onDisconnectYouTube,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralError),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("disconnect_youtube_button")
                        ) {
                            Text("Disconnect YouTube Channel")
                        }
                    } else {
                        Text(
                            text = "Authorize Hassan AI via Google OAuth 2.0 (youtube.upload, youtube.readonly, yt-analytics.readonly).",
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftGray
                        )
                        Button(
                            onClick = onConnectYouTube,
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_connect_youtube_button")
                        ) {
                            Text("Connect YouTube with Google")
                        }
                    }
                }
            }
        }

        // C. Video Settings
        item {
            GlowSurfaceCard(accentColor = VioletAccent) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.VideoSettings, contentDescription = null, tint = CyanHighlight)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("C. VIDEO RENDERING SETTINGS", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                    }
                    Text("Vertical Resolution", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("1080x1920", "720x1280").forEach { res ->
                            FilterChip(selected = resolution == res, onClick = { resolution = res }, label = { Text(res) })
                        }
                    }
                    Text("Default Language", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioLanguage.entries.forEach { l ->
                            FilterChip(selected = defaultLang == l, onClick = { defaultLang = l }, label = { Text(l.displayName) })
                        }
                    }
                    Text("Default Duration", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30L, 45L, 60L, 90L).forEach { d ->
                            FilterChip(selected = defaultDuration == d, onClick = { defaultDuration = d }, label = { Text("${d}s") })
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Burn-In Subtitles", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Switch(checked = subtitlesEnabled, onCheckedChange = { subtitlesEnabled = it })
                    }
                }
            }
        }

        // D. Voice Settings
        item {
            GlowSurfaceCard(accentColor = CyanHighlight) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = CyanHighlight)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("D. VOICE & TTS SETTINGS", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                    }
                    if (availableVoices.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            availableVoices.take(5).forEach { v ->
                                FilterChip(
                                    selected = selectedVoice == v.name,
                                    onClick = { selectedVoice = v.name },
                                    label = { Text(v.name.takeLast(14)) }
                                )
                            }
                        }
                    }
                    Text("Speech Speed: ${"%.2f".format(ttsSpeed)}x", style = MaterialTheme.typography.bodySmall, color = SoftGray)
                    Slider(
                        value = ttsSpeed,
                        onValueChange = { ttsSpeed = it },
                        valueRange = 0.75f..1.45f
                    )
                    OutlinedButton(
                        onClick = {
                            onPreviewVoice("Hassan AI voice check.", defaultLang, selectedVoice, ttsSpeed)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Preview Selected Voice")
                    }
                    Button(
                        onClick = {
                            onSaveStudioSettings(
                                mapOf(
                                    "defaultResolution" to resolution,
                                    "defaultLanguage" to defaultLang.name,
                                    "defaultDurationSec" to defaultDuration,
                                    "subtitlesEnabled" to subtitlesEnabled,
                                    "ttsSpeed" to ttsSpeed.toDouble(),
                                    "ttsVoiceName" to selectedVoice
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Video & Voice Settings")
                    }
                }
            }
        }

        // E. Stock Media Settings
        item {
            GlowSurfaceCard(accentColor = ElectricBlue) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Cloud, contentDescription = null, tint = CyanHighlight)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("E. STOCK MEDIA PROVIDERS", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                    }
                    val pexelsStatus = stockStatuses["Pexels"]
                    ApiSecretConfigBlock(
                        title = "Pexels API (Licensed Portrait Media)",
                        maskedSaved = pexelsStatus?.maskedKey.orEmpty(),
                        statusMessage = pexelsStatus?.message ?: "Optional",
                        connected = pexelsStatus?.connected == true,
                        testing = false,
                        inputValue = pexelsKeyInput,
                        onInputChange = { pexelsKeyInput = it },
                        onSave = {
                            onSaveApiKey(SecretKeyId.PEXELS_API_KEY, pexelsKeyInput)
                            pexelsKeyInput = ""
                        },
                        onTest = { onTestStockProvider("Pexels") },
                        fieldTag = "pexels_key_input",
                        testBtnTag = "test_pexels_button"
                    )
                    val pixabayStatus = stockStatuses["Pixabay"]
                    ApiSecretConfigBlock(
                        title = "Pixabay API (Vertical Stock Backup)",
                        maskedSaved = pixabayStatus?.maskedKey.orEmpty(),
                        statusMessage = pixabayStatus?.message ?: "Optional",
                        connected = pixabayStatus?.connected == true,
                        testing = false,
                        inputValue = pixabayKeyInput,
                        onInputChange = { pixabayKeyInput = it },
                        onSave = {
                            onSaveApiKey(SecretKeyId.PIXABAY_API_KEY, pixabayKeyInput)
                            pixabayKeyInput = ""
                        },
                        onTest = { onTestStockProvider("Pixabay") },
                        fieldTag = "pixabay_key_input",
                        testBtnTag = "test_pixabay_button"
                    )
                }
            }
        }

        // F. Automation Defaults + Save Button
        item {
            GlowSurfaceCard(accentColor = VioletAccent) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Schedule, contentDescription = null, tint = CyanHighlight)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("F. AUTOMATION DEFAULTS", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Asia/Karachi", "UTC", "Asia/Dubai", "America/New_York").forEach { tz ->
                            FilterChip(selected = defaultTimezone == tz, onClick = { defaultTimezone = tz }, label = { Text(tz) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1L, 2L, 3L, 4L).forEach { cnt ->
                            FilterChip(selected = dailyLimit == cnt, onClick = { dailyLimit = cnt }, label = { Text("${cnt}/day") })
                        }
                    }
                    Button(
                        onClick = {
                            onSaveStudioSettings(
                                mapOf(
                                    "defaultResolution" to resolution,
                                    "defaultLanguage" to defaultLang.name,
                                    "defaultDurationSec" to defaultDuration,
                                    "subtitlesEnabled" to subtitlesEnabled,
                                    "ttsSpeed" to ttsSpeed.toDouble(),
                                    "ttsVoiceName" to selectedVoice,
                                    "defaultTimezone" to defaultTimezone,
                                    "dailyUploadLimit" to dailyLimit
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanHighlight, contentColor = DeepNavyBg),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_all_settings_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Video, Voice & Automation Defaults", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // G. Storage & Security
        item {
            GlowSurfaceCard(accentColor = EmeraldSuccess) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = EmeraldSuccess)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("G. STORAGE & SECURITY", style = MaterialTheme.typography.labelMedium, color = EmeraldSuccess)
                    }
                    Text(
                        text = "Studio Media Footprint: ${"%.2f".format(storageInfo)} MB (Videos, Thumbnails & Work Cache)",
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftGray
                    )
                    Text(
                        text = "Account: ${profile?.email ?: profile?.displayName ?: "Google Authenticated"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = {
                            File(context.filesDir, "work").deleteRecursively()
                            storageInfo = computeStudioStorageMb(context.filesDir)
                            onCacheCleared()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clean Intermediate Work Cache")
                    }
                    Button(
                        onClick = onSignOut,
                        colors = ButtonDefaults.buttonColors(containerColor = CoralError, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign Out", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun ProviderStatusRow(
    title: String,
    subtitle: String,
    connected: Boolean,
    testing: Boolean,
    onTest: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DeepNavyBg.copy(alpha = 0.7f))
            .border(1.dp, if (connected) EmeraldSuccess.copy(alpha = 0.5f) else AmberWarning.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SoftGray)
        }
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(onClick = onTest, enabled = !testing, modifier = Modifier.testTag(testTag)) {
            if (testing) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Text("Test")
            }
        }
    }
}

@Composable
private fun ApiSecretConfigBlock(
    title: String,
    maskedSaved: String,
    statusMessage: String,
    connected: Boolean,
    testing: Boolean,
    inputValue: String,
    onInputChange: (String) -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
    fieldTag: String,
    testBtnTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DeepNavyBg.copy(alpha = 0.7f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            StatusPill(
                label = if (connected) "CONNECTED" else "NOT SET",
                color = if (connected) EmeraldSuccess else AmberWarning
            )
        }
        if (maskedSaved.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Encrypted key: $maskedSaved", style = MaterialTheme.typography.bodySmall, color = EmeraldSuccess)
            }
        }
        Text(statusMessage, style = MaterialTheme.typography.bodySmall, color = SoftGray)
        OutlinedTextField(
            value = inputValue,
            onValueChange = onInputChange,
            label = { Text("Enter new API key (stored encrypted)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(fieldTag)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onSave,
                enabled = inputValue.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) {
                Text("Connect & Save")
            }
            OutlinedButton(
                onClick = onTest,
                enabled = !testing,
                modifier = Modifier
                    .weight(1f)
                    .testTag(testBtnTag)
            ) {
                if (testing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Test Connection")
                }
            }
        }
    }
}

private fun computeStudioStorageMb(filesDir: File): Double {
    var total = 0L
    listOf("videos", "thumbnails", "work", "music").forEach { sub ->
        val dir = File(filesDir, sub)
        if (dir.exists()) {
            total += dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
    }
    return total.toDouble() / (1024.0 * 1024.0)
}
