package com.example.sous.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.sous.core.session.DebugLocalModelPromptResult
import kotlinx.coroutines.launch

@Composable
fun LocalModelDebugChatScreen(
    isModelReady: Boolean,
    modelStatusMessage: String,
    onBackTap: () -> Unit,
    onSendPrompt: suspend (String, List<String>) -> DebugLocalModelPromptResult,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val turns = remember { mutableStateListOf<DebugChatTurn>() }
    var input by rememberSaveable { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }

    fun sendPrompt() {
        val userPrompt = input.trim()
        if (userPrompt.isBlank() || isSending || !isModelReady) {
            return
        }

        input = ""
        isSending = true

        scope.launch {
            try {
                val transcriptWindow = buildTranscriptWindow(turns, userPrompt)
                val result = runCatching {
                    onSendPrompt(userPrompt, transcriptWindow)
                }.getOrElse { error ->
                    val detail = error.message?.take(220).orEmpty()
                    val errorLabel = if (detail.isBlank()) {
                        error::class.simpleName ?: "Unknown error"
                    } else {
                        detail
                    }
                    DebugLocalModelPromptResult(
                        replyText = if (detail.isBlank()) {
                            "Local model error."
                        } else {
                            "Local model error: $detail"
                        },
                        traceText = buildString {
                            appendLine("result=error")
                            appendLine("error=$errorLabel")
                        },
                        isSuccess = false
                    )
                }

                turns += DebugChatTurn(
                    userPrompt = userPrompt,
                    replyText = result.replyText,
                    traceText = result.traceText,
                    isSuccess = result.isSuccess
                )
            } finally {
                isSending = false
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onBackTap) {
                Text("Back")
            }
            OutlinedButton(
                onClick = { turns.clear() },
                enabled = turns.isNotEmpty() && !isSending
            ) {
                Text("Clear")
            }
        }

        Text(
            text = "Local Model Debug Console",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = if (isModelReady) {
                "Model ready. Each turn shows exact prompt payload, model status, and timing."
            } else {
                modelStatusMessage
            },
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "For token-level native logs, watch Logcat tags: LocalLlamaEngine and InferenceEngineImpl.",
            style = MaterialTheme.typography.bodySmall
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (turns.isEmpty()) {
                Text(
                    text = "No debug turns yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(turns) { index, turn ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Turn ${index + 1} ${if (turn.isSuccess) "SUCCESS" else "ERROR"}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "You: ${turn.userPrompt}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Model: ${turn.replyText}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Trace",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                SelectionContainer {
                                    Text(
                                        text = turn.traceText,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            enabled = isModelReady && !isSending,
            label = { Text("Prompt") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
        )

        Button(
            onClick = ::sendPrompt,
            enabled = isModelReady && !isSending && input.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isSending) "Running..." else "Send to local model")
        }
    }
}

private fun buildTranscriptWindow(
    turns: List<DebugChatTurn>,
    pendingUserPrompt: String
): List<String> {
    return buildList {
        turns.forEach { turn ->
            add("You: ${turn.userPrompt}")
            add("Model: ${turn.replyText}")
        }
        add("You: $pendingUserPrompt")
    }.takeLast(8)
}

private data class DebugChatTurn(
    val userPrompt: String,
    val replyText: String,
    val traceText: String,
    val isSuccess: Boolean
)
