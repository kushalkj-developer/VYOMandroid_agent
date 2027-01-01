# VYOM — Zero Input Operator & Futuristic Android Launcher

**VYOM** is an offline-resilient, voice-first AI assistant, autonomous device operator, futuristic Android Home launcher, and passive 3D Orb live wallpaper built with **Kotlin**, **Jetpack Compose (Material 3)**, **Firebase AI Logic**, **Cloud Firestore**, **Google Workspace OAuth**, **Model Context Protocol (MCP)**, and **MediaPipe Tasks Vision**.

- **Developer:** **Kushal** — JEE aspirant & part-time developer
- **Application ID:** `com.aistudio.jarvisvoice.kjrvsx` (`namespace: com.example`)
- **Minimum SDK:** API 24 (Android 7.0 Nougat) — supports Android 8.0+ through Android 16 Preview
- **Target / Compile SDK:** API 37

---

## Complete Feature Catalog (Small → Medium → Flagship)

### 1. Small Everyday Utilities & Quick Controls
- **Zero-Latency Atomic Voice & Text Controls:** Instant local execution (bypassing LLM calls) for flashlight/torch, mute/unmute, volume up/down/percent, home/back/recents navigation, screen lock, media play/pause/next/previous, battery/time/date status, and Wi‑Fi/Bluetooth/Quick Settings panels.
- **Timers, Alarms & Clock Intents:** Voice/text timer and silent/UI alarm creation (`AlarmClock.ACTION_SET_TIMER` / `ACTION_SET_ALARM`) with OEM Clock resolution (`Google`, `Samsung`, `AOSP`, `OnePlus`, `MIUI`, `ColorOS`).
- **7 HUD Visual Orb Themes:** Amber MK2, Cyan Arc, Emerald Stealth, Crimson Lockdown, Cyberpunk, Deep Space, and Studio Slate.
- **30 Neural Voices & 15 Delivery Style Presets:** Gemini TTS voices (`gemini-2.5-flash-preview-tts` fallback), custom accent/emotion/intensity sliders, Night Auto-Whisper mode, HUD audio cues, tactile haptic feedback, and offline Android TTS fallback.
- **Quick Settings Tile, Home Screen Widgets & NFC Context Triggers:** Android Quick Settings tile (`JarvisQuickTileService`), Control Deck / Assistant Home Widgets (`JarvisWidgetProvider`, `ZioControlDeckWidgetProvider`), and NFC tag context automation (`ZioNfcDispatchActivity`).
- **Quick-Call Speed Dial & Clipboard Actions:** Stored favorite contacts (`QuickCallContactsStore`), instant call confirmation trampoline (`QuickCallTrampolineActivity`), and screenshot/clipboard actions.
- **Respect & Etiquette Engine:** Adaptive formality/mirroring and user honorific preferences applied across voice and text responses.
- **Auto-Correct & Input Sanitization:** Domain-aware prompt preview cleanup (`AutoCorrectResult`) and strict sensitive-secret filtering (`SensitiveDataFilter`).

### 2. Medium Core Capabilities & Personal Productivity
- **Futuristic VYOM System Launcher (`VyomLauncherActivity`):** Full `ROLE_HOME` replacement featuring **6 Home Screen Concepts** (*Orbital Gravity Deck*, *Neural Blade HUD*, *Chrono Horizon Stream*, *Zenith Monolith*, *Tesseract Spatial Vault* with `AppWidgetHost`, and *Classic Grid*), **5 App Drawer Modes** (*Command Deck*, *Radial Thumb Wheel*, *Typographic Glass*, *Swipe-Up Grid*, and *Alpha Categories*), A–Z scrub rail, custom folders, icon renaming, ADW/Nova icon pack loader, notification count badges, and Quantum Portal launch transitions.
- **Custom Launcher Wallpapers (`PickVisualMedia` + Orb Default):** Passive 3D VYOM Orb backdrop by default, plus zero-permission Android Photo Picker wallpaper selection stored locally with blur & dim sliders.
- **Scheduled First-Unlock Morning/Afternoon/Evening/Night Briefings (`UnlockBriefingEngine`):** Fires once per configured time window (defaults: Morning `5–6 AM`, Afternoon `12–2 PM`, Evening `5–6 PM`, Night `9–10 PM`) on the user's first screen-on / unlock event, summarizing failed password attempts/intrusion counts, notifications, weather, battery/charging/Wi‑Fi status, and pending tasks.
- **Unified Memory Vault, Standing Rules & Executable Action Rules (`ZioRequestPipeline`):**
  - Persistent Episodic Memory Vault, Saved Notes, Cross-Chat Rolling Summaries, and Unlimited Console Archive blobs (`ConsoleArchiveStore`).
  - Automatic conditional rule parser supporting both UI Standing Rules and Memory/Notes rules such as `If input command: "set my (...)" Do: open "Clock"` or multiline `If input command: "X"\nDo: open "Y"` — promoting and executing real Android actions/app intents/Vision Agent goals directly instead of hallucinating replies.
- **Dual Storage Engine (`dualstorage`):** Seamless choice between **Device-Local Room SQLite** (`VyomDatabase`, zero cloud upload) and **BYO User Firebase Project** (`UserFirebaseManager`), with strict per-account scope isolation (`AccountStorageScope`).
- **Focus & Study Guard + Document Study Engine (`FocusGuardEngine`, `DocumentStudyEngine`):** Launcher focus dimming, timed study protection, PDF/text/document contextual Q&A, and interactive voice quiz grading.
- **Notification Digest & Hands-Free Auto-Reply (`JarvisNotificationListenerService`, `AutoReplyEngine`):** Grouped notification digests, earbud readouts (`EarbudReadoutCoordinator`), `RemoteInput` direct replies, and persistent reply history.
- **Motion Triggers & Desk Dock Mode (`MotionGestureSensorDriver`):** Accelerometer/proximity flip-to-standby, double-shake wake, and ambient Desk Dock HUD.
- **Custom App Macros, Routines & Webhooks (`JarvisRoutine`, `WebhookBridgeEngine`):** Multi-step user routines, HTTPS `X-Zio-Secret` rule webhooks, and custom UI automation macros.
- **ChatSpace Productivity Suite (`chatspace`):** Dedicated multi-provider AI workspace with an integrated **Code/Markdown Editor** (`editor`), sandboxed local **Terminal Runner** (`terminal`), **Media Studio** (`media`), and full-text thread search (`search`).

### 3. Flagship Autonomous, Security & Ecosystem Systems
- **On-Device Privacy & Security Vault (`launcher/security`):**
  - **Hide Lock & System-Wide App Lock (`VyomAppLockActivity`):** Salted SHA-256 PIN + Biometric (`BiometricCommandGuard`) locking hidden apps on launcher tap and foreground system launches.
  - **Encrypted Private File Vault (`EncryptedFileVault`):** Hardware-KeyStore `AES-GCM` encrypted storage for private photos, videos, audio, and files.
  - **Decoy Guest Mode:** Secret decoy PIN & gesture switch presenting a clean guest desktop without revealing hidden apps, logs, or vault state.
  - **Intruder Selfie & Failed-Unlock Audit Log (`IntruderAuditVault`):** Encrypted on-device intruder snapshot capture and failed-PIN attempt log surfaced inside Privacy Vault and Scheduled Briefings.
  - **Panic Lock Sensor:** Instant shake or face-down accelerometer trigger hiding the Vault and locking sensitive surfaces immediately.
  - **Disguised App Icons & Neutral Labels:** Per-app icon/label camouflage on Home Screen & App Drawer.
  - **Notification Peek Shield & Recents Blur (`FLAG_SECURE`):** Blurs private notification previews on lock/launcher surfaces and prevents sensitive screenshots/recents thumbnails.
- **5-Project Multi-Model Gemini Core (`vyomcore`) + Firebase AI Logic:**
  - Parallel quota-isolated architecture spanning `API-1 Router`, `API-2 Device`, `API-3 Research`, `API-4 Chat`, and `API-5 Agent` (`VyomProjectSlotModelResolver`) with response caching, 429 fallback key rotation, action rescue classification, and compound native-intent → Vision Agent handoff (e.g., `"open YouTube and <task>"` opens native `com.google.android.youtube` first, then passes `<task>` to the Vision Agent).
  - Supports keyless **Firebase AI Logic (`Firebase.ai` + App Check)** alongside encrypted per-slot Gemini API keys.
- **Universal Vision Agent & Live Cursor Operator (`agent`, `accessibility`):**
  - Closed-loop **Observe → Plan → Act → Verify** autonomous Android Accessibility operator (`UniversalVisionAgentEngine`) with fast app launch, recipe replay memory (`AppRecipeMemory`), DOM + Vision screenshot escalation, send/payment safety confirmation gates (`AgentSafetyGuard`), and strict banking/UPI/Settings blocking.
- **Live Multimodal Stream, Screen Share & Gemini Live WebSocket (`live`):**
  - Real-time voice + camera + foreground screen-share streaming (`ScreenShareForegroundService`, `GeminiLiveScreenShareClient`), live interpreter (`LiveInterpreterEngine`), persistent floating overlay orb (`LowerScreenOrbOverlay`), and audio-in-call auto-pause.
- **Passive 3D VYOM Orb Live Wallpaper (`wallpaper`):**
  - Home Screen + Lock Screen `WallpaperService` (`VyomOrbWallpaperService`) powered by `VyomOrb3DRenderer` with `DisplayManager`-calibrated gyroscope parallax, zero touch interference, and live assistant telemetry choreography.
- **MediaPipe Air Hand Mouse (`AirHandMouseEngine`):**
  - Touchless front-camera hand landmark cursor control with pinch-click, drag, scroll, and 15-second idle camera privacy shutdown.
- **Google Workspace, 3P App Connectors & Dynamic MCP (`connectors`):**
  - **9 Google Workspace connectors:** Gmail, Calendar, Drive, Docs, Sheets, Slides, Forms, Chat, Contacts.
  - **6 App connectors:** Spotify (OAuth PKCE), WhatsApp, Todoist, GitHub, Notion, Slack.
  - **Dynamic MCP Client:** External JSON-RPC 2.0 HTTP/SSE tool servers with explicit user approval for write/mutating operations.
- **PC VYOM Cloud Hub & Local Wi‑Fi LAN Relay (`hub`):**
  - Real-time WebSocket companion bridge (`PC_CONTROL`) for remote desktop commands plus private-LAN LLM offloading (`DesktopHandoffServer`).

---

## Core Architecture & Security Highlights

- **Hardware-Backed KeyStore Encryption:** API keys, connector OAuth tokens, and MCP Bearer tokens are encrypted on-device with Android KeyStore `AES-256-GCM`.
- **Backup & Extraction Exclusions:** `backup_rules.xml` and `data_extraction_rules.xml` exclude sensitive credential stores from cloud backup and device transfer.
- **SSRF, Command & Send Gates:** Private-LAN enforcement on plain HTTP endpoints, strict command prefix whitelists for A2UI cards, and explicit owner confirmation before sending emails/messages or calling mutating MCP tools.
- **Zero-Permission Media Picking:** Uses Android's system `PickVisualMedia` photo picker without requesting `READ_MEDIA_IMAGES` or `READ_EXTERNAL_STORAGE`.
- **User-Scoped Firestore Rules (`firestore.rules`):** Cloud sync data is isolated strictly per authenticated Google user (`/users/$(request.auth.uid)`).

---

## Android Version Compatibility

| OS Version | API Level | Notes |
| :--- | :--- | :--- |
| **Android 7.0 – 8.1 (Nougat / Oreo)** | API 24 – 27 | Minimum SDK 24; full voice, TTS, launcher, and device controls |
| **Android 9.0 – 11** | API 28 – 30 | BiometricPrompt, RoleManager `ROLE_HOME`, foreground service types |
| **Android 12 – 13** | API 31 – 33 | `POST_NOTIFICATIONS` runtime flow, modern blur & edge-to-edge |
| **Android 14 – 16 Preview** | API 34 – 37 | Credential Manager Google Sign-In, `RECEIVER_EXPORTED` system broadcast compliance, Predictive Back, targeted at API 37 |

---

## Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Language & Build** | Kotlin `2.4.21`, AGP `9.1.1`, Gradle Kotlin DSL, KSP `2.3.14` |
| **UI** | Jetpack Compose BOM `2026.06.01`, Material Design 3 |
| **Async & Serialization** | Kotlin Coroutines `1.10.2`, Flow/StateFlow, `kotlinx-serialization-json` `1.8.1` |
| **Firebase & Auth** | Firebase BOM `35.1.0` (`firebase-ai`, `firebase-firestore`, `firebase-auth`, App Check), Credential Manager `1.5.0`, Google Identity (`googleid`) |
| **Vision & Sensors** | CameraX `1.5.0`, MediaPipe Tasks Vision `1.4.0` |
| **Local Persistence** | Room SQLite (`VyomDatabase`), File-backed AES-GCM Encrypted Vaults & JSON Atomic Stores |
| **Networking** | OkHttp `4.10.0`, `HttpURLConnection` SSE streaming |
| **Testing** | JUnit `4.13.2`, Robolectric `4.16.1` (`@Config(sdk = [36])`), Compose UI Test |

---

## Project Structure

```text
app/src/main/java/com/example/
├── MainActivity.kt       # Assistant entry point, Assist action, Share & Spotify PKCE deep links
├── accessibility/        # Screen Control & Gesture Accessibility services, Air Hand Mouse, Auto-Wake
├── admin/                # Device Admin receiver/manager, Biometric guard, local command parser
├── agent/                # Turn coordinator, Vision Agent, Safety Guard, Multitask orchestrator
├── chatspace/            # Multi-provider ChatSpace workspace, IDE code editor, terminal & media studio
├── connectors/           # 9 Google Workspace connectors, 6 app connectors, MCP HTTP/SSE client
├── dualstorage/          # Local Room SQLite vs BYO User Firebase repository switcher
├── firebase/             # Firebase init, App Check, Google Sign-In, Firestore cloud sync
├── hub/                  # PC VYOM Hub WebSocket client, command registry, desktop relay
├── launcher/             # Home role launcher, 6 HUD concepts, 5 drawer modes, Privacy & Intruder Vault
├── live/                 # Live voice/camera/screen share services, interpreter, floating orb overlay
├── macro/                # App macros, accessibility node matching, media auto-play routing
├── system/               # Widgets, Quick Settings tile, NFC, Focus Guard, Unlock Briefings, routines
├── ui/                   # Voice HUD screens, Settings sub-branches, A2UI cards, theme palettes
├── voice/                # VoiceEngineViewModel, Gemini REST & TTS, slot resolver, memory & rules pipeline
├── vyomcore/             # 5-project API orchestrator, intent router, developer identity, response formatter
└── wallpaper/            # VyomOrb3DRenderer, passive Home/Lock Live Wallpaper service & bridge
```

---

## Setup, Build & GitHub Actions APK

### Local Build & Tests
```bash
# 1. Build Debug APK
./gradlew :app:assembleDebug

# 2. Run local JVM & Robolectric unit tests
./gradlew :app:testDebugUnitTest
```

### Automated Debug APK via GitHub Actions (`.github/workflows/android.yml`)
Pushing to `main` (or running **Actions → Build ZIO Debug APK → Run workflow**) automatically verifies Firebase config (`app/google-services.json`), restores the registered `debug.keystore` from `debug.keystore.base64` (or secrets), verifies SHA-1 alignment for Google Sign-In, builds the APK, and uploads the **`VoiceOrb-debug`** artifact.

See [`docs/GITHUB_APK_AND_GOOGLE_SIGNIN_SETUP.md`](docs/GITHUB_APK_AND_GOOGLE_SIGNIN_SETUP.md) for private-repo vs GitHub Secrets configuration (`GOOGLE_SERVICES_JSON_BASE64` and `DEBUG_KEYSTORE_BASE64`).

### Environment & Secrets (`.env.example`)
- Firebase AI Logic works via App Check without embedding a Gemini API key in `.env`.
- Do **not** store API keys or credentials in `local.properties` or source code. Optional user API keys and tokens are configured inside VYOM Settings and stored encrypted on-device.

---

© 2026 **Kushal** (JEE aspirant & part-time developer) · Built for **VYOM**.
