# BlindNav AI V2 — Test Report

**Date:** 2026-12-03  
**Test Environment:** Windows 11 host, `Pixel_4_XL_API_33` (`sdk_gphone64_x86_64`, Android 13 / API 33, Google Play Services `23.18.18`)  
**Packages Verified:**
- `app/build/outputs/apk/debug/app-debug.apk` (`168,985,882` bytes)
- `app/build/outputs/apk/release/app-release-unsigned.apk` (`160,040,342` bytes)

---

## 1. Gradle Builds, Lint & Proxy Syntax

| Command / Check | Result | Details |
| :--- | :--- | :--- |
| `node --check routes-proxy\server.mjs` | **PASSED** | Exit code `0`, valid ES module proxy script. |
| `.\gradlew.bat clean assembleDebug testDebugUnitTest lintDebug assembleRelease --offline --console=plain` | **PASSED** | `BUILD SUCCESSFUL in 7m 37s` (`105` executed tasks). Debug & Release APKs packaged cleanly. |
| Android Lint (`lintReportDebug`) | **PASSED** | `0` Errors, `0` Fatal issues, `8` Warnings (`app/build/reports/lint-results-debug.xml`). |
| APK Native ABI Verification (`app-debug.apk`) | **PASSED** | All 7 `.so` libraries (`libandroidx.graphics.path.so`, `libdatastore_shared_counter.so`, `libimage_processing_util_jni.so`, `libjnidispatch.so`, `libmlkit_google_ocr_pipeline.so`, `libtensorflowlite_jni.so`, `libvosk.so`) verified in `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`. |

---

## 2. JVM Unit Tests (`testDebugUnitTest`)

**Summary:** **25 test suites / 60 tests executed — 60 PASSED, 0 FAILED, 0 SKIPPED, 0 ERRORS.**

| Test Suite | Tests | Passed | Result |
| :--- | :---: | :---: | :--- |
| `AudioArbitrationPolicyTest` | 2 | 2 | **PASSED** |
| `ConversationStateManagerTest` | 3 | 3 | **PASSED** |
| `SpeechCapabilityEvaluatorTest` | 1 | 1 | **PASSED** |
| `TextChunkerTest` | 2 | 2 | **PASSED** |
| `VoiceCommandProcessorTest` | 3 | 3 | **PASSED** |
| `VoiceIntentParserTest` | 5 | 5 | **PASSED** |
| `WakeWordMatcherTest` | 3 | 3 | **PASSED** |
| `CameraSessionCoordinatorTest` | 2 | 2 | **PASSED** |
| `DestinationQueryResolverTest` | 2 | 2 | **PASSED** |
| `DestinationResolverTest` | 1 | 1 | **PASSED** |
| `ExternalNavigationHelperTest` | 3 | 3 | **PASSED** |
| `GeoNavigationMathTest` | 3 | 3 | **PASSED** |
| `WalkingRouteGuidanceTest` | 2 | 2 | **PASSED** |
| `FrameQualityAnalyzerTest` | 2 | 2 | **PASSED** |
| `FrameRateCalculatorTest` | 1 | 1 | **PASSED** |
| `OverlayCoordinateMapperTest` | 2 | 2 | **PASSED** |
| `ReadingOrderReconstructorTest` | 2 | 2 | **PASSED** |
| `SpatialHazardAssessorTest` | 3 | 3 | **PASSED** |
| `NavigationEngineTest` | 5 | 5 | **PASSED** |
| `ObstacleAwarenessEngineTest` | 1 | 1 | **PASSED** |
| `CooldownTrackerTest` | 1 | 1 | **PASSED** |
| `EmergencyAssistanceHelperTest` | 4 | 4 | **PASSED** |
| `ImageTransformMathTest` | 2 | 2 | **PASSED** |
| `OfflineReadinessEvaluatorTest` | 4 | 4 | **PASSED** |
| `PermissionEvaluatorTest` | 1 | 1 | **PASSED** |

---

## 3. Connected Android Instrumentation Tests (`connectedDebugAndroidTest`)

**Target:** `Pixel_4_XL_API_33(AVD) - 13`  
**Command:** `.\gradlew.bat connectedDebugAndroidTest --offline --console=plain`  
**Summary:** **11 tests started, 11 finished — 11 PASSED, 0 FAILED, 0 SKIPPED (`BUILD SUCCESSFUL in 1m 41s`).** Covers Room storage & waypoint persistence, emergency module, EfficientDet-Lite0 TFLite detection on sample images, and ML Kit OCR text extraction.

---

## 4. Emulator End-to-End Smoke Test, Logcat & Visual UI Audit

1. **Splash -> Onboarding -> Home:** Verified cold start, safety disclaimer, permission status badges, and `"Voice Ready • Hey BlindNav"` (`00_splash.png`–`02_home.png`).
2. **Voice Console:** Verified on-device Vosk wake-word active state & Android OS microphone status icon + `"On-device offline speech recognition active"` (`03_voice_assistant.png`).
3. **Live Camera & EfficientDet-Lite0 (`Detect`):** Verified real virtual camera frames streaming through CameraX + TFLite inference (`235 ms • 2.8 FPS`, zero crashes, monocular disclaimer shown) (`04_object_detection.png`).
4. **Reading Assistant (`Read`):** Verified live camera OCR preview, offline Latin OCR chip, `en-US` voice badge, Gallery button (`05_reading_assistant.png`).
5. **Map, Simulated GPS & Blocker Handling (`Map`):** Injected `adb emu geo fix 77.0082 10.6588` -> `77.0125 10.6610`. Verified live update to `10.66100, 77.01250` (`±5 m (fused)`, `Good Accuracy`, `North 0°`). Entered `"Pollachi"` + tapped `Find Place` -> app displayed honest credential setup blocker referencing `MAPS_API_SETUP.md` (`06_map_and_gps.png`, `06b_map_search_and_blocker.png`).
6. **Emergency, History, Settings & Offline Readiness:** Verified GPS coordinate reuse in Emergency (`07_emergency.png`), History empty-state UI (`08_history.png`), Settings single-swipe switches & offline TTS count (`240` voices, `09_settings.png`), and Offline Readiness checks (`EfficientDet-Lite0` `4.39 MB, SHA-256 match`, `Bundled Text Recognition (ML Kit OCR v2)` `Ready Offline`, `10_offline_readiness.png`).
7. **Logcat Issue Found & Fixed:** Initial Logcat audit surfaced `W VoskAPI: UpdateGrammarFst(): Ignoring word missing in vocabulary: 'blindnav'`. Fixed by updating `WakeWordMatcher.WAKE_GRAMMAR_JSON` to `["hey blind nav", "blind nav", "[unk]"]`. Subsequent Logcat checks on `PID 10632` and `PID 12824` recorded **zero BlindNav / Vosk / TFLite / AndroidRuntime errors**.
8. **External APIs Blocked in This Run:** Live Google Maps tiles, Google Places Autocomplete API, and live Routes API walking responses are **BLOCKED** pending user configuration of `MAPS_API_KEY`, `ROUTES_PROXY_URL`, and `GOOGLE_ROUTES_API_KEY`.
