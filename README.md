# NAX AI — MorphClassic

NAX AI is being developed as a real Android personal assistant, not a static mockup. Development is isolated on `nax-ai-morphclassic`; the original `main` branch remains untouched.

## Added in this development pass
- Live chat client that calls a configurable NAX backend. Demo-generated assistant replies have been removed.
- Server-side Gemini/OpenAI provider routing protected by a server-side bearer token; official OpenAI requests use the Responses API while OpenAI-compatible hosts use Chat Completions. Provider keys stay in backend environment variables.
- Native Android Capacitor bridge and explicit Accessibility settings handoff.
- Accessibility foundation for visible non-password UI labels, explicit text-target clicks, normalized 0–1000 coordinate gestures scaled to the live display size, Back action and app launch.
- Local encrypted memory, chat history and task history using SQLite and Android Keystore AES-GCM; chat history is capped at the newest 200 messages and task history at the newest 100 records. After an app restart, tasks that were still running or awaiting approval become `INTERRUPTED`; NAX never resumes phone actions automatically.
- User-scheduled one-time and periodic reminders (15 minutes minimum interval) using Android WorkManager and a visible notification, subject to Android's battery and notification policy. Reminder titles, notes and recurrence settings are encrypted in the local Android vault; WorkManager stores only the reminder ID and reads notification text from the encrypted vault when it runs. List/cancel/clear controls sync with WorkManager.
- User-selected TXT, Markdown, CSV, JSON, LOG and XML attachments are read locally (128 KB / 8,500 character limit). PDF, DOCX and XLSX extraction (5 MB maximum) requires explicit upload confirmation to the configured NAX backend; XLSX currently extracts the first worksheet, capped at 1,000 rows and 50 columns; extracted text is only sent to the AI provider after the user presses Send. Scanned/image-only PDFs are not OCR-processed.
- Encrypted local text-document vault with list, reopen/attach, per-document deletion and clear-all. The newest 100 supported extracted-text documents are stored in the Android Keystore-backed AES-GCM vault.
- User-confirmed screen capture through Android Accessibility on Android 11+ and a Gemini/OpenAI-compatible vision endpoint. Screenshots are only captured after an explicit in-app confirmation and are not saved by NAX. The native layer also refuses capture when a visible Accessibility node appears to be a password, PIN or verification-code field; this is a best-effort safeguard, not a guarantee that every sensitive item in an image can be detected.
- A validated phone-action planning endpoint plus an app-side review/approval step. Coordinate taps are only available when the user explicitly shares a current screenshot; text-only plans cannot contain coordinates. Current supported actions are limited to allowlisted app launch, local visible-label reading, text-label clicks, screen-scaled normalized taps and Back; consequential labels and risky actions are rejected.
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

## On-device local LLM

The Android APK includes LiteRT-LM CPU inference and an optional Qwen3-0.6B text model. Open More → Local LLM → Download / Load Qwen3. The first download is about 614 MB and is saved in app-private storage, outside the APK. NAX verifies the pinned model SHA-256 before loading it. After that one-time download, Local mode runs text chat on the phone without sending prompts to the NAX backend. Choose **Use on-device model for Chat** to enable it; there is no automatic cloud fallback. The model is intentionally CPU-first for compatibility because the phone chipset and accelerator support have not been confirmed. It is a small text model: local vision, audio understanding, browser research and Android tool execution are not provided by this model. Keep the app installed and enough free storage/RAM available; speed and thermal behaviour must still be checked on the target phone.

## Connect the AI backend
Follow [server/README.md](server/README.md). A Dockerfile and Compose deployment file are included in `server/`. To use a self-hosted OpenAI-compatible endpoint (such as Ollama or LM Studio reachable from the backend host), set `NAX_AI_PROVIDER=openai-compatible`, `OPENAI_BASE_URL`, and `OPENAI_MODEL`; `OPENAI_API_KEY` is optional for compatible local servers. Deploy the server over HTTPS, set a unique `NAX_API_TOKEN` (generate one with `openssl rand -hex 32`) and the relevant provider key in the server environment, then enter both the backend URL and private token in NAX AI → More → AI model connection. The Android app encrypts the token using Android Keystore; browser fallback stores it in local storage. Never paste provider keys into the APK or commit them to Git.

## Phone control and memory
The native APK exposes Android Accessibility integration only after the user enables the service in Android Settings. Password fields are excluded from visible-text reading. No screen content is automatically uploaded and no actions are run automatically by the service. The encrypted memory module stores records locally; semantic retrieval, export/retention controls and encrypted backup are still required.

## Not yet complete

This is a working development build, not the complete A-to-Z product and not production-ready. Remaining work includes:

- Target-device QA for LiteRT-LM local inference, including speed, thermal behaviour and memory use on the user's Vivo phone. The optional Qwen3-0.6B CPU text model is integrated, but must be downloaded once on the device. Local multimodal vision/audio and on-device tool calling are not supported by this model.
- Full browser DOM automation/navigation, persistent multi-step web sessions and form handling. Browser Agent can open public HTTPS links and then use approved on-screen actions; Research Agent provides source-backed search summaries.
- PDF/DOCX/XLSX extraction, binary file handling and general device file management. The encrypted vault currently supports selected text-based files only.
- Broader phone-task coverage, app-specific adapters, improved per-step visual confirmation and device-specific QA. Current execution is limited to the allowlisted and explicitly approved actions.
- A true multi-agent runtime with independent specialist workers, shared event bus, durable scheduling and foreground long-running task recovery.
- User accounts, per-user permissions/quotas, server-side audit monitoring, credential rotation UX, encrypted export/import backup and formal privacy/security review.
- Physical-device testing across Android versions, OEM battery restrictions, different display sizes, accessibility service lifecycle, notifications and PWA install/update behavior.

Voice dictation, basic speech output, source-backed research, user-selected text attachments, encrypted local text-document vault, encrypted memory/chat/task storage, one-time/periodic reminders, approval-gated phone actions, a shared server-side agent registry and optional on-device Qwen3-0.6B text inference are present in the development branch. Some require server credentials or Android permissions and therefore still need runtime configuration and device verification.

## Build
GitHub Actions runs backend tests and then assembles a debug APK. Only a successful run with an uploaded artifact counts as a build result.
