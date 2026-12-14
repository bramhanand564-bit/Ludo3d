# NAX AI Secure Backend

The Android client sends chat messages to `/api/v1/chat`. Gemini/OpenAI keys are read only from server environment variables and are never returned to the client.

## Run locally
1. Copy `.env.example` to `.env`.
2. Set `NAX_AI_PROVIDER=gemini` or `openai`.
3. Set the matching provider key on the server.
4. Run `npm install`, `npm test`, then `npm start`.

The default port is 8787. Configure `ALLOWED_ORIGINS` for your app origin before deployment.

## Before public production
Add user authentication, per-user quotas and billing controls, abuse monitoring, durable audit logs, HTTPS termination, and secret rotation. CORS is not authentication. Never commit `.env` or put provider keys in the Android app.
