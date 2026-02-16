package com.example.sous.core.model

data class Recipe(
    val id: String,
    val title: String,
    val servings: Int,
    val steps: List<RecipeStep>
)

data class RecipeStep(
    val index: Int,
    val instruction: String,
    val estimatedDurationSec: Long? = null,
    val tips: String? = null
)

