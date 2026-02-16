package com.example.sous.core.recipe

import android.content.Context
import com.example.sous.core.model.Recipe
import com.example.sous.core.model.RecipeStep
import org.json.JSONArray

class RecipeRepository(
    private val context: Context
) {

    fun loadRecipes(): List<Recipe> {
        val json = context.assets.open("recipes.json").bufferedReader().use { it.readText() }
        val root = JSONArray(json)
        val recipes = mutableListOf<Recipe>()

        for (recipeIndex in 0 until root.length()) {
            val recipeObject = root.getJSONObject(recipeIndex)
            val stepsArray = recipeObject.getJSONArray("steps")
            val steps = mutableListOf<RecipeStep>()

            for (stepIndex in 0 until stepsArray.length()) {
                val stepObject = stepsArray.getJSONObject(stepIndex)
                steps += RecipeStep(
                    index = stepObject.optInt("index", stepIndex),
                    instruction = stepObject.getString("instruction"),
                    estimatedDurationSec = if (stepObject.has("estimatedDurationSec")) {
                        stepObject.getLong("estimatedDurationSec")
                    } else {
                        null
                    },
                    tips = stepObject.optString("tips").ifBlank { null }
                )
            }

            recipes += Recipe(
                id = recipeObject.getString("id"),
                title = recipeObject.getString("title"),
                servings = recipeObject.optInt("servings", 1),
                steps = steps
            )
        }

        return recipes
    }
}

