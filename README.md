# Haryanvi Fraud Risk Analyzer & Real-Time Android Call Protection

A full-stack fraud detection platform that captures Haryanvi/Hindi speech, transcribes and translates it to English via Bhashini or Google Gemini, and analyzes the conversation for fraud, OTP/UPI scams, impersonation, and social engineering indicators.

This repository preserves the existing **React + FastAPI** web analyzer and extends it with:
1. **Live Call Monitoring FastAPI Endpoints** (`/api/live/...`) with in-memory session isolation, stale/out-of-order snapshot rejection, cumulative transcript replacement, duplicate warning suppression, Bearer token authentication, rate limiting, and a dedicated real-time prompt (`backend/prompts/live_fraud_prompt.txt`).
2. **Native Android Companion App** (`android-app/`) built with Kotlin, Jetpack Compose, Storage Access Framework (SAF), `CallScreeningService` / `TelephonyCallback`, a Foreground Service, and Material 3 notifications that works alongside the device's built-in phone dialer and automatic call recording feature.

> **Important Advisory:** This tool provides preliminary content-based risk assessment only. It does not determine truth, deception, or fraud with certainty, and never automatically disconnects calls. When live AI analysis is unavailable or audio cannot be decoded mid-call, the app reports `"Analysis unavailable"` or the format limitation instead of fabricating results.

---

## Architecture Overview

```text
┌─────────────────────────────────────────────────────────────────────────┐
│  Android App (android-app/) — Kotlin + Jetpack Compose                 │
│  - Onboarding + SAF Recording Folder Picker (DocumentFile/ContentResolver)
│  - Recording Access Feasibility Diagnostic Screen                       │
│  - Call Lifecycle Observer (TelephonyCallback / CallScreeningService)   │
│  - LiveMonitoringForegroundService (2s discovery, 5/10/15s snapshots)   │
│  - Risk Notifications (MEDIUM caution, HIGH warning + vibration)        │
└───────────────────────────┬─────────────────────────────────────────────┘
                            │ Multipart HTTPS / LAN REST (/api/live/*)
┌───────────────────────────▼─────────────────────────────────────────────┐
│  FastAPI Backend (backend/)                                             │
│  - Preserved Web Endpoints: /api/health, /api/config/status,            │
│    /api/audio/translate, /api/analyze, /api/process                     │
│  - Live Endpoints: /api/live/session/{start,analyze,status,end},        │
│    /api/live/diagnostic/check                                           │
│  - SessionManager (TTL cleanup, out-of-order rejection, dedup)          │
│  - BhashiniService + LLMService (live_fraud_prompt.txt, no demo fakeout)│
└───────────────────────────┬─────────────────────────────────────────────┘
                            │
        ┌───────────────────┴───────────────────┐
        ▼                                       ▼
┌───────────────────────┐             ┌──────────────────────┐
│ Bhashini ASR+Translate│             │ Google Gemini API    │
└───────────────────────┘             └──────────────────────┘

┌─────────────────────────────────────────────────────────────────────────┐
│  Web Frontend (frontend/) — React + Vite + TypeScript + Tailwind        │
│  - Preserved unchanged for recorded/uploaded audio analysis             │
└─────────────────────────────────────────────────────────────────────────┘
```

---

## Repository Structure

```text
fd_app/
├── backend/
│   ├── app/
│   │   ├── api/
│   │   │   ├── routes.py                 # Existing web endpoints (preserved)
│   │   │   └── live_routes.py            # Live session & diagnostic endpoints
│   │   ├── core/
│   │   │   └── config.py                 # Settings, audio formats, live limits & auth
│   │   ├── models/
│   │   │   └── schemas.py                # Existing + Live Pydantic v2 schemas
│   │   ├── services/
│   │   │   ├── bhashini_service.py       # Bhashini + Gemini audio translation
│   │   │   ├── llm_service.py            # Gemini / OpenAI / Demo LLM providers
│   │   │   ├── session_manager.py        # In-memory live call session isolation
│   │   │   └── live_analysis_service.py  # Snapshot validation & live pipeline
│   │   └── main.py
│   ├── prompts/
│   │   ├── fraud_analysis_prompt.txt     # Offline web analysis prompt
│   │   └── live_fraud_prompt.txt         # Real-time cumulative call prompt
│   ├── tests/
│   │   ├── conftest.py
│   │   ├── test_analyze.py
│   │   ├── test_health.py
│   │   ├── test_process.py
│   │   ├── test_translate.py
│   │   └── test_live_monitoring.py       # Live monitoring, security & scenario tests
│   └── requirements.txt
├── frontend/                             # React web app (unchanged)
├── android-app/                          # Native Kotlin + Jetpack Compose Android app
│   ├── build.gradle.kts
│   ├── settings.gradle.kts
│   └── app/
│       ├── build.gradle.kts
│       └── src/
│           ├── main/
│           │   ├── AndroidManifest.xml
│           │   └── java/com/haryanvifraud/guard/
│           │       ├── MainActivity.kt
│           │       ├── FraudGuardApp.kt
│           │       ├── models/LiveModels.kt
│           │       ├── network/{FraudApiService,ApiClientFactory}.kt
│           │       ├── notifications/FraudNotificationManager.kt
│           │       ├── recording/{AudioFormatInspector,RecordingMonitor,SnapshotExtractor}.kt
│           │       ├── repository/{PreferencesRepository,LiveMonitoringRepository}.kt
│           │       ├── services/{CallStateMonitor,CallMonitorScreeningService,LiveMonitoringForegroundService}.kt
│           │       ├── viewmodel/MainViewModel.kt
│           │       └── ui/screens/{Onboarding,Diagnostic,HomeDashboard,IncomingCall,LiveCallAnalysis,PostCallReport,Settings}Screen.kt
│           └── test/java/com/haryanvifraud/guard/
│               ├── AudioFormatInspectorTest.kt
│               ├── RecordingCandidateMatcherTest.kt
│               └── WarningDeduplicatorTest.kt
├── .env.example
├── .gitignore
└── README.md
```

---

## Backend Setup Instructions

1. **Create `.env` from `.env.example`** (never commit `.env` to git):
   ```powershell
   Copy-Item .env.example .env
   ```
2. **Configure `.env` for live AI analysis**:
   - Set `APP_MODE=production`
   - Set `LLM_PROVIDER=gemini`
   - Set `GEMINI_API_KEY=<your_rotated_gemini_api_key>`
   - Set `LLM_MODEL=gemini-1.5-flash` (or `gemini-2.0-flash` / `gemini-1.5-pro`)
   - Optionally set `BHASHINI_API_KEY` and `BHASHINI_USER_ID` if approved.
   - Set `LIVE_API_TOKEN=<strong-random-secret>` to require Bearer token authentication on `/api/live/*`.
   - Keep `LIVE_ALLOW_DEV_TEST_MODE=false` in production (set `true` only locally when testing the synthetic growing-file mode).
3. **Install dependencies and run FastAPI**:
   ```powershell
   cd backend
   python -m venv venv
   .\venv\Scripts\Activate.ps1
   pip install -r requirements.txt
   uvicorn app.main:app --host 0.0.0.0 --port 8000
   ```
   Verify at `http://localhost:8000/api/health`.

4. **Run Backend Automated Tests**:
   ```powershell
   cd backend
   python -m pytest tests/ -v
   ```

---

## Web Frontend Setup (Existing App)

```powershell
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173`. All existing web endpoints (`/api/audio/translate`, `/api/analyze`, `/api/process`) continue working as before.

---

## Android Studio Setup & APK Build Instructions

> **Note:** Android SDK / Gradle were not installed in the authoring environment, so the Android project must be compiled and verified in Android Studio or a machine with Android SDK 35 installed.

1. **Install Prerequisites**:
   - **Android Studio** (Ladybug or newer) with **JDK 17**.
   - **Android SDK Platform 35** and **Android SDK Build-Tools 35.0.0**.
2. **Open Project**:
   - Open `android-app/` in Android Studio (`File -> Open -> fd_app/android-app`).
   - Allow Gradle sync to download dependencies and generate/verify the Gradle wrapper.
3. **Build Debug APK (CLI or Android Studio)**:
   - From Android Studio: `Build -> Build Bundle(s) / APK(s) -> Build APK(s)`.
   - Or via Gradle wrapper (once initialized in Android Studio):
     ```powershell
     cd android-app
     .\gradlew assembleDebug
     ```
   - Output APK: `android-app/app/build/outputs/apk/debug/app-debug.apk`.
4. **Run Android Unit Tests**:
   ```powershell
   cd android-app
   .\gradlew testDebugUnitTest
   ```

---

## Connecting the Android Device to a Local FastAPI Backend

Start FastAPI bound to all interfaces (`--host 0.0.0.0 --port 8000`), then choose one of:

1. **Same Wi-Fi / LAN (Physical Device)**:
   - Find your computer's local IPv4 address using `ipconfig` (e.g., `192.168.1.50`).
   - Allow TCP port `8000` in Windows Defender Firewall for Private Networks.
   - In the Android app Onboarding/Settings screen, set **Backend Server URL** to `http://192.168.1.50:8000` (cleartext HTTP is enabled in the **debug** build variant via `src/debug/res/xml/network_security_config.xml`; **release** builds enforce HTTPS).
2. **USB Cable via ADB Reverse (Physical Device)**:
   - Connect phone with USB Debugging enabled and run:
     ```powershell
     adb reverse tcp:8000 tcp:8000
     ```
   - Set **Backend Server URL** in the Android app to `http://127.0.0.1:8000`.
3. **Android Emulator**:
   - Set **Backend Server URL** to `http://10.0.2.2:8000`.

If `LIVE_API_TOKEN` is configured in `.env`, enter the exact same token in the Android app's **API Bearer Token** field.

---

## Physical Android Device Testing Instructions

1. **Install Debug APK** onto your Android phone (Android 8.0+ / API 26+).
2. **Complete Onboarding**:
   - Grant `READ_PHONE_STATE` and `POST_NOTIFICATIONS` (Android 13+).
   - Optionally assign the **Call Screening Role** (Android 10+) for incoming call screening hooks.
   - Tap **Select Recording Folder** and choose the directory where your built-in dialer saves call recordings (e.g., `Recordings/Call`, `MIUI/sound_recorder/call_rec`, `Music/Recordings/Call Recordings` — never hardcoded).
   - Enter your backend URL, confirm participant consent, and save.
3. **Run the Recording Access Feasibility Test FIRST**:
   - Place a short test call with your built-in call recorder enabled.
   - Open **Feasibility Test** (Diagnostic Screen) and tap **Run Feasibility Test**.
   - Verify all 6 checks: SAF access, file visibility, live byte growth, concurrent read + snapshot copy, `MediaExtractor` decodability, and backend Gemini pipeline acceptance.
4. **Test Synthetic Dev Mode (No Phone Call Needed)**:
   - Set `LIVE_ALLOW_DEV_TEST_MODE=true` in `.env` and restart backend.
   - On the Home Dashboard, tap **DEV TEST MODE: Run Synthetic Growing Audio** to verify snapshot extraction, risk progression (`UNKNOWN` -> `MEDIUM` -> `HIGH`), notifications, and post-call report end-to-end.
5. **Test Real Call Monitoring**:
   - Place or receive a consented call with automatic call recording enabled.
   - If Android restricts automatic background foreground-service start on your OS version, tap **Start Live Monitoring Manually** from the notification or Home Dashboard.

---

## Required Android Permissions & Purpose

| Permission / Mechanism | Purpose |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Communicate with the FastAPI backend over HTTPS / LAN. |
| `READ_PHONE_STATE` | Observe call lifecycle events (`RINGING`, `OFFHOOK`, `IDLE`) via `TelephonyCallback` / `PhoneStateListener`. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Keep periodic snapshot extraction and network analysis running reliably with a visible ongoing notification during calls. |
| `POST_NOTIFICATIONS` (Android 13+) | Show the persistent monitoring status indicator and MEDIUM/HIGH fraud warning alerts. |
| `VIBRATE` | Provide tactile vibration alert on HIGH-risk fraud detection when enabled. |
| `BIND_SCREENING_SERVICE` (`CallScreeningService`, API 29+) | Optional call screening integration to detect incoming/outgoing call initiation without replacing the default phone dialer. |
| `SYSTEM_ALERT_WINDOW` (`Display over other apps`) | Render the Truecaller-like horizontal live fraud protection overlay above the native Android call screen. |
| Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) | User-granted persistent read-only URI access to the specific call recording folder without broad storage permissions. |

---

## Truecaller-Like Horizontal Floating Overlay

- **Service & UI**: Implemented via [`CallOverlayService`](file:///c:/Users/aadit/OneDrive/Desktop/GEN%20AI/fd_app/android-app/app/src/main/java/com/haryanvifraud/guard/services/CallOverlayService.kt), [`CallSessionManager`](file:///c:/Users/aadit/OneDrive/Desktop/GEN%20AI/fd_app/android-app/app/src/main/java/com/haryanvifraud/guard/services/CallSessionManager.kt), [`HorizontalCallOverlay`](file:///c:/Users/aadit/OneDrive/Desktop/GEN%20AI/fd_app/android-app/app/src/main/java/com/haryanvifraud/guard/ui/overlay/HorizontalCallOverlay.kt), and [`FraudVoiceAlertManager`](file:///c:/Users/aadit/OneDrive/Desktop/GEN%20AI/fd_app/android-app/app/src/main/java/com/haryanvifraud/guard/tts/FraudVoiceAlertManager.kt).
- **Single Source of Truth**: Both the overlay and main app UI observe [`LiveMonitoringRepository`](file:///c:/Users/aadit/OneDrive/Desktop/GEN%20AI/fd_app/android-app/app/src/main/java/com/haryanvifraud/guard/repository/LiveMonitoringRepository.kt) driven by [`LiveMonitoringForegroundService`](file:///c:/Users/aadit/OneDrive/Desktop/GEN%20AI/fd_app/android-app/app/src/main/java/com/haryanvifraud/guard/services/LiveMonitoringForegroundService.kt) (no duplicate polling or duplicate backend requests).
- **Xiaomi / Redmi / Realme Permission Setup**:
  1. Grant **Display over other apps** (`SYSTEM_ALERT_WINDOW`) from Settings → Overlay Permission.
  2. On MIUI/HyperOS/ColorOS, open **App info → Other permissions** and enable **Display pop-up windows while running in the background** + **Autostart**, and set **Battery saver** to **No restrictions** so incoming calls trigger the overlay reliably when the app is minimized.
  3. Note: If the user force-stops the app from Android System Settings, Android stops delivering broadcasts/callbacks until the app is reopened.

### Physical-Device Testing Checklist (Overlay & Live Calls)
Verify the following 22 scenarios on a physical handset:
1. Incoming call → tap **Start Protection** while ringing → waits until answered → starts monitoring.
2. Incoming call → tap **Not Now** → overlay dismissed for that call without re-prompting.
3. Outgoing call → consent prompt shown when active (or starts automatically if *"Ask before protecting each call"* is disabled).
4. Declined and missed incoming calls → overlay removed immediately.
5. Normal low-risk conversation (`LOW RISK` shown only after first analysis completes).
6. Simulated OTP fraud, 7. Simulated bank impersonation, 8. Medium-risk warning (orange theme), 9. High-risk alert (red theme + vibration + high-priority notification + optional TTS).
10. Vertical dragging & persisted position, 11. Expand/collapse to 48–56dp status bar, 12. Automatic expansion on new critical high-risk fraud.
13. Main app minimized / switched to dialer, 14. Recording unavailable guidance, 15. Backend offline / 404 (`Protection Unavailable` + Retry), 16. Network disconnected, 17. Overlay permission denied fallback, 18. Consent withdrawn & session data deleted, 19. Call ended mid-API request, 20. Multiple consecutive calls, 21. Screen locked/unlocked (`VISIBILITY_PRIVATE` lock-screen protection), 22. OEM behavior across Android versions (especially Xiaomi/Redmi/Realme).

---

## Known Device-Specific & Format Limitations

- **Unfinalized M4A / MP4 / 3GP Recordings**: Many stock dialers write M4A/MP4 files whose `moov` metadata atom is only flushed after the call ends. Mid-call snapshots lacking `moov`/`moof` cannot be decoded independently by `MediaExtractor` or Gemini. The Diagnostic Screen and Live Monitor detect and report this clearly and fall back to **post-call final analysis** once the call disconnects and the file is finalized. Formats such as WAV, AMR, MP3, OGG, AAC, and fragmented MP4/WebM support live incremental decoding much better.
- **OEM Recording Paths & Delayed File Creation**: Manufacturers (Samsung, Xiaomi/MIUI, OnePlus/ColorOS, Vivo, Pixel) store call recordings in different folders or create/rename files several seconds after the call connects. SAF folder selection handles any user-chosen folder and nested subdirectories up to depth 4.
- **Android 12+ Foreground Service Restrictions**: Launching a foreground service from the background when `CALL_STATE_OFFHOOK` fires may be restricted on newer Android versions unless the app holds an eligible role/exemption or the user launches monitoring manually. A **Start Live Monitoring Manually** button is always provided.
- **No Built-in Audio Capture Bypass**: This app never uses root, accessibility hacks, or hidden APIs to record calls directly; it relies strictly on the device's built-in call recorder and user-authorized SAF access.
- **Actual Warning Latency**: Warning latency equals snapshot interval (5–15s) + snapshot copy/validation + network upload + Gemini/Bhashini processing latency.
