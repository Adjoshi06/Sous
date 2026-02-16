package com.example.sous.core.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

@Deprecated(
    message = "Legacy fallback path. Primary clarification inference now runs on-device via llama.cpp.",
    replaceWith = ReplaceWith("com.example.sous.core.llm.LocalLlamaClarificationEngine")
)
class BackendApiClient(
    baseUrl: String
) {

    private val normalizedBaseUrl = baseUrl.trimEnd('/')
    private val candidateBaseUrls = buildCandidateBaseUrls(normalizedBaseUrl)

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
        .build()

    fun requestClarification(requestPayload: AssistantTurnRequest): Result<AssistantTurnResponse> {
        var lastError: Throwable? = null

        for (candidateBaseUrl in candidateBaseUrls) {
            val attempt = runCatching {
                requestClarificationAt(candidateBaseUrl, requestPayload)
            }
            if (attempt.isSuccess) {
                return attempt
            }
            lastError = attempt.exceptionOrNull()
        }

        val attempted = candidateBaseUrls.joinToString()
        return Result.failure(
            IllegalStateException(
                "Unable to reach backend using: $attempted" +
                    (lastError?.message?.let { ". Last error: $it" } ?: ""),
                lastError
            )
        )
    }

    private fun requestClarificationAt(
        baseUrl: String,
        requestPayload: AssistantTurnRequest
    ): AssistantTurnResponse {
        val bodyJson = JSONObject()
            .put("sessionId", requestPayload.sessionId)
            .put("recipeId", requestPayload.recipeId)
            .put("stepIndex", requestPayload.stepIndex)
            .put("stepText", requestPayload.stepText)
            .put("userUtterance", requestPayload.userUtterance)
            .put("transcriptWindow", JSONArray(requestPayload.transcriptWindow))

        val request = Request.Builder()
            .url("$baseUrl/v1/cooking/turn")
            .post(
                bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            )
            .build()

        return client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = extractErrorMessage(responseBody)
                error(
                    "Backend request failed with ${response.code} at $baseUrl" +
                        (detail?.let { ": $it" } ?: "")
                )
            }

            if (responseBody.isBlank()) {
                error("Backend returned an empty response at $baseUrl")
            }

            val payload = JSONObject(responseBody)
            AssistantTurnResponse(
                spokenText = payload.optString("spokenText"),
                shouldAdvanceStep = payload.optBoolean("shouldAdvanceStep", false),
                waitForConfirmation = payload.optBoolean("waitForConfirmation", true),
                suggestedTimerSec = if (payload.has("suggestedTimerSec")) {
                    payload.optLong("suggestedTimerSec")
                } else {
                    null
                },
                followUpPrompt = payload.optString("followUpPrompt").ifBlank { null }
            )
        }
    }

    private fun extractErrorMessage(responseBody: String): String? {
        if (responseBody.isBlank()) {
            return null
        }
        return runCatching {
            JSONObject(responseBody).optString("message").ifBlank {
                responseBody.take(120)
            }
        }.getOrElse {
            responseBody.take(120)
        }
    }

    private fun buildCandidateBaseUrls(primaryBaseUrl: String): List<String> {
        val candidates = linkedSetOf(primaryBaseUrl)
        val parsed = primaryBaseUrl.toHttpUrlOrNull()
        val scheme = parsed?.scheme ?: "http"
        val port = parsed?.port ?: 8080
        val host = parsed?.host.orEmpty()

        fun addHost(candidateHost: String) {
            candidates.add("$scheme://$candidateHost:$port")
        }

        when (host) {
            "10.0.2.2" -> {
                addHost("127.0.0.1")
                addHost("localhost")
            }
            "127.0.0.1", "localhost" -> {
                addHost("10.0.2.2")
            }
            else -> {
                addHost("10.0.2.2")
                addHost("127.0.0.1")
                addHost("localhost")
            }
        }

        return candidates.toList()
    }
}
