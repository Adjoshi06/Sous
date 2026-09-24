---
name: local-dev
description: How to get Sous running locally in this sandbox — toolchain setup, verified commands, backend bring-up, and the native llama.cpp build caveat.
recorded: 2026-09-24
---

# local-dev — Sous

## Stack reality check

Sous is an **Android app** (Kotlin + Compose + native llama.cpp via CMake/NDK) plus a **deprecated Node/Express fallback backend**. The primary user flow (voice cooking session: TTS + SpeechRecognizer + on-device LLM) only runs on a device/emulator with a microphone — it cannot be exercised headless. Local verification here = backend HTTP checks + JVM unit tests + APK build.

## Sandbox toolchain (installed and captured in snapshot 2026-09-24)

- **JDK 21** — required (JDK 25 fails early with `java.lang.IllegalArgumentException: 25.0.2`). Installed via `sudo apt-get install -y openjdk-21-jdk-headless`. Export `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64`.
- **Android SDK** at `~/android-sdk` — `platform-tools`, `platforms;android-36`, `build-tools;36.0.0` via cmdline-tools sdkmanager; **NDK 27.0.12077973 was auto-installed by AGP on first Gradle configure**.
- `local.properties` with `sdk.dir=/home/user/android-sdk` (gitignored) and `ANDROID_HOME` exported.
- **llama.cpp clone** at repo root: `git clone --depth 1 https://github.com/ggml-org/llama.cpp llama.cpp` (gitignored, but required by the native build).

## Verified commands (run from repo root)

```bash
# Backend (deprecated fallback service)
cd backend && npm install
node --check server.js            # syntax check
cp <env-file-with-OPENAI_API_KEY> backend/.env   # dummy key OK for local smoke
npm start                          # listens on :8080

# Android
chmod +x gradlew                   # gradlew is committed non-executable; or use `sh gradlew`
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew testDebugUnitTest --no-daemon
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew assembleDebug --no-daemon
```

- `testDebugUnitTest`: **16/16 green** (VoiceCommandParserTest 10, CookingSessionStateMachineTest 3, LocalPromptBuilderTest 2, ExampleUnitTest 1). Build took ~2 min first run.
- `assembleDebug`: produces `app/build/outputs/apk/debug/app-debug.apk` (~85 MB) with native llama.cpp libs for arm64-v8a + x86_64.

## Backend verification (evidence from this run)

- `GET /healthz` → 200 `{"ok":true,"service":"sous-backend",...}`
- `POST /v1/cooking/turn` with missing fields → 400 `invalid_request`
- `POST /v1/cooking/turn` with a full payload and dummy key → 502 `upstream_error` (OpenAI 401) — the documented upstream path works end-to-end; a real key would return the assistant turn.

## Known caveat: native link failure with llama.cpp master (TODO(confirm))

Fresh llama.cpp master renamed the CMake target `common` → `llama-common`, so `assembleDebug` fails at:

```
ld.lld: error: unable to find library -lcommon
```

Validated local workaround (applied temporarily, then reverted to keep the tree clean): in `app/src/main/cpp/CMakeLists.txt`, line 56, change `common` → `llama-common` under `target_link_libraries`. Maintainers should instead pin the llama.cpp clone to a pre-rename revision.

## First-run app behavior (for device testing)

App blocks recipe start until the configured GGUF model is downloaded (default URL is set in `gradle.properties`: `sous.llmModelUrl` → Qwen3-VL-2B Q8_0 on Hugging Face). Model config is overridable via `-Psous.llmModelUrl=...` etc. — see README "Build Config Overrides".
