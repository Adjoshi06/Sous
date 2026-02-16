package com.example.sous.core.llm

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class ModelSetupManager(
    context: Context,
    private val config: LocalLlmConfig,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .writeTimeout(5, TimeUnit.MINUTES)
        .build()
) {

    private val appContext = context.applicationContext
    private val setupPrefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun modelFile(): File {
        val modelsDir = File(appContext.filesDir, MODELS_DIR_NAME)
        if (!modelsDir.exists()) {
            modelsDir.mkdirs()
        }
        return File(modelsDir, config.modelFilename)
    }

    fun persistedModelPath(): String? = setupPrefs.getString(KEY_MODEL_PATH, null)

    fun persistedModelId(): String? = setupPrefs.getString(KEY_MODEL_ID, null)

    fun persistedModelUrl(): String? = setupPrefs.getString(KEY_MODEL_URL, null)

    suspend fun ensureModelFile(
        forceRedownload: Boolean = false,
        onProgress: (bytesRead: Long, totalBytes: Long?) -> Unit = { _, _ -> }
    ): Result<File> {
        return runCatching {
            val modelFile = modelFile()
            val hasExistingModelFile = modelFile.exists() && modelFile.length() > 0L
            if (!forceRedownload && hasExistingModelFile && isCurrentModelMetadata(modelFile)) {
                validateChecksumIfProvided(modelFile)
                persistModelMetadata(modelFile)
                return@runCatching modelFile
            }

            if (!forceRedownload && hasExistingModelFile && config.modelUrl.isBlank()) {
                validateChecksumIfProvided(modelFile)
                persistModelMetadata(modelFile)
                return@runCatching modelFile
            }

            if (config.modelUrl.isBlank()) {
                error(
                    "Local model URL is not configured. " +
                        "Set -Psous.llmModelUrl and optionally -Psous.llmModelSha256."
                )
            }

            val tmpFile = File(modelFile.parentFile, "${modelFile.name}.download")
            if (tmpFile.exists()) {
                tmpFile.delete()
            }

            val request = Request.Builder()
                .url(config.modelUrl)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Model download failed with HTTP ${response.code}")
                }
                val body = response.body ?: error("Model download returned an empty response body")
                val totalBytes = body.contentLength().takeIf { it > 0L }

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var bytesRead = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) {
                                break
                            }
                            output.write(buffer, 0, count)
                            bytesRead += count
                            onProgress(bytesRead, totalBytes)
                        }
                        output.flush()
                    }
                }
            }

            validateChecksumIfProvided(tmpFile)

            if (modelFile.exists()) {
                modelFile.delete()
            }
            if (!tmpFile.renameTo(modelFile)) {
                tmpFile.copyTo(modelFile, overwrite = true)
                tmpFile.delete()
            }

            persistModelMetadata(modelFile)
            modelFile
        }
    }

    private fun validateChecksumIfProvided(file: File) {
        val configuredSha = config.modelSha256.trim().lowercase()
        if (configuredSha.isBlank()) {
            return
        }
        val fileSha = sha256(file)
        if (fileSha != configuredSha) {
            file.delete()
            error("Model checksum mismatch for ${file.name}")
        }
    }

    private fun persistModelMetadata(modelFile: File) {
        setupPrefs.edit()
            .putString(KEY_MODEL_ID, config.modelId)
            .putString(KEY_MODEL_PATH, modelFile.absolutePath)
            .putString(KEY_MODEL_URL, config.modelUrl.trim())
            .putLong(KEY_MODEL_SIZE, modelFile.length())
            .putLong(KEY_LAST_READY_EPOCH_MS, System.currentTimeMillis())
            .apply()
    }

    private fun isCurrentModelMetadata(modelFile: File): Boolean {
        val persistedPath = persistedModelPath()
        val persistedModelId = persistedModelId()
        val persistedModelUrl = persistedModelUrl()
        val configuredUrl = config.modelUrl.trim()

        return persistedPath == modelFile.absolutePath &&
            persistedModelId == config.modelId &&
            persistedModelUrl == configuredUrl
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) {
                    break
                }
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val PREFS_NAME = "local_llm_setup"
        private const val MODELS_DIR_NAME = "models"
        private const val KEY_MODEL_ID = "model_id"
        private const val KEY_MODEL_PATH = "model_path"
        private const val KEY_MODEL_URL = "model_url"
        private const val KEY_MODEL_SIZE = "model_size"
        private const val KEY_LAST_READY_EPOCH_MS = "last_ready_epoch_ms"
    }
}
