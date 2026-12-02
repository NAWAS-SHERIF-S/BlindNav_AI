# BlindNav AI – Installation & Release Signing Guide

**Application ID:** `com.blindnavai.app`  
**Minimum Android Version:** Android 8.0 (API 26)  
**Target Android Version:** Android 14 (API 34)  
**Supported Native ABIs:** `arm64-v8a`, `armeabi-v7a`, `x86`

---

## 1. Output Artifacts

| Artifact | Path | Notes |
| --- | --- | --- |
| Installable Debug APK | `app/build/outputs/apk/debug/app-debug.apk` | Signed with Android debug keystore; ready to install directly via ADB or device file manager (`103,216,180` bytes) |
| Unsigned Release APK | `app/build/outputs/apk/release/app-release-unsigned.apk` | Un-signed release build (`95,645,881` bytes); must be signed before Android installation |
| Android Test APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | Compiled instrumentation test suite (`1,131,029` bytes) |
| Bundled ML Model | `app/src/main/assets/models/efficientdet_lite0.tflite` | Embedded directly in APK (`4,602,795` bytes; zero download required) |

---

## 2. Installing the Debug APK on a Physical Android Device

### Option A: Using ADB (Recommended for Developers)
1. Enable **Developer Options** and **USB Debugging** on your Android phone (`arm64-v8a` or `armeabi-v7a`).
2. Connect the phone via USB and confirm authorization:
   ```powershell
   adb devices -l
   ```
3. Install the debug APK:
   ```powershell
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   ```
4. Launch the app:
   ```powershell
   adb shell am start -n com.blindnavai.app/.MainActivity
   ```

### Option B: Direct Device Installation (APK Transfer)
1. Copy `app/build/outputs/apk/debug/app-debug.apk` to the phone's Downloads folder.
2. Open the `.apk` file in the Files app and allow installation from your file manager when prompted.

> **Emulator Note:** Pure `x86_64`-only AVDs without `arm64-v8a` / `x86` ABI support are incompatible with MediaPipe Tasks Vision `0.10.14` native `.so` libraries (`abiFilters` targets `arm64-v8a`, `armeabi-v7a`, and `x86`). Use a physical ARM Android phone or an `x86`/`arm64-v8a` image.

---

## 3. Recommended First-Time Setup on Device

1. **TalkBack:** BlindNav AI works with Android TalkBack (`Settings > Accessibility > TalkBack`).
2. **Offline Text-to-Speech Voice Pack:**
   - Open `Offline Status` in BlindNav AI to check installed offline TTS voices.
   - If offline speech is limited, tap **Android TTS Settings** (`Settings > Accessibility > Text-to-speech output`) and download your preferred offline voice data.
3. **Offline Speech Recognition (Android 12+ / API 31+ Optional):**
   - For airplane-mode voice commands, download an offline speech recognition language pack under Google / Android Voice Settings. If unavailable, all actions remain accessible via touch and TalkBack buttons.
4. **Runtime Permissions:** Camera, Microphone, and Location permissions are requested only when needed (Navigation, Reading, Push-to-Talk Voice, GPS Navigation, Emergency Location).

---

## 4. Signing the Release APK (Never Commit Secrets)

Because release keystores are private credentials, `app/build.gradle.kts` produces an **unsigned** release artifact (`app/build/outputs/apk/release/app-release-unsigned.apk`). Follow these steps locally when preparing a signed release build:

### Step 1: Generate a Private Release Keystore (Once)
Run outside the repository (do **not** save `.jks` / `.keystore` files inside Git):
```powershell
keytool -genkeypair -v -keystore "$env:USERPROFILE\blindnav-release.jks" `
  -keyalg RSA -keysize 2048 -validity 10000 -alias blindnav-release
```

### Step 2: Zipalign & Sign with Android SDK `apksigner`
Locate Android SDK `build-tools\34.0.0` (or `35.0.0` / `36.0.0`):
```powershell
$bt = "$env:LOCALAPPDATA\Android\Sdk\build-tools\34.0.0"

& "$bt\zipalign.exe" -p -f -v 4 `
  app\build\outputs\apk\release\app-release-unsigned.apk `
  blindnav-release-aligned.apk

& "$bt\apksigner.bat" sign `
  --ks "$env:USERPROFILE\blindnav-release.jks" `
  --ks-key-alias blindnav-release `
  --out blindnav-release-signed.apk `
  blindnav-release-aligned.apk

& "$bt\apksigner.bat" verify --verbose blindnav-release-signed.apk
```

### Step 3: Install the Signed Release APK
```powershell
adb install -r blindnav-release-signed.apk
```
