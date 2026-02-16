package com.example.sous.core.network

@Deprecated(
    message = "Legacy fallback contract for backend/OpenAI route. Local llama.cpp inference is primary."
)
data class AssistantTurnRequest(
    val sessionId: String,
    val recipeId: String,
    val stepIndex: Int,
    val stepText: String,
    val userUtterance: String,
    val transcriptWindow: List<String>
)

@Deprecated(
    message = "Legacy fallback contract for backend/OpenAI route. Local llama.cpp inference is primary."
)
data class AssistantTurnResponse(
    val spokenText: String,
    val shouldAdvanceStep: Boolean,
    val waitForConfirmation: Boolean,
    val suggestedTimerSec: Long?,
    val followUpPrompt: String?
)

