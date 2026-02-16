plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.sous"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.example.sous"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        val defaultBackendBaseUrl = "http://10.0.2.2:8080"
        val configuredBackendBaseUrl = (
            project.findProperty("sous.backendBaseUrl") as String?
            )?.takeIf { it.isNotBlank() } ?: defaultBackendBaseUrl
        val escapedBackendBaseUrl = configuredBackendBaseUrl.replace("\"", "\\\"")
        buildConfigField(
            "String",
            "BACKEND_BASE_URL",
            "\"$escapedBackendBaseUrl\""
        )

        val defaultLlmProvider = "local_llama_cpp"
        val configuredLlmProvider = (
            project.findProperty("sous.llmProvider") as String?
            )?.takeIf { it.isNotBlank() } ?: defaultLlmProvider

        val defaultLlmModelId = "Qwen3-4B-Instruct-2507"
        val configuredLlmModelId = (
            project.findProperty("sous.llmModelId") as String?
            )?.takeIf { it.isNotBlank() } ?: defaultLlmModelId

        val defaultLlmModelFilename = "Qwen3-4B-Instruct-2507-Q4_K_M.gguf"
        val configuredLlmModelFilename = (
            project.findProperty("sous.llmModelFilename") as String?
            )?.takeIf { it.isNotBlank() } ?: defaultLlmModelFilename

        val configuredLlmModelUrl = (
            project.findProperty("sous.llmModelUrl") as String?
            )?.takeIf { it.isNotBlank() } ?: ""

        val configuredLlmModelSha256 = (
            project.findProperty("sous.llmModelSha256") as String?
            )?.takeIf { it.isNotBlank() } ?: ""

        val defaultLlmSystemPrompt = "You are a concise cooking copilot. " +
            "Answer only the user's clarification question for the current recipe step. " +
            "Do not advance steps automatically. Keep answers practical and under 60 words."
        val configuredLlmSystemPrompt = (
            project.findProperty("sous.llmSystemPrompt") as String?
            )?.takeIf { it.isNotBlank() } ?: defaultLlmSystemPrompt

        val configuredLlmMaxPredictTokens = (
            project.findProperty("sous.llmMaxPredictTokens") as String?
            )?.toIntOrNull() ?: 192

        fun escapeBuildConfigString(input: String): String {
            return input.replace("\\", "\\\\").replace("\"", "\\\"")
        }

        buildConfigField("String", "LLM_PROVIDER", "\"${escapeBuildConfigString(configuredLlmProvider)}\"")
        buildConfigField("String", "LLM_MODEL_ID", "\"${escapeBuildConfigString(configuredLlmModelId)}\"")
        buildConfigField("String", "LLM_MODEL_FILENAME", "\"${escapeBuildConfigString(configuredLlmModelFilename)}\"")
        buildConfigField("String", "LLM_MODEL_URL", "\"${escapeBuildConfigString(configuredLlmModelUrl)}\"")
        buildConfigField("String", "LLM_MODEL_SHA256", "\"${escapeBuildConfigString(configuredLlmModelSha256)}\"")
        buildConfigField("String", "LLM_SYSTEM_PROMPT", "\"${escapeBuildConfigString(configuredLlmSystemPrompt)}\"")
        buildConfigField("int", "LLM_MAX_PREDICT_TOKENS", configuredLlmMaxPredictTokens.toString())

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_shared",
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
                )
            }
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
