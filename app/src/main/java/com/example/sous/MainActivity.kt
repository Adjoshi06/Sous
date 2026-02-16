package com.example.sous

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.sous.core.session.SessionPhase
import com.example.sous.service.CookingForegroundService
import com.example.sous.ui.screen.CookingScreen
import com.example.sous.ui.screen.LocalModelDebugChatScreen
import com.example.sous.ui.screen.RecipeListScreen
import com.example.sous.ui.theme.SousTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val sessionManager = (application as SousApplication).sessionManager

        setContent {
            SousTheme {
                val context = LocalContext.current
                val uiState by sessionManager.uiState.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }
                var isDebugChatOpen by rememberSaveable { mutableStateOf(false) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions(),
                    onResult = { _ -> }
                )

                LaunchedEffect(Unit) {
                    permissionLauncher.launch(requiredPermissions())
                }

                LaunchedEffect(uiState.sessionState.isActive) {
                    if (uiState.sessionState.isActive) {
                        CookingForegroundService.start(context)
                        sessionManager.armPassiveListening()
                    } else {
                        CookingForegroundService.stop(context)
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
                ) { innerPadding ->
                    val sessionState = uiState.sessionState
                    val isHomeScreenVisible = !isDebugChatOpen &&
                        !sessionState.isActive &&
                        sessionState.phase != SessionPhase.PAUSED
                    val shouldKeepScreenOn = isHomeScreenVisible && uiState.isModelDownloading

                    DisposableEffect(shouldKeepScreenOn) {
                        if (shouldKeepScreenOn) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                        onDispose {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                    }

                    if (isDebugChatOpen) {
                        LocalModelDebugChatScreen(
                            isModelReady = uiState.isModelReady,
                            modelStatusMessage = uiState.modelStatusMessage,
                            onBackTap = {
                                isDebugChatOpen = false
                            },
                            onSendPrompt = { prompt, transcriptWindow ->
                                sessionManager.runDebugLocalModelPromptWithTrace(
                                    userPrompt = prompt,
                                    transcriptWindow = transcriptWindow
                                )
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                    } else if (!sessionState.isActive && sessionState.phase != SessionPhase.PAUSED) {
                        RecipeListScreen(
                            recipes = uiState.recipes,
                            isModelReady = uiState.isModelReady,
                            modelStatusMessage = uiState.modelStatusMessage,
                            modelDownloadProgressPct = uiState.modelDownloadProgressPct,
                            canRetryModelSetup = uiState.canRetryModelSetup,
                            onOpenDebugChatTap = {
                                isDebugChatOpen = true
                            },
                            onRecipeSelected = { recipe ->
                                sessionManager.startSession(recipe.id)
                            },
                            onRetrySetupTap = {
                                sessionManager.retryModelSetup()
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                    } else {
                        CookingScreen(
                            state = sessionState,
                            statusLine = uiState.statusLine,
                            isListening = uiState.isListening,
                            onListenTap = {
                                sessionManager.startManualListening()
                            },
                            onNextTap = {
                                sessionManager.onManualNext()
                            },
                            onRepeatTap = {
                                sessionManager.onManualRepeat()
                            },
                            onStopTap = {
                                sessionManager.onManualStop()
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                    }

                    if (uiState.recipes.isEmpty()) {
                        Text(
                            text = "No recipes available",
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }
    }

    private fun requiredPermissions(): Array<String> {
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        return permissions.toTypedArray()
    }
}

