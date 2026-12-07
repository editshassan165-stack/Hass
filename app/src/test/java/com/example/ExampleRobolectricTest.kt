package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AiProviderType
import com.example.data.model.ProjectStatus
import com.example.data.model.ProviderConnectionStatus
import com.example.data.model.UiState
import com.example.data.model.UserStudioProfile
import com.example.data.model.VideoProject
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.AutomationScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.HassanAiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun appNameMatchesHassanAi() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Hassan AI", appName)
    }

    @Test
    fun authScreenDisplaysGoogleSignInButton() {
        composeTestRule.setContent {
            HassanAiTheme {
                AuthScreen(onAuthSuccess = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("google_sign_in_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sign in with Google").assertIsDisplayed()
    }

    @Test
    fun homeScreenShowsFiveControlCardsAndApprovalGateNotice() {
        val profile = UserStudioProfile(
            userId = "user_1",
            displayName = "Hassan",
            firstVideoApproved = false,
            autoModeEnabled = false,
            youtubeConnected = false
        )
        composeTestRule.setContent {
            HassanAiTheme {
                HomeScreen(
                    profileState = UiState.Success(profile),
                    projectsState = UiState.Success(emptyList()),
                    jobs = emptyList(),
                    logs = emptyList(),
                    providerStatuses = mapOf(
                        AiProviderType.GEMINI to ProviderConnectionStatus(AiProviderType.GEMINI, connected = true)
                    ),
                    pipelineState = com.example.data.model.PipelineProgressState(),
                    uploadProgress = null,
                    onCreateVideoClick = {},
                    onAutoControlClick = {},
                    onUploadNowClick = {},
                    onScheduleClick = {},
                    onReviewVideosClick = {},
                    onOpenNotifications = {},
                    onConnectYouTubeClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("card_create_video").assertIsDisplayed()
        composeTestRule.onNodeWithTag("card_auto_control").assertIsDisplayed()
        composeTestRule.onNodeWithTag("card_upload_now").assertIsDisplayed()
        composeTestRule.onNodeWithTag("card_schedule_video").assertIsDisplayed()
        composeTestRule.onNodeWithTag("card_review_videos").assertIsDisplayed()
        composeTestRule.onNodeWithText("APPROVAL GATE").assertIsDisplayed()
    }

    @Test
    fun automationScreenDisplaysAutoModeLockBeforeFirstApproval() {
        val profile = UserStudioProfile(
            userId = "user_1",
            displayName = "Hassan",
            firstVideoApproved = false,
            autoModeEnabled = false
        )
        composeTestRule.setContent {
            HassanAiTheme {
                AutomationScreen(
                    profile = profile,
                    projects = listOf(
                        VideoProject(
                            id = "p1",
                            userId = "user_1",
                            title = "First Test Short",
                            status = ProjectStatus.READY_FOR_REVIEW.name
                        )
                    ),
                    jobs = emptyList(),
                    pipelineState = com.example.data.model.PipelineProgressState(),
                    onToggleAutoMode = {},
                    onSetPaused = {},
                    onStopAllJobs = {},
                    onGenerateNextAutoVideo = {},
                    onUploadNow = {},
                    onScheduleUpload = { _, _, _ -> },
                    onUpdateJobTime = { _, _ -> },
                    onCancelJob = {},
                    onUpdateScheduleSettings = { _, _, _ -> },
                    onGoToReview = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("auto_mode_switch").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open First Video for Owner Approval").assertIsDisplayed()
    }
}
