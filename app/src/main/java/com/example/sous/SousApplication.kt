package com.example.sous

import android.app.Application
import com.example.sous.core.llm.LocalLlamaClarificationEngine
import com.example.sous.core.llm.LocalLlmConfig
import com.example.sous.core.llm.ModelSetupManager
import com.example.sous.core.recipe.RecipeRepository
import com.example.sous.core.session.CookingSessionManager

class SousApplication : Application() {

    lateinit var sessionManager: CookingSessionManager
        private set

    override fun onCreate() {
        super.onCreate()
        val localLlmConfig = LocalLlmConfig.fromBuildConfig()
        val modelSetupManager = ModelSetupManager(this, localLlmConfig)
        val clarificationEngine = LocalLlamaClarificationEngine(
            context = this,
            config = localLlmConfig,
            modelSetupManager = modelSetupManager
        )
        sessionManager = CookingSessionManager(
            context = this,
            recipeRepository = RecipeRepository(this),
            clarificationEngine = clarificationEngine
        )
    }
}

