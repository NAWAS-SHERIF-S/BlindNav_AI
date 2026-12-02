# BlindNav AI – Navigation and Reading Assistant for Visually Impaired People

> **Important Safety Notice:** BlindNav AI is strictly a **supplementary assistive tool**. It is **NOT** a replacement for a white cane, guide dog, human guide, or standard orientation and mobility training. Always remain attentive to physical surroundings, stairs, curb drop-offs, moving traffic, transparent doors, and overhead hazards that camera-based detection may miss.

---

## Overview

**BlindNav AI** (`com.blindnavai.app`) is an offline-first, privacy-preserving native Android application built with Kotlin, Jetpack Compose, Material 3, CameraX, on-device TensorFlow Lite (`MediaPipe Tasks Vision`), Google ML Kit Text Recognition v2, Android Text-to-Speech, Android SpeechRecognizer, Room, and Jetpack DataStore.

### Core Capabilities

- **Live Navigation Assistant:** Continuous CameraX `Preview` + `ImageAnalysis` (`STRATEGY_KEEP_ONLY_LATEST`, pre-conversion busy check and `85 ms` throttle) running bundled `EfficientDet-Lite0` (`RunningMode.LIVE_STREAM`) with `Left` / `Ahead` / `Right` directional alerts, temporal smoothing, per-object/global/repeat cooldowns, configurable vibration alerts, transformed bounding boxes, and expandable Developer Diagnostics.
- **Reading Assistant (OCR & Book Reader):** High-quality CameraX `ImageCapture` (`CAPTURE_MODE_MAXIMIZE_QUALITY`) and Android Photo Picker (`PickVisualMedia`) import with EXIF orientation correction, bundled Latin-script offline ML Kit Text Recognition v2, multi-column `ReadingOrderReconstructor`, blur/darkness quality checks (`FrameQualityAnalyzer`), and chunked long-text TTS playback with position-preserving Play, Pause, Resume, Stop, and Repeat controls.
- **Push-to-Talk Voice Commands:** On-demand push-to-talk `SpeechRecognitionManager` (prefers `createOnDeviceSpeechRecognizer` on API 31+ with explicit online fallback disclosure and microphone echo suppression) paired with `VoiceCommandProcessor` and accessible touch-button equivalents for every command.
- **GPS-Assisted Destination Navigation:** Foreground `LocationManager` + `SensorManager` compass guidance for saved local GPS destinations (working offline), plus typed or spoken destination input launching walking directions via Google Maps or a web browser fallback (when online, after explicit confirmation).
- **Emergency Assistance (Offline, User-Controlled):** Local Room CRUD for trusted emergency contacts, large accessible Emergency button, anti-repeat `EmergencyRequestGuard`, spoken confirmation before every action, `ACTION_DIAL` dialer launch, and GPS coordinate + Google Maps link message generation via `ACTION_SENDTO` (`smsto:`) or `ACTION_SEND` share sheet (never places automatic calls, never sends SMS silently, and never claims unverified delivery).
- **Reading History, Persistent Settings, Offline Readiness & Privacy:** Substring history search, audio replay, favorite/delete/clear controls, 9 persistent DataStore preferences wired live across screens/themes/engines, a dedicated **Offline Readiness** verifier checking model SHA-256 checksums and installed offline TTS voices, and a **Privacy & Data** screen with one-tap local data deletion. BlindNav AI requests **no** `INTERNET` permission and discards temporary camera frames immediately.

---

## Architecture & Package Structure (`com.blindnavai.app`)

- `ui/` — 13 high-contrast Warm White / Charcoal Dark Material 3 screens (`Splash`, `Onboarding`, `Home`, `Navigate`, `Read`, `Voice`, `Places`, `Emergency`, `History`, `Settings`, `OfflineReadiness`, `Privacy`, `Help`), shared accessible components (`CameraPreviewContainer`, `DetectionOverlayCanvas`, `VoiceControlBar`), themes/typography scaling, and MVVM ViewModels.
- `navigation/` — `BlindNavRoutes`, `BlindNavNavHost`, and `NavigationEngine`.
- `camera/` — Shared `SharedCameraManager`, `CameraSessionCoordinator`, and `CameraMode`.
- `ml/` — `EfficientDetObstacleDetector`, `MlKitTextRecognizer`, `SpatialHazardAssessor`, `OverlayCoordinateMapper`, `FrameQualityAnalyzer`, `FrameRateCalculator`, `ReadingOrderReconstructor`.
- `audio/` — Priority-queued `TextToSpeechManager`, `TextChunker` / `ChunkedReadingController`, `SpeechRecognitionManager`, `VoiceCommandProcessor`.
- `data/` — `BlindNavDatabase` (Room v3 with `MIGRATION_1_2` & `MIGRATION_2_3`), entities (`ReadingHistoryEntity`, `SavedWaypointEntity` / `SavedDestinationEntity`, `ObstacleLogEntity`, `EmergencyContactEntity`), DAOs, `UserPreferencesRepository` (DataStore), and `BlindNavRepository`.
- `location/` — `LocationCompassManager`, `GeoNavigationMath`, `DestinationQueryResolver`, `ExternalNavigationHelper`.
- `accessibility/` — `HapticFeedbackManager` and TalkBack semantic helpers.
- `utilities/` — `AppContainer`, `OfflineReadinessChecker`, `TempStorageCleaner`, `EmergencyAssistanceHelper`, `ImageUtils`, `CooldownTracker`, `PermissionHelper`, `SafetyConstants`.

---

## Bundled ML & Technology Stack

- **Object Detection Model:** `app/src/main/assets/models/efficientdet_lite0.tflite` (SHA-256 `0720BF247BD76E6594EA28FA9C6F7C5242BE774818997DBBEFFC4DA460C723BB`, 80 COCO classes, Apache 2.0 — see [MODEL_CARD.md](MODEL_CARD.md)).
- **Kotlin / Compose / Gradle:** Kotlin `2.0.21`, AGP `8.6.1`, Gradle Wrapper `9.7.1`, Compose BOM `2024.12.01`.
- **Min / Target SDK:** Min SDK `26` (Android 8.0) / Target SDK `34`.
- **Native ABIs:** `arm64-v8a`, `armeabi-v7a`, `x86` (aligned with MediaPipe Tasks Vision `0.10.14`).

---

## Build, Verification & Documentation

```powershell
# Full clean build, unit tests, Android Lint, androidTest APK, and unsigned release APK
.\gradlew.bat clean assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest assembleRelease --offline

# Run instrumented tests when a compatible physical device or ARM/x86 emulator is attached
.\gradlew.bat connectedDebugAndroidTest
```

See the project delivery documents for full details:
- [INSTALLATION_GUIDE.md](INSTALLATION_GUIDE.md) — Debug APK installation, offline voice pack setup, and release APK signing instructions
- [MODEL_CARD.md](MODEL_CARD.md) — `EfficientDet-Lite0` provenance, metadata, COCO classes, and safety constraints
- [TEST_REPORT.md](TEST_REPORT.md) — Full 20-point QA audit, bug fixes, lint summary, and ML benchmark metrics
- [PROJECT_STATUS.md](PROJECT_STATUS.md) — Phase-wise completion status and known limitations
- [FINAL_VERIFICATION_REPORT.md](FINAL_VERIFICATION_REPORT.md) — Final delivery checklist, artifact inventory, and verification sign-off
