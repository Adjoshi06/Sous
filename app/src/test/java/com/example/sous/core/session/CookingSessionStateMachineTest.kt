package com.example.sous.core.session

import com.example.sous.core.model.Recipe
import com.example.sous.core.model.RecipeStep
import com.example.sous.core.voice.VoiceCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CookingSessionStateMachineTest {

    private val stateMachine = CookingSessionStateMachine()

    private val recipe = Recipe(
        id = "test",
        title = "Test Recipe",
        servings = 1,
        steps = listOf(
            RecipeStep(index = 0, instruction = "Step one"),
            RecipeStep(index = 1, instruction = "Step two")
        )
    )

    @Test
    fun `does not advance step unless waiting for confirmation`() {
        val started = stateMachine.reduce(
            CookingSessionState(),
            SessionEvent.StartSession(sessionId = "session-1", recipe = recipe)
        ).state

        val transition = stateMachine.reduce(
            started,
            SessionEvent.VoiceCommandReceived(VoiceCommand.Done, "done")
        )

        assertEquals(0, transition.state.stepIndex)
        assertEquals(SessionPhase.SPEAKING_STEP, transition.state.phase)
    }

    @Test
    fun `advances step when done command arrives during waiting confirm`() {
        val started = stateMachine.reduce(
            CookingSessionState(),
            SessionEvent.StartSession(sessionId = "session-1", recipe = recipe)
        ).state

        val waiting = stateMachine.reduce(started, SessionEvent.SpeechCompleted).state

        val advanced = stateMachine.reduce(
            waiting,
            SessionEvent.VoiceCommandReceived(VoiceCommand.Done, "done")
        )

        assertEquals(1, advanced.state.stepIndex)
        assertEquals(SessionPhase.SPEAKING_STEP, advanced.state.phase)
        assertTrue(advanced.state.assistantMessage.startsWith("Got it."))
    }

    @Test
    fun `clarification response keeps current step`() {
        val started = stateMachine.reduce(
            CookingSessionState(),
            SessionEvent.StartSession(sessionId = "session-1", recipe = recipe)
        ).state

        val waiting = stateMachine.reduce(started, SessionEvent.SpeechCompleted).state

        val processing = stateMachine.reduce(
            waiting,
            SessionEvent.VoiceCommandReceived(
                VoiceCommand.Clarification("how long should I whisk"),
                "how long should i whisk"
            )
        ).state

        val clarified = stateMachine.reduce(
            processing,
            SessionEvent.ClarificationReady("Whisk until smooth and lightly frothy.")
        )

        assertEquals(0, clarified.state.stepIndex)
        assertTrue(clarified.state.assistantMessage.contains("Whisk until smooth"))
    }
}

