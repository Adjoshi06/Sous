package com.example.sous.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.sous.core.session.CookingSessionState

@Composable
fun CookingScreen(
    state: CookingSessionState,
    statusLine: String,
    isListening: Boolean,
    onListenTap: () -> Unit,
    onNextTap: () -> Unit,
    onRepeatTap: () -> Unit,
    onStopTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val recipe = state.recipe ?: return
    val step = state.currentStep

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(
                    text = recipe.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Step ${state.stepIndex + 1} / ${recipe.steps.size}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(
                    text = statusLine,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    text = if (isListening) "Listening" else "Not listening",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = step?.instruction ?: "No step available",
                        style = MaterialTheme.typography.titleLarge
                    )
                    state.timerRemainingSec?.let { remaining ->
                        Text(
                            text = "Timer: ${formatDuration(remaining)}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onListenTap,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Listen")
                }
                OutlinedButton(
                    onClick = onNextTap,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Next")
                }
                OutlinedButton(
                    onClick = onRepeatTap,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Repeat")
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onStopTap,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Text("End Session")
            }
        }

        item {
            Text(
                text = "Recent transcript",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        items(state.transcript.takeLast(10)) { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        item {
            Text(
                text = "Voice controls: 'hey sous done' or 'hey chef done', 'hey sous next' or 'hey chef next', 'hey sous repeat' or 'hey chef repeat', and 'hey sous set a timer for 5 minutes' or 'hey chef set a timer for 5 minutes'.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val clamped = seconds.coerceAtLeast(0)
    val minutes = clamped / 60
    val secs = clamped % 60
    return "%02d:%02d".format(minutes, secs)
}

