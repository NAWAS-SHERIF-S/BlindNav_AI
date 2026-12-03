# BlindNav AI – Project Status & Phase-Wise Checklist

**Package:** `com.blindnavai.app`  
**Safety Principle:** BlindNav AI is a supplementary assistive tool only and never replaces a white cane or guide dog.

---

## Environment Verification
- **JDK:** OpenJDK 21.0.8 LTS (Temurin)
- **Gradle Wrapper:** 9.7.1 (in `gradle/wrapper/gradle-wrapper.properties`)
- **Android Gradle Plugin:** 8.6.1
- **Kotlin / KSP:** 2.0.21 / 2.0.21-1.0.27
- **Installed Android SDK Platforms:** API 34, API 36
- **Installed Build Tools:** 34.0.0, 35.0.0, 36.0.0

---

## Phase-Wise Implementation Checklist

### Phase 1: Project Foundation, Tooling & Core Architecture
- [x] Inspect JDK, Android SDK, and Gradle environment
- [x] Select mutually compatible dependency versions in `gradle/libs.versions.toml`
- [x] Initialize Gradle Kotlin DSL project with Gradle Wrapper
- [x] Configure Git and `.gitignore`
- [x] Create package structure (`ui`, `navigation`, `camera`, `ml`, `audio`, `data`, `location`, `accessibility`, `utilities`)
- [x] Create `README.md`, `MODEL_CARD.md`, and `PROJECT_STATUS.md`
- [x] Configure `AndroidManifest.xml` with permissions (`ACCESS_NETWORK_STATE`, Location, Camera, Microphone, Vibrate — **no** `INTERNET` permission) and `<queries>` (Google Maps, `https`, `geo`, `tel`, `smsto`, `RecognitionService`, `TTS_SERVICE`)

### Phase 2: Data Persistence, Preferences & Domain Models
- [x] Implement Jetpack DataStore `UserPreferencesRepository` persisting all settings across restarts: voice speed (`speechRate`), voice pitch (`speechPitch`), selected TTS language (`ttsLanguageTag`), detection confidence threshold (`obstacleConfidenceThreshold`), announcement cooldown (`announceCooldownMs`), vibration preferences (`hapticFeedbackEnabled`, `hapticIntensity`, `hapticTriggerMode`), high-contrast mode (`highContrastMode`), text size preference (`TextSizePreference`: Normal/Large/Extra Large), automatic read-aloud (`autoReadScannedText`), plus GPU toggle, onboarding completion, and legacy emergency contact
- [x] Implement Room Database (`BlindNavDatabase` v3 with `MIGRATION_1_2` and `MIGRATION_2_3`), entities (`ReadingHistoryEntity`, `SavedWaypointEntity` / `SavedDestinationEntity`, `ObstacleLogEntity`, `EmergencyContactEntity`), and DAOs (`ReadingHistoryDao` with full-text substring search, delete, and clear; `SavedDestinationDao` / `SavedWaypointDao`; `EmergencyContactDao` with `@Transaction` primary switching; `ObstacleLogDao`)
- [x] Implement `BlindNavRepository` with search, history replay/delete, destination/contact CRUD, and transactional `clearAllLocalData()` (clearing all Room tables, DataStore preferences, and temporary image caches)
- [x] Implement `TempStorageCleaner` ensuring camera frames and imported images are kept temporary/in-memory only (`Bitmap.recycle()`, cache purge on startup/clear/screen close) with zero permanent image storage without consent

### Phase 3: Accessibility, Audio (`TextToSpeechManager` & Push-to-Talk Voice Assistant), GPS Location & Emergency Assistance
- [x] Implement shared `TextToSpeechManager` with priority queue, mute state, long-text speech chunking (`TextChunker` + `ChunkedReadingController`), position-preserving pause/resume/repeat/stop, installed TTS voice language status, and microphone echo suppression (`setSuppressedForMicrophone`)
- [x] Implement push-to-talk `SpeechRecognitionManager` (no always-listening background capture; prefers `createOnDeviceSpeechRecognizer` on API 31+ with explicit online fallback disclosure, on-demand `RECORD_AUDIO` permission request, destination dictation mode, and `ON_STOP`/`onCleared` cleanup)
- [x] Implement `VoiceCommandProcessor` supporting all commands (`Start navigation`, `Stop navigation`, `Open reading assistant`, `Read this` / `Scan text`, `Repeat`, `Stop speaking`, `Pause reading`, `Resume reading`, `Go home`, `Open settings`, `Navigate to <destination>`, `Emergency assistance`, `Help`) with N-best hypothesis fallback and spoken confirmations
- [x] Implement accessible button alternatives for every voice command on `VoiceCommandScreen` and explicit confirmation dialogs on `EmergencyAssistScreen`
- [x] Implement `HapticFeedbackManager` with configurable vibration intensity (`Light`, `Medium`, `Strong`) and severity-graded waveforms
- [x] Implement `LocationCompassManager` using `LocationManager` + `SensorManager` handling foreground permission, precise vs approximate (`ACCESS_COARSE_LOCATION`) fixes, disabled GPS (with Location Settings shortcut), and unavailable fixes
- [x] Implement `ExternalNavigationHelper` and `DestinationQueryResolver` with URL-encoded Google Maps walking direction intents (`google.navigation:q=...&mode=w`, `https://www.google.com/maps/dir/?api=1&...&travelmode=walking`), browser fallback when Google Maps is absent, `ConnectivityManager` offline detection (never inventing routes when offline), typed or spoken destination input, explicit pre-launch confirmation dialog, local destination saving, and explicit disclosure that external map apps provide route guidance while camera obstacle detection pauses
- [x] Implement offline Emergency Assistance module (`EmergencyAssistanceHelper`, `EmergencyAssistViewModel`, `EmergencyAssistScreen`) with local Room CRUD for multiple trusted emergency contacts, large accessible `>= 86dp` Emergency button, spoken confirmation modal before initiating actions, `EmergencyRequestGuard` (`4000ms` anti-repeat cooldown), location freshness checks (`CURRENT` / `OUTDATED` > `120000ms` / `UNAVAILABLE`), formatted location-sharing message (`coordinates`, timestamp, `https://maps.google.com/?q=lat,lon`), `ACTION_DIAL` phone dialer launch, `ACTION_SENDTO` (`smsto:`) SMS composer and `ACTION_SEND` share sheet (user controls sending; no silent SMS, auto-call, or unverified delivery claims)

### Phase 4: CameraX, Object Detection (`NavigationEngine`) & Reading Assistant (ML Kit OCR v2)
- [x] Implement shared reusable CameraX module (`SharedCameraManager`, `CameraSessionCoordinator`, `CameraMode`, `CameraPreviewContainer`) preventing camera contention across screens
- [x] Integrate `Preview` + `ImageAnalysis` (`STRATEGY_KEEP_ONLY_LATEST`, `RGBA_8888`, 4:3 aspect ratio, rotation handling) for Navigation Assistant
- [x] Integrate `Preview` + `ImageCapture` (`CAPTURE_MODE_MAXIMIZE_QUALITY`, 4:3 aspect ratio, rotation handling) + Android Photo Picker (`PickVisualMedia`) with EXIF orientation decoding (`2560px` max dimension) for Reading Assistant
- [x] Bundle official COCO-trained `efficientdet_lite0.tflite` inside `app/src/main/assets/models/` (SHA-256 `0720BF247BD76E6594EA28FA9C6F7C5242BE774818997DBBEFFC4DA460C723BB`, 80 COCO classes verified)
- [x] Implement asynchronous non-blocking MediaPipe `RunningMode.LIVE_STREAM` inference (`EfficientDetObstacleDetector`), reliable `Delegate.CPU` default with optional `Delegate.GPU` fallback, and explicit `DetectorStatus` error handling
- [x] Implement `NavigationEngine` with left/center/right normalized center classification, confidence filtering, temporal smoothing, prioritization, per-object cooldowns, identical-repeat suppression, uncalibrated visual prominence heuristic, and Start/Stop/Mute/Repeat-last controls
- [x] Implement `FrameQualityAnalyzer` (dark/covered/low-contrast detection + Laplacian variance blur detection) and stale-frame watchdog
- [x] Implement `MlKitTextRecognizer` using bundled Google ML Kit Text Recognition v2 (`16.0.1` Latin-script offline model) + `ReadingOrderReconstructor`

### Phase 5: Complete Accessible Compose & Material 3 UI (13 Screens)
- [x] Implement warm white, charcoal black, and neutral grey Material 3 theme (red reserved exclusively for emergency actions) with optional Charcoal Dark mode
- [x] Implement all 13 screens with Compose Navigation and proper back stack management (`Splash`, `Onboarding`, `Home`, `Navigate`, `Read`, `Voice`, `Places`, `Emergency`, `History`, `Settings`, `OfflineReadiness`, `Privacy`, `Help`)
- [x] Connect all DataStore preferences to live behavior (`TextToSpeechManager` rate/pitch/locale selection and installed offline voice inspection, `createBlindNavTypography` scaling via `BlindNavTheme`, high-contrast Charcoal Dark mode, `NavigationEngine` threshold/cooldown/haptic mode, `ReadingAssistViewModel` auto-read)
- [x] Implement Offline Readiness verification (`OfflineReadinessChecker`, `OfflineReadinessEvaluator`, `OfflineReadinessViewModel`, `OfflineReadinessScreen`) checking bundled `efficientdet_lite0.tflite` SHA-256, bundled ML Kit OCR probe, installed offline TTS voices (`Voice.isNetworkConnectionRequired`), offline/airplane-mode speech recognition & GPS/compass graceful degradation, and zero temp frame retention
- [x] Implement `PrivacyScreen` clearly documenting zero `INTERNET` permission, zero background tracking, temporary camera frames, user-initiated external intents, and local data deletion

### Phase 6: Build Verification, QA Audit & Testing
- [x] Complete comprehensive 20-point QA, accessibility, performance, and lifecycle audit and resolve reproducible bugs (pre-bitmap frame busy check & `85 ms` throttle, `640px` nav bitmap cap, main-thread CameraX `unbindAll()`, `ON_STOP` GPS/compass teardown, one-shot voice signal consumption & pending OCR scan fix, post-stop async callback guard, `activeUtteranceId` TTS race fix, explicit `Locale.US` formatting, Compose `Modifier` ordering)
- [x] Write JVM unit tests covering `OfflineReadinessEvaluator` & airplane-mode fallback / `TextSizePreference` typography scaling, `EmergencyAssistanceHelper` (contact validation, location freshness, location-sharing message format, dial/SMS URIs, anti-repeat `EmergencyRequestGuard`), `ExternalNavigationHelper` (URL encoding, walking URLs, URIs), `DestinationQueryResolver`, `GeoNavigationMath`, `VoiceCommandProcessor`, `SpeechCapabilityEvaluator`, `TextChunker` / `ChunkedReadingController`, `ReadingOrderReconstructor`, `FrameQualityAnalyzer`, `NavigationEngine`, `SpatialHazardAssessor`, `OverlayCoordinateMapper`, `FrameRateCalculator`, `CooldownTracker`, `CameraSessionCoordinator`, `PermissionEvaluator`, and `ImageTransformMath`
- [x] Write Android instrumented tests (`EfficientDetInstrumentedTest`, `ReadingAssistantInstrumentedTest`, `EmergencyModuleInstrumentedTest`, `LocalStorageAndOfflineInstrumentedTest`)
- [x] Benchmark real TFLite inference directly on bundled `app/src/main/assets/models/efficientdet_lite0.tflite` (50-run XNNPACK CPU benchmark: `51.91 ms` mean / `19.26 FPS` ceiling; `Precision=1.0000`, `Recall=0.7500` on bundled sample classes) and publish honest [TEST_REPORT.md](TEST_REPORT.md)
- [x] Polish adaptive launcher icon (`mipmap-anydpi/ic_launcher.xml`, `ic_launcher_round.xml`, Charcoal & Warm White vector foreground + monochrome icon), clean unused strings, and accessible loading indicators (`SplashScreen`, `ReadingAssistScreen`, `CameraPreviewContainer`)
- [x] Run `./gradlew clean assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest assembleRelease` with zero errors (`0` Lint errors / `5` warnings; `43/43` JVM unit tests passing across 18 suites, 0 skipped, 0 failures; `app-debug.apk`: `103,216,180` bytes; `app-release-unsigned.apk`: `95,645,881` bytes)
- [x] Complete delivery documentation: [README.md](README.md), [MODEL_CARD.md](MODEL_CARD.md), [TEST_REPORT.md](TEST_REPORT.md), [PROJECT_STATUS.md](PROJECT_STATUS.md), [INSTALLATION_GUIDE.md](INSTALLATION_GUIDE.md), and [FINAL_VERIFICATION_REPORT.md](FINAL_VERIFICATION_REPORT.md)

### Phase 7 (V2): Global Voice-First Architecture & Foreground "Hey BlindNav" Wake Word
- [x] Bundle offline Apache 2.0 Vosk model (`app/src/main/assets/models/vosk-model-small-en-us`, dependency `com.alphacephei:vosk-android:0.3.75`) for foreground-only `"Hey BlindNav"` wake-word detection without looping Android `SpeechRecognizer`
- [x] Implement centralized `GlobalVoiceAssistant`, `WakeWordDetector`, `AudioFeedbackManager`, `VoiceIntentParser`, `ConversationStateManager`, `VoiceCommandDispatcher`, and `GlobalAssistantViewModel` with assistant states (`Ready`, `Listening`, `Processing`, `Speaking`, `Error`, `MicrophoneUnavailable`), TTS echo suppression, earcon/haptic cues, startup announcement (`"Welcome to BlindNav. I'm ready. Say Hey BlindNav or use the microphone to begin."`), conversational confirmations, and dynamic natural-language destination parsing
- [x] Wire sticky accessible `GlobalVoiceControlBar` across every screen in `BlindNavNavHost`, add wake-word preference toggle in DataStore / `SettingsScreen`, and include wake-word readiness check in `OfflineReadinessChecker`
- [x] Add JVM unit tests (`VoiceIntentParserTest`, `ConversationStateManagerTest`, `WakeWordMatcherTest`) and verify `assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest` passing (`54/54` unit tests across `21` suites, `0` failures, `0` errors, `0` skipped; `0` Lint errors / `62` warnings; `app-debug.apk`: `175,945,835` bytes; live emulator/device install NOT TESTED — `0` ADB devices attached during build)

---

## Known Limitations & Unresolved Issues
- **Emulator ABI Compatibility (`connectedDebugAndroidTest`):** All four locally installed AVDs (`Medium_Phone_API_35`, `Pixel_4_XL_API_33`, `Small_Phone_API_33`, `flutter_emulator`) are `x86_64`-only, whereas `com.google.mediapipe:tasks-vision:0.10.14` distributes `arm64-v8a`, `armeabi-v7a`, and `x86` native libraries (no `x86_64` `.so`). `app/build.gradle.kts` configures `abiFilters` to `arm64-v8a`, `armeabi-v7a`, and `x86` so all native libraries align on physical ARM devices and `x86` emulators; consequently, running `connectedDebugAndroidTest` on `x86_64`-only AVDs reports `No compatible devices connected` until tested on a physical ARM device or `x86`/`arm64-v8a` emulator.
- **External Map Routing Dependency:** Turn-by-turn walking route guidance relies on external map applications (Google Maps or browser fallback) when internet connectivity is present; offline mode provides only compass heading and straight-line bearing/distance to saved GPS destinations. Camera obstacle detection does not run in the background after switching to an external navigation app.
- **On-Device Speech Recognition Availability:** Android `SpeechRecognizer.createOnDeviceSpeechRecognizer` requires Android 12+ (API 31+) and an installed offline speech pack; devices without it use the explicitly disclosed system recognizer fallback (`SpeechRecognitionCapability.ONLINE_FALLBACK`).
- **OCR Script Support:** Bundled ML Kit Text Recognition (`16.0.1`) supports Latin-script languages offline (including English); non-Latin scripts are not recognized by this bundled model.
- **Hardware Sensor Verification:** Live rear-camera frames, microphone audio capture, flash unit, Photo Picker UI, cellular dialer, GPS fix, compass sensors, hardware vibrator waveforms, external Maps intent launching, and TalkBack exploration require runtime testing on physical hardware.
- **Git Working Tree:** Initial `git init` and `.gitignore` are configured, though commits could not write `.git/index.lock` inside the sandbox; changes are ready to commit locally.
