package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.LogType
import com.example.data.model.ProjectStatus
import com.example.data.model.UiState
import com.example.ui.components.HassanAiLogo
import com.example.ui.theme.CharcoalSurface
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanHighlight
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlueDark
import com.example.ui.theme.SoftGray
import com.example.ui.viewmodel.DashboardViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class StudioTab(val label: String, val icon: ImageVector, val testTag: String) {
    HOME("Home", Icons.Default.Home, "nav_home"),
    CREATE("Create", Icons.Default.AutoAwesome, "nav_create"),
    AUTOMATION("Automation", Icons.Default.Bolt, "nav_automation"),
    ANALYTICS("Analytics", Icons.Default.Analytics, "nav_analytics"),
    SETTINGS("Settings", Icons.Default.Settings, "nav_settings")
}

@Composable
fun MainAppShell(
    viewModel: DashboardViewModel,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val profileSyncError by viewModel.profileSyncError.collectAsStateWithLifecycle()
    val scheduledJobs by viewModel.scheduledJobsState.collectAsStateWithLifecycle()
    val activityLogs by viewModel.activityLogsState.collectAsStateWithLifecycle()
    val providerStatuses by viewModel.providerStatuses.collectAsStateWithLifecycle()
    val stockStatuses by viewModel.stockStatuses.collectAsStateWithLifecycle()
    val scriptGenState by viewModel.scriptGenState.collectAsStateWithLifecycle()
    val duplicateCheck by viewModel.duplicateCheck.collectAsStateWithLifecycle()
    val pipelineState by viewModel.pipelineState.collectAsStateWithLifecycle()
    val uploadProgress by viewModel.uploadProgress.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val voiceStatusMessage by viewModel.voiceStatusMessage.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val selectedReviewProjectId by viewModel.selectedReviewProjectId.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val projects = (projectsState as? UiState.Success)?.data ?: emptyList()

    var currentTab by remember { mutableStateOf(StudioTab.HOME) }
    var showNotifications by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(bannerMessage) {
        bannerMessage?.let { (msg, _) ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    // BackHandler returns from sub-tabs/review mode to Home cleanly
    BackHandler(enabled = currentTab != StudioTab.HOME || selectedReviewProjectId != null) {
        if (currentTab == StudioTab.CREATE && selectedReviewProjectId != null) {
            viewModel.selectProjectForReview(null)
        } else {
            currentTab = StudioTab.HOME
        }
    }

    // YouTube OAuth ActivityResultLauncher
    val ytAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.handleYouTubeConsentResult(result.data)
        } else {
            viewModel.showNotice("YouTube authorization was cancelled or failed.", true)
        }
    }

    val launchYouTubeOAuth: () -> Unit = {
        if (activity != null) {
            viewModel.connectYouTube(activity) { pendingIntent ->
                ytAuthLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            }
        } else {
            viewModel.showNotice("Unable to open Google OAuth dialog from current context.", true)
        }
    }

    // Notification runtime permission on Android 13+ before background upload alerts
    var pendingScheduleAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingScheduleAction?.invoke()
        pendingScheduleAction = null
    }

    val scheduleWithNotificationPermission: (() -> Unit) -> Unit = { action ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingScheduleAction = action
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    val performSignOut: () -> Unit = {
        scope.launch {
            signOutUser(context, credentialManager, onSignedOut)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavyBg)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = DeepNavyBg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    val isErr = bannerMessage?.second == true
                    Snackbar(
                        snackbarData = data,
                        containerColor = if (isErr) CoralError else CharcoalSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = CharcoalSurface) {
                        StudioTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CyanHighlight,
                                    selectedTextColor = CyanHighlight,
                                    indicatorColor = ElectricBlueDark.copy(alpha = 0.45f),
                                    unselectedIconColor = SoftGray,
                                    unselectedTextColor = SoftGray
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = CharcoalSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        HassanAiLogo(compact = true, modifier = Modifier.padding(horizontal = 8.dp))
                        Spacer(modifier = Modifier.height(20.dp))
                        StudioTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CyanHighlight,
                                    selectedTextColor = CyanHighlight,
                                    indicatorColor = ElectricBlueDark.copy(alpha = 0.45f),
                                    unselectedIconColor = SoftGray,
                                    unselectedTextColor = SoftGray
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    when (currentTab) {
                        StudioTab.HOME -> HomeScreen(
                            profileState = profileState,
                            projectsState = projectsState,
                            profileSyncError = profileSyncError,
                            jobs = scheduledJobs,
                            logs = activityLogs,
                            providerStatuses = providerStatuses,
                            pipelineState = pipelineState,
                            uploadProgress = uploadProgress,
                            onCreateVideoClick = {
                                viewModel.selectProjectForReview(null)
                                currentTab = StudioTab.CREATE
                            },
                            onAutoControlClick = { currentTab = StudioTab.AUTOMATION },
                            onUploadNowClick = { proj ->
                                if (proj != null) {
                                    viewModel.uploadProjectNow(proj, if (profile?.autoModeEnabled == true) "public" else "private")
                                } else {
                                    viewModel.showNotice("Render and approve a video first before uploading to YouTube.", true)
                                    currentTab = StudioTab.CREATE
                                }
                            },
                            onScheduleClick = { currentTab = StudioTab.AUTOMATION },
                            onReviewVideosClick = { proj ->
                                viewModel.selectProjectForReview(proj?.id)
                                currentTab = StudioTab.CREATE
                            },
                            onOpenNotifications = { showNotifications = true },
                            onConnectYouTubeClick = launchYouTubeOAuth,
                            onRetrySync = { viewModel.retryProfileSync() }
                        )

                        StudioTab.CREATE -> CreateScreen(
                            profile = profile,
                            projects = projects,
                            selectedReviewProjectId = selectedReviewProjectId,
                            scriptGenState = scriptGenState,
                            duplicateCheck = duplicateCheck,
                            pipelineState = pipelineState,
                            uploadProgress = uploadProgress,
                            availableVoices = availableVoices,
                            voiceStatusMessage = voiceStatusMessage,
                            musicTracks = viewModel.musicLibrary.builtInTracks,
                            onSelectReviewProject = { viewModel.selectProjectForReview(it) },
                            onTopicChanged = { viewModel.checkTopicDuplicate(it) },
                            onDiscoverTopic = { niche, lang, cb -> viewModel.discoverFreshTopic(niche, lang, cb) },
                            onGenerateScript = { niche, lang, dur, style, aud, tone, topic ->
                                viewModel.generateScriptAndSaveProject(niche, lang, dur, style, aud, tone, topic) { newId ->
                                    viewModel.selectProjectForReview(newId)
                                }
                            },
                            onRenderProject = { id -> viewModel.renderProjectVideo(id) },
                            onLoadVoices = { lang -> viewModel.loadVoicesFor(lang) },
                            onPreviewVoice = { txt, lang, vName, spd -> viewModel.previewVoice(txt, lang, vName, spd) },
                            onPreviewMusic = { track -> viewModel.previewMusic(track) },
                            onStopAudio = { viewModel.stopAudioPreviews() },
                            onSaveVoiceMusicDefaults = { vName, spd, trackId, vol ->
                                viewModel.saveStudioSettings(
                                    mapOf(
                                        "ttsVoiceName" to vName,
                                        "ttsSpeed" to spd.toDouble(),
                                        "musicTrackId" to trackId,
                                        "musicVolume" to vol.toDouble()
                                    )
                                )
                            },
                            onApproveAndEnableAuto = { proj -> viewModel.approveFirstVideoAndEnableAutoMode(proj) },
                            onRejectAndRegenerate = { proj -> viewModel.rejectAndRegenerateProject(proj) },
                            onUpdateProjectMeta = { id, t, d, tags, vo ->
                                viewModel.updateProjectMetadata(id, t, d, tags, vo)
                            },
                            onRegenerateThumbnail = { proj, hl -> viewModel.regenerateThumbnail(proj, hl) },
                            onApplyThumbnailHeadline = { proj, hl -> viewModel.applyHeadlineToExistingThumbnail(proj, hl) },
                            onUploadNow = { proj, privacy -> viewModel.uploadProjectNow(proj, privacy) }
                        )

                        StudioTab.AUTOMATION -> AutomationScreen(
                            profile = profile,
                            projects = projects,
                            jobs = scheduledJobs,
                            pipelineState = pipelineState,
                            onToggleAutoMode = { viewModel.toggleAutoMode(it) },
                            onSetPaused = { viewModel.setAutomationPaused(it) },
                            onStopAllJobs = { viewModel.stopAllPendingJobs() },
                            onGenerateNextAutoVideo = { viewModel.generateNextAutoVideoNow() },
                            onUploadNow = { proj ->
                                viewModel.uploadProjectNow(proj, if (profile?.autoModeEnabled == true) "public" else "private")
                            },
                            onScheduleUpload = { proj, millis, tz ->
                                scheduleWithNotificationPermission {
                                    viewModel.scheduleProjectUpload(proj, millis, tz)
                                }
                            },
                            onUpdateJobTime = { job, millis -> viewModel.updateScheduledJobTime(job, millis) },
                            onCancelJob = { job -> viewModel.cancelScheduledJob(job) },
                            onUpdateScheduleSettings = { tz, limit, days ->
                                viewModel.saveStudioSettings(
                                    mapOf(
                                        "defaultTimezone" to tz,
                                        "dailyUploadLimit" to limit,
                                        "selectedDays" to days
                                    )
                                )
                            },
                            onGoToReview = { proj ->
                                viewModel.selectProjectForReview(proj.id)
                                currentTab = StudioTab.CREATE
                            }
                        )

                        StudioTab.ANALYTICS -> AnalyticsScreen(
                            profile = profile,
                            projects = projects,
                            onRefreshMetrics = { viewModel.refreshYouTubeAnalytics() },
                            onConnectYouTube = launchYouTubeOAuth
                        )

                        StudioTab.SETTINGS -> SettingsScreen(
                            profile = profile,
                            providerStatuses = providerStatuses,
                            stockStatuses = stockStatuses,
                            availableVoices = availableVoices,
                            onSaveApiKey = { id, value -> viewModel.saveApiKey(id, value) },
                            onTestAiProvider = { provider -> viewModel.testAiConnection(provider) },
                            onTestStockProvider = { name -> viewModel.testStockConnection(name) },
                            onSaveStudioSettings = { updates -> viewModel.saveStudioSettings(updates) },
                            onConnectYouTube = launchYouTubeOAuth,
                            onDisconnectYouTube = { viewModel.disconnectYouTube() },
                            onPreviewVoice = { txt, lang, vName, spd -> viewModel.previewVoice(txt, lang, vName, spd) },
                            onCacheCleared = { viewModel.showNotice("Cleared intermediate render cache.") },
                            onSignOut = performSignOut
                        )
                    }
                }
            }
        }

        if (showNotifications) {
            NotificationCenterSheet(
                logs = activityLogs,
                onDismiss = { showNotifications = false },
                onRetryLogAction = { log ->
                    showNotifications = false
                    val proj = log.projectId?.let { id -> projects.firstOrNull { it.id == id } }
                    if (proj != null && (proj.status == ProjectStatus.FAILED.name || log.type == LogType.RENDER.name || log.type == LogType.ERROR.name)) {
                        viewModel.selectProjectForReview(proj.id)
                        currentTab = StudioTab.CREATE
                    } else if (log.type == LogType.API_TEST.name) {
                        currentTab = StudioTab.SETTINGS
                    } else {
                        currentTab = StudioTab.AUTOMATION
                    }
                }
            )
        }
    }
}

private suspend fun signOutUser(
    context: Context,
    credentialManager: CredentialManager,
    onSignedOut: () -> Unit
) {
    withContext(NonCancellable) {
        try {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        } catch (e: Exception) {
            Log.w("Auth", "clearCredentialState warning: ${e.message}", e)
        } finally {
            Firebase.auth.signOut()
            onSignedOut()
        }
    }
}
