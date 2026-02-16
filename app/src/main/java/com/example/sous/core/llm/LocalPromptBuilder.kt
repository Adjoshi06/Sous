package com.example.sous.core.llm

object LocalPromptBuilder {

    fun build(request: ClarificationRequest): String {
        val relevantSteps = request.relevantStepInstructions
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty {
                request.stepText
                    .trim()
                    .takeIf { it.isNotBlank() }
                    ?.let { listOf(it) }
                    ?: emptyList()
            }

        val transcriptWindow = request.transcriptWindow
            .map { it.trim() }
            .filter { it.isNotBlank() }

        return buildList {
            add("Relevant steps:")
            if (relevantSteps.isEmpty()) {
                add("- (none provided)")
            } else {
                relevantSteps.forEach { step ->
                    add("- $step")
                }
            }

            add("User query: ${request.userUtterance}")
            add("Recent transcript:")
            if (transcriptWindow.isEmpty()) {
                add("- (none)")
            } else {
                transcriptWindow.forEach { line ->
                    add("- $line")
                }
            }
        }.joinToString("\n")
    }
}
