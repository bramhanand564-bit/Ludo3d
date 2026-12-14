# NAX AI — MorphClassic

This branch replaces the earlier Ludo3d web game with a mobile-first NAX AI interface prototype.

## Included
- MorphClassic floating robot with 10 selectable visual forms.
- Animated expressions and shape changes for task modes.
- Home, Chat, Agents, Tasks and More screens.
- Local demo chat and simulated task flows.
- Installable PWA shell with an offline cache.
- GitHub Actions workflow for a Capacitor Android debug APK.

## Run
Serve this folder with any static web server. For example, run python -m http.server 8080 and open localhost on port 8080.

## Android build
Open the Actions tab and run Build NAX AI Android APK, or push a commit to this branch. Download the NAX-AI-Debug-APK artifact from the completed workflow.

## Current limitations
This is a front-end prototype, not the complete autonomous Android agent. Live AI provider calls, secure backend routing, native Accessibility-based phone control, encrypted long-term memory and real background automation are not connected. Demo tasks are labelled as simulated.

Never put provider secret keys in browser JavaScript. Add model access through a secure backend or a native secure integration.

## Branch safety
Development is on nax-ai-morphclassic. The original main branch is preserved as the Ludo3d backup and has not been overwritten.
