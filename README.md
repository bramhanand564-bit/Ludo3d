# NAX AI — MorphClassic

NAX AI is being developed as a real Android personal assistant, not a static mockup. Development is isolated on `nax-ai-morphclassic`; the original `main` branch remains untouched.

## Added in this development pass
- Live chat client that calls a configurable NAX backend. Demo-generated assistant replies have been removed.
- Server-side Gemini/OpenAI provider routing protected by a server-side bearer token. Provider keys stay in backend environment variables.
- Native Android Capacitor bridge and explicit Accessibility settings handoff.
- Accessibility foundation for visible non-password UI labels, explicit text-target clicks, normalized 0–1000 coordinate gestures scaled to the live display size, Back action and app launch.
- Local encrypted memory, chat history and task history using SQLite and Android Keystore AES-GCM; chat history is capped at the newest 200 messages and task history at the newest 100 records. After an app restart, tasks that were still running or awaiting approval become `INTERRUPTED`; NAX never resumes phone actions automatically.
- User-scheduled one-time and periodic reminders (15 minutes minimum interval) using Android WorkManager and a visible notification, subject to Android's battery and notification policy.
- User-selected TXT, Markdown, CSV, JSON, LOG and XML attachments, read locally and sent only after the user presses Send; files are limited to 128 KB and 8,500 text characters.
- Encrypted local text-document vault with list, reopen/attach, per-document deletion and clear-all. The newest 100 supported documents are stored in the Android Keystore-backed AES-GCM vault.
- User-confirmed screen capture through Android Accessibility on Android 11+ and a Gemini/OpenAI-compatible vision endpoint. Screenshots are only captured after an explicit in-app confirmation and are not saved by NAX.
- A validated phone-action planning endpoint plus an app-side review/approval step. Current supported actions are limited to allowlisted app launch, local visible-label reading, text-label clicks, screen-scaled normalized taps and Back; consequential labels and risky actions are rejected.
- XML-based Android manifest patching instead of brittle text substitutions.
- Backend health/schema/action-safety tests plus JavaScript, Python and Android resource XML validation before the APK build in GitHub Actions.

## Repository structure
- `index.html`, `style.css`, `script.js`: MorphClassic mobile interface.
- `native/android`: Android bridge, Accessibility service, encrypted memory, task/chat history and WorkManager reminder worker.
- `/api/v1/phone/plan`: constrained action planner; device actions are never executed by the server.
- `/api/v1/vision/analyze`: explicit screenshot understanding through a configured image-capable provider.
- `server`: secure provider-routing backend, web research endpoint and constrained phone-action planner.
- `scripts/prepare_android.py`: Android manifest generation helper.
- `.github/workflows/build-apk.yml`: backend tests + debug APK build.

## Connect the AI backend
Follow [server/README.md](server/README.md). A Dockerfile and Compose deployment file are included in `server/`. To use a self-hosted OpenAI-compatible endpoint (such as Ollama or LM Studio reachable from the backend host), set `NAX_AI_PROVIDER=openai-compatible`, `OPENAI_BASE_URL`, and `OPENAI_MODEL`; `OPENAI_API_KEY` is optional for compatible local servers. Deploy the server over HTTPS, set a unique `NAX_API_TOKEN` (generate one with `openssl rand -hex 32`) and the relevant provider key in the server environment, then enter both the backend URL and private token in NAX AI → More → AI model connection. The Android app encrypts the token using Android Keystore; browser fallback stores it in local storage. Never paste provider keys into the APK or commit them to Git.

## Phone control and memory
The native APK exposes Android Accessibility integration only after the user enables the service in Android Settings. Password fields are excluded from visible-text reading. No screen content is automatically uploaded and no actions are run automatically by the service. The encrypted memory module stores records locally; semantic retrieval, export/retention controls and encrypted backup are still required.

## Not yet complete
This is a substantial implementation foundation, but it is not yet the full A-to-Z product or production-ready. Voice input, broader phone task orchestration and richer approval UX, full browser navigation/research, recurring automation scheduling, foreground long-running jobs, full multi-agent coordination, user authentication, billing/quotas, monitoring, comprehensive tests and physical-device QA remain to be implemented and verified. The APK should be considered a development build until all of these pass.

## Build
GitHub Actions runs backend tests and then assembles a debug APK. Only a successful run with an uploaded artifact counts as a build result.
