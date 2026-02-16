@file:Suppress("DEPRECATION")

package com.example.sous.core.llm

import com.example.sous.BuildConfig
import com.example.sous.core.network.AssistantTurnRequest
import com.example.sous.core.network.BackendApiClient
import kotlinx.coroutines.flow.MutableStateFlow

@Deprecated(
    message = "Legacy fallback engine. Primary clarification inference runs on-device via llama.cpp."
)
class DeprecatedRemoteClarificationEngine(
    private val backendApiClient: BackendApiClient = BackendApiClient(BuildConfig.BACKEND_BASE_URL)
) : ClarificationEngine {

    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Ready)
    override val status = _status

    override suspend fun initialize(force: Boolean): Result<Unit> {
        return Result.success(Unit)
    }

    override suspend fun generateClarification(request: ClarificationRequest): Result<ClarificationResult> {
        return backendApiClient.requestClarification(
            AssistantTurnRequest(
                sessionId = request.sessionId,
                recipeId = request.recipeId,
                stepIndex = request.stepIndex,
                stepText = request.stepText,
                userUtterance = request.userUtterance,
                transcriptWindow = request.transcriptWindow
            )
        ).map { response ->
            ClarificationResult(response.spokenText)
        }
    }

    override fun release() {
        // No-op.
    }
}
