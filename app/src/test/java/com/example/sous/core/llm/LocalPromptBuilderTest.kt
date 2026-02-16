package com.example.sous.core.llm

import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPromptBuilderTest {

    @Test
    fun `build includes only relevant steps query and transcript`() {
        val prompt = LocalPromptBuilder.build(
            ClarificationRequest(
                sessionId = "session-1",
                recipeId = "recipe-1",
                stepIndex = 2,
                stepText = "Whisk eggs for 30 seconds.",
                relevantStepInstructions = listOf(
                    "Step 2: Add butter to the pan.",
                    "Step 3: Whisk eggs for 30 seconds.",
                    "Step 4: Fold and plate."
                ),
                userUtterance = "How hard should I whisk?",
                transcriptWindow = listOf("User: previous", "Assistant: previous")
            )
        )

        assertTrue(prompt.contains("Relevant steps:"))
        assertTrue(prompt.contains("- Step 2: Add butter to the pan."))
        assertTrue(prompt.contains("- Step 3: Whisk eggs for 30 seconds."))
        assertTrue(prompt.contains("- Step 4: Fold and plate."))
        assertTrue(prompt.contains("User query: How hard should I whisk?"))
        assertTrue(prompt.contains("Recent transcript:"))
        assertTrue(prompt.contains("- User: previous"))
        assertTrue(prompt.contains("- Assistant: previous"))

        assertTrue(!prompt.contains("Session:"))
        assertTrue(!prompt.contains("Recipe:"))
        assertTrue(!prompt.contains("Current step index:"))
    }

    @Test
    fun `build falls back to step text when relevant steps are not provided`() {
        val prompt = LocalPromptBuilder.build(
            ClarificationRequest(
                sessionId = "session-1",
                recipeId = "recipe-1",
                stepIndex = 2,
                stepText = "Whisk eggs for 30 seconds.",
                userUtterance = "How hard should I whisk?",
                transcriptWindow = emptyList()
            )
        )

        assertTrue(prompt.contains("Relevant steps:"))
        assertTrue(prompt.contains("- Whisk eggs for 30 seconds."))
        assertTrue(prompt.contains("Recent transcript:"))
        assertTrue(prompt.contains("- (none)"))
    }
}
