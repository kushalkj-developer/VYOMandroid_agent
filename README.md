# VYOM — Zero Input Operator & Futuristic Android Launcher

**VYOM** is an Android voice-first AI assistant, autonomous device operator, futuristic system Home launcher, and passive 3D Orb live wallpaper built with **Kotlin**, **Jetpack Compose (Material 3)**, **Firebase AI Logic**, **Cloud Firestore**, **Google Workspace OAuth**, **Model Context Protocol (MCP)**, and **MediaPipe Tasks Vision**.

- **Developer:** **Kushal** — JEE aspirant & part-time developer
- **Application ID:** `com.aistudio.jarvisvoice.kjrvsx` (`namespace: com.example`)
- **Minimum SDK:** API 24 (Android 7.0 Nougat) — supports Android 8.0+ through Android 16 Preview
- **Target / Compile SDK:** API 37

---

## Core Pillars

### 1. Futuristic VYOM Launcher (`VyomLauncherActivity`)
VYOM registers as a full Android Home Screen (`ACTION_MAIN` + `CATEGORY_HOME` + `RoleManager.ROLE_HOME`) alongside its standalone assistant experience:
- **6 Switchable Home Screen Concepts:**
  - **Orbital Gravity Deck** — centered living 3D VYOM Orb surrounded by pinned orbital satellites & dock
  - **Neural Blade HUD** — ergonomic thumb-side spine dock (supports left-handed mirror mode)
  - **Chrono Horizon Stream** — ambient clock & live contextual workflow stream
  - **Zenith Monolith** — clean typographic glass app list
  - **Tesseract Spatial Vault** — spatial widget + category dashboard with `AppWidgetHost` support
  - **Classic Grid** — familiar multi-column app grid
- **5 Switchable App Drawer Modes:** `Command Deck`, `Radial Thumb Wheel`, `Typographic Glass`, `Swipe-Up Grid`, and `Alpha Categories`, with magnetic A–Z scrub rail, fuzzy search, custom folders, icon renaming, ADW/Nova icon pack support, notification badges, and Study Guard focus dimming.
- **Launcher Wallpapers (Orb Default + Gallery Picker):**
  - Uses the **passive 3D VYOM Orb** (`DefaultOrbWallpaperBackdrop`) as the default launcher wallpaper with smooth gyroscope parallax and zero touch interference.
  - Supports picking any **Gallery photo** via zero-permission Android Photo Picker (`PickVisualMedia`), persisted locally inside app storage with real-time dimming and blur sliders, plus 1-tap reset back to the Orb.
- **Quantum Portal & Gesture Shortcuts:** Radial launch transitions, configurable swipe/double-tap gestures, and Gravity Intent Aura long-press quick actions.

### 2. Passive 3D VYOM Orb Live Wallpaper (`VyomOrbWallpaperService`)
- Applies the signature **3D wireframe VYOM Orb** as an Android system Live Wallpaper for both **Home Screen and Lock Screen**.
- **Pure Passive Wallpaper:** Zero touch distraction (`touchReactive = false` by default), smooth `DisplayManager`-remapped gyroscope depth, and battery-aware adaptive frame pacing.
- **Assistant-Aware Choreography:** Adapts core pulse, orbital ring speeds, constellation filaments, and circadian glow across `IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, and `LOCKDOWN`.

### 3. Hide Lock, System App Lock & Encrypted File Vault (`VyomSecurityVault`)
- **Hide Lock:** Protects hidden apps and private files behind a salted SHA-256 custom PIN and/or Android Biometric authentication (`BiometricCommandGuard`) with configurable re-lock timeout.
- **App Lock (`VyomAppLockActivity`):** System-wide app protection enforced on launcher launches and via VYOM's Accessibility Service.
- **Private Encrypted File Vault (`EncryptedFileVault`):** Encrypts photos, videos, audio, and documents inside app-private storage (`AES-GCM`).
- **Discreet Access:** Open the Hidden Vault via a custom secret search phrase in the app drawer or a pinch-in gesture on the home screen.

### 4. Voice Engine, 5-Project Gemini Core & Live Mode
- **Audio-Reactive HUD & 7 Orb Themes:** Amber MK2, Cyan Arc, Emerald Stealth, Crimson Lockdown, Cyberpunk, Deep Space, and Studio Slate.
- **5-Project Gemini API Architecture (`vyomcore`) + Firebase AI Logic:**
  - Dedicated configurable project slots: `API-1 Router`, `API-2 Device`, `API-3 Research`, `API-4 Chat`, `API-5 Agent` (`VyomProjectSlotModelResolver` targets `gemini-3.5-flash-lite` for fast routing/device/chat and fetched Flash models for research/agent, with `gemini-2.5-flash` fallback).
  - Supports **Firebase AI Logic (`Firebase.ai` + App Check)** for keyless calls as well as encrypted user-supplied Gemini API keys.
  - **Neural TTS & On-Device Fallback:** 30 Gemini neural voices (`gemini-2.5-flash-preview-tts` fallback), 15 style presets, Night Auto-Whisper mode, and offline Android TTS fallback.
- **Live Multimodal Mode (`live`):** Continuous voice interaction, camera frame analysis (`ArCameraVisionEngine`), foreground screen sharing (`ScreenShareForegroundService`), live interpreter, floating bubble/overlay orb (`LowerScreenOrbOverlay`), and YouTube/file discussion.

### 5. Universal Vision Agent, Connectors & PC Handoff
- **Autonomous Screen Operator (`agent`):** Closed-loop **Observe → Plan → Act → Verify** screen automation with `ASK_USER` clarification, app macros, and strict sensitive-package blocks (UPI, banking, authenticators, Android Settings).
- **9 Google Workspace + 6 App Connectors + Custom MCP (`connectors`):** Gmail, Calendar, Drive, Docs, Sheets, Slides, Forms, Chat, Contacts; Spotify (OAuth PKCE), WhatsApp, Todoist, GitHub, Notion, Slack; plus dynamic JSON-RPC 2.0 MCP servers.
- **Cloud PC VYOM Hub & Local LAN Relay (`hub`):** WebSocket companion sync (`PC_CONTROL`) and token-protected Wi-Fi LAN desktop handoff for heavy local LLM offloading.
- **MediaPipe Air Hand Mouse & Motion Triggers (`accessibility`):** Front-camera touchless pointer navigation with 15s idle privacy auto-off, plus flip-to-standby, double-shake wake, and Desk Dock mode.

---

## Security & Privacy Highlights

- **Hardware-Backed KeyStore Encryption:** API keys, connector OAuth tokens, and MCP Bearer tokens are encrypted on-device with Android KeyStore `AES-256-GCM`.
- **Backup & Extraction Exclusions:** `backup_rules.xml` and `data_extraction_rules.xml` exclude sensitive credential stores from cloud backup and device transfer.
- **Device Admin & Crimson Lockdown (`JarvisDeviceAdminManager`):** Optional Device Admin support for voice/gesture screen locking (`"Lock my phone"`) and failed-unlock intrusion alerts.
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
| **Android 14 – 16 Preview** | API 34 – 37 | Credential Manager Google Sign-In, Predictive Back, targeted at API 37 |

---

## Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Language & Build** | Kotlin `2.4.21`, AGP `9.1.1`, Gradle Kotlin DSL, KSP `2.3.14` |
| **UI** | Jetpack Compose BOM `2026.06.01`, Material Design 3 |
| **Async & Serialization** | Kotlin Coroutines `1.10.2`, Flow/StateFlow, `kotlinx-serialization-json` `1.8.1` |
| **Firebase & Auth** | Firebase BOM `35.1.0` (`firebase-ai`, `firebase-firestore`, `firebase-auth`, App Check), Credential Manager `1.5.0`, Google Identity (`googleid`) |
| **Vision & Sensors** | CameraX `1.5.0`, MediaPipe Tasks Vision `1.4.0` |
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
├── connectors/           # 9 Google Workspace connectors, 6 app connectors, MCP HTTP/SSE client
├── firebase/             # Firebase init, App Check, Google Sign-In, Firestore cloud sync
├── hub/                  # PC VYOM Hub WebSocket client, command registry, desktop relay
├── launcher/             # Home role launcher, 6 HUD concepts, 5 drawer modes, App/Hide/File Vault
├── live/                 # Live voice/camera/screen share services, interpreter, floating orb overlay
├── macro/                # App macros, accessibility node matching, media auto-play routing
├── system/               # Widgets, Quick Settings tile, NFC, Focus/Study Guard, notifications, routines
├── ui/                   # Voice HUD screens, Settings sub-branches, A2UI cards, theme palettes
├── voice/                # VoiceEngineViewModel, Gemini REST & TTS, slot resolver, memory & styles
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
