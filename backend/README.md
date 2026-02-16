# Sous Backend Proxy

Legacy secure relay service for optional fallback clarification calls.
Primary runtime inference now runs on-device in Android via `llama.cpp`.

## Endpoints
- `GET /healthz`
- `POST /v1/cooking/turn`

## Run
1. `cd backend`
2. `npm install`
3. Copy `.env.example` to `.env` and set `OPENAI_API_KEY`
4. `npm run dev`

The Android app keeps `BuildConfig.BACKEND_BASE_URL` for future fallback support.
