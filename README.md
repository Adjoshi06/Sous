# Sous

`Sous` is an Android hands-free cooking assistant MVP.

Core behavior:
- Recipes are bundled in app assets (`app/src/main/assets/recipes.json`).
- Steps are spoken with Android TTS.
- Voice commands are handled with `SpeechRecognizer`.
- Clarification questions are answered on-device via `llama.cpp`.
- Step progression never auto-advances; user must explicitly say `done` or `next`.
- A Node backend route exists as deprecated fallback scaffolding, but is not used by default runtime.

## Repository Layout

- `app/`: Android app (Kotlin + Compose + native `llama.cpp` integration)
- `backend/`: Legacy Node.js proxy fallback
- `llama.cpp/`: Local clone used by Android native build integration
- `AGENTS.md`: Detailed maintainer/onboarding guide

## Android Runtime Overview

Key components:
- `app/src/main/java/com/example/sous/MainActivity.kt`
- `app/src/main/java/com/example/sous/core/session/CookingSessionStateMachine.kt`
- `app/src/main/java/com/example/sous/core/session/CookingSessionManager.kt`
- `app/src/main/java/com/example/sous/core/voice/VoiceInputEngine.kt`
- `app/src/main/java/com/example/sous/core/voice/VoiceCommandParser.kt`
- `app/src/main/java/com/example/sous/core/voice/SpeechOutputEngine.kt`
- `app/src/main/java/com/example/sous/core/llm/LocalLlamaClarificationEngine.kt`
- `app/src/main/java/com/example/sous/core/llm/ModelSetupManager.kt`
- `app/src/main/java/com/example/sous/service/CookingForegroundService.kt`

Flow summary:
1. App warms up local model setup on launch.
2. User selects recipe and assistant speaks current step.
3. Assistant waits for wake phrase and command.
4. `done` / `next` explicitly advances step.
5. Clarifications are answered locally and keep current step unchanged.

## Voice Commands

Wake phrase:
- Primary: `hey sous`
- Aliases include `hey chef`, `hi chef`, `hey zeus`, `jesus`, and common ASR variants.

Recognized command intents:
- Step progression: `done`, `next`, `next step`, `move on`
- Repeat: `repeat`, `say that again`, `again`
- Timers: `set a timer for X` (hours/minutes/seconds)
- Session controls: `pause`, `resume`, `stop`
- Clarification: question-like or longer utterances

## Requirements

- Android Studio with Android SDK 36
- NDK + CMake (native `llama.cpp` build is enabled)
- JDK 21 (Android Studio JBR recommended)
- Windows PowerShell (commands below use PowerShell syntax)
- Microphone access on target device/emulator
- Internet access on first run if model file must be downloaded

Important:
- JDK 25 can fail early with `java.lang.IllegalArgumentException: 25.0.2`.

## Build And Test (Android)

Set JDK 21 for the terminal session:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
```

Run unit tests and build debug APK:

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug `
  -Psous.llmModelUrl=https://<host>/Qwen3-4B-Instruct-2507-Q4_K_M.gguf `
  -Psous.llmModelSha256=<optional-sha256>
```

Install to connected device/emulator:

```powershell
.\gradlew.bat installDebug
```

## Build Config Overrides

`app/build.gradle.kts` exposes runtime settings through Gradle properties:

| Property | Default | Purpose |
| --- | --- | --- |
| `sous.llmProvider` | `local_llama_cpp` | Clarification provider |
| `sous.llmModelId` | `Qwen3-4B-Instruct-2507` | Logical model identifier |
| `sous.llmModelFilename` | `Qwen3-4B-Instruct-2507-Q4_K_M.gguf` | Filename in app-private storage |
| `sous.llmModelUrl` | `""` | Download URL for first-time setup |
| `sous.llmModelSha256` | `""` | Optional checksum verification |
| `sous.llmSystemPrompt` | Built-in concise cooking prompt | System prompt for local engine |
| `sous.llmMaxPredictTokens` | `192` | Max generated tokens per request |
| `sous.backendBaseUrl` | `http://10.0.2.2:8080` | Legacy backend URL (fallback path) |

Example with additional overrides:

```powershell
.\gradlew.bat assembleDebug `
  -Psous.llmModelUrl=https://<host>/Qwen3-4B-Instruct-2507-Q4_K_M.gguf `
  -Psous.llmModelId=Qwen3-4B-Instruct-2507 `
  -Psous.llmModelFilename=Qwen3-4B-Instruct-2507-Q4_K_M.gguf `
  -Psous.llmMaxPredictTokens=192
```

## First-Run Local Model Behavior

- The app checks app-private storage for configured GGUF model.
- If missing, it downloads the model once and stores it under app files.
- If checksum is configured, file hash is validated.
- If configured model URL/metadata changes, setup can trigger a replacement download.
- UI blocks recipe start until model setup is `Ready`.

## Local Model Debug Chat

The app includes a debug screen (`Open Local Model Debug Chat`) on the recipe list view when model setup is ready.

Debug prompt route:
- Sends prompt via local clarification engine.
- Returns response plus per-turn trace (timing, config snapshot, engine status, prompt payload).
- Does not advance recipe steps.

## Backend (Deprecated Fallback Path)

Location: `backend/`

Endpoints:
- `GET /healthz`
- `POST /v1/cooking/turn`

Run backend:

```powershell
cd backend
npm install
Copy-Item .env.example .env
# set OPENAI_API_KEY in .env
npm run dev
```

Environment variables:
- `OPENAI_API_KEY` (required)
- `OPENAI_MODEL` (optional, default `gpt-4.1-mini`)
- `PORT` (optional, default `8080`)

Syntax check:

```powershell
node --check backend\server.js
```

Physical device URL override (if fallback route is re-enabled in app):

```powershell
.\gradlew.bat assembleDebug -Psous.backendBaseUrl=http://<YOUR_COMPUTER_LAN_IP>:8080
```

USB reverse option:

```powershell
adb reverse tcp:8080 tcp:8080
.\gradlew.bat assembleDebug -Psous.backendBaseUrl=http://127.0.0.1:8080
```

## Tests

Current unit tests:
- `app/src/test/java/com/example/sous/core/voice/VoiceCommandParserTest.kt`
- `app/src/test/java/com/example/sous/core/session/CookingSessionStateMachineTest.kt`
- `app/src/test/java/com/example/sous/core/llm/LocalPromptBuilderTest.kt`

Run:

```powershell
.\gradlew.bat testDebugUnitTest
```

## Product Invariants

These behaviors are intentional and should be preserved:
- Only explicit `done`/`next` commands advance steps.
- Clarification responses never auto-advance step index.
- If paused, advancement is blocked until resumed.
- State machine transitions remain side-effect free; side effects run in session manager.

## Troubleshooting

- `Local model URL is not configured`:
  Build with `-Psous.llmModelUrl=...` on a fresh install, or ensure model already exists in app-private storage.
- Model setup stuck/fails:
  Check model URL reachability and optional SHA-256 value.
- Voice commands unreliable:
  Verify `RECORD_AUDIO` permission and try wake phrase aliases (`hey sous`, `hey chef`).
