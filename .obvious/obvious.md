# Sous

Sous is an Android hands-free cooking assistant: recipes bundled in assets, steps spoken via TTS, voice commands via `SpeechRecognizer`, clarifications answered on-device by llama.cpp. A legacy Node/Express proxy (`backend/`) is deprecated fallback scaffolding. Read `AGENTS.md` for binding invariants (§5) and working rules (§13).

**Primary user flow (voice cooking) requires a device/emulator with microphone — it is not exercisable headless.** Local verification = backend HTTP checks + JVM unit tests + APK build.

## Stack

- **App:** Kotlin 2.0.21, Jetpack Compose, AGP 8.13.2, Gradle 8.13 (wrapper), compileSdk 36 / minSdk 29, ABIs `arm64-v8a` + `x86_64`, native C++ via NDK 27 + CMake against a gitignored `llama.cpp/` clone at repo root.
- **Backend (deprecated):** Node 20 ESM, Express 4, OpenAI SDK 4; port 8080.
- **JDK 21 required** (JDK 25 breaks Gradle configure).

## Commands (from repo root; sandbox snapshot has JDK 21 + Android SDK + llama.cpp preinstalled)

```bash
# Android — unit tests (the core verification; ~2 min)
chmod +x gradlew   # gradlew is committed non-executable; or `sh gradlew`
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
./gradlew testDebugUnitTest --no-daemon          # 16 tests, must stay green

# Android — debug APK
./gradlew assembleDebug --no-daemon              # -> app/build/outputs/apk/debug/app-debug.apk

# Backend (deprecated fallback)
cd backend && npm install && npm start           # needs OPENAI_API_KEY in backend/.env; :8080
node --check server.js                           # syntax check (from backend/)
```

Gradle model overrides (optional): `-Psous.llmModelUrl=... -Psous.llmModelId=... -Psous.llmModelFilename=... -Psous.llmMaxPredictTokens=192` — full table in README "Build Config Overrides".

## Environment variables

| Var | Where | Required |
|---|---|---|
| `OPENAI_API_KEY` | backend/.env | Yes (backend only; dummy key fine for /healthz + validation checks) |
| `OPENAI_MODEL` | backend/.env | No (default `gpt-4.1-mini`) |
| `PORT` | backend/.env | No (default 8080) |
| `sous.llmModelUrl` | Gradle property | No (default URL set in `gradle.properties`; app blocks recipe start until model download completes) |

## Codebase map

See [codebase-map.md](codebase-map.md). Two sub-projects: `app/` (Android product — session state machine, voice stack, local LLM, native llama.cpp bridge) and `backend/` (legacy proxy, unused by default runtime). Key rule: state machine is pure; all side effects live in `CookingSessionManager`.

## Local verification

1. `./gradlew testDebugUnitTest` — all green (16/16 as of 2026-09-24). State machine invariants (explicit-only advancement, clarification never advances, pause blocks) are covered here.
2. Backend: `GET /healthz` → 200; `POST /v1/cooking/turn` missing fields → 400; full payload → assistant turn (or 502 `upstream_error` with a dummy key).
3. `./gradlew assembleDebug` — APK builds with native libs for both ABIs.

## Known caveats

- **Native build (TODO(confirm)):** llama.cpp master renamed CMake target `common` → `llama-common`; `assembleDebug` fails with `ld.lld: error: unable to find library -lcommon` until the llama.cpp clone is pinned to a pre-rename revision or `app/src/main/cpp/CMakeLists.txt:56` uses `llama-common`. Details in skills/local-dev.
- `gradlew` is committed without the executable bit (docs assume Windows `gradlew.bat`); use `sh gradlew` or `chmod +x` once.
- `llama.cpp/` and `backend/.env` are gitignored local prerequisites.
- Instrumented tests (`app/src/androidTest`) and the on-device voice flow need an emulator/device — not covered by this sandbox.

## Snapshot

- Snapshot ID: `ny55tjou8k20mm8sbmk8:default`
- Captured: 2026-09-24T19:13:26.537Z (JDK 21 + Android SDK 36 + NDK 27 + llama.cpp clone + backend warm)
