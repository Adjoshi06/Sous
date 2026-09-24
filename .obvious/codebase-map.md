# Sous — Codebase Map

Two sub-projects: an Android app (`app/`, the primary product) and a legacy Node proxy (`backend/`, deprecated fallback). Native `llama.cpp/` lives at repo root but is a **gitignored local clone** (not in git).

| Path | What it is | Notes |
|---|---|---|
| `app/` | Android application module (Kotlin 2.0.21 + Compose, AGP 8.13.2) | `minSdk 29`, `targetSdk 36`, ABIs `arm64-v8a` + `x86_64` |
| `app/src/main/java/com/example/sous/` | App entry + orchestration | `SousApplication.kt` (singleton manager), `MainActivity.kt` (permissions, screen routing, screen-awake during downloads) |
| `app/src/main/java/com/example/sous/core/session/` | Session state machine + manager | `CookingSessionStateMachine.kt` = pure transitions (keep side-effect-free); `CookingSessionManager.kt` = all side effects (voice, TTS, timers, LLM) |
| `app/src/main/java/com/example/sous/core/voice/` | Voice stack | `VoiceInputEngine.kt` (SpeechRecognizer loop), `VoiceCommandParser.kt` (wake phrase "hey sous" + aliases, commands, timer regex), `SpeechOutputEngine.kt` (TTS) |
| `app/src/main/java/com/example/sous/core/llm/` | Local LLM clarification | `LocalLlamaClarificationEngine.kt` (on-device, 60s timeout, retryable), `ModelSetupManager.kt` (GGUF download + SHA-256 + persistence), `LocalPromptBuilder.kt` |
| `app/src/main/java/com/arm/aichat/` | llama.cpp Android binding | `AiChat.kt`, `InferenceEngine.kt`, `internal/InferenceEngineImpl.kt` |
| `app/src/main/cpp/` | Native integration | `ai_chat.cpp` + `CMakeLists.txt` (expects `llama.cpp/` at repo root; see known caveat in obvious.md) |
| `app/src/main/assets/recipes.json` | Bundled recipes | Steps must have stable `index` |
| `app/src/test/` | JVM unit tests (the verification core) | `VoiceCommandParserTest` (10), `CookingSessionStateMachineTest` (3), `LocalPromptBuilderTest` (2) |
| `app/src/main/java/com/example/sous/service/CookingForegroundService.kt` | Foreground continuity | Persistent notification with step position |
| `app/src/main/java/com/example/sous/ui/screen/` | Compose screens | `RecipeListScreen`, `CookingScreen`, `LocalModelDebugChatScreen` |
| `app/src/main/java/com/example/sous/core/network/` | Deprecated backend contract | `BackendApiClient.kt`, `AssistantTurnContract.kt` — unused in default runtime |
| `backend/` | Legacy Node/Express proxy (deprecated fallback) | `server.js`; endpoints `GET /healthz`, `POST /v1/cooking/turn`; requires `OPENAI_API_KEY`; default port 8080 |
| `gradle/` + `gradlew` | Gradle 8.13 wrapper | `libs.versions.toml` version catalog; `gradlew` is committed non-executable on Linux — run `sh gradlew` or `chmod +x` first |
| `.idea/`, `.kotlin/` | IDE artifacts | Committed but not build-relevant |
| `README.md`, `AGENTS.md` | Run docs + maintainer guide | AGENTS.md §5 invariants and §13 working rules are binding |

Product invariants (from AGENTS.md §5 — do not break): steps advance only on explicit `done`/`next`; clarifications never auto-advance; pause blocks progression; state machine stays side-effect free.
