package com.example.sous.core.llm

import com.example.sous.BuildConfig

data class LocalLlmConfig(
    val provider: String,
    val modelId: String,
    val modelFilename: String,
    val modelUrl: String,
    val modelSha256: String,
    val systemPrompt: String,
    val maxPredictTokens: Int,
    val maxResponseChars: Int = 1200
) {
    companion object {
        fun fromBuildConfig(): LocalLlmConfig {
            return LocalLlmConfig(
                provider = BuildConfig.LLM_PROVIDER,
                modelId = BuildConfig.LLM_MODEL_ID,
                modelFilename = BuildConfig.LLM_MODEL_FILENAME,
                modelUrl = BuildConfig.LLM_MODEL_URL,
                modelSha256 = BuildConfig.LLM_MODEL_SHA256,
                systemPrompt = BuildConfig.LLM_SYSTEM_PROMPT,
                maxPredictTokens = BuildConfig.LLM_MAX_PREDICT_TOKENS
            )
        }
    }
}
