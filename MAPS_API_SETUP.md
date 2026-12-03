# BlindNav AI — Google Maps Platform API Setup & Security Guide

BlindNav AI integrates **Google Maps SDK for Android**, **Google Places SDK for Android**, **FusedLocationProviderClient**, and **Google Routes API v2** (through a minimal server-side proxy) for compliant **embedded maps and accessible walking route previews**.

Zero API keys are committed to Git. When credentials are missing, BlindNav AI surfaces a clear setup blocker instead of rendering synthetic maps or fake routes.

---

## 1. Compliance & Academic Prototype Scope

- **Route Planning & Preview Only:** Per Google Maps Platform Terms of Service, BlindNav AI does **not** use the Routes API + live GPS updates to replicate turn-by-turn navigation without a licensed **Google Navigation SDK** agreement.
  - Active provider: `GoogleRoutePreviewProvider` (`supportsTurnByTurnGuidance = false`, `supportsRerouting = false`, `supportsArrivalDetection = false`).
  - Pluggable interface: `RouteProvider` allows integrating a legally permitted live turn-by-turn backend (such as MapLibre + OpenStreetMap routing) separately without mixing provider data or violating attribution rules.
- **Pedestrian Route Warnings:** Walking route previews always display and announce that route data may omit sidewalks, curb cuts, stairs, signals, or accessible crossings. BlindNav AI never replaces a white cane, guide dog, or mobility training.
- **Attribution & Privacy:** Bottom Google Maps watermarks and `"Powered by Google"` attribution stay unobscured. Network calls happen only when the user searches or requests a route preview.

---

## 2. Google Cloud Console Setup

1. Open [Google Cloud Console](https://console.cloud.google.com/), create or select a project, and attach a billing account (standard monthly free-tier credits apply; no paid cloud deployment is provisioned by this repository).
2. Enable **only** these APIs under **APIs & Services -> Library**:
   - **Maps SDK for Android**
   - **Places API (New)**
   - **Routes API**
   *(Do not enable Navigation SDK unless licensing eligibility is approved.)*

---

## 3. Separate & Restrict API Credentials

### Key A — Android SDK Key (`MAPS_API_KEY`)
1. Create an API key -> **Edit API key**.
2. **Application restrictions -> Android apps**:
   - Package name: `com.blindnavai.app`
   - SHA-1 signing certificate fingerprint (`.\gradlew.bat signingReport` or `keytool -list -v -keystore ...`)
3. **API restrictions -> Restrict key**: allow **only** **Maps SDK for Android** and **Places API (New)**.

### Key B — Server-Side Routes API Key (`GOOGLE_ROUTES_API_KEY`)
1. Create a second API key strictly for the server-side proxy (`routes-proxy/server.mjs`) — **never embed this key inside the APK**.
2. **API restrictions -> Restrict key**: allow **only** **Routes API**.
3. Keep it inside `routes-proxy/.env` (gitignored) locally, or restrict by server IP when self-hosted over HTTPS.

---

## 4. Configure `local.properties` and Run the Minimal Proxy

1. Edit `local.properties` (already in `.gitignore`; keep existing `sdk.dir=...`):

```properties
MAPS_API_KEY=your_android_restricted_key
ROUTES_PROXY_URL=http://10.0.2.2:8787
```

*(Optionally set `PLACES_API_KEY=...` if splitting Places from Maps. `http://10.0.2.2:8787` routes Android Emulator traffic to `127.0.0.1:8787` per `network_security_config.xml`; use `https://` for real device deployments.)*

2. Configure and start the zero-dependency proxy:

```powershell
copy routes-proxy\.env.example routes-proxy\.env
# Set GOOGLE_ROUTES_API_KEY=your_routes_restricted_key inside routes-proxy/.env
node routes-proxy/server.mjs
```

3. Verify proxy health at `http://127.0.0.1:8787/health`, then rebuild and test with simulated GPS:

```powershell
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb emu geo fix 77.0082 10.6588
```
