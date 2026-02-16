package com.example.sous.core.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.sous.BuildConfig
import java.util.Locale

class VoiceInputEngine(
    private val context: Context,
    private val parser: VoiceCommandParser,
    private val callbacks: Callbacks
) {

    interface Callbacks {
        fun onWakeWordHeard()
        fun onCommand(command: VoiceCommand, rawText: String)
        fun onError(message: String)
    }

    private enum class Mode {
        PASSIVE,
        ACTIVE
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val wakePrefixRegex = Regex("""\b(hey|hi|okay|ok)\b""")
    private val wakeNameRegex = Regex("""\b(sous|su|sue|soo|so|sew|seuss|sauce|sus|sou|chef|shef|zeus|jesus)\b""")
    private val wakeNameAtStartRegex = Regex("""^(sous|su|sue|soo|sew|seuss|sauce|sus|sou|chef|shef|zeus|jesus)\b""")

    private var recognizer: SpeechRecognizer? = null
    private var keepPassiveListening = false
    private var mode = Mode.PASSIVE
    private var isListening = false
    private var wakeDetectedFromPartial = false
    private var commandDetectedFromPartial: Pair<VoiceCommand, String>? = null

    fun startPassiveListening() {
        if (!hasRecordPermission()) {
            callbacks.onError("Microphone permission is required for voice commands")
            return
        }
        logDebug("startPassiveListening requested")
        keepPassiveListening = true
        mode = Mode.PASSIVE
        clearPassiveDetections()
        ensureRecognizer()
        startListeningInternal(delayMs = 80)
    }

    fun startActiveListening() {
        if (!hasRecordPermission()) {
            callbacks.onError("Microphone permission is required for voice commands")
            return
        }
        logDebug("startActiveListening requested")
        keepPassiveListening = false
        mode = Mode.ACTIVE
        clearPassiveDetections()
        ensureRecognizer()
        startListeningInternal(delayMs = 40)
    }

    fun stopListening() {
        logDebug("stopListening requested")
        keepPassiveListening = false
        isListening = false
        clearPassiveDetections()
        recognizer?.cancel()
    }

    fun release() {
        logDebug("release requested")
        stopListening()
        recognizer?.destroy()
        recognizer = null
    }

    private fun ensureRecognizer() {
        if (recognizer != null) {
            return
        }

        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    logDebug("onReadyForSpeech mode=$mode keepPassiveListening=$keepPassiveListening")
                }

                override fun onBeginningOfSpeech() {
                    logDebug("onBeginningOfSpeech mode=$mode")
                }

                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    logDebug("onEndOfSpeech mode=$mode")
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onError(error: Int) {
                    logDebug("onError mode=$mode keepPassiveListening=$keepPassiveListening error=${errorName(error)}($error)")
                    isListening = false
                    clearPassiveDetections()
                    if (keepPassiveListening) {
                        startListeningInternal(delayMs = 350)
                    } else if (mode == Mode.ACTIVE) {
                        callbacks.onError("I couldn't hear that clearly. Try saying the command again.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (mode != Mode.PASSIVE || !keepPassiveListening) {
                        return
                    }

                    val matches = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.filterNotNull()
                        .orEmpty()
                    if (matches.isNotEmpty()) {
                        logDebug("onPartialResults mode=$mode matches=${formatCandidates(matches)}")
                    }

                    val passiveMatch = matches.firstNotNullOfOrNull { candidate ->
                        parsePassiveCandidate(candidate)
                    } ?: return

                    logDebug(
                        "passive partial wake match command=${passiveMatch.first.command} text=\"${compact(passiveMatch.second)}\""
                    )
                    wakeDetectedFromPartial = true
                    if (passiveMatch.first.command != VoiceCommand.Unknown) {
                        commandDetectedFromPartial = passiveMatch.first.command to passiveMatch.second
                    }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    val matches = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.filterNotNull()
                        .orEmpty()
                    logDebug("onResults mode=$mode matches=${formatCandidates(matches)}")

                    if (matches.isEmpty()) {
                        if (mode == Mode.PASSIVE) {
                            clearPassiveDetections()
                        }
                        if (keepPassiveListening) {
                            startListeningInternal(delayMs = 200)
                        }
                        return
                    }

                    if (mode == Mode.PASSIVE) {
                        val passiveMatch = matches.firstNotNullOfOrNull { candidate ->
                            parsePassiveCandidate(candidate)
                        }

                        val partialCommandMatch = commandDetectedFromPartial?.let { (command, text) ->
                            ParsedVoiceInput(
                                command = command,
                                triggeredByWakeWord = true,
                                normalizedText = parser.parseActive(text).normalizedText
                            ) to text
                        }

                        val resolvedMatch = passiveMatch ?: partialCommandMatch

                        val wakeDetected = wakeDetectedFromPartial
                        clearPassiveDetections()

                        if (resolvedMatch != null) {
                            val (parsed, matchedText) = resolvedMatch
                            logDebug(
                                "passive resolved command=${parsed.command} wakeTriggered=${parsed.triggeredByWakeWord} text=\"${compact(matchedText)}\""
                            )
                            if (parsed.command == VoiceCommand.Unknown) {
                                logDebug("wake phrase detected without command, switching to active listening")
                                callbacks.onWakeWordHeard()
                                startActiveListening()
                                return
                            }
                            logDebug("dispatching passive command=${parsed.command}")
                            callbacks.onCommand(parsed.command, matchedText)
                        } else if (wakeDetected) {
                            logDebug("wake detected from partial only, switching to active listening")
                            callbacks.onWakeWordHeard()
                            startActiveListening()
                            return
                        } else {
                            logDebug("no wake phrase detected in passive results")
                        }
                        if (keepPassiveListening) {
                            startListeningInternal(delayMs = 150)
                        }
                        return
                    }

                    val bestActiveMatch = matches.firstNotNullOfOrNull { candidate ->
                        val parsed = parser.parseActive(candidate)
                        if (parsed.command != VoiceCommand.Unknown) {
                            parsed to candidate
                        } else {
                            null
                        }
                    } ?: run {
                        val fallback = matches.first()
                        parser.parseActive(fallback) to fallback
                    }

                    logDebug(
                        "active resolved command=${bestActiveMatch.first.command} text=\"${compact(bestActiveMatch.second)}\""
                    )
                    callbacks.onCommand(bestActiveMatch.first.command, bestActiveMatch.second)
                }
            })
        }
    }

    private fun clearPassiveDetections() {
        wakeDetectedFromPartial = false
        commandDetectedFromPartial = null
    }

    private fun startListeningInternal(delayMs: Long) {
        if (!hasRecordPermission()) {
            callbacks.onError("Microphone permission is required for voice commands")
            return
        }

        if (isListening) {
            return
        }

        mainHandler.postDelayed({
            if (isListening) {
                return@postDelayed
            }
            val speechRecognizer = recognizer ?: return@postDelayed
            if (mode == Mode.PASSIVE) {
                clearPassiveDetections()
            }
            isListening = true
            logDebug("startListeningInternal mode=$mode delayMs=$delayMs keepPassiveListening=$keepPassiveListening")
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, Locale.US.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            }
            speechRecognizer.startListening(intent)
        }, delayMs)
    }

    private fun parsePassiveCandidate(candidate: String): Pair<ParsedVoiceInput, String>? {
        parser.parsePassive(candidate)?.let { parsed ->
            return parsed to candidate
        }

        val activeParsed = parser.parseActive(candidate)
        val normalized = activeParsed.normalizedText
        val hasWakePrefix = wakePrefixRegex.containsMatchIn(normalized)
        val hasWakeName = wakeNameRegex.containsMatchIn(normalized)
        val startsWithWakeName = wakeNameAtStartRegex.containsMatchIn(normalized)
        val likelyWake = (hasWakePrefix && hasWakeName) || startsWithWakeName
        if (!likelyWake) {
            return null
        }

        return activeParsed.copy(
            command = if (activeParsed.command == VoiceCommand.Unknown) VoiceCommand.Unknown else activeParsed.command,
            triggeredByWakeWord = true
        ) to candidate
    }

    private fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun formatCandidates(candidates: List<String>): String {
        if (candidates.isEmpty()) {
            return "[]"
        }
        return candidates.joinToString(prefix = "[", postfix = "]", separator = ", ") { "\"${compact(it)}\"" }
    }

    private fun compact(text: String, maxLen: Int = 80): String {
        val normalized = text.replace('\n', ' ').replace('\r', ' ').trim()
        return if (normalized.length <= maxLen) normalized else normalized.take(maxLen - 3) + "..."
    }

    private fun errorName(error: Int): String {
        return when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO"
            SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS"
            SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT"
            SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY"
            SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT"
            else -> "ERROR_UNKNOWN"
        }
    }

    private fun logDebug(message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
    }

    companion object {
        private const val TAG = "SousVoiceInput"
    }
}

