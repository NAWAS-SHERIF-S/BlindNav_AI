# BlindNav AI – Version 2 (V2) Audit & Upgrade Plan

**Application ID:** `com.blindnavai.app`  
**V1 Baseline Checkpoint:** Git tag `v1-baseline` on branch `v1` (commit `e93ebb4`)  
**Baseline Build Verified:** `.\gradlew.bat assembleDebug testDebugUnitTest --offline --console=plain` (`BUILD SUCCESSFUL in 16s`, `43/43` unit tests passed across `18` suites, `0` skipped, `0` failures)  
**ADB Device / Runtime Status During Audit:** `adb devices -l` reported `0` attached devices/emulators at audit time (runtime `logcat` trace **NOT TESTED** in this session).

---

## 1. Complete Codebase Audit (V1 Baseline)

### 1.1 Feature Status Matrix

| Module / Capability | Status in V1 | Verified Source Files | Gaps Identified for V2 |
| --- | --- | --- | --- |
| Accessible Home & Navigation Shell | **Working** | `HomeScreen.kt`, `BlindNavRoutes.kt`, `BlindNavNavHost.kt` | Home lists 10 separate stacked actions/buttons in one scroll; secondary screens omit the persistent `VoiceControlBar`. |
| Push-to-Talk Voice Commands | **Partially Working** | `SpeechRecognitionManager.kt`, `VoiceCommandProcessor.kt`, `MainViewModel.kt`, `VoiceCommandScreen.kt` | Covers ~20 high-level commands (`StartNavigation`, `ScanText`, `OpenSettings`, etc.) but cannot operate Emergency sub-actions (dial primary, dial 112, share location, confirm/cancel), History search/replay, Settings adjustments (speed/pitch/high-contrast), Offline Readiness/Privacy navigation, or contextual back navigation. |
| Text-to-Speech Playback | **Working** | `TextToSpeechManager.kt`, `TextChunker.kt`, `ChunkedReadingController` | Clean priority queue, chunked pause/resume/repeat, installed offline voice detection, rate/pitch/locale persistence, and `activeUtteranceId` race guard; lacks voice commands for live rate/pitch adjustment during reading. |
| CameraX & Live Object Detection | **Working** | `SharedCameraManager.kt`, `CameraSessionCoordinator.kt`, `CameraPreviewContainer.kt`, `EfficientDetObstacleDetector.kt`, `NavigationEngine.kt`, `SpatialHazardAssessor.kt`, `OverlayCoordinateMapper.kt` | Real bundled `efficientdet_lite0.tflite` (CPU default + GPU fallback), `85 ms` frame throttle, pre-bitmap `isBusy()` skip, `640px` nav cap, temporal smoothing & cooldowns work cleanly; Navigation screen lacks voice command to cycle mute/threshold presets hands-free. Preserve `efficientdet_lite0.tflite` and native ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`). |
| OCR & Reading Assistant | **Working** | `MlKitTextRecognizer.kt`, `ReadingOrderReconstructor.kt`, `FrameQualityAnalyzer.kt`, `ReadingAssistScreen.kt`, `ReadingAssistViewModel.kt`, `ImageUtils.kt` | Offline Latin-script OCR + gallery EXIF decoding + chunked reading work; `ReadingAssistScreen` uses hardcoded `20.sp` on extracted text instead of scaled `MaterialTheme.typography`, and saving to history / clearing / gallery import lack voice triggers. |
| GPS, Compass & Destination Navigation | **Partially Working** | `LocationCompassManager.kt`, `DestinationQueryResolver.kt`, `GeoNavigationMath.kt`, `ExternalNavigationHelper.kt`, `PlacesCompassScreen.kt`, `PlacesCompassViewModel.kt` | Offline compass + saved GPS waypoint distance/bearing work cleanly offline; however, **there is no in-app map**, no live geocoded destination search/autocomplete, no polyline route preview, and no step-by-step spoken turn guidance—all street routing exits to external Google Maps/browser and pauses camera obstacle detection. |
| Local Persistence (Room + DataStore) | **Working** | `BlindNavDatabase.kt` (v3), `BlindNavEntities.kt`, `BlindNavDaos.kt`, `BlindNavRepository.kt`, `UserPreferences.kt`, `UserPreferencesRepository.kt` | Room entities (`ReadingHistory`, `SavedWaypoint`/`SavedDestination`, `ObstacleLog`, `EmergencyContact`) and 9+ DataStore settings persist and restore cleanly. V2 route caching/favorite destination metadata can reuse Room schema cleanly (`v3 -> v4`). |
| Emergency Assistance | **Working** | `EmergencyAssistanceHelper.kt`, `EmergencyAssistViewModel.kt`, `EmergencyAssistScreen.kt` | CRUD contacts, spoken confirmation dialogs, `4000 ms` `EmergencyRequestGuard`, `ACTION_DIAL`, `ACTION_SENDTO`, `ACTION_SEND` chooser work cleanly; lacks voice commands to initiate/confirm/cancel inside the screen. |
| Offline Readiness & Privacy Info | **Working** | `OfflineReadinessChecker.kt`, `OfflineReadinessScreen.kt`, `PrivacyScreen.kt`, `TempStorageCleaner.kt` | Verifies model SHA-256, ML Kit OCR probe, offline TTS voices, airplane-mode degradation, zero `INTERNET` permission in V1; needs privacy/offline status update once opt-in V2 map/routing network features are added. |

---

### 1.2 UI/UX & Accessibility Problems Found in Audit

1. **CRITICAL Accessibility Bug (`PlacesCompassScreen.kt:377`):** `OutlinedTextField` for destination search applies `.accessibleButtonSemantics("Destination search input")`, overriding the semantics `Role` to `Role.Button`. TalkBack announces the text input field as a button instead of an editable text field.
2. **Double-Swipe Switch Rows (`SettingsScreen.kt` & `EmergencyAssistScreen.kt`):** `SettingToggleRow` and `ContactEditorDialog` render text beside an independent `Switch` without `Modifier.toggleable(...)` + `semantics(mergeDescendants = true)`, forcing TalkBack users to swipe twice per toggle and hear an unlabeled switch.
3. **Unlabeled Sliders (`SettingsScreen.kt`):** Speech Rate, Speech Pitch, Obstacle Threshold, and Alert Cooldown `Slider` composables lack custom `contentDescription` / `stateDescription`, leaving TalkBack users with raw fractional `0.0–1.0` slider percentages instead of `"1.05x"` or `"2.5 seconds"`.
4. **Inconsistent Voice Operability Across Screens:** `VoiceControlBar` is present on `HomeScreen`, `NavigationAssistScreen`, `ReadingAssistScreen`, and `PlacesCompassScreen`, but **absent** on `EmergencyAssistScreen`, `HistoryScreen`, `SettingsScreen`, `OfflineReadinessScreen`, `PrivacyScreen`, and `HelpScreen`. Users cannot issue contextual voice commands inside those screens without navigating away.
5. **Visual Hierarchy & Dense Scroll Fatigue (`HomeScreen`, `PlacesCompassScreen`, `SettingsScreen`):**
   - `HomeScreen` stacks 10 navigation/action buttons in one vertical scroll with mixed heights (`50.dp`–`84.dp`) and no unified quick-status header (TTS speed, offline status, location status).
   - `PlacesCompassScreen` places 6 stacked blocks (disclosure, GPS/compass card, destination input card, guidance banner, save-GPS form, saved destinations list) in one long scroll.
   - `ReadingAssistScreen` hardcodes `fontSize = 20.sp` inside extracted text display rather than honoring `TextSizePreference` typography scaling proportionally.
6. **Navigation / Back Focus Feedback:** `BlindNavNavHost.navigateTo()` speaks `"Opened <screen>"`, whereas back navigation (`popBackStack`) and modal dismissals do not consistently restore accessible announcements/focus context.

---

### 1.3 Runtime & ABI Compatibility Notes Preserved for V2

- **Emulator ABI Compatibility:** `app/build.gradle.kts` preserves:
  ```kotlin
  abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86")
  ```
  aligned with `com.google.mediapipe:tasks-vision:0.10.14` (and keeps bundled `app/src/main/assets/models/efficientdet_lite0.tflite` and `mlkit:text-recognition:16.0.1` intact). Any new V2 dependencies (map SDK, HTTP/JSON helpers) **must not** introduce incompatible native `.so` slices that break `arm64-v8a`, `armeabi-v7a`, or `x86` packaging, and V2 testing should also verify installation/launch on the user's running target emulator/device.
- **No Unaudited Runtime Crashes Found in Static Audit:** All critical V1 fixes (pre-bitmap frame skip, main-thread CameraX unbind, `ON_STOP` GPS/compass stop, `activeUtteranceId` TTS guard, one-shot signal consumption) are already verified in `v1-baseline`. Live `logcat` runtime checks require connecting/booting a compatible Android emulator or physical device.

---

## 2. V2 Dependency Requirements

V2 preserves all existing libraries in `gradle/libs.versions.toml` and adds only lightweight, zero-API-key, ABI-safe dependencies:

| Dependency / Permission | Version / Artifact | Purpose in V2 | ABI / Secret Impact |
| --- | --- | --- | --- |
| OpenStreetMap Android Map View | `org.osmdroid:osmdroid-android:6.1.20` | Interactive & high-contrast in-app OpenStreetMap tile view, route polyline, user marker, and compass bearing overlay inside Compose `AndroidView`. | **Pure Java/Kotlin AAR** (0 native `.so` files; preserves `arm64-v8a`, `armeabi-v7a`, `x86`). **Zero API key / secret required.** |
| Built-in Android SDK Network & JSON + Geocoder | `java.net.HttpURLConnection`, `org.json.*`, `android.location.Geocoder` | Destination search (Nominatim OpenStreetMap API + Android `Geocoder` + local Room saved places fallback) and turn-by-turn walking route fetch (OSRM foot profile `/route/v1/foot`). *(Alternative: `com.squareup.okhttp3:okhttp:4.12.0` if connection pooling is desired; zero native `.so`.)* | **0 native `.so`**, 0 extra binary bloat. |
| Network Permission | `<uses-permission android:name="android.permission.INTERNET" />` | Required strictly on-demand for loading in-app map tiles, online destination geocoding, and walking route steps when online. | Zero analytics/telemetry; `PrivacyScreen` and `OfflineReadinessScreen` updated to disclose on-demand map/route network usage while offline ML, OCR, TTS, Emergency, and compass continue working in airplane mode. |

---

## 3. V2 Phased Implementation Plan

### Workstream A — Universal Voice Command Architecture (Objective 1)
1. **Shared Persistent Voice Bar & Accessibility Trigger:**
   - Integrate `VoiceControlBar` (or a compact shared `Scaffold(bottomBar = ...)` host inside `BlindNavNavHost` / per-screen Scaffolds) across **all** operational screens (`Home`, `Navigate`, `Read`, `Voice`, `Places`, `Emergency`, `History`, `Settings`, `OfflineReadiness`, `Privacy`, `Help`) excluding `Splash`/`Onboarding`.
   - Ensure `VoiceControlBar` displays recognizer state (`Idle`, `PreparingMic`, `Listening`, `Result`, `Error`) and keeps single-tap **Speak Command** (`>= 56.dp`) + **Quiet** reachable in consistent focus order everywhere.
2. **Full-Coverage Voice Command Grammar (`VoiceCommand` + `VoiceCommandProcessor`):**
   - **Global Navigation & App Status:** `NavigateBack` (`"go back"`, `"previous screen"`), `OpenOfflineReadiness` (`"check offline"`, `"offline status"`), `OpenPrivacy` (`"privacy"`, `"privacy policy"`).
   - **Navigation Assistant Controls:** `"mute alerts"` / `"unmute alerts"`, `"repeat last alert"`, `"toggle flashlight"`, `"stop navigation"`, `"start navigation"`.
   - **Reading Assistant & History Controls:** `"read aloud"`, `"pause reading"`, `"resume reading"`, `"stop speaking"`, `"repeat reading"`, `"save reading"`, `"open gallery"`, `"search history <query>"`, `"read latest history"`, `"clear reading"`.
   - **In-App Map & Walking Route Commands:** `"search <place>"`, `"navigate to <place>"`, `"start route"`, `"stop route"`, `"next turn"`, `"repeat instruction"`, `"where am i"`, `"save this place"`.
   - **Emergency Controls (Confirmation-Gated):** `"dial 112"`, `"call emergency contact"` / `"call primary contact"`, `"share location"`, `"speak distress alert"`, `"confirm"` / `"cancel"` voice responses inside active confirmation dialogs (with clear spoken prompt before executing `ACTION_DIAL` / `ACTION_SENDTO` / `ACTION_SEND`).
   - **Settings Controls:** `"speak faster"`, `"speak slower"`, `"high contrast on/off"`, `"large text"`, `"test voice"`.
3. **Contextual Screen Command Routing (`MainViewModel` + Event Bus):**
   - Route screen-specific `GlobalActionEvent` events with guaranteed one-shot consumption (preserving the V1 consumed-signal pattern) and immediate spoken feedback (`TextToSpeechManager`) on both success and unavailable/empty states.
4. **Unit Tests:** Expand `VoiceCommandProcessorTest` across all new commands, synonyms, and negative/unknown cases.

### Workstream B — Accessible UI/UX Redesign (Objective 2)
1. **Accessibility Defect Fixes First:**
   - Remove `Role.Button` from `OutlinedTextField` in `PlacesCompassScreen.kt` (keep standard editable semantics + clean `contentDescription` / label).
   - Upgrade toggle rows (`SettingsScreen`, `EmergencyAssistScreen`) to full-row `Modifier.toggleable` + `mergeDescendants = true` so TalkBack reads title, subtitle, and `"on/off"` state in a single swipe.
   - Add custom `stateDescription` and `accessibilityAction` metadata to all `Slider` controls in `SettingsScreen`.
   - Update `ReadingAssistScreen` recognized text display to scale dynamically from `MaterialTheme.typography.headlineSmall` / `bodyLarge` according to `TextSizePreference`.
2. **Design System & Screen Hierarchy Refresh:**
   - Standardize component tokens (`BlindNavCard`, `PrimaryHeroTile` `>= 96.dp`, `SecondaryGridTile` `>= 72.dp`, uniform `16.dp` spacing grid, crisp `2.dp` focus/selected borders) preserving the Warm White (`#FAF8F3`) / Charcoal Black (`#161616`) palette and red strictly for Emergency actions.
   - **Home Dashboard (`HomeScreen`):**
     - Compact live status header (TTS readiness, current connectivity, quick Offline Status badge).
     - Two oversized primary hero tiles (**Start Live Navigation**, **Scan & Read Text**).
     - Prominent single-tap **Emergency Assistance** action bar.
     - Clean 2x2 quick-access grid (**Map & Routes**, **Voice Commands**, **Reading History**, **Settings**) plus streamlined footer links (**Offline Status**, **Privacy**, **Help**).
     - Persistent docked **VoiceControlBar** in `bottomBar`.
   - **Operational Screens (`Navigate`, `Read`, `Places/Map`, `Emergency`, `History`, `Settings`):**
     - Group secondary diagnostics / saved lists into clear collapsible or tabbed sections so TalkBack focus reaches primary controls within 1–3 swipes instead of 15+ swipes.
     - Preserve consistent TopAppBar (`BlindNavTopBar`) with TalkBack heading semantics, clear empty states, accessible progress bars, and `liveRegion` feedback cards.

### Workstream C — In-App Map, Destination Search & Spoken Route Assistance (Objective 3)
1. **Domain Models & Caching (`location/` + `data/`):**
   - Add `PlaceSearchResult` (name, displayAddress, latitude, longitude, source: `SAVED_LOCAL` / `GEOCODER` / `NOMINATIM`), `WalkingRoute`, `RouteStep` (instructionText, maneuverType, distanceMeters, latitude, longitude), and `ActiveRouteState` (isActive, currentStepIndex, distanceToNextStepMeters, distanceRemainingMeters, isOffRoute, spokenPrompt).
   - Pure-Kotlin `WalkingRouteMath` & `WalkingGuidanceEngine` (unit-testable offline without network!):
     - Parses OSRM GeoJSON step geometries & maneuvers into accessible natural spoken instructions (`"Turn left onto Main Street in 25 meters"`, `"Walk straight for 80 meters"`, `"You have arrived at <destination>"`).
     - Advances active step cleanly when user GPS fix enters `<= 18 m` of step waypoint, emits approach cue at `<= 35 m`, and triggers off-route notice + reroute prompt if perpendicular distance to active leg exceeds `35 m`.
2. **Search & Routing Repository (`location/OnlineMapRouteService.kt`):**
   - Unified destination search combining:
     1) Local saved waypoints (`BlindNavRepository.observeSavedDestinations()`),
     2) Android `Geocoder` (API 33+ async listener + legacy sync fallback),
     3) OpenStreetMap Nominatim `/search?format=jsonv2&limit=5` over HTTPS (`HttpURLConnection`, explicit timeout `8s`, clean `User-Agent`, zero API key).
   - Walking route calculation via OSRM foot profile (`https://router.project-osrm.org/route/v1/foot/{lon1},{lat1};{lon2},{lat2}?overview=full&steps=true&geometries=geojson`), returning explicit `OfflineFallback` with straight-line compass guidance to GPS-pinned saved places whenever offline (never fabricating turn-by-turn routes when offline).
3. **In-App Map & Spoken Route UI (`ui/screens/InAppMapNavigationCard.kt` integrated into `PlacesCompassScreen` / Map tab):**
   - Configure `osmdroid` (`Configuration.getInstance().load(...)` pointing tile cache strictly to `context.cacheDir`, respecting storage hygiene) rendered inside a `300.dp` rounded container with:
     - Live user location pin + compass heading cone.
     - Destination pin + high-contrast route polyline.
     - Recenter Map & Zoom controls (`>= 48.dp`), plus a screen-reader-safe map container (`contentDescription` summarizing destination, distance, and next maneuver rather than confusing TalkBack with map tiles).
   - Prominent **Spoken Route Guidance Banner** displaying & speaking: current maneuver, distance to turn, remaining route distance/time, **Repeat Step**, **Next Step**, **Mute/Unmute Route**, **Stop Route**, and **Open External Google Maps** fallback button.
   - Update `OfflineReadinessChecker` & `PrivacyScreen` cleanly to distinguish offline core capabilities from on-demand map/route internet lookups.
4. **Unit & Integration Tests:**
   - Pure-Kotlin JVM unit tests for `WalkingGuidanceEngine` (step progression, approach alerts, off-route detection, arrival announcement), OSRM JSON step parser, Nominatim JSON parser, expanded `VoiceCommandProcessorTest`, and Accessibility/Theme assertions.

---

## 4. Verification Checklist Before V2 Implementation Begins

- [x] Full codebase & accessibility/UX audit completed
- [x] Baseline build verified (`assembleDebug` + `43/43` `testDebugUnitTest` passed)
- [x] Immutable Git checkpoint created (`v1-baseline` tag at commit `e93ebb4`)
- [x] `V2_UPGRADE_PLAN.md` created with concrete tasks, dependencies, and ABI/privacy safeguards
