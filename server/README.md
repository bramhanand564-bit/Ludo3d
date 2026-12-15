# NAX AI Secure Backend

The Android client sends chat messages to `/api/v1/chat` and must include the private bearer token. Set `NAX_API_TOKEN` to a unique random 32+ character value; every `/api/v1/*` endpoint is protected and constant-time token comparison is used. The token is stored in the Android app using Android Keystore-backed encryption. Gemini/OpenAI/Tavily keys are read only from server environment variables and are never returned to the client.

## Run locally
1. Copy `.env.example` to `.env`.
2. Set `NAX_AI_PROVIDER=gemini`, `openai`, or `openai-compatible`. The official OpenAI provider uses the Responses API for text and vision. Configure `OPENAI_MODEL` for text and `OPENAI_VISION_MODEL` for image understanding. For a self-hosted compatible server, configure `OPENAI_BASE_URL` and `OPENAI_MODEL`; compatible mode uses Chat Completions and the endpoint must be reachable from the NAX backend host.
3. Set the matching provider key on the server.
4. Run `npm install`, `npm test`, then `npm start`.

The default port is 8787. Configure `ALLOWED_ORIGINS` for your app origin before deployment.

## Before public production
Add user authentication, per-user quotas and billing controls, abuse monitoring, durable audit logs, HTTPS termination, and secret rotation. CORS is not authentication. Never commit `.env` or put provider keys in the Android app.

## Docker deployment

Build and run from the `server/` directory:

```sh
cp .env.example .env
# Set NAX_API_TOKEN to a unique random secret, and set your provider key.
docker compose up --build -d
docker compose logs -f nax-backend
```

Place the service behind an HTTPS reverse proxy or a trusted managed HTTPS host before connecting an Android phone. Never expose a plain HTTP backend over the public internet. Use a strong, unique `NAX_API_TOKEN`; rotate it if the phone or server credentials are lost. The health endpoint is public; every `/api/v1/*` endpoint requires the bearer token.

## Document text extraction

The authenticated `POST /api/v1/documents/extract` endpoint accepts user-selected PDF, DOCX and XLSX files up to 5 MB, extracts selectable text in memory and returns at most 8,500 characters. XLSX currently extracts the first worksheet, capped at 1,000 rows and 50 columns. PDF extraction is limited to 100 pages. The extraction service does not send the file to the configured AI model and does not persist the uploaded binary. The Android app asks for explicit upload confirmation before making this request; the extracted text only reaches the model after the user presses Send. Scanned/image-only PDFs are not OCR-processed. Treat uploaded documents as untrusted input.
