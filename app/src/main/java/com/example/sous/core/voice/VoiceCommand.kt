package com.example.sous.core.voice

sealed interface VoiceCommand {
    data object Next : VoiceCommand
    data object Done : VoiceCommand
    data object Repeat : VoiceCommand
    data class SetTimer(val durationSec: Long) : VoiceCommand
    data class Clarification(val question: String) : VoiceCommand
    data object Pause : VoiceCommand
    data object Resume : VoiceCommand
    data object Stop : VoiceCommand
    data object Unknown : VoiceCommand
}

