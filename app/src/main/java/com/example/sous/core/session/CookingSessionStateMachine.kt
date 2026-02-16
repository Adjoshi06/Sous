package com.example.sous.core.session

import com.example.sous.core.model.Recipe
import com.example.sous.core.voice.VoiceCommand

enum class SessionPhase {
    IDLE,
    SPEAKING_STEP,
    WAITING_CONFIRM,
    LISTENING,
    PROCESSING,
    PAUSED,
    COMPLETED,
    ERROR
}

data class CookingSessionState(
    val sessionId: String? = null,
    val recipe: Recipe? = null,
    val stepIndex: Int = 0,
    val phase: SessionPhase = SessionPhase.IDLE,
    val assistantMessage: String = "",
    val lastUserUtterance: String? = null,
    val transcript: List<String> = emptyList(),
    val timerRemainingSec: Long? = null,
    val isTimerRunning: Boolean = false,
    val errorMessage: String? = null
) {
    val currentStep = recipe?.steps?.getOrNull(stepIndex)

    val isActive: Boolean
        get() = phase != SessionPhase.IDLE && phase != SessionPhase.COMPLETED
}

sealed interface SessionEvent {
    data class StartSession(val sessionId: String, val recipe: Recipe) : SessionEvent
    data object SpeechCompleted : SessionEvent
    data class VoiceCommandReceived(val command: VoiceCommand, val rawText: String) : SessionEvent
    data class ClarificationReady(val spokenText: String) : SessionEvent
    data class TimerExpired(val durationSec: Long) : SessionEvent
    data class TimerTick(val remainingSec: Long) : SessionEvent
    data class Fail(val message: String) : SessionEvent
    data object StopSession : SessionEvent
}

sealed interface SessionEffect {
    data class Speak(val text: String) : SessionEffect
    data object StartPassiveListening : SessionEffect
    data object StopListening : SessionEffect
    data class ScheduleTimer(val durationSec: Long) : SessionEffect
    data object EndSession : SessionEffect
}

data class SessionTransition(
    val state: CookingSessionState,
    val effects: List<SessionEffect> = emptyList()
)

class CookingSessionStateMachine {

    fun reduce(state: CookingSessionState, event: SessionEvent): SessionTransition {
        return when (event) {
            is SessionEvent.StartSession -> onStartSession(event)
            SessionEvent.SpeechCompleted -> onSpeechCompleted(state)
            is SessionEvent.VoiceCommandReceived -> onVoiceCommand(state, event)
            is SessionEvent.ClarificationReady -> onClarificationReady(state, event)
            is SessionEvent.TimerExpired -> onTimerExpired(state, event)
            is SessionEvent.TimerTick -> onTimerTick(state, event)
            is SessionEvent.Fail -> onFailure(state, event)
            SessionEvent.StopSession -> onStopSession(state)
        }
    }

    private fun onStartSession(event: SessionEvent.StartSession): SessionTransition {
        val initialState = CookingSessionState(
            sessionId = event.sessionId,
            recipe = event.recipe,
            stepIndex = 0,
            phase = SessionPhase.SPEAKING_STEP,
            assistantMessage = buildStepInstruction(event.recipe, 0),
            transcript = emptyList()
        )
        return SessionTransition(
            state = initialState,
            effects = listOf(
                SessionEffect.StopListening,
                SessionEffect.Speak(initialState.assistantMessage)
            )
        )
    }

    private fun onSpeechCompleted(state: CookingSessionState): SessionTransition {
        return when (state.phase) {
            SessionPhase.SPEAKING_STEP -> SessionTransition(
                state = state.copy(phase = SessionPhase.WAITING_CONFIRM),
                effects = listOf(SessionEffect.StartPassiveListening)
            )

            SessionPhase.COMPLETED -> SessionTransition(
                state = state,
                effects = listOf(SessionEffect.EndSession)
            )

            SessionPhase.PAUSED -> SessionTransition(
                state = state,
                effects = listOf(SessionEffect.StartPassiveListening)
            )

            else -> SessionTransition(state = state)
        }
    }

    private fun onVoiceCommand(
        state: CookingSessionState,
        event: SessionEvent.VoiceCommandReceived
    ): SessionTransition {
        val baseState = state.copy(
            lastUserUtterance = event.rawText,
            transcript = state.transcript + "User: ${event.rawText}"
        )

        return when (event.command) {
            VoiceCommand.Next,
            VoiceCommand.Done -> onAdvanceCommand(baseState, event.command)

            VoiceCommand.Repeat -> {
                val repeatedInstruction = buildStepInstruction(baseState.recipe ?: return SessionTransition(baseState), baseState.stepIndex)
                val spoken = "Got it. Repeating the current step. $repeatedInstruction"
                SessionTransition(
                    state = baseState.copy(
                        phase = SessionPhase.SPEAKING_STEP,
                        assistantMessage = spoken,
                        transcript = baseState.transcript + "Assistant: $spoken"
                    ),
                    effects = listOf(
                        SessionEffect.StopListening,
                        SessionEffect.Speak(spoken)
                    )
                )
            }

            is VoiceCommand.SetTimer -> {
                val timerMessage = "Got it. Timer started for ${formatDuration(event.command.durationSec)}. Say 'hey sous done' or 'hey chef done' when you finish this step."
                SessionTransition(
                    state = baseState.copy(
                        phase = SessionPhase.SPEAKING_STEP,
                        assistantMessage = timerMessage,
                        timerRemainingSec = event.command.durationSec,
                        isTimerRunning = true,
                        transcript = baseState.transcript + "Assistant: $timerMessage"
                    ),
                    effects = listOf(
                        SessionEffect.StopListening,
                        SessionEffect.ScheduleTimer(event.command.durationSec),
                        SessionEffect.Speak(timerMessage)
                    )
                )
            }

            is VoiceCommand.Clarification -> {
                val acknowledgement = "Got it. Let me think about that."
                SessionTransition(
                    state = baseState.copy(
                        phase = SessionPhase.PROCESSING,
                        assistantMessage = acknowledgement,
                        transcript = baseState.transcript + "Assistant: $acknowledgement"
                    ),
                    effects = listOf(
                        SessionEffect.StopListening,
                        SessionEffect.Speak(acknowledgement)
                    )
                )
            }

            VoiceCommand.Pause -> {
                val pauseMessage = "Got it. Cooking session paused. Say 'hey sous resume' or 'hey chef resume' when you're ready to continue."
                SessionTransition(
                    state = baseState.copy(
                        phase = SessionPhase.PAUSED,
                        assistantMessage = pauseMessage,
                        transcript = baseState.transcript + "Assistant: $pauseMessage"
                    ),
                    effects = listOf(
                        SessionEffect.StopListening,
                        SessionEffect.Speak(pauseMessage)
                    )
                )
            }

            VoiceCommand.Resume -> {
                val resumeMessage = "Got it. Resuming. ${buildConfirmationPrompt(baseState.recipe, baseState.stepIndex)}"
                SessionTransition(
                    state = baseState.copy(
                        phase = SessionPhase.SPEAKING_STEP,
                        assistantMessage = resumeMessage,
                        transcript = baseState.transcript + "Assistant: $resumeMessage"
                    ),
                    effects = listOf(
                        SessionEffect.StopListening,
                        SessionEffect.Speak(resumeMessage)
                    )
                )
            }

            VoiceCommand.Stop -> {
                val message = "Got it. Session ended."
                SessionTransition(
                    state = baseState.copy(
                        phase = SessionPhase.COMPLETED,
                        assistantMessage = message,
                        transcript = baseState.transcript + "Assistant: $message"
                    ),
                    effects = listOf(
                        SessionEffect.StopListening,
                        SessionEffect.Speak(message)
                    )
                )
            }

            VoiceCommand.Unknown -> {
                val clarification = "I heard you, but I didn't catch that command. Say 'hey sous done' or 'hey chef done', 'next', 'repeat', or ask a cooking question."
                SessionTransition(
                    state = baseState.copy(
                        phase = SessionPhase.SPEAKING_STEP,
                        assistantMessage = clarification,
                        transcript = baseState.transcript + "Assistant: $clarification"
                    ),
                    effects = listOf(
                        SessionEffect.StopListening,
                        SessionEffect.Speak(clarification)
                    )
                )
            }
        }
    }

    private fun onAdvanceCommand(state: CookingSessionState, command: VoiceCommand): SessionTransition {
        val recipe = state.recipe ?: return SessionTransition(state)
        val acknowledgement = when (command) {
            VoiceCommand.Done -> "Got it. Marking this step done."
            VoiceCommand.Next -> "Got it. Moving to the next step."
            else -> "Got it."
        }

        if (state.phase == SessionPhase.PAUSED) {
            val pauseMessage = "$acknowledgement You're paused. Say 'hey sous resume' or 'hey chef resume' before moving to the next step."
            return SessionTransition(
                state = state.copy(
                    phase = SessionPhase.SPEAKING_STEP,
                    assistantMessage = pauseMessage,
                    transcript = state.transcript + "Assistant: $pauseMessage"
                ),
                effects = listOf(
                    SessionEffect.StopListening,
                    SessionEffect.Speak(pauseMessage)
                )
            )
        }

        if (state.phase != SessionPhase.WAITING_CONFIRM) {
            val message = "$acknowledgement I'm still finishing the current instruction."
            return SessionTransition(
                state = state.copy(
                    phase = SessionPhase.SPEAKING_STEP,
                    assistantMessage = message,
                    transcript = state.transcript + "Assistant: $message"
                ),
                effects = listOf(
                    SessionEffect.StopListening,
                    SessionEffect.Speak(message)
                )
            )
        }

        val nextIndex = state.stepIndex + 1
        if (nextIndex >= recipe.steps.size) {
            val completed = "$acknowledgement Great work. You completed ${recipe.title}."
            return SessionTransition(
                state = state.copy(
                    phase = SessionPhase.COMPLETED,
                    assistantMessage = completed,
                    isTimerRunning = false,
                    timerRemainingSec = null,
                    transcript = state.transcript + "Assistant: $completed"
                ),
                effects = listOf(
                    SessionEffect.StopListening,
                    SessionEffect.Speak(completed)
                )
            )
        }

        val nextInstruction = buildStepInstruction(recipe, nextIndex)
        val spoken = "$acknowledgement $nextInstruction"
        return SessionTransition(
            state = state.copy(
                stepIndex = nextIndex,
                phase = SessionPhase.SPEAKING_STEP,
                assistantMessage = spoken,
                transcript = state.transcript + "Assistant: $spoken"
            ),
            effects = listOf(
                SessionEffect.StopListening,
                SessionEffect.Speak(spoken)
            )
        )
    }

    private fun onClarificationReady(
        state: CookingSessionState,
        event: SessionEvent.ClarificationReady
    ): SessionTransition {
        val text = event.spokenText.ifBlank {
            "I couldn't generate a clarification right now."
        }
        val spoken = "$text ${buildConfirmationPrompt(state.recipe, state.stepIndex)}"
        return SessionTransition(
            state = state.copy(
                phase = SessionPhase.SPEAKING_STEP,
                assistantMessage = spoken,
                transcript = state.transcript + "Assistant: $spoken"
            ),
            effects = listOf(
                SessionEffect.Speak(spoken)
            )
        )
    }

    private fun onTimerExpired(
        state: CookingSessionState,
        event: SessionEvent.TimerExpired
    ): SessionTransition {
        if (state.phase == SessionPhase.IDLE || state.phase == SessionPhase.COMPLETED) {
            return SessionTransition(state)
        }
        val message = "Your ${formatDuration(event.durationSec)} timer finished. ${buildConfirmationPrompt(state.recipe, state.stepIndex)}"
        return SessionTransition(
            state = state.copy(
                phase = SessionPhase.SPEAKING_STEP,
                assistantMessage = message,
                timerRemainingSec = 0,
                isTimerRunning = false,
                transcript = state.transcript + "Assistant: $message"
            ),
            effects = listOf(
                SessionEffect.StopListening,
                SessionEffect.Speak(message)
            )
        )
    }

    private fun onTimerTick(
        state: CookingSessionState,
        event: SessionEvent.TimerTick
    ): SessionTransition {
        return SessionTransition(
            state = state.copy(
                timerRemainingSec = event.remainingSec,
                isTimerRunning = event.remainingSec > 0
            )
        )
    }

    private fun onFailure(
        state: CookingSessionState,
        event: SessionEvent.Fail
    ): SessionTransition {
        return SessionTransition(
            state = state.copy(
                phase = SessionPhase.ERROR,
                errorMessage = event.message,
                assistantMessage = "Something went wrong: ${event.message}",
                transcript = state.transcript + "Assistant: Something went wrong: ${event.message}"
            ),
            effects = listOf(SessionEffect.StopListening)
        )
    }

    private fun onStopSession(state: CookingSessionState): SessionTransition {
        return SessionTransition(
            state = state.copy(
                phase = SessionPhase.COMPLETED,
                isTimerRunning = false,
                timerRemainingSec = null,
                assistantMessage = "Session stopped.",
                transcript = state.transcript + "Assistant: Session stopped."
            ),
            effects = listOf(
                SessionEffect.StopListening,
                SessionEffect.EndSession
            )
        )
    }

    private fun buildStepInstruction(recipe: Recipe, stepIndex: Int): String {
        val stepNumber = stepIndex + 1
        val total = recipe.steps.size
        val stepText = recipe.steps[stepIndex].instruction
        return "Step $stepNumber of $total. $stepText ${buildConfirmationPrompt(recipe, stepIndex)}"
    }

    private fun buildConfirmationPrompt(recipe: Recipe?, stepIndex: Int): String {
        if (recipe == null || stepIndex !in recipe.steps.indices) {
            return "Say hey sous done or hey chef done when you are ready to continue."
        }
        return "Say hey sous done or hey chef done when finished, or say hey sous repeat or hey chef repeat to hear this step again."
    }

    private fun formatDuration(durationSec: Long): String {
        if (durationSec % 3600 == 0L) {
            val hours = durationSec / 3600
            return if (hours == 1L) "1 hour" else "$hours hours"
        }
        if (durationSec % 60 == 0L) {
            val minutes = durationSec / 60
            return if (minutes == 1L) "1 minute" else "$minutes minutes"
        }
        return if (durationSec == 1L) "1 second" else "$durationSec seconds"
    }
}

