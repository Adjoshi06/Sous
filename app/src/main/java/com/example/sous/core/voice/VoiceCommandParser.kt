package com.example.sous.core.voice

import java.util.Locale

data class ParsedVoiceInput(
    val command: VoiceCommand,
    val triggeredByWakeWord: Boolean,
    val normalizedText: String
)

class VoiceCommandParser(
    private val wakePhrase: String = DEFAULT_WAKE_PHRASE
) {
    private val wakePhraseRegexes = buildWakePhraseRegexes(wakePhrase)

    fun parsePassive(input: String): ParsedVoiceInput? {
        val normalized = normalize(input)
        if (normalized.isBlank()) {
            return null
        }

        val wakeMatch = findWakeMatch(normalized) ?: run {
            return null
        }

        val afterWake = normalized
            .substring(wakeMatch.range.last + 1)
            .trim()
            .trimStart(',', '.', '!', '?', ';', ':', '-')
        if (afterWake.isBlank()) {
            return ParsedVoiceInput(
                command = VoiceCommand.Unknown,
                triggeredByWakeWord = true,
                normalizedText = normalized
            )
        }

        return ParsedVoiceInput(
            command = parseCommand(afterWake),
            triggeredByWakeWord = true,
            normalizedText = normalized
        )
    }

    fun parseActive(input: String): ParsedVoiceInput {
        val normalized = normalize(input)
        return ParsedVoiceInput(
            command = parseCommand(normalized),
            triggeredByWakeWord = false,
            normalizedText = normalized
        )
    }

    private fun parseCommand(normalized: String): VoiceCommand {
        if (normalized.isBlank()) {
            return VoiceCommand.Unknown
        }

        if (containsAny(normalized, listOf("next", "next step", "move on"))) {
            return VoiceCommand.Next
        }

        if (containsAny(normalized, listOf("done", "finished", "all set", "completed"))) {
            return VoiceCommand.Done
        }

        if (containsAny(normalized, listOf("repeat", "say that again", "again"))) {
            return VoiceCommand.Repeat
        }

        if (containsAny(normalized, listOf("pause", "hold on", "wait"))) {
            return VoiceCommand.Pause
        }

        if (containsAny(normalized, listOf("resume", "continue"))) {
            return VoiceCommand.Resume
        }

        if (containsAny(normalized, listOf("stop", "end session", "quit"))) {
            return VoiceCommand.Stop
        }

        parseTimerDurationSec(normalized)?.let {
            return VoiceCommand.SetTimer(it)
        }

        val looksLikeQuestion = normalized.contains("?") || normalized.startsWith("how ") ||
            normalized.startsWith("what ") || normalized.startsWith("when ") ||
            normalized.startsWith("why ") || normalized.startsWith("can ") ||
            normalized.startsWith("should ") || normalized.startsWith("is ") ||
            normalized.startsWith("do ")

        return if (looksLikeQuestion || normalized.length > 8) {
            VoiceCommand.Clarification(normalized)
        } else {
            VoiceCommand.Unknown
        }
    }

    private fun parseTimerDurationSec(normalized: String): Long? {
        if (!normalized.contains("timer")) {
            return null
        }

        val timerRegex = Regex("""(\d+)\s*(hours|hour|hrs|hr|minutes|minute|mins|min|seconds|second|secs|sec)""")
        val match = timerRegex.find(normalized) ?: return null
        val value = match.groupValues[1].toLongOrNull() ?: return null
        val unit = match.groupValues[2]

        return when {
            unit.startsWith("hour") || unit.startsWith("hr") -> value * 3600
            unit.startsWith("min") -> value * 60
            else -> value
        }
    }

    private fun normalize(text: String): String {
        return text
            .trim()
            .lowercase(Locale.US)
            .replace(Regex("\\s+"), " ")
    }

    private fun containsAny(input: String, candidates: List<String>): Boolean {
        return candidates.any { input.contains(it) }
    }

    private fun buildWakePhraseRegexes(phrase: String): List<Regex> {
        val phrases = linkedSetOf(phrase)
        if (phrase.equals(DEFAULT_WAKE_PHRASE, ignoreCase = true)) {
            phrases.addAll(DEFAULT_WAKE_PHRASE_ALIASES)
        }
        return phrases.map { buildWakePhraseRegex(it) }
    }

    private fun buildWakePhraseRegex(phrase: String): Regex {
        val tokens = phrase
            .lowercase(Locale.US)
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        if (tokens.isEmpty()) {
            return Regex("$^")
        }

        val separatorPattern = """[\s,.;:!?'"-]+"""
        val phrasePattern = tokens.joinToString(separatorPattern) { Regex.escape(it) }
        return Regex("""\b$phrasePattern\b""")
    }

    private fun findWakeMatch(normalized: String): MatchResult? {
        return wakePhraseRegexes
            .asSequence()
            .mapNotNull { it.find(normalized) }
            .minByOrNull { it.range.first }
    }

    companion object {
        const val DEFAULT_WAKE_PHRASE = "hey sous"
        private val DEFAULT_WAKE_PHRASE_ALIASES = listOf(
            "hey chef",
            "hi chef",
            "hey zeus",
            "jesus",
            "hey sue",
            "hey su",
            "hey soo",
            "hey so",
            "hey sew",
            "hey sauce",
            "hey seuss",
            "hi sous",
            "okay sous",
            "ok sous"
        )
    }
}

