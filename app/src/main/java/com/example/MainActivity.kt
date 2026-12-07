package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.AiProviderService
import com.example.data.firebase.StudioRepository
import com.example.data.firebase.configureAppCheck
import com.example.data.media.MusicLibrary
import com.example.data.media.PipelineOrchestrator
import com.example.data.media.StockMediaService
import com.example.data.media.ThumbnailGenerator
import com.example.data.media.VideoCompositionEngine
import com.example.data.media.VoiceGenerationEngine
import com.example.data.security.EncryptedVault
import com.example.data.youtube.YouTubeService
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.MainAppShell
import com.example.ui.theme.HassanAiTheme
import com.example.ui.viewmodel.DashboardViewModel
import com.example.worker.AutomationScheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        // Must initialize App Check before any Firebase AI / Firestore usage
        configureAppCheck(this, intent)

        setContent {
            HassanAiTheme {
                HassanStudioRoot()
            }
        }
    }
}

@Composable
fun HassanStudioRoot() {
    val context = LocalContext.current.applicationContext
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        val uid = user.uid
        key(uid) {
            val viewModel: DashboardViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val dbId = context.getString(R.string.firestore_database_id)
                        val firestore = FirebaseFirestore.getInstance(dbId)
                        val repository = StudioRepository(firestore, Firebase.auth)
                        val vault = EncryptedVault(context)
                        val aiService = AiProviderService(vault)
                        val stockMediaService = StockMediaService(context, vault)
                        val voiceEngine = VoiceGenerationEngine(context)
                        val musicLibrary = MusicLibrary(context)
                        val videoEngine = VideoCompositionEngine(context)
                        val thumbnailGenerator = ThumbnailGenerator(context, aiService)
                        val orchestrator = PipelineOrchestrator(
                            context = context,
                            repository = repository,
                            aiService = aiService,
                            stockMediaService = stockMediaService,
                            voiceEngine = voiceEngine,
                            musicLibrary = musicLibrary,
                            videoEngine = videoEngine,
                            thumbnailGenerator = thumbnailGenerator
                        )
                        val youTubeService = YouTubeService(context, vault)
                        val scheduler = AutomationScheduler(context)

                        DashboardViewModel(
                            currentUserId = uid,
                            repository = repository,
                            vault = vault,
                            aiService = aiService,
                            stockMediaService = stockMediaService,
                            voiceEngine = voiceEngine,
                            musicLibrary = musicLibrary,
                            thumbnailGenerator = thumbnailGenerator,
                            pipelineOrchestrator = orchestrator,
                            youTubeService = youTubeService,
                            scheduler = scheduler
                        )
                    }
                }
            )

            MainAppShell(
                viewModel = viewModel,
                onSignedOut = {
                    currentUser = null
                }
            )
        }
    }
}
