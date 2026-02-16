package com.example.sous.core.llm

import kotlinx.coroutines.flow.StateFlow

data class ClarificationRequest(
    val sessionId: String,
    val recipeId: String,
    val stepIndex: Int,
    val stepText: String,
    val relevantStepInstructions: List<String> = emptyList(),
    val userUtterance: String,
    val transcriptWindow: List<String>
)

data class ClarificationResult(
    val spokenText: String
)

sealed interface EngineStatus {
    data object Initializing : EngineStatus
    data class Downloading(val bytesRead: Long, val totalBytes: Long?) : EngineStatus
    data object LoadingModel : EngineStatus
    data object Ready : EngineStatus
    data class Error(val message: String) : EngineStatus
}

interface ClarificationEngine {
    val status: StateFlow<EngineStatus>

    suspend fun initialize(force: Boolean = false): Result<Unit>

    suspend fun generateClarification(request: ClarificationRequest): Result<ClarificationResult>

    fun release()
}
