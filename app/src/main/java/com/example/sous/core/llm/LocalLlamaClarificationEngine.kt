package com.example.sous.core.llm

import android.content.Context
import android.util.Log
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class LocalLlamaClarificationEngine(
    context: Context,
    private val config: LocalLlmConfig = LocalLlmConfig.fromBuildConfig(),
    private val modelSetupManager: ModelSetupManager = ModelSetupManager(context, config)
) : ClarificationEngine {

    private val engine: InferenceEngine = AiChat.getInferenceEngine(context.applicationContext)
    private val initMutex = Mutex()
    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Initializing)

    override val status = _status.asStateFlow()

    @Volatile
    private var loadedModelPath: String? = null

    override suspend fun initialize(force: Boolean): Result<Unit> {
        return initMutex.withLock {
            val previousStatus = _status.value
            if (!force && previousStatus is EngineStatus.Ready) {
                return@withLock Result.success(Unit)
            }

            withContext(Dispatchers.IO) {
                runCatching {
                    _status.value = EngineStatus.Initializing
                    val modelFile = modelSetupManager.ensureModelFile(forceRedownload = force) { bytesRead, total ->
                        _status.value = EngineStatus.Downloading(bytesRead, total)
                    }.getOrThrow()

                    _status.value = EngineStatus.LoadingModel
                    val shouldReloadModel = force ||
                        previousStatus is EngineStatus.Error ||
                        loadedModelPath != modelFile.absolutePath
                    if (shouldReloadModel && loadedModelPath != null) {
                        runCatching { engine.cleanUp() }
                    }

                    if (shouldReloadModel) {
                        engine.loadModel(modelFile.absolutePath)
                        engine.setSystemPrompt(config.systemPrompt)
                        loadedModelPath = modelFile.absolutePath
                    }

                    _status.value = EngineStatus.Ready
                }.onFailure {
                    val message = it.message ?: "Local model setup failed"
                    Log.e(TAG, message, it)
                    _status.value = EngineStatus.Error(message)
                }
            }
        }
    }

    override suspend fun generateClarification(request: ClarificationRequest): Result<ClarificationResult> {
        val ready = initialize(force = false)
        if (ready.isFailure) {
            return Result.failure(ready.exceptionOrNull() ?: IllegalStateException("Local model is not ready"))
        }

        return runCatching {
            val prompt = LocalPromptBuilder.build(request)
            val responseBuffer = StringBuilder()
            withTimeout(GENERATION_TIMEOUT_MS) {
                engine.sendUserPrompt(prompt, predictLength = config.maxPredictTokens).collect { token ->
                    if (responseBuffer.length < config.maxResponseChars) {
                        responseBuffer.append(token)
                    }
                }
            }

            val spokenText = responseBuffer.toString().trim().ifBlank {
                "Continue this step, and tell me when you are done."
            }
            ClarificationResult(spokenText)
        }.onFailure {
            val message = it.message ?: "Local model generation failed"
            if (it is TimeoutCancellationException) {
                Log.w(TAG, "Local model generation timed out after ${GENERATION_TIMEOUT_MS}ms", it)
                // Timeout does not imply model setup failure; keep engine marked ready for retries.
                _status.value = EngineStatus.Ready
            } else {
                Log.e(TAG, message, it)
                _status.value = EngineStatus.Error(message)
            }
        }
    }

    override fun release() {
        runCatching {
            engine.destroy()
        }.onFailure {
            Log.w(TAG, "Failed to release inference engine", it)
        }
    }

    companion object {
        private const val TAG = "LocalLlamaEngine"
        private const val GENERATION_TIMEOUT_MS = 60_000L
    }
}
