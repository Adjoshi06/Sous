# AGENTS.md

This document is the maintenance and onboarding guide for future agent instances working in this repository.

It focuses on:
- how the app is structured,
- how runtime behavior flows through the system,
- where to change behavior safely,
- what invariants must be preserved.

If you need a quick human-level overview, read `README.md` first.  
If you need to implement/modify behavior safely, use this file.

## 1. Project Purpose

`Sous` is an Android cooking assistant MVP:
- recipes are preloaded in app assets,
- the app speaks step-by-step guidance (TTS),
- users control progress with voice commands,
- clarification questions are answered on-device by a local model (`llama.cpp`),
- backend/OpenAI route is retained only as deprecated fallback scaffolding.

Primary UX invariant:
- The assistant does **not** advance steps automatically.
- User must explicitly confirm progression (`done` / `next`).

## 2. Repository Layout

Top-level:
- `app/` Android application (Kotlin + Compose)
- `backend/` Node.js proxy service (legacy fallback path)
- `llama.cpp/` local clone used by Android native build integration
- `README.md` high-level run/build instructions
- `AGENTS.md` this file

Important note:
- `backend/node_modules` and `backend/.env` are ignored by `.gitignore`.
- `package-lock.json` exists at repo root but is effectively empty and not part of backend runtime.

## 3. Android Architecture

### 3.1 Core runtime pieces

Application composition:
- `app/src/main/java/com/example/sous/SousApplication.kt`
  - Creates a singleton `CookingSessionManager`.

UI entrypoint:
- `app/src/main/java/com/example/sous/MainActivity.kt`
  - Requests permissions (`RECORD_AUDIO`, `POST_NOTIFICATIONS` on API 33+).
  - Chooses between recipe list, local-model debug chat, and cooking screen.
  - While recipe home screen is visible and model status is `Downloading`, applies `FLAG_KEEP_SCREEN_ON`.
  - Starts/stops foreground service based on session activity.

Foreground continuity:
- `app/src/main/java/com/example/sous/service/CookingForegroundService.kt`
  - Keeps cooking session alive in background.
  - Updates persistent notification with current status + step position.

State and orchestration:
- `app/src/main/java/com/example/sous/core/session/CookingSessionStateMachine.kt`
  - Pure transition logic (`state + event -> state + effects`).
- `app/src/main/java/com/example/sous/core/session/CookingSessionManager.kt`
  - Effect handler / orchestrator for:
    - voice input,
    - TTS output,
    - timers,
    - local LLM clarification calls and model setup state,
    - debug prompt calls (`runDebugLocalModelPromptWithTrace`, plus legacy wrapper `runDebugLocalModelPrompt`) routed through the local clarification engine,
    - model download UI signal (`isModelDownloading`).

Voice stack:
- `app/src/main/java/com/example/sous/core/voice/VoiceInputEngine.kt`
  - SpeechRecognizer wrapper for passive/active listening loops.
  - Passive mode evaluates both partial and final ASR results.
  - Evaluates multiple recognition candidates (not just top result).
  - Emits debug logs with tag `SousVoiceInput` in debug builds.
- `app/src/main/java/com/example/sous/core/voice/VoiceCommandParser.kt`
  - Wake phrase and command parsing rules.
  - Supports wake-phrase aliases and punctuation-tolerant matching.
- `app/src/main/java/com/example/sous/core/voice/VoiceCommand.kt`
  - Voice command domain model.
- `app/src/main/java/com/example/sous/core/voice/SpeechOutputEngine.kt`
  - Text-to-speech wrapper and callbacks.

Data sources:
- `app/src/main/java/com/example/sous/core/recipe/RecipeRepository.kt`
  - Reads recipe JSON from assets.
- `app/src/main/assets/recipes.json`
  - Bundled recipes.

Local LLM:
- `app/src/main/java/com/example/sous/core/llm/LocalLlamaClarificationEngine.kt`
  - On-device clarification inference bridge using `llama.cpp`.
  - Wraps generation in `withTimeout(60_000)`.
  - Timeout failures no longer poison setup state; engine remains retryable for subsequent prompts.
  - If engine status is `Error`, next initialize path reloads model and reapplies system prompt.
- `app/src/main/java/com/example/sous/core/llm/ModelSetupManager.kt`
  - One-time model download, checksum verification, and persistence.
  - Persists model URL metadata and redownloads when configured model URL/model metadata changes.
- `app/src/main/java/com/example/sous/core/llm/ClarificationEngine.kt`
  - Clarification interface and engine status model.
  - `ClarificationRequest` includes `relevantStepInstructions` for local prompt context.
- `app/src/main/java/com/arm/aichat/`
  - Adapted `llama.cpp` Android binding (`AiChat`, `InferenceEngine`, `InferenceEngineImpl`).
- `app/src/main/cpp/CMakeLists.txt`, `app/src/main/cpp/ai_chat.cpp`
  - Native `llama.cpp` integration entrypoints.
  - Generation stop budget now caps by `n_predict` from current position (avoids over-generation budget inflation).

Legacy backend fallback:
- `app/src/main/java/com/example/sous/core/network/BackendApiClient.kt`
- `app/src/main/java/com/example/sous/core/network/AssistantTurnContract.kt`
  - Deprecated fallback contract/path for future opt-in remote routing.
- `app/src/main/java/com/example/sous/core/llm/DeprecatedRemoteClarificationEngine.kt`
  - Deprecated fallback engine adapter that can be wired later if remote route is re-enabled.

Timers:
- `app/src/main/java/com/example/sous/core/timer/TimerManager.kt`
  - `CountDownTimer` lifecycle.

UI screens:
- `app/src/main/java/com/example/sous/ui/screen/RecipeListScreen.kt`
- `app/src/main/java/com/example/sous/ui/screen/CookingScreen.kt`
- `app/src/main/java/com/example/sous/ui/screen/LocalModelDebugChatScreen.kt`

### 3.2 Config and manifest

Build config:
- `app/build.gradle.kts`
  - Local model settings are configurable via BuildConfig:
    - `LLM_PROVIDER`, `LLM_MODEL_ID`, `LLM_MODEL_FILENAME`, `LLM_MODEL_URL`, `LLM_MODEL_SHA256`
    - `LLM_SYSTEM_PROMPT`, `LLM_MAX_PREDICT_TOKENS`
  - `BACKEND_BASE_URL` remains for deprecated fallback route only.
  - Native build is enabled via `externalNativeBuild.cmake` and ABI filters (`arm64-v8a`, `x86_64`).
  - `minSdk = 29`, `targetSdk = 36`.

Manifest:
- `app/src/main/AndroidManifest.xml`
  - Permissions:
    - `RECORD_AUDIO`
    - `FOREGROUND_SERVICE`
    - `FOREGROUND_SERVICE_MICROPHONE`
    - `POST_NOTIFICATIONS`
    - `INTERNET`
  - Declares `CookingForegroundService`.

## 4. Android Runtime Flow

### 4.1 Launch and idle

1. `SousApplication` creates `CookingSessionManager`.
2. `CookingSessionManager` starts local model warm-up and observes `ClarificationEngine` status.
3. `MainActivity` observes `sessionManager.uiState`.
4. If model is not ready, recipe start is gated and setup status/progress is shown.
5. While recipe home screen is visible and model setup is in `Downloading`, `MainActivity` keeps the screen awake.
6. Once ready, recipe list interactions are enabled.

### 4.2 Start cooking

1. User taps a recipe in `RecipeListScreen`.
2. `sessionManager.startSession(recipeId)` dispatches `SessionEvent.StartSession`.
3. `CookingSessionStateMachine` enters `SPEAKING_STEP`.
4. `SessionEffect.Speak` triggers TTS with step instruction.

### 4.3 Wait for confirmation

1. After TTS completion, `SessionEvent.SpeechCompleted` fires.
2. State becomes `WAITING_CONFIRM`.
3. `SessionEffect.StartPassiveListening` arms wake-phrase listening.
4. User says `hey sous ...` or `hey chef ...`.

### 4.4 Command handling

Voice input flow:
1. `VoiceInputEngine` in passive mode looks for wake phrase in partial and final ASR output.
2. If wake phrase only (no command), engine switches to active command capture.
3. Parsed command is sent to `CookingSessionManager`.
4. Manager posts callback handling onto main thread before dispatching events.

Key commands:
- `done` / `next` -> attempts step advancement.
- `repeat` -> re-speak current step.
- `set a timer for X` -> schedules timer.
- clarification question -> local LLM call, then TTS answer.
- `pause` / `resume` / `stop` -> session controls.
- Recognized commands now include an explicit spoken acknowledgement (for example, `"Got it..."`).

### 4.5 Clarification call

1. Command parsed as `VoiceCommand.Clarification`.
2. Manager dispatches event (state to `PROCESSING`).
3. Manager calls local `ClarificationEngine` with current step context + transcript window.
   - Current local prompt payload is:
     - relevant steps (voice path currently sends only the current step instruction),
     - user query,
     - recent transcript window (voice path currently sends only the most recent message).
   - Session ID / recipe ID / step index are no longer included in the local prompt text.
4. Response text is spoken.
5. Assistant appends a confirmation prompt and stays on same step.
6. On failure, manager updates `statusLine` with local-model error detail and speaks a deterministic local fallback message.
   - A generation timeout alone should not cause all future local queries to fail immediately.
7. No remote/backend call is attempted in default runtime path.

### 4.6 Timer behavior

1. `SetTimer(durationSec)` causes `SessionEffect.ScheduleTimer`.
2. `TimerManager` emits ticks and completion.
3. On completion, state machine emits spoken timer-finished prompt.
4. User must still explicitly confirm to advance.

### 4.7 Background behavior

1. `MainActivity` starts `CookingForegroundService` when session becomes active.
2. Service keeps persistent notification updated.
3. When session ends, service stops itself.

### 4.8 Local model debug chat

1. In `RecipeListScreen`, user taps `Open Local Model Debug Chat` (enabled only when model is ready).
2. `MainActivity` toggles to `LocalModelDebugChatScreen`.
3. Chat prompt submission calls `sessionManager.runDebugLocalModelPromptWithTrace(...)`.
4. `CookingSessionManager` sends the prompt through local `ClarificationEngine` using debug defaults when no session is active.
   - Debug prompts currently send nearby step context (previous/current/next when session data exists), user query, and up to the last 8 transcript lines.
5. Response (or deterministic local error text) is shown in the chat UI with a per-turn debug trace:
   - request timestamp and duration,
   - model/provider config snapshot,
   - engine status before/after generation,
   - exact prompt payload sent to local model,
   - response text or error detail.
6. This route does not advance recipe steps.

## 5. State Machine Invariants (Do Not Break)

These rules define expected product behavior:

1. Step progression requires explicit confirmation.
- Only `VoiceCommand.Done` or `VoiceCommand.Next` should advance.

2. Clarification never auto-advances.
- Clarification response should preserve current `stepIndex`.

3. Pause blocks progression.
- If paused, `done/next` should not advance until resumed.

4. Session effects are side-effect free in state machine.
- State machine emits abstract effects.
- Side effects run only in `CookingSessionManager`.

5. Session completion disables listening and timers.
- End flow should stop voice input and timer manager.

## 6. Voice Command Parsing Rules

Implemented in `VoiceCommandParser`:

Wake phrase:
- Default: `"hey sous"` (`DEFAULT_WAKE_PHRASE`).
- Also accepted aliases include:
  - `"hey chef"` / `"hi chef"`
  - `"hey zeus"` / `"jesus"`
  - common ASR variants of sous (for example `"hey sue"`, `"hey su"`, `"hey soo"`, `"hey so"`).
- Wake matching is punctuation tolerant (for example `"hey, sous, done"`).

Mapped phrases include:
- Next: `"next"`, `"next step"`, `"move on"`
- Done: `"done"`, `"finished"`, `"all set"`, `"completed"`
- Repeat: `"repeat"`, `"say that again"`, `"again"`
- Pause/Resume/Stop variants
- Timer regex:
  - `(\d+)\s*(hours|hour|hrs|hr|minutes|minute|mins|min|seconds|second|secs|sec)`

Fallback behavior:
- Question-like or longer text becomes `Clarification`.
- Unknown short text becomes `Unknown`.

Passive listening fallback in `VoiceInputEngine`:
- If parser misses exact wake phrase, engine still treats wake-like text as wake-triggered when prefix + name pattern matches (for robust ASR handling).

## 7. Backend Architecture (Legacy Fallback)

Backend entrypoint:
- `backend/server.js`

Stack:
- Express
- OpenAI Node SDK
- dotenv for local secrets

Endpoints:
- `GET /healthz`
- `POST /v1/cooking/turn`

Current behavior of `/v1/cooking/turn`:
- Validates required fields:
  - `sessionId`, `recipeId`, `stepIndex`, `stepText`, `userUtterance`
- Builds a prompt including transcript window and current step context.
- Calls `client.responses.create(...)`.
- Returns structured response:
  - `spokenText`
  - `shouldAdvanceStep` (currently false)
  - `waitForConfirmation` (currently true)
  - `suggestedTimerSec` (currently null)
  - `followUpPrompt` (currently null)

Env vars:
- `OPENAI_API_KEY` (required)
- `OPENAI_MODEL` (optional, default `gpt-4.1-mini`)
- `PORT` (optional, default `8080`)

## 8. API Contract Between App and Backend (Legacy Fallback)

Defined in `AssistantTurnContract.kt`.

Request (`AssistantTurnRequest`):
- `sessionId: String`
- `recipeId: String`
- `stepIndex: Int`
- `stepText: String`
- `userUtterance: String`
- `transcriptWindow: List<String>`

Response (`AssistantTurnResponse`):
- `spokenText: String`
- `shouldAdvanceStep: Boolean`
- `waitForConfirmation: Boolean`
- `suggestedTimerSec: Long?`
- `followUpPrompt: String?`

Important:
- App runtime currently uses local llama.cpp inference by default.
- This contract remains for a future optional remote fallback route.

## 9. Test Coverage and Expectations

Existing unit tests:
- `app/src/test/java/com/example/sous/core/voice/VoiceCommandParserTest.kt`
- `app/src/test/java/com/example/sous/core/session/CookingSessionStateMachineTest.kt`
- `app/src/test/java/com/example/sous/core/llm/LocalPromptBuilderTest.kt`

Current tested guarantees:
- Wake phrase required in passive parsing.
- Timer phrase parsing works.
- No advancement unless in waiting-confirm state.
- Clarification response keeps step index stable.
- Local prompt builder emits only relevant steps + user query + transcript (not session/recipe/index labels).

Recommended when changing behavior:
- Add or update tests in parser/state machine first.
- Then wire behavior changes in manager/UI.

## 10. Common Modification Playbooks

### 10.1 Add a new recipe

1. Edit `app/src/main/assets/recipes.json`.
2. Ensure each step has stable `index`.
3. Rebuild and verify recipe appears in list.

### 10.2 Add a new voice command

1. Add command type in `VoiceCommand.kt`.
2. Extend parsing in `VoiceCommandParser.kt`.
3. Handle command in `CookingSessionStateMachine.kt`.
4. Add tests in `VoiceCommandParserTest.kt` and/or `CookingSessionStateMachineTest.kt`.

### 10.3 Change step progression rules

1. Update logic in `onAdvanceCommand` within `CookingSessionStateMachine.kt`.
2. Preserve invariants unless product requirement changes explicitly.
3. Update tests proving allowed and disallowed transitions.

### 10.4 Replace wake-phrase loop with dedicated wake-word engine

1. Keep `VoiceInputEngine` as abstraction point.
2. Replace passive loop internals, retain callback contract:
  - `onWakeWordHeard()`
  - `onCommand(...)`
  - `onError(...)`
3. Avoid changing manager/state machine contract unless necessary.

### 10.5 Re-enable remote fallback route

1. Wire `DeprecatedRemoteClarificationEngine` behind an explicit runtime toggle/provider selection.
2. Route local-engine failures to remote engine only when fallback toggle is enabled.
3. Keep `ClarificationEngine` as the abstraction boundary (do not couple state machine to transport).
4. Verify fallback behavior preserves section 5 invariants.

### 10.6 Expand backend response semantics

1. Update backend response payload in `backend/server.js`.
2. Extend app handling in `CookingSessionManager.requestClarification`.
3. Keep `AssistantTurnContract.kt` synchronized with backend JSON.

## 11. Build, Run, and Verify

Android:
```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat testDebugUnitTest assembleDebug `
  -Psous.llmModelUrl=https://<host>/Qwen3-4B-Instruct-2507-Q4_K_M.gguf `
  -Psous.llmModelSha256=<optional-sha256>
```

Android (override additional local model settings):
```powershell
.\gradlew.bat assembleDebug `
  -Psous.llmModelId=Qwen3-4B-Instruct-2507 `
  -Psous.llmModelFilename=Qwen3-4B-Instruct-2507-Q4_K_M.gguf `
  -Psous.llmMaxPredictTokens=192
```

Android first-run behavior:
- App checks if configured GGUF model exists in app-private storage.
- If missing, it runs one-time download/setup and blocks recipe start until ready.
- If configured model URL/model metadata changes, setup manager can force a replacement download even when a prior model file exists.

Android toolchain requirement:
- Use JDK 21 (Android Studio JBR recommended) for Gradle/Kotlin script evaluation.
- JDK 25 can fail early with `java.lang.IllegalArgumentException: 25.0.2`.

Backend:
```powershell
cd backend
npm install
Copy-Item .env.example .env
# set OPENAI_API_KEY in .env
npm run dev
```

Backend syntax check:
```powershell
node --check backend\server.js
```

## 12. Known Limitations / Technical Debt

1. Wake phrase is implemented via continuous speech recognition loop, not a dedicated wake-word SDK.
2. Permission denial UX is minimal (`MainActivity` permission result currently no-op UI).
3. Local model provisioning requires a reliable downloadable GGUF URL and optional checksum.
4. Session persistence across process death is not implemented.
5. First run can take significant time/storage due to model download and load.
6. Wake phrase robustness currently depends on alias list + heuristics; this is not as deterministic as a dedicated wake-word model.
7. Generation still has a hard 60s timeout; very slow devices/models may still time out.

## 13. Agent Working Rules for This Repo

When editing:

1. Prefer changing state behavior in `CookingSessionStateMachine` before orchestration changes.
2. Keep session effects deterministic and side-effect-free in the state machine.
3. Keep orchestration concerns in `CookingSessionManager`.
4. Keep voice parsing and voice transport concerns separated (`VoiceCommandParser` vs `VoiceInputEngine`).
5. Update tests with every behavior change affecting parser or transitions.

When debugging:

1. Check `statusLine` transitions in `CookingSessionManager`.
2. Check notification content updates in `CookingForegroundService`.
3. Verify local model setup status (`Initializing`/`Downloading`/`Loading`/`Ready`/`Error`) in `CookingSessionManager`.
4. Verify microphone permission granted before debugging ASR behavior.
5. Watch Logcat tag `SousVoiceInput` for passive/active ASR partial/final transcripts and parse decisions.
6. Watch Logcat tag `LocalLlamaEngine` for model setup and generation failures.
7. Use `Local Model Debug Console` to inspect per-turn prompt payload, timing, and status transitions.
8. For first-run download interruptions, confirm `uiState.isModelDownloading` is true and `MainActivity` is holding `FLAG_KEEP_SCREEN_ON` while the home screen is visible.
9. If local queries fail immediately after one timeout, verify you are running a build that includes timeout-recovery fixes in `LocalLlamaClarificationEngine`.

When uncertain:

1. Trace path: UI action -> Manager event dispatch -> State machine transition -> Effects -> Engine call.
2. Confirm invariants in section 5 before introducing any new transition.
