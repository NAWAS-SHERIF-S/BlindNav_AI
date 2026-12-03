# Google Maps Platform Setup, Credential Protection & Compliance Guide

BlindNav AI uses **Google Maps SDK for Android**, **Google Places SDK for Android**, **FusedLocationProviderClient**, and **Google Routes API** (through a minimal server-side proxy) for embedded maps, destination search, Place ID resolution, and **compliant walking route preview**.

No API keys are committed to Git. If credentials are absent, BlindNav AI clearly reports the configuration blocker instead of showing fake maps or synthetic routes.

---

## 1. Compliance & Academic Prototype Boundaries

- **Route Planning & Preview Only (No Custom Turn-by-Turn Recreation):**
  - Under Google Maps Platform Terms of Service, applications must not use the Routes API + GPS updates to build real-time turn-by-turn navigation without the **Google Navigation SDK** (which requires separate partner/commercial eligibility verification).
  - BlindNav AI limits Google Maps/Routes usage to:
    1. Embedded native Google Map with live `FusedLocationProviderClient` location & accuracy circle.
    2. Places SDK destination autocomplete, Place ID lookup, and confirmation.
    3. Routes API (`travelMode: WALK`) walking polyline visualization, distance, estimated duration, and **static accessible route step preview**.
    4. Optional handoff to the official external Google Maps app if the user chooses live turn-by-turn navigation.
- **Pedestrian Route Warnings:**
  - BlindNav AI displays and speaks the required warning whenever a walking route is loaded: walking route data may lack accurate sidewalks, curb cuts, stairs, signals, or accessible pedestrian crossings. BlindNav AI never replaces a white cane, guide dog, or independent street verification.
- **Attribution & Privacy:**
  - Google Maps logo/watermark and Places SDK attributions remain unobscured.
  - Queries and route requests occur only when the user searches a destination or requests a route preview.

---

## 2. Google Cloud Project & API Setup

1. Open [Google Cloud Console](https://console.cloud.google.com/), select or create a project, and attach a billing account (Google Maps Platform provides a monthly free usage tier; no cloud deployment is created automatically by BlindNav AI).
2. Enable **only** the required APIs under **APIs & Services -> Library**:
   - **Maps SDK for Android**
   - **Places API (New)**
   - **Routes API**
   - *(Do not enable Navigation SDK unless licensing/eligibility has been explicitly approved.)*

---

## 3. Create & Restrict Two Separate API Keys

### Key A — Android SDK Key (`MAPS_API_KEY`)
Used only on-device by the Maps SDK for Android and Places SDK for Android.
1. Create an API key -> **Edit API key**.
2. Under **Application restrictions**, select **Android apps** and add:
   - Package name: `com.blindnavai.app`
   - Debug / Release SHA-1 signing fingerprint (`.\gradlew.bat signingReport` or `keytool -list -v`).
3. Under **API restrictions**, select **Restrict key** and allow **only**:
   - **Maps SDK for Android**
   - **Places API (New)**

### Key B — Server-Side Routes API Key (`GOOGLE_ROUTES_API_KEY`)
Used strictly by the server-side proxy (`routes-proxy/`) — **never placed inside the APK**.
1. Create a second API key -> **Edit API key**.
2. Under **API restrictions**, select **Restrict key** and allow **only**:
   - **Routes API**
3. Under **Application restrictions**:
   - For local emulator development: keep this key strictly in `routes-proxy/.env` (gitignored).
   - When deploying to your own HTTPS server/cloud function later, restrict by server IP address.

---

## 4. Configure Local Properties & Minimal Routes Proxy

### Step 1: Add local Android config (gitignored)
Open `local.properties` at the repository root (preserve your existing `sdk.dir=...` line) and append:

```properties
MAPS_API_KEY=your_android_restricted_key
ROUTES_PROXY_URL=http://10.0.2.2:8787
```

*(Note: `10.0.2.2` reaches `127.0.0.1` on the host machine from the Android Emulator, permitted strictly for local loopback development in `network_security_config.xml`. Use `https://...` in production.)*

### Step 2: Run the minimal Routes API proxy locally
```bash
copy routes-proxy\.env.example routes-proxy\.env
# Edit routes-proxy\.env and set GOOGLE_ROUTES_API_KEY=your_routes_restricted_key
node routes-proxy/server.mjs
```
Health check: open `http://127.0.0.1:8787/health` -> `{"ok":true,"routesKeyConfigured":true}`.

### Step 3: Rebuild & Test with Simulated GPS on Android Emulator
```powershell
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
# Simulate GPS coordinates (longitude latitude), e.g.:
adb emu geo fix 77.0082 10.6588
```
Or use **Emulator Extended Controls (`...`) -> Location** to set coordinates and playback routes.
