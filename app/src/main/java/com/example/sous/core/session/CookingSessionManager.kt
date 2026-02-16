package com.example.sous.core.session

import android.content.Context
import com.example.sous.BuildConfig
import com.example.sous.core.llm.ClarificationEngine
import com.example.sous.core.llm.ClarificationRequest
import com.example.sous.core.llm.EngineStatus
import com.example.sous.core.llm.LocalLlamaClarificationEngine
import com.example.sous.core.llm.LocalPromptBuilder
import com.example.sous.core.model.Recipe
import com.example.sous.core.recipe.RecipeRepository
import com.example.sous.core.timer.TimerManager
import com.example.sous.core.voice.SpeechOutputEngine
import com.example.sous.core.voice.VoiceCommand
import com.example.sous.core.voice.VoiceCommandParser
import com.example.sous.core.voice.VoiceInputEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID

data class CookingAppState(
    val recipes: List<Recipe> = emptyList(),
    val sessionState: CookingSessionState = CookingSessionState(),
    val statusLine: String = "Ready",
    val isListening: Boolean = false,
    val isModelReady: Boolean = false,
    val isModelDownloading: Boolean = false,
    val modelStatusMessage: String = "Preparing local model...",
    val modelDownloadProgressPct: Int? = null,
    val canRetryModelSetup: Boolean = false
)

data class DebugLocalModelPromptResult(
    val replyText: String,
    val traceText: String,
    val isSuccess: Boolean
)

class CookingSessionManager(
    context: Context,
    private val recipeRepository: RecipeRepository,
    private val clarificationEngine: ClarificationEngine = LocalLlamaClarificationEngine(context)
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stateMachine = CookingSessionStateMachine()
    private val timerManager = TimerManager()
    private val voiceParser = VoiceCommandParser()

    private val _uiState = MutableStateFlow(CookingAppState())
    val uiState: StateFlow<CookingAppState> = _uiState.asStateFlow()

    private val voiceInputEngine = VoiceInputEngine(
        context = appContext,
        parser = voiceParser,
        callbacks = object : VoiceInputEngine.Callbacks {
            override fun onWakeWordHeard() {
                runOnMain {
                    _uiState.update { it.copy(statusLine = "Wake phrase detected, listening for command...") }
                }
            }

            override fun onCommand(command: VoiceCommand, rawText: String) {
                runOnMain {
                    handleVoiceCommand(command, rawText)
                }
            }

            override fun onError(message: String) {
                runOnMain {
                    _uiState.update { it.copy(statusLine = message, isListening = false) }
                }
            }
        }
    )

    private val speechOutputEngine = SpeechOutputEngine(
        context = appContext,
        onSpeechComplete = {
            runOnMain {
                dispatch(SessionEvent.SpeechCompleted)
            }
        },
        onError = { message ->
            runOnMain {
                dispatch(SessionEvent.Fail(message))
            }
        }
    )

    init {
        loadRecipes()
        observeClarificationEngineStatus()
        warmUpClarificationEngine()
    }

    fun startSession(recipeId: String) {
        if (!_uiState.value.isModelReady) {
            _uiState.update { it.copy(statusLine = it.modelStatusMessage) }
            return
        }
        val recipe = _uiState.value.recipes.firstOrNull { it.id == recipeId } ?: run {
            _uiState.update { it.copy(statusLine = "Recipe not found") }
            return
        }
        val sessionId = UUID.randomUUID().toString()
        dispatch(SessionEvent.StartSession(sessionId, recipe))
    }

    fun stopSession() {
        dispatch(SessionEvent.StopSession)
    }

    fun retryModelSetup() {
        if (_uiState.value.sessionState.isActive) {
            return
        }
        warmUpClarificationEngine(force = true)
    }

    suspend fun runDebugLocalModelPrompt(
        userPrompt: String,
        transcriptWindow: List<String> = emptyList()
    ): Result<String> {
        val result = runDebugLocalModelPromptWithTrace(
            userPrompt = userPrompt,
            transcriptWindow = transcriptWindow
        )
        return if (result.isSuccess) {
            Result.success(result.replyText)
        } else {
            Result.failure(IllegalStateException(result.replyText))
        }
    }

    suspend fun runDebugLocalModelPromptWithTrace(
        userPrompt: String,
        transcriptWindow: List<String> = emptyList()
    ): DebugLocalModelPromptResult {
        val trimmedPrompt = userPrompt.trim()
        if (trimmedPrompt.isBlank()) {
            val promptError = "Prompt cannot be blank"
            val trace = buildString {
                appendLine("timestamp_utc=${Instant.now()}")
                appendLine("result=error")
                appendLine("error=$promptError")
            }
            return DebugLocalModelPromptResult(
                replyText = "Local model error: $promptError",
                traceText = trace,
                isSuccess = false
            )
        }

        val session = _uiState.value.sessionState
        val relevantSteps = session.recipe?.let { recipe ->
            buildRelevantStepContext(recipe, session.stepIndex)
        }.orEmpty()
        val request = ClarificationRequest(
            sessionId = session.sessionId ?: "debug-session",
            recipeId = session.recipe?.id ?: "debug-recipe",
            stepIndex = session.stepIndex,
            stepText = session.currentStep?.instruction ?: "Debug local model chat.",
            relevantStepInstructions = if (relevantSteps.isNotEmpty()) {
                relevantSteps
            } else {
                listOf(session.currentStep?.instruction ?: "Debug local model chat.")
            },
            userUtterance = trimmedPrompt,
            transcriptWindow = transcriptWindow.takeLast(8)
        )
        val prompt = LocalPromptBuilder.build(request)
        val startedAt = Instant.now().toString()
        val startedAtMs = System.currentTimeMillis()
        val modelStatusBefore = clarificationEngine.status.value.toUserMessage()

        val generationResult = withContext(Dispatchers.IO) {
            clarificationEngine.generateClarification(request)
        }
        val durationMs = System.currentTimeMillis() - startedAtMs
        val modelStatusAfter = clarificationEngine.status.value.toUserMessage()

        return generationResult.fold(
            onSuccess = { response ->
                DebugLocalModelPromptResult(
                    replyText = response.spokenText,
                    traceText = buildDebugLocalTrace(
                        startedAt = startedAt,
                        durationMs = durationMs,
                        request = request,
                        prompt = prompt,
                        modelStatusBefore = modelStatusBefore,
                        modelStatusAfter = modelStatusAfter,
                        responseText = response.spokenText,
                        errorMessage = null
                    ),
                    isSuccess = true
                )
            },
            onFailure = { error ->
                val detail = error.message?.take(220).orEmpty()
                val errorText = if (detail.isBlank()) {
                    "Local model error."
                } else {
                    "Local model error: $detail"
                }
                DebugLocalModelPromptResult(
                    replyText = errorText,
                    traceText = buildDebugLocalTrace(
                        startedAt = startedAt,
                        durationMs = durationMs,
                        request = request,
                        prompt = prompt,
                        modelStatusBefore = modelStatusBefore,
                        modelStatusAfter = modelStatusAfter,
                        responseText = null,
                        errorMessage = if (detail.isBlank()) {
                            error::class.simpleName ?: "Unknown local model error"
                        } else {
                            detail
                        }
                    ),
                    isSuccess = false
                )
            }
        )
    }

    fun onManualNext() {
        handleVoiceCommand(VoiceCommand.Next, "manual-next")
    }

    fun onManualRepeat() {
        handleVoiceCommand(VoiceCommand.Repeat, "manual-repeat")
    }

    fun onManualStop() {
        handleVoiceCommand(VoiceCommand.Stop, "manual-stop")
    }

    fun startManualListening() {
        _uiState.update { it.copy(statusLine = "Listening for command...", isListening = true) }
        voiceInputEngine.startActiveListening()
    }

    fun armPassiveListening() {
        val session = _uiState.value.sessionState
        if (!session.isActive) {
            return
        }
        _uiState.update { it.copy(statusLine = "Waiting for wake phrase: 'hey sous' or 'hey chef'", isListening = true) }
        voiceInputEngine.startPassiveListening()
    }

    fun release() {
        timerManager.stopTimer()
        voiceInputEngine.release()
        speechOutputEngine.release()
        clarificationEngine.release()
    }

    private fun loadRecipes() {
        val recipes = recipeRepository.loadRecipes()
        _uiState.update {
            it.copy(
                recipes = recipes,
                statusLine = if (recipes.isEmpty()) "No recipes available" else "Pick a recipe to start"
            )
        }
    }

    private fun handleVoiceCommand(command: VoiceCommand, rawText: String) {
        val state = _uiState.value.sessionState
        if (!state.isActive && command != VoiceCommand.Stop) {
            _uiState.update { it.copy(statusLine = "Start a recipe before issuing commands") }
            return
        }

        dispatch(SessionEvent.VoiceCommandReceived(command, rawText))

        if (command is VoiceCommand.Clarification) {
            requestClarification(command.question)
        }
    }

    private fun requestClarification(question: String) {
        val session = _uiState.value.sessionState
        val recipe = session.recipe ?: return
        val currentStepContext = session.currentStep?.let { step ->
            listOf("Step ${step.index + 1}: ${step.instruction}")
        }.orEmpty()

        _uiState.update { it.copy(statusLine = "Thinking...") }

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                clarificationEngine.generateClarification(
                    ClarificationRequest(
                        sessionId = session.sessionId ?: "voice-session",
                        recipeId = recipe.id,
                        stepIndex = session.stepIndex,
                        stepText = session.currentStep?.instruction.orEmpty(),
                        relevantStepInstructions = currentStepContext,
                        userUtterance = question,
                        transcriptWindow = session.transcript.takeLast(1)
                    )
                )
            }

            result.onSuccess { response ->
                dispatch(SessionEvent.ClarificationReady(response.spokenText))
            }.onFailure {
                val detail = it.message?.take(220).orEmpty()
                _uiState.update { state ->
                    state.copy(
                        statusLine = if (detail.isNotBlank()) {
                            "Local model error: $detail"
                        } else {
                            "Local model error"
                        }
                    )
                }
                dispatch(
                    SessionEvent.ClarificationReady(
                        "I couldn't answer that right now from the local model. Try again in a moment, or repeat the question more briefly."
                    )
                )
            }
        }
    }

    private fun dispatch(event: SessionEvent) {
        val currentState = _uiState.value.sessionState
        val transition = stateMachine.reduce(currentState, event)
        _uiState.update {
            it.copy(
                sessionState = transition.state,
                statusLine = buildStatusLine(transition.state),
                isListening = transition.state.phase == SessionPhase.WAITING_CONFIRM ||
                    transition.state.phase == SessionPhase.LISTENING
            )
        }
        handleEffects(transition.effects)
    }

    private fun handleEffects(effects: List<SessionEffect>) {
        effects.forEach { effect ->
            when (effect) {
                is SessionEffect.Speak -> {
                    _uiState.update { it.copy(isListening = false) }
                    voiceInputEngine.stopListening()
                    speechOutputEngine.speak(effect.text)
                }

                SessionEffect.StartPassiveListening -> {
                    _uiState.update {
                        it.copy(
                            statusLine = "Waiting for wake phrase: 'hey sous' or 'hey chef'",
                            isListening = true
                        )
                    }
                    voiceInputEngine.startPassiveListening()
                }

                SessionEffect.StopListening -> {
                    _uiState.update { it.copy(isListening = false) }
                    voiceInputEngine.stopListening()
                }

                is SessionEffect.ScheduleTimer -> {
                    timerManager.startTimer(
                        durationSec = effect.durationSec,
                        onTick = { remaining ->
                            dispatch(SessionEvent.TimerTick(remaining))
                        },
                        onFinish = {
                            dispatch(SessionEvent.TimerExpired(effect.durationSec))
                        }
                    )
                }

                SessionEffect.EndSession -> {
                    timerManager.stopTimer()
                    voiceInputEngine.stopListening()
                    _uiState.update { it.copy(isListening = false, statusLine = "Session finished") }
                }
            }
        }
    }

    private fun buildStatusLine(state: CookingSessionState): String {
        return when (state.phase) {
            SessionPhase.IDLE -> if (_uiState.value.isModelReady) {
                "Pick a recipe to start"
            } else {
                _uiState.value.modelStatusMessage
            }
            SessionPhase.SPEAKING_STEP -> "Assistant speaking"
            SessionPhase.WAITING_CONFIRM -> "Waiting for voice confirmation"
            SessionPhase.LISTENING -> "Listening"
            SessionPhase.PROCESSING -> "Thinking"
            SessionPhase.PAUSED -> "Paused"
            SessionPhase.COMPLETED -> "Session completed"
            SessionPhase.ERROR -> state.errorMessage ?: "Session error"
        }
    }

    private fun runOnMain(action: () -> Unit) {
        scope.launch {
            action()
        }
    }

    private fun observeClarificationEngineStatus() {
        scope.launch {
            clarificationEngine.status.collectLatest { status ->
                val statusMessage = status.toUserMessage()
                val progressPct = (status as? EngineStatus.Downloading)?.let { download ->
                    val total = download.totalBytes
                    if (total == null || total <= 0L) {
                        null
                    } else {
                        ((download.bytesRead * 100L) / total).toInt().coerceIn(0, 100)
                    }
                }

                _uiState.update { state ->
                    val shouldApplyToStatusLine =
                        !state.sessionState.isActive || state.sessionState.phase == SessionPhase.IDLE
                    state.copy(
                        isModelReady = status is EngineStatus.Ready,
                        isModelDownloading = status is EngineStatus.Downloading,
                        modelStatusMessage = statusMessage,
                        modelDownloadProgressPct = progressPct,
                        canRetryModelSetup = status is EngineStatus.Error,
                        statusLine = if (shouldApplyToStatusLine) {
                            statusMessage
                        } else {
                            state.statusLine
                        }
                    )
                }
            }
        }
    }

    private fun warmUpClarificationEngine(force: Boolean = false) {
        scope.launch {
            clarificationEngine.initialize(force = force)
        }
    }

    private fun buildRelevantStepContext(recipe: Recipe, stepIndex: Int): List<String> {
        if (recipe.steps.isEmpty()) {
            return emptyList()
        }
        val boundedIndex = stepIndex.coerceIn(0, recipe.steps.lastIndex)
        val start = (boundedIndex - 1).coerceAtLeast(0)
        val end = (boundedIndex + 1).coerceAtMost(recipe.steps.lastIndex)
        return recipe.steps
            .subList(start, end + 1)
            .map { step -> "Step ${step.index + 1}: ${step.instruction}" }
    }

    private fun buildDebugLocalTrace(
        startedAt: String,
        durationMs: Long,
        request: ClarificationRequest,
        prompt: String,
        modelStatusBefore: String,
        modelStatusAfter: String,
        responseText: String?,
        errorMessage: String?
    ): String {
        return buildString {
            appendLine("timestamp_utc=$startedAt")
            appendLine("result=${if (errorMessage == null) "success" else "error"}")
            appendLine("duration_ms=$durationMs")
            appendLine("model_provider=${BuildConfig.LLM_PROVIDER}")
            appendLine("model_id=${BuildConfig.LLM_MODEL_ID}")
            appendLine("max_predict_tokens=${BuildConfig.LLM_MAX_PREDICT_TOKENS}")
            appendLine("status_before=$modelStatusBefore")
            appendLine("status_after=$modelStatusAfter")
            appendLine("session_id=${request.sessionId}")
            appendLine("recipe_id=${request.recipeId}")
            appendLine("step_index=${request.stepIndex}")
            appendLine("step_text=${request.stepText}")
            appendLine("relevant_steps_count=${request.relevantStepInstructions.size}")
            appendLine("transcript_window_count=${request.transcriptWindow.size}")
            appendLine()
            appendLine("=== PROMPT SENT TO MODEL ===")
            appendLine(prompt)
            appendLine()
            if (errorMessage == null) {
                appendLine("=== MODEL RESPONSE ===")
                appendLine(responseText.orEmpty())
            } else {
                appendLine("=== MODEL ERROR ===")
                appendLine(errorMessage)
            }
        }
    }

    private fun EngineStatus.toUserMessage(): String {
        return when (this) {
            EngineStatus.Initializing -> "Preparing local model setup..."
            is EngineStatus.Downloading -> {
                val total = this.totalBytes
                if (total == null || total <= 0L) {
                    "Downloading model..."
                } else {
                    val progress = ((bytesRead * 100L) / total).toInt().coerceIn(0, 100)
                    "Downloading model... $progress%"
                }
            }
            EngineStatus.LoadingModel -> "Loading local model..."
            EngineStatus.Ready -> "Local model ready. Pick a recipe to start."
            is EngineStatus.Error -> "Local model setup failed: $message"
        }
    }
}

