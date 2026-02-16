package com.example.sous.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import com.example.sous.core.model.Recipe

@Composable
fun RecipeListScreen(
    recipes: List<Recipe>,
    isModelReady: Boolean,
    modelStatusMessage: String,
    modelDownloadProgressPct: Int?,
    canRetryModelSetup: Boolean,
    onOpenDebugChatTap: () -> Unit,
    onRecipeSelected: (Recipe) -> Unit,
    onRetrySetupTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Choose a recipe",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isModelReady) {
                    "Hands-free mode starts after recipe selection. Say 'hey sous' followed by commands."
                } else {
                    "Local model setup is required before you can start a recipe."
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
            )
            OutlinedButton(
                onClick = onOpenDebugChatTap,
                enabled = isModelReady
            ) {
                Text("Open Local Model Debug Chat")
            }
        }

        if (!isModelReady) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Model setup in progress",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = modelStatusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        modelDownloadProgressPct?.let { progress ->
                            Text(
                                text = "Download progress: $progress%",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                        if (canRetryModelSetup) {
                            OutlinedButton(
                                onClick = onRetrySetupTap,
                                modifier = Modifier.padding(top = 10.dp)
                            ) {
                                Text("Retry model setup")
                            }
                        } else {
                            Button(
                                onClick = {},
                                enabled = false,
                                modifier = Modifier.padding(top = 10.dp)
                            ) {
                                Text("Setup required")
                            }
                        }
                    }
                }
            }
        }

        items(recipes, key = { it.id }) { recipe ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = isModelReady) { onRecipeSelected(recipe) },
                colors = CardDefaults.cardColors()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = recipe.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Serves ${recipe.servings} • ${recipe.steps.size} steps",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

