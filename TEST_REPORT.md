# BlindNav AI – QA, ML Evaluation & Audit Test Report

**Package:** `com.blindnavai.app`  
**Audit Date:** 2026-12-01  
**Build & Test Verification Scope:** Static code audit, 43 JVM unit tests (18 suites), Android Lint (`lintDebug`), full Gradle Debug & AndroidTest compilation (`assembleDebug`, `assembleDebugAndroidTest`), and host TFLite (`efficientdet_lite0.tflite`) inference & latency benchmark. On-device Android runtime execution (`connectedDebugAndroidTest`, TalkBack, live camera, live ML Kit OCR, thermal soak) is **NOT TESTED** because `adb devices -l` reported zero connected devices and all four local AVDs (`Medium_Phone_API_35`, `Pixel_4_XL_API_33`, `Small_Phone_API_33`, `flutter_emulator`) are `x86_64`-only while `com.google.mediapipe:tasks-vision:0.10.14` distributes only `arm64-v8a`, `armeabi-v7a`, and `x86` native `.so` binaries (`abiFilters` excludes `x86_64`).

---

## 1. Executive Summary

| Check Category | Result | Scope & Evidence |
| --- | --- | --- |
| Complete Gradle Build (`assembleDebug`) | **PASSED** | Exit code `0`, `BUILD SUCCESSFUL in 5m 56s` (`clean` + all tasks), `app-debug.apk`: `103,216,180` bytes |
| Release Artifact Build (`assembleRelease`) | **PASSED** | Exit code `0`, `lintVitalRelease` passed, `app-release-unsigned.apk`: `95,645,881` bytes |
| Android Test APK Build (`assembleDebugAndroidTest`) | **PASSED** | Exit code `0`, `app-debug-androidTest.apk`: `1,131,029` bytes (4 test suites compiled) |
| JVM Unit Tests (`testDebugUnitTest`) | **PASSED** | `43/43` tests passed across `18` suites (`0` skipped, `0` failures, `0` errors) |
| Android Lint (`lintDebug`) | **PASSED (0 Errors)** | `0 errors, 5 warnings` (fixed `[DefaultLocale]`, `[ModifierParameter]`, `[MonochromeLauncherIcon]`, `[ObsoleteSdkInt]`, `[UnusedResources]`) |
| Host TFLite Model Evaluation (`efficientdet_lite0.tflite`) | **PARTIAL / PASSED (Class Eval)** | TensorFlow `2.21.0` XNNPACK CPU (`51.91 ms` mean, `19.26 FPS` ceiling); IoU COCO mAP **NOT TESTED** |
| OCR CER / WER Evaluation (ML Kit OCR v2) | **NOT TESTED** | ML Kit Android library requires Android ART runtime; compatible device/emulator unavailable |
| Instrumented Tests (`connectedDebugAndroidTest`) | **NOT TESTED** | 4 test classes compiled cleanly; zero compatible connected Android devices |
| Physical Hardware / TalkBack / Thermal Soak | **NOT TESTED** | Requires physical Android hardware (camera, mic, GPS, vibrator, TalkBack, battery/thermals) |

---

## 2. Issues Found During Audit & Fixes Applied

| ID | Area | Issue Found | Fix Implemented | File(s) |
| --- | --- | --- | --- | --- |
| BUG-01 | Performance / Thermal / Memory | `SharedCameraManager` converted every ~30 FPS `ImageProxy` into a rotated `1024px` `Bitmap` even when `EfficientDetObstacleDetector` was still busy, causing ~20+ discarded `Bitmap` allocations/sec and excess GC/CPU load. | Added `EfficientDetObstacleDetector.isBusy()`, pre-conversion `canProcessAnalysisFrame` check + `85 ms` minimum frame interval (~11.8 FPS cap) in `SharedCameraManager`, and reduced navigation analysis bitmap max dimension from `1024` to `640` (2x model `320px` input). | [SharedCameraManager.kt](app/src/main/java/com/blindnavai/app/camera/SharedCameraManager.kt), [EfficientDetObstacleDetector.kt](app/src/main/java/com/blindnavai/app/ml/EfficientDetObstacleDetector.kt), [NavigationAssistViewModel.kt](app/src/main/java/com/blindnavai/app/ui/viewmodel/NavigationAssistViewModel.kt), [NavigationAssistScreen.kt](app/src/main/java/com/blindnavai/app/ui/screens/NavigationAssistScreen.kt), [CameraPreviewContainer.kt](app/src/main/java/com/blindnavai/app/ui/components/CameraPreviewContainer.kt) |
| BUG-02 | Lifecycle / Background Tracking | `PlacesCompassScreen` and `EmergencyAssistScreen` started GPS & compass sensors on `ON_RESUME` and stopped only in `onDispose`, leaving GPS/compass running on `ON_STOP` when switching to external Maps/dialer or backgrounding the app. | Added `Lifecycle.Event.ON_STOP -> viewModel.stopTracking()` to both screens and stopped `locationCompassManager` inside `MainViewModel.onAppBackgrounded()`. | [PlacesCompassScreen.kt](app/src/main/java/com/blindnavai/app/ui/screens/PlacesCompassScreen.kt), [EmergencyAssistScreen.kt](app/src/main/java/com/blindnavai/app/ui/screens/EmergencyAssistScreen.kt), [MainViewModel.kt](app/src/main/java/com/blindnavai/app/ui/viewmodel/MainViewModel.kt) |
| BUG-03 | Navigation / Voice Race Condition | Voice command `"Read this"` / `"Scan text"` navigated to `ReadingAssistScreen` while CameraX was still initializing (`isCameraReady == false`), silently dropping `scanSignal`. Re-entering `ReadingAssistScreen`, `NavigationAssistScreen`, or `PlacesCompassScreen` later also re-read unconsumed signals. | Added `pendingVoiceScan` state on `ReadingAssistScreen` to trigger capture once `isCameraReady` turns `true`, and added explicit `onConsume*Signal` reset callbacks in `BlindNavNavHost`. | [ReadingAssistScreen.kt](app/src/main/java/com/blindnavai/app/ui/screens/ReadingAssistScreen.kt), [NavigationAssistScreen.kt](app/src/main/java/com/blindnavai/app/ui/screens/NavigationAssistScreen.kt), [PlacesCompassScreen.kt](app/src/main/java/com/blindnavai/app/ui/screens/PlacesCompassScreen.kt), [BlindNavNavHost.kt](app/src/main/java/com/blindnavai/app/navigation/BlindNavNavHost.kt) |
| BUG-04 | Navigation State / Stale Callback | Tapping **Stop** in Navigation Assistant while an async MediaPipe detection was in flight still delivered haptic/TTS alerts when that frame finished milliseconds later, and `obstacleDetector` remained resident in native memory after leaving the screen. | Guarded async callback with `if (!_uiState.value.isScanningActive) return` and called `container.obstacleDetector.close()` inside `NavigationAssistViewModel.onCleared()`. | [NavigationAssistViewModel.kt](app/src/main/java/com/blindnavai/app/ui/viewmodel/NavigationAssistViewModel.kt) |
| BUG-05 | CameraX Thread Safety | Calling `SharedCameraManager.release()` / `shutdown()` off the main looper called `cameraProvider?.unbindAll()` outside CameraX's main-thread requirement. | Added `unbindOnMainThread()` dispatch via `Handler(Looper.getMainLooper())`. | [SharedCameraManager.kt](app/src/main/java/com/blindnavai/app/camera/SharedCameraManager.kt) |
| BUG-06 | Text-to-Speech Concurrency | Stale `onDone` / `onError` callbacks after `stop()`, `pauseReading()`, or `QUEUE_FLUSH` could clear `_isSpeaking` for a newer utterance or pause a newly resumed reading session. | Tracked `activeUtteranceId` across `speak()`, `speakDocumentChunk()`, `pauseReading()`, `stopReading()`, and `stop()`, ignoring stale utterance error/completion callbacks. | [TextToSpeechManager.kt](app/src/main/java/com/blindnavai/app/audio/TextToSpeechManager.kt) |
| BUG-07 | Locale & Compose Lint Issues | `GeoNavigationMath.formatDistance` omitted explicit `Locale` (`[DefaultLocale]`) and `CameraPreviewContainer` placed `modifier` after optional parameters (`[ModifierParameter]`). | Added `Locale.US` to `String.format` and reordered `modifier: Modifier = Modifier` as first optional parameter. | [GeoNavigationMath.kt](app/src/main/java/com/blindnavai/app/location/GeoNavigationMath.kt), [CameraPreviewContainer.kt](app/src/main/java/com/blindnavai/app/ui/components/CameraPreviewContainer.kt) |

---

## 3. Detailed 20-Point Verification Matrix

*(Note: Runtime execution on physical/compatible Android hardware was unavailable in this workspace; each area distinguishes verified logic/static audits (**PASSED**) from unexecuted runtime hardware/emulator tests (**NOT TESTED**).)*

| # | Audit Area | Unit / Static Status | Runtime / Device Status | Notes & Evidence |
| --- | --- | --- | --- | --- |
| 1 | All 13 screens & navigation paths | **PASSED (Static Audit)** | **NOT TESTED** | All 13 routes wired in `BlindNavNavHost`; one-shot voice signal consumption fixed (`BUG-03`). |
| 2 | Camera initialization & lifecycle management | **PASSED** (`CameraSessionCoordinatorTest`: 2/2) | **NOT TESTED** | `ON_STOP` release, `ON_RESUME` rebind, main-thread `unbindAll()`, frame throttling (`BUG-01`, `BUG-05`). |
| 3 | Real EfficientDet-Lite0 inference | **PASSED (Host Benchmark)** | **NOT TESTED** | Verified `efficientdet_lite0.tflite` SHA-256 & 90-label metadata (`80` valid classes); host XNNPACK run in Section 5. `EfficientDetInstrumentedTest` compiled. |
| 4 | Bounding-box positioning | **PASSED** (`OverlayCoordinateMapperTest`: 2/2; `SpatialHazardAssessorTest`: 3/3) | **NOT TESTED** | `FIT_CENTER` canvas mapping & normalized coordinates unit-verified. |
| 5 | Object classification & confidence filtering | **PASSED** (`NavigationEngineTest`: 5/5) | **NOT TESTED** | Threshold filtering (`0.25..0.85`, default `0.50`) unit-verified and inspected via `tf.lite.Interpreter`. |
| 6 | Left, center & right announcements | **PASSED** (`SpatialHazardAssessorTest`: 3/3) | **NOT TESTED** | Normalized center `<0.35` Left, `0.35..0.65` Ahead, `>0.65` Right verified. |
| 7 | Repeated announcement prevention | **PASSED** (`CooldownTrackerTest`: 1/1; `NavigationEngineTest`: 5/5) | **NOT TESTED** | Temporal smoothing (`minStableHits=2`), per-object/global/repeat cooldowns verified; post-stop guard added (`BUG-04`). |
| 8 | OCR extraction from real images | **PASSED (Pipeline Helpers)** (`ReadingOrderReconstructorTest`: 2/2; `FrameQualityAnalyzerTest`: 2/2; `ImageTransformMathTest`: 2/2) | **NOT TESTED** | `ReadingAssistantInstrumentedTest` compiled (`assembleDebugAndroidTest`); ML Kit OCR v2 CER/WER requires Android ART runtime. |
| 9 | Text-to-Speech playback, pause & resume | **PASSED** (`TextChunkerTest`: 2/2) | **NOT TESTED** | `ChunkedReadingController` position preservation verified; `activeUtteranceId` guard added (`BUG-06`). Android TTS engine audio **NOT TESTED**. |
| 10 | Voice command recognition | **PASSED** (`VoiceCommandProcessorTest`: 3/3; `SpeechCapabilityEvaluatorTest`: 1/1) | **NOT TESTED** | Command normalization, N-best hypotheses, mic echo suppression audited; live `SpeechRecognizer` hardware audio **NOT TESTED**. |
| 11 | GPS navigation intents | **PASSED** (`ExternalNavigationHelperTest`: 3/3; `DestinationQueryResolverTest`: 2/2; `GeoNavigationMathTest`: 3/3) | **NOT TESTED** | Walking URLs, URL encoding, Maps/browser fallback & distance math verified (`BUG-07` fixed); live intent launch **NOT TESTED**. |
| 12 | Emergency contact management | **PASSED** (`EmergencyAssistanceHelperTest`: 4/4) | **NOT TESTED** | Contact validation & `EmergencyModuleInstrumentedTest` DAO CRUD compiled cleanly. |
| 13 | Location-sharing functionality | **PASSED** (`EmergencyAssistanceHelperTest`: 4/4) | **NOT TESTED** | Freshness (`CURRENT` / `OUTDATED` / `UNAVAILABLE`), Map link, `ACTION_DIAL`, `ACTION_SENDTO`, `ACTION_SEND` unit-verified; `EmergencyModuleInstrumentedTest` compiled. |
| 14 | Room Database persistence | **PASSED (Schema & Compilation)** | **NOT TESTED** | Room schema `3.json` (`MIGRATION_1_2`, `MIGRATION_2_3`), `ReadingHistory`, `SavedDestination` (`SavedWaypoint`), `EmergencyContact` verified; `LocalStorageAndOfflineInstrumentedTest` compiled. |
| 15 | Settings persistence (DataStore) | **PASSED** (`OfflineReadinessEvaluatorTest` text scaling & Code Audit) | **NOT TESTED** | All 9 DataStore preferences persisted and wired into UI/Theme/TTS/Engine; `dataStorePreferences_persistAndRestoreAllSettings` compiled. |
| 16 | Offline operation | **PASSED** (`OfflineReadinessEvaluatorTest`: 4/4) | **NOT TESTED** | No `INTERNET` permission in `AndroidManifest.xml`; airplane-mode speech/GPS degradation verified in unit tests. Live airplane-mode run **NOT TESTED**. |
| 17 | Permission denial & recovery | **PASSED** (`PermissionEvaluatorTest`: 1/1) | **NOT TESTED** | Denied/permanently-denied UI recovery paths & App Settings intents audited; OS permission prompts **NOT TESTED**. |
| 18 | TalkBack compatibility & focus order | **PASSED (Static UI Audit)** | **NOT TESTED** | `>= 48.dp` targets, `accessibleButtonSemantics`, `heading()`, `liveRegion`, warm-white/charcoal contrast verified (`BUG-07` fixed); live TalkBack traversal **NOT TESTED**. |
| 19 | Memory leaks & crash resistance | **PASSED (Static Code Audit)** | **NOT TESTED** | Immediate `Bitmap.recycle()`, `ImageProxy.close()` in `finally`, busy frame skip (`BUG-01`), temp cache purge, main-thread unbind (`BUG-05`). Runtime heap soak **NOT TESTED**. |
| 20 | Background & foreground transitions | **PASSED (Static Code Audit)** | **NOT TESTED** | `ON_STOP` releases CameraX, stops `SpeechRecognizer`, and stops GPS/compass listeners (`BUG-02`); process-death restoration **NOT TESTED**. |

---

## 4. Automated Test & Lint Execution Summary

- **Gradle Command:** `.\gradlew.bat clean assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest assembleRelease --offline --console=plain`
- **Build Result:** `BUILD SUCCESSFUL in 5m 56s` (`133 actionable tasks: 133 executed`)
- **JVM Unit Test Suites (`18/18` Suites, `43/43` Tests, `0` Skipped, `0` Failures, `0` Errors):**
  - `SpeechCapabilityEvaluatorTest`: 1 passed
  - `TextChunkerTest`: 2 passed
  - `VoiceCommandProcessorTest`: 3 passed
  - `CameraSessionCoordinatorTest`: 2 passed
  - `DestinationQueryResolverTest`: 2 passed
  - `ExternalNavigationHelperTest`: 3 passed
  - `GeoNavigationMathTest`: 3 passed
  - `FrameQualityAnalyzerTest`: 2 passed
  - `FrameRateCalculatorTest`: 1 passed
  - `OverlayCoordinateMapperTest`: 2 passed
  - `ReadingOrderReconstructorTest`: 2 passed
  - `SpatialHazardAssessorTest`: 3 passed
  - `NavigationEngineTest`: 5 passed
  - `CooldownTrackerTest`: 1 passed
  - `EmergencyAssistanceHelperTest`: 4 passed
  - `ImageTransformMathTest`: 2 passed
  - `OfflineReadinessEvaluatorTest`: 4 passed
  - `PermissionEvaluatorTest`: 1 passed
- **Android Lint (`lintDebug`):** `0 errors, 5 warnings`
  - Remaining warnings: `ExifInterface` (`minSdk = 26`), `OldTargetApi` (`targetSdk = 34`), `LockedOrientationActivity` / `DiscouragedApi` (`screenOrientation="portrait"` intentional for camera), and `ChromeOsAbiSupport` (`abiFilters` matches MediaPipe `0.10.14` ABIs). Fixed `DefaultLocale`, `ModifierParameter`, `MonochromeLauncherIcon`, `ObsoleteSdkInt`, and `UnusedResources`.

---

## 5. ML & OCR Evaluation and Performance Benchmark

### 5.1 EfficientDet-Lite0 Evaluation & Latency Benchmark (Host CPU)
- **Model Under Test:** [efficientdet_lite0.tflite](app/src/main/assets/models/efficientdet_lite0.tflite) (`4,602,795` bytes, SHA-256 `0720BF247BD76E6594EA28FA9C6F7C5242BE774818997DBBEFFC4DA460C723BB`, input `[1, 320, 320, 3] uint8`, `90` label entries / `80` valid COCO classes).
- **Environment:** Host Windows `x86_64`, Python `3.11.9`, TensorFlow `2.21.0` Lite `Interpreter` (`XNNPACK` CPU delegate, `num_threads = 4`, direct bilinear resize to `320x320`).
- **Labeled Sample Evaluation (`conf >= 0.50`, `n = 2` bundled COCO images):**
  - `app/src/androidTest/assets/sample_images/grace_hopper.jpg` (expected `[person, tie]`): detected `person` (`0.9766`); `tie` did not exceed `0.50` under direct squashed `320x320` resize (`TP = 1, FP = 0, FN = 1`).
  - `app/src/androidTest/assets/sample_images/cat_and_dog.jpg` (expected `[cat, dog]`): detected `dog` (`0.8672`), `cat` (`0.7891`) (`TP = 2, FP = 0, FN = 0`).
  - **Observed Image-Level Class Metrics (`n = 2`):** `TP = 3`, `FP = 0`, `FN = 1`, **Precision = `1.0000` (`3/3`)**, **Recall = `0.7500` (`3/4`)**.
  - **COCO IoU mAP:** **NOT TESTED** — the bundled model emits raw 19,206 anchor delta tensors decoded by MediaPipe Tasks Vision's C++ graph on Android, and no multi-hundred-image annotated bounding-box evaluation set / physical ARM runtime was available here.
- **50-Iteration Latency Benchmark (`[1, 320, 320, 3] uint8`, 5 warmup runs + 50 timed runs):**
  - **Min:** `28.03 ms`
  - **Median:** `52.69 ms`
  - **Mean:** `51.91 ms`
  - **95th Percentile (p95):** `56.97 ms`
  - **Max:** `61.38 ms`
  - **Host CPU Throughput Ceiling:** `19.26 FPS` (application runtime caps CameraX analysis at `minAnalysisIntervalMs = 85L` ms -> `<= 11.8 FPS` and skips frames whenever `isBusy()` is true to control CPU load and device heat).
- **On-Device Thermal Monitoring & Prolonged ARM FPS:** **NOT TESTED** (requires physical Android device thermal sensor / battery profiler).

### 5.2 ML Kit Text Recognition v2 (OCR) Evaluation
- **OCR CER / WER on Transcribed Samples:** **NOT TESTED** — `com.google.mlkit:text-recognition:16.0.1` executes native Android binaries inside Android ART (`ReadingAssistantInstrumentedTest` compiled cleanly in `app-debug-androidTest.apk`, but no compatible Android device/emulator was available). No CER or WER figures were fabricated.

---

## 6. Remaining Limitations

1. **Incompatible Local Emulators for Native MediaPipe Libraries:** All four installed AVDs are `x86_64`-only, whereas `com.google.mediapipe:tasks-vision:0.10.14` does not distribute `x86_64` native libraries (`abiFilters` retains `arm64-v8a`, `armeabi-v7a`, and `x86`). Verification on a physical ARM device (or `x86`/`arm64-v8a` emulator) is still needed for `connectedDebugAndroidTest`, TalkBack manual walkthroughs, thermal soak, and OCR CER/WER measurement.
2. **Monocular Depth Limitation:** `EfficientDet-Lite0` yields 2D bounding boxes only; BlindNav AI continues to treat box size strictly as an uncalibrated visual prominence cue and does not detect stairs, curbs, drop-offs, or glass doors.
3. **Latin-Script Offline OCR & System Speech Packs:** Bundled ML Kit OCR v2 (`16.0.1`) recognizes Latin scripts offline; push-to-talk offline speech recognition requires API 31+ with a downloaded system offline speech pack (falling back gracefully to accessible on-screen buttons in airplane mode).
4. **External Walking Navigation:** Offline compass bearing and straight-line distance work for GPS-pinned waypoints without internet; turn-by-turn street routing requires an online external map app or browser.
5. **Uncommitted Git Working Tree (Sandbox Restriction):** `.git` lock creation is blocked in the sandbox (`Permission denied`); commit the verified changes locally when ready.
