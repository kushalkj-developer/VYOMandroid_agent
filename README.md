# VYOM — Zero Input Operator

VYOM is an Android voice-first AI assistant and autonomous device operator built with **Kotlin**, **Jetpack Compose (Material 3)**, **Firebase AI Logic**, **Google Workspace OAuth**, **Model Context Protocol (MCP)**, and **MediaPipe Tasks Vision**.

> **Package:** `com.kushal.vyom` *(Note: Package rename from `com.example` is currently pending in code)*  
> **Application ID:** `com.aistudio.jarvisvoice.kjrvsx`  
> **Minimum SDK:** API 24 (Android 7.0 Nougat) — **Fully supports Android 8.0/8.1 Oreo (API 26/27) and all newer versions**  
> **Target / Compile SDK:** API 37 (Android 16 Developer Preview / Android 15 Vanilla Ice Cream)  
> **License:** MIT  

---

## 📸 Screenshots & Demo Video

| Audio-Reactive Voice HUD | Connectors & Workspace Hub | Live Full-Duplex Mode |
| :---: | :---: | :---: |
| ![Voice HUD](docs/screenshots/hud_voice_orb.png) | ![Connectors Hub](docs/screenshots/connectors_hub.png) | ![Live Mode](docs/screenshots/live_mode.png) |

| Universal Vision Agent | Custom MCP Plugs | PC VYOM Hub & Handoff |
| :---: | :---: | :---: |
| ![Vision Agent](docs/screenshots/vision_agent.png) | ![MCP Plugs](docs/screenshots/mcp_plugs.png) | ![PC Hub](docs/screenshots/pc_hub.png) |

### 🎥 Live Video Walkthrough & Demo
[![VYOM Demo Video](https://img.youtube.com/vi/YOUR_VIDEO_ID/maxresdefault.jpg)](https://www.youtube.com/watch?v=YOUR_VIDEO_ID)
> *Click above to watch the full feature demo and hands-free voice walkthrough (Replace `YOUR_VIDEO_ID` with your YouTube video ID or link to `docs/demo.mp4`).*

---

## Android Version Compatibility

| OS Version | API Level | Status | Notes |
| :--- | :--- | :--- | :--- |
| **Android 8.0 & 8.1 (Oreo)** | **API 26 / 27** | **Supported** | Full voice recognition, TTS, widgets, gestures, connectors, and PC Hub |
| **Android 9.0 (Pie)** | API 28 | **Supported** | Biometric prompt, background restrictions honored |
| **Android 10 & 11** | API 29 / 30 | **Supported** | Scoped storage, foreground microphone & camera service types |
| **Android 12 & 13** | API 31 – 33 | **Supported** | Material You dynamic theming, `POST_NOTIFICATIONS` runtime flow |
| **Android 14 & 15** | API 34 – 35 | **Supported** | Predictive back gesture, edge-to-edge, Credential Manager Google Sign-In |
| **Android 16 Preview** | API 36 – 37 | **Targeted** | Compiled with compileSdk 37 |

---

## PC Connect & Setup Guide

VYOM features dual PC integration architectures:
1. **Cloud PC VYOM Hub:** Bi-directional, real-time WebSocket connection to a persistent desktop companion daemon.
2. **Private LAN Desktop Handoff Server:** On-device HTTP/WebSocket relay server to offload heavy reasoning to local desktop LLMs (Ollama, LM Studio, vLLM, LocalAI) over Wi-Fi.

```text
┌───────────────────────┐                  ┌───────────────────────────────┐
│       VYOM Phone      │   WebSocket /    │         User Desktop/PC       │
│  - Thinking Brain     │   LAN Relay      │  - Terminal / App Launcher    │
│  - Voice HUD & Orb    │ ◄──────────────► │  - Local LLM (Ollama/vLLM)    │
│  - Shared Memory Sync │                  │  - Battery / Media Telemetry  │
└───────────────────────┘                  └───────────────────────────────┘
```

### Option A: Cloud PC VYOM Hub Setup (Recommended)
1. **Run the PC Companion Daemon:**
   - Launch your VYOM PC daemon on Windows, macOS, or Linux.
   - Server endpoint: `https://your-hub.example.com` (replace with your self-hosted Cloudflare Worker or Node.js server URL).
2. **Configure in Phone:**
   - Open **VYOM → Settings → PC VYOM Hub** (`HubSection.HUB`).
   - Enter your **Hub Server URL** (`https://your-hub.example.com`) and your shared **Secret Token (`VYOM_SECRET`)**.
   - Tap **"Save & Connect"**. The indicator badge on the Home HUD changes to **`PC ONLINE`** (in vivid Emerald/Accent).
3. **What You Can Do Once Connected:**
   - **Voice PC Commands:** Say *"Open terminal on PC"*, *"Lock my laptop"*, *"Run build script on desktop"*, *"Check battery on my Mac"*. The Thinking Brain routes these directly to the `PC_CONTROL` lane.
   - **Shared Memory Bank:** Facts stored on the phone (or PC) are synced instantly across both devices via the shared memory repository.
   - **Pre-Reply Context Synchronization:** If configured, phone queries query PC context before Gemini synthesizes the final reply.
   - **Mobile Override:** Append *"on phone"* or *"on mobile"* to any command to keep execution local even when PC Control is active.

### Option B: Private LAN Desktop Handoff Server (Zero Cloud)
1. **Enable Local Handoff Server:**
   - Open **VYOM → Settings → Desktop Handoff**.
   - Toggle **"Enable Desktop Handoff Server"** ON.
   - The screen displays your phone's local LAN IP and listening port (e.g., `http://192.168.1.145:8080`).
2. **Heavy Reasoning Relay:**
   - Toggle **"Heavy Reasoning Relay"** ON.
   - When active, deep analytical or complex reasoning queries (`QueryRoute.COMPLEX`) are dispatched to your PC's local LLM server over Wi-Fi without leaving your home network.
   - The desktop worker claims the job, streams tokens back to the phone, and displays the **`LAN-RELAY`** badge on the Home HUD.

---

## Hidden & Advanced Security Features

VYOM is engineered with a **zero-trust defense-in-depth architecture**:

### 1. Hardware-Backed Android KeyStore Vault
- Custom Gemini API keys, Spotify OAuth tokens, Todoist/GitHub/Notion/Slack tokens, and Custom MCP Bearer secrets are **never stored in plaintext**.
- All secrets are encrypted on-device via **Android KeyStore AES-256-GCM** with unique initialization vectors (`IV`) prepended to the ciphertext.
- Secrets never touch logs, crash dumps, or URL query strings (`x-goog-api-key` header only).

### 2. Auto-Backup & Data Extraction Blacklist
- Android Auto-Backup (`res/xml/backup_rules.xml`) and Android 12+ Device-to-Device Transfer (`res/xml/data_extraction_rules.xml`) **explicitly exclude all credential stores**:
  - `sharedpref/zio_secure_key_vault.xml`
  - `sharedpref/vyom_app_connectors_prefs.xml`
  - `sharedpref/vyom_connectors_prefs.xml`
  - `sharedpref/vyom_mcp_connectors_prefs.xml`
- Even if a user backs up their device to Google Drive or migrates phones, credentials cannot be extracted.

### 3. Device Administrator & Instant Screen Lock (`JarvisDeviceAdminManager`)
- Can be activated as an **Android Device Administrator** (`android.permission.BIND_DEVICE_ADMIN`).
- Supports the instant voice command *"Lock phone"*, *"Lock device"*, or *"Emergency lockdown"*, immediately shutting the display and engaging keyguard lock.
- Enforces password complexity rules and monitors failed unlock attempts.

### 4. Biometric Command Guard (`BiometricCommandGuard`)
- Gates high-risk voice and text commands behind **Android Biometric Prompt (Class 3 Strong Biometrics / Fingerprint / Face)**:
  - Wiping the long-term memory bank
  - Locking remote PC sessions
  - Triggering sensitive HTTP webhooks
  - Locking device screen
  - Messaging VIP contacts

### 5. Crimson Lockdown Intrusion Alert (`autoLockdownAlert`)
- When enabled, unauthorized lock-screen attempts trigger an automatic security state:
  - Voice Orb transforms into **Crimson Red pulse mode** (`OrbThemeMode.CRIMSON_LOCKDOWN`).
  - Sounds the `HudSoundCue.LOCKDOWN_ALERT` siren audio cue.
  - Generates an intrusion briefing upon the next successful owner unlock.

### 6. SSRF Protection (Server-Side Request Forgery)
- Both the **Webhook Bridge Engine** (`WebhookBridgeEngine.validateUrl`) and the **Model Context Protocol Engine** (`McpClientEngine`):
  - **Public Endpoints:** Must use TLS/HTTPS (`https://`).
  - **Plaintext HTTP (`http://`):** Strictly restricted to private RFC 1918 LAN subnets (`192.168.*`, `10.*`, `172.16-31.*`, `localhost`, `127.0.0.1`, `*.local`). Arbitrary external non-TLS URLs are rejected before connection.

### 7. Command Injection & Shell Attack Prevention
- Generative HUD Cards (**A2UI**) and voice action runners enforce a strict prefix whitelist:
  - Allowed: `open `, `launch `, `set timer `, `remember `, `check weather `, etc.
  - Rejected: Any command containing `&&`, `;`, `|`, `` ` ``, `$`, `\n`, or URL schemes (`javascript:`, `file://`, `http://`).

### 8. Vision Agent Sensitive Package Blacklist (`DEFAULT_BLOCKED_SENSITIVE_PACKAGES`)
- The autonomous screen operator will **never** click, observe, or read within:
  - **UPI & Banking apps:** Google Pay (`com.google.android.apps.nbu.paisa.user`), Paytm (`net.one97.paytm`), PhonePe (`com.phonepe.app`), BHIM UPI (`in.org.npci.upiapp`), SBI Yono (`com.sbi.upi`).
  - **Authenticators:** Google Authenticator (`com.google.android.apps.authenticator2`), Microsoft Authenticator (`com.azure.authenticator`).
  - **Android System Settings:** `com.android.settings`.

### 9. Semantic Outbound Send & Mutation Safety Gate
- Any turn where the Thinking Brain plans an outbound email (Gmail), chat post (Slack/Google Chat), WhatsApp message, or **mutating MCP tool** (create, delete, write, post, deploy) pauses the pipeline and prompts:
  - *"Can I send?"* or *"MCP tool [name] on [server] can modify external data. Shall I proceed?"*
  - Outbound actions never fire without explicit owner affirmation.

### 10. Whitelisted Firestore Cloud Synchronization
- Firestore console branch synchronization (`ZioCloudRepository`) validates entries against a strict 7-key whitelist (`id`, `title`, `createdAt`, `updatedAt`, `entryCount`, `previewSnippet`, `entries`), discarding unknown properties to prevent NoSQL injection or prototype contamination.
- Firestore security rules strictly isolate data under `/users/$(request.auth.uid)`.

### 11. Air Hand Mouse Privacy Auto-Timeout
- To prevent camera background battery drain and unauthorized surveillance, the camera auto-terminates after **15 seconds** of no hand detected (`AirHandMouseConfig.DEFAULT_NO_HAND_IDLE_TIMEOUT_SEC`).
- Special hand sign (`ROCK_ON` 🤘) triggers instant camera disconnect.

### 12. Zero-Permission Media Selection
- Complies strictly with Google Play policies: uses the zero-permission **Android Photo Picker (`PickVisualMedia`)** and storage Access Framework instead of requesting broad `READ_EXTERNAL_STORAGE` or `READ_MEDIA_IMAGES` permissions.

---

## All System & Assistant Features

### 1. Voice Engine & Audio-Reactive HUD
- **Audio-Reactive HUD Orb & Waveform:** 60 FPS / 30 FPS fluid particle rendering reacting to microphone amplitude.
- **30 Gemini Prebuilt Neural Voices (`GeminiVoiceCatalog`):** Puck, Charon, Kore, Fenrir, Aoede, Leda, Zephyr, Despina, Gacrux, and 21 more with one-tap preview.
- **On-Device Offline TTS Engine:** Dedicated fallback engine with adjustable pitch, speed, and offline locale tags.
- **Voice Style Presets:** 15 built-in presets (British Butler, Sci-Fi Sarcastic, Whisper, Deep Tactical, Indian English, etc.) + scheduled Night Auto-Whisper mode.
- **Auto-Wake on Unlock & Standby Widget:** Custom wake phrase with zero standby microphone drain.
- **Live Turn Telemetry:** Displays real turn latency in milliseconds and accumulated session tokens (`HudTelemetry`, `GeminiApiSettingsSubBranch`).

### 2. Universal Thinking Brain (4-Route AI Intent Router)
- **Firebase AI Logic (`Firebase.ai` + App Check):** Production cloud Gemini inference without requiring an API key.
- **User-Supplied Gemini API Key (BYOK):** Optional encrypted API key with model selector and auto-escalation.
- **4 Intent Lanes:**
  - `ANDROID_CONTROL` — Native device skills or screen automation.
  - `PC_CONTROL` — Routes actions to paired PC Hub / laptop.
  - `MEMORY_RECALL` — Saves facts or queries personal episodic memories.
  - `BROWSING` — Live web search or connector grounded tool execution.
- **Compound Multi-Step Parallel Orchestration (`MultitaskOrchestrator`):** Executes multi-intent queries in parallel across system and AI lanes with live cursor queue.

### 3. Connectors Hub & Custom MCP Plugs
- **Home `@Connector` Mention Strip:** Scrollable chips above quick text input bar (`@spotify`, `@gmail`, `@mcp`, `@todoist`, `@github`, etc.).
- **9 Google Workspace Connectors (OAuth 2.0):**
  - **Gmail:** Read inbox, threads, draft creation (`WRITE`), verified sending (`SEND`).
  - **Google Calendar:** Read agenda, schedule, update, cancel meetings.
  - **Google Drive:** Search recent files, folders, documents, decks.
  - **Google Docs:** Read documents, summarize notes, append sections.
  - **Google Sheets:** Read tabs (`A1:H25`), analyze tables, append rows.
  - **Google Slides:** Outline speaker points and slide decks.
  - **Google Forms:** Inspect questions and responses.
  - **Google Chat:** Read recent space messages, post verified messages.
  - **Google Contacts:** Lookup phone numbers and emails.
- **6 Manual App Connectors:**
  - **Spotify:** OAuth 2.0 PKCE, search, now playing, playlists, playback controls.
  - **WhatsApp:** On-device intent bridge + notification reader.
  - **Todoist:** Token-verified task management.
  - **GitHub:** Repositories and issue creation.
  - **Notion:** Workspace search and page authoring.
  - **Slack:** Channels, history, and verified messaging.
- **Custom MCP Plugs (Model Context Protocol):**
  - Connects to external Streamable-HTTP / SSE MCP servers.
  - Discovers tools dynamically via `tools/list` JSON-RPC 2.0.
  - KeyStore AES-256 encrypted authentication tokens.
  - Mutating tool detection with automatic safety confirmation prompts.

### 4. Screen Operator (Universal Vision Agent)
- Autonomous closed-loop agent: **Observe → Plan → Act → Verify**.
- Interactive **`ASK_USER`** clarification workflow with inline Home reply input and voice response interception.
- App macros for WhatsApp, YouTube, and generic app search/play.
- Optional YouTube ad auto-skip.

### 5. MediaPipe Air Hand Mouse & Motion Gestures
- Touchless pointer navigation via front camera tracking.
- Pinch-to-click, scroll gestures, and power-off sign (`ROCK_ON`).
- Device motion: flip-to-standby, shake-to-wake, upright dock mode.

### 6. Productivity & Everyday Utilities
- **Document Study Buddy:** PDF and document summarization with cancellation safety.
- **Focus & Study Guard:** Block distracting apps with live search filter.
- **Notification Digest & Auto-Reply:** Daily summary reports, earbud readout, and polite auto-replies.
- **A2UI Generative HUD Cards:** Checklists, stat grids, steppers, comparison tables, and action bars rendered dynamically in chat.
- **Android System Surfaces:** Default Assist, Quick Settings Tile, 2 Home Screen Widgets, NFC Deep-Link, and Desk Dock.

---

## Tech Stack & Architecture

| Layer | Technologies |
| :--- | :--- |
| **Language & Toolchain** | Kotlin `2.4.21`, AGP `9.1.1`, Gradle Kotlin DSL (`.gradle.kts`), KSP `2.3.14` |
| **UI Framework** | Jetpack Compose BOM `2026.06.01`, Material Design 3, Compose Navigation |
| **Async & Concurrency** | Kotlin Coroutines `1.10.2` (Flow, StateFlow), `kotlinx-serialization-json` `1.8.1` |
| **AI Backend** | Firebase BOM `35.1.0` (`firebase-ai` with Gemini 2.5/Flash, App Check ReCAPTCHA & Debug) |
| **Authentication** | Jetpack Credentials `1.5.0`, `googleid` `1.1.1`, `play-services-auth` `22.0.0` |
| **Cloud Storage** | Cloud Firestore with strict zero-trust rules |
| **Vision & Sensors** | CameraX `1.5.0`, MediaPipe Tasks Vision `1.4.0` |
| **Networking** | OkHttp `4.10.0`, `HttpURLConnection` SSE streaming |
| **Testing** | JUnit `4.13.2`, Robolectric `4.16.1` (pinned to SDK 36), Compose UI Test JUnit4 |

---

## Project Structure
```text
app/src/main/java/com/kushal/vyom/     # (Source tree currently at com/example, rename pending)
├── MainActivity.kt                    # Single-top entry point, deep links (Spotify PKCE, Assist, Share)
├── accessibility/                     # Accessibility services, Air Hand Mouse, Auto-Wake controller
├── admin/                             # Device Admin, Biometric guard, local voice command parser
├── agent/                             # Thinking Brain router, Vision Agent, Safety Guard, Multitask queue
├── connectors/                        # 9 Google Workspace connectors, 6 Manual Apps, MCP HTTP/SSE client
├── firebase/                          # Firebase init, App Check, Google Auth, Firestore cloud sync
├── hub/                               # PC VYOM Hub client, pending queue, local command executor
├── live/                              # Live voice, AR camera HUD, interpreter, bubbles, foreground services
├── macro/                             # Voice macros, node matcher, media auto-play router
├── system/                            # Widgets, Quick Tile, NFC, webhooks, routines, focus guard, study buddy
├── ui/
│   ├── a2ui/                          # Safe A2UI parser & dynamic Compose HUD cards
│   ├── components/                    # Voice orb, waveform, telemetry, multitask strip, transcript
│   ├── screens/                       # Home, Connectors, Settings branches, Voice Studio, Console, Hubs
│   └── theme/                         # Material 3 colors, typography, and orb theme palettes
└── voice/                             # VoiceEngineViewModel, Gemini repo/REST, TTS, memory, style presets
```

---

## Setup & Configuration

1. **Firebase & Google Auth**
   - Ensure `app/google-services.json` is configured for your Firebase project with **Google Sign-In**, **Cloud Firestore**, **App Check**, and **Firebase AI Logic** enabled.
   - Deploy `firestore.rules` to match the strict user-scoped rules for notes, console branches, and settings.
2. **Secrets & Environment (`.env.example`)**
   - Firebase AI Logic works **without** hardcoding a Gemini API key.
   - Optional user-supplied Gemini API keys, `VYOM_SECRET`, and MCP tokens are entered directly inside the app's Settings / Connectors screens and encrypted on-device.
   - For **Spotify OAuth PKCE**, create a Spotify Developer app with redirect URI `vyom://spotify-callback` and enter its public **Client ID** in **Connectors → Spotify**.
   - If integrating additional third-party keys at build time, configure them via the Secrets panel / `.env` (managed by the Secrets Gradle Plugin — do **not** put secrets in `local.properties`).
3. **Android Permissions Used**
   - **Normal:** `INTERNET`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `WAKE_LOCK`, `NFC`, `SET_ALARM`, `USE_BIOMETRIC`, `REQUEST_PASSWORD_COMPLEXITY`, `FOREGROUND_SERVICE*`, `POST_PROMOTED_NOTIFICATIONS`
   - **Runtime / Special (requested only when needed):** `RECORD_AUDIO`, `CAMERA`, `POST_NOTIFICATIONS`, `BLUETOOTH_CONNECT`, `READ_CONTACTS`, `CALL_PHONE`, `SYSTEM_ALERT_WINDOW`, Notification Listener, Accessibility Service, Device Admin

---

## Build & Test Instructions

```bash
# 1. Compile debug APK
./gradlew :app:assembleDebug

# 2. Run all local JVM and Robolectric unit tests
./gradlew :app:testDebugUnitTest
```

*(All Robolectric tests are configured with `@Config(sdk = [36])` for compatibility with Robolectric 4.16.1).*

---

## License

This project is licensed under the [MIT License](LICENSE).
