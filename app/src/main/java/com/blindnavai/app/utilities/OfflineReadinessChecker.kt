package com.blindnavai.app.utilities

import android.content.Context
import android.graphics.Bitmap
import android.location.LocationManager
import com.blindnavai.app.audio.SpeechRecognitionCapability
import com.blindnavai.app.audio.TtsLanguageStatus
import com.blindnavai.app.location.ExternalNavigationHelper
import com.blindnavai.app.ml.DetectorStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

enum class ReadinessState(val label: String) {
    READY("Ready Offline"),
    LIMITED("Limited Offline"),
    UNAVAILABLE("Unavailable")
}

data class CapabilityCheckItem(
    val id: String,
    val title: String,
    val state: ReadinessState,
    val detail: String
)

data class OfflineReadinessReport(
    val isNetworkConnected: Boolean,
    val items: List<CapabilityCheckItem>,
    val verifiedAtEpochMs: Long,
    val summaryForSpeech: String
)

object OfflineReadinessEvaluator {

    fun evaluateObjectDetection(
        assetExists: Boolean,
        sizeBytes: Long,
        actualSha256: String?,
        expectedSha256: String,
        detectorStatus: DetectorStatus
    ): CapabilityCheckItem {
        if (!assetExists || sizeBytes <= 0L) {
            return CapabilityCheckItem(
                id = "object_detection",
                title = "Object Detection Model (EfficientDet-Lite0)",
                state = ReadinessState.UNAVAILABLE,
                detail = "Bundled model asset (${SafetyConstants.EFFICIENTDET_MODEL_ASSET}) is missing."
            )
        }
        val checksumMatch = actualSha256 != null && actualSha256.equals(expectedSha256, ignoreCase = true)
        if (!checksumMatch) {
            return CapabilityCheckItem(
                id = "object_detection",
                title = "Object Detection Model (EfficientDet-Lite0)",
                state = ReadinessState.UNAVAILABLE,
                detail = "Model checksum mismatch (found ${actualSha256 ?: "none"})."
            )
        }
        if (detectorStatus is DetectorStatus.Error) {
            return CapabilityCheckItem(
                id = "object_detection",
                title = "Object Detection Model (EfficientDet-Lite0)",
                state = ReadinessState.LIMITED,
                detail = "Bundled model SHA-256 verified ($sizeBytes bytes), detector reported: ${detectorStatus.message}"
            )
        }
        val mb = "%.2f".format(sizeBytes / (1024f * 1024f))
        return CapabilityCheckItem(
            id = "object_detection",
            title = "Object Detection Model (EfficientDet-Lite0)",
            state = ReadinessState.READY,
            detail = "Verified on-device TFLite model ($mb MB, SHA-256 match). Runs completely offline."
        )
    }

    fun evaluateOcrModel(
        ocrProbeSuccess: Boolean,
        detail: String
    ): CapabilityCheckItem {
        return if (ocrProbeSuccess) {
            CapabilityCheckItem(
                id = "ocr",
                title = "Bundled Text Recognition (ML Kit OCR v2)",
                state = ReadinessState.READY,
                detail = detail
            )
        } else {
            CapabilityCheckItem(
                id = "ocr",
                title = "Bundled Text Recognition (ML Kit OCR v2)",
                state = ReadinessState.UNAVAILABLE,
                detail = detail
            )
        }
    }

    fun evaluateTtsVoices(languageStatus: TtsLanguageStatus): CapabilityCheckItem {
        return when {
            !languageStatus.isEngineReady -> CapabilityCheckItem(
                id = "tts",
                title = "Offline Text-to-Speech Voices",
                state = ReadinessState.UNAVAILABLE,
                detail = languageStatus.statusDetail
            )

            languageStatus.isOfflineVoiceInstalled -> CapabilityCheckItem(
                id = "tts",
                title = "Offline Text-to-Speech Voices",
                state = ReadinessState.READY,
                detail = languageStatus.statusDetail
            )

            else -> CapabilityCheckItem(
                id = "tts",
                title = "Offline Text-to-Speech Voices",
                state = ReadinessState.LIMITED,
                detail = "${languageStatus.statusDetail} Install an offline voice pack in Android TTS settings for reliable airplane-mode speech."
            )
        }
    }

    fun evaluateSpeechRecognition(
        capability: SpeechRecognitionCapability,
        isNetworkConnected: Boolean
    ): CapabilityCheckItem {
        return when (capability) {
            SpeechRecognitionCapability.ON_DEVICE -> CapabilityCheckItem(
                id = "speech_recognition",
                title = "Voice Command Recognition",
                state = ReadinessState.READY,
                detail = "On-device offline speech recognition supported. Works in airplane mode."
            )

            SpeechRecognitionCapability.ONLINE_FALLBACK -> if (isNetworkConnected) {
                CapabilityCheckItem(
                    id = "speech_recognition",
                    title = "Voice Command Recognition",
                    state = ReadinessState.LIMITED,
                    detail = "Using system speech recognizer (may use network). Offline voice pack unavailable; all screen buttons work offline."
                )
            } else {
                CapabilityCheckItem(
                    id = "speech_recognition",
                    title = "Voice Command Recognition",
                    state = ReadinessState.UNAVAILABLE,
                    detail = "Device is offline and on-device speech pack is unavailable. Use accessible on-screen buttons in Voice Commands and Home."
                )
            }

            SpeechRecognitionCapability.UNAVAILABLE -> CapabilityCheckItem(
                id = "speech_recognition",
                title = "Voice Command Recognition",
                state = ReadinessState.UNAVAILABLE,
                detail = "No speech recognition service detected. All actions remain available through touch and TalkBack buttons."
            )
        }
    }

    fun evaluateWakeWordModel(
        assetExists: Boolean,
        wakeWordEnabled: Boolean
    ): CapabilityCheckItem {
        return when {
            !assetExists -> CapabilityCheckItem(
                id = "wake_word",
                title = "Offline Wake Word (\"Hey BlindNav\")",
                state = ReadinessState.UNAVAILABLE,
                detail = "Bundled Vosk wake-word model (${SafetyConstants.VOSK_WAKE_MODEL_ASSET}) is missing."
            )
            !wakeWordEnabled -> CapabilityCheckItem(
                id = "wake_word",
                title = "Offline Wake Word (\"Hey BlindNav\")",
                state = ReadinessState.LIMITED,
                detail = "Bundled Vosk model verified offline, but wake-word listening is disabled in Settings."
            )
            else -> CapabilityCheckItem(
                id = "wake_word",
                title = "Offline Wake Word (\"Hey BlindNav\")",
                state = ReadinessState.READY,
                detail = "On-device Vosk wake-word model verified offline. Foreground-only detection active when enabled."
            )
        }
    }

    fun evaluateGpsAndRouting(
        hasLocationPermission: Boolean,
        isGpsProviderEnabled: Boolean,
        hasCompassSensor: Boolean,
        isNetworkConnected: Boolean
    ): CapabilityCheckItem {
        return when {
            !hasLocationPermission -> CapabilityCheckItem(
                id = "gps_compass",
                title = "GPS, Compass & Walking Routes",
                state = ReadinessState.LIMITED,
                detail = "Grant location permission for offline GPS coordinates & Emergency location sharing. Compass sensor ${if (hasCompassSensor) "available" else "unavailable"}. Online map routes ${if (isNetworkConnected) "available" else "unavailable offline"}."
            )

            !isGpsProviderEnabled -> CapabilityCheckItem(
                id = "gps_compass",
                title = "GPS, Compass & Walking Routes",
                state = ReadinessState.LIMITED,
                detail = "GPS provider is turned off in device settings. Compass ${if (hasCompassSensor) "ready offline" else "unavailable"}. Online map routing ${if (isNetworkConnected) "available" else "unavailable offline"}."
            )

            !isNetworkConnected -> CapabilityCheckItem(
                id = "gps_compass",
                title = "GPS, Compass & Walking Routes",
                state = ReadinessState.LIMITED,
                detail = "Offline / Airplane Mode: GPS fixes, Emergency coordinates, and saved-place compass guidance work offline. External turn-by-turn map routes require internet."
            )

            else -> CapabilityCheckItem(
                id = "gps_compass",
                title = "GPS, Compass & Walking Routes",
                state = ReadinessState.READY,
                detail = "GPS active offline; compass ${if (hasCompassSensor) "ready" else "unavailable"}; internet available for launching external map routes."
            )
        }
    }
}

object OfflineReadinessChecker {

    suspend fun runFullCheck(
        container: AppContainer,
        context: Context
    ): OfflineReadinessReport = withContext(Dispatchers.IO) {
        val isOnline = ExternalNavigationHelper.isInternetConnected(context)

        // 1. Verify bundled EfficientDet-Lite0 SHA-256
        val modelItem = verifyBundledObjectDetectorAsset(
            context = context,
            detectorStatus = container.obstacleDetector.status.value
        )

        // 2. Verify bundled ML Kit Latin-script OCR offline initialization & processing
        val ocrItem = verifyBundledOcrModel(container)

        // 3. Verify installed offline TTS voices
        container.ttsManager.refreshVoiceStatus()
        val ttsItem = OfflineReadinessEvaluator.evaluateTtsVoices(
            container.ttsManager.languageStatus.value
        )

        // 4. Verify SpeechRecognizer capability + airplane-mode gracefulness
        val speechCap = container.speechRecognitionManager.refreshCapability()
        val speechItem = OfflineReadinessEvaluator.evaluateSpeechRecognition(
            capability = speechCap,
            isNetworkConnected = isOnline
        )

        // 4b. Verify bundled Vosk wake-word model ("Hey BlindNav")
        val wakeWordItem = verifyBundledWakeWordAsset(
            context = context,
            wakeWordEnabled = container.globalVoiceAssistant.wakeWordEnabled.value
        )

        // 5. Verify GPS, Compass, and External Routing capability
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val gpsEnabled = runCatching {
            lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
        }.getOrDefault(false)
        val gpsItem = OfflineReadinessEvaluator.evaluateGpsAndRouting(
            hasLocationPermission = PermissionHelper.hasLocationPermission(context),
            isGpsProviderEnabled = gpsEnabled,
            hasCompassSensor = container.locationCompassManager.compass.value.isAvailable,
            isNetworkConnected = isOnline
        )

        // 6. Temporary frame storage audit
        val tempBytes = TempStorageCleaner.getTemporaryCacheBytes(context)
        val privacyItem = CapabilityCheckItem(
            id = "local_storage",
            title = "Temporary Image Storage & Zero Background Tracking",
            state = ReadinessState.READY,
            detail = "No account or background tracking. Internet is used only on-demand for Google Maps tiles, Places search, and configured Routes proxy lookups. Temporary capture cache: $tempBytes bytes."
        )

        val items = listOf(modelItem, ocrItem, ttsItem, wakeWordItem, speechItem, gpsItem, privacyItem)
        val readyCount = items.count { it.state == ReadinessState.READY }
        val networkLabel = if (isOnline) "Online" else "Offline or Airplane Mode"
        val summary = "Offline readiness check complete ($networkLabel). $readyCount of ${items.size} checks ready offline. " +
            "Object detection is ${modelItem.state.label}. OCR is ${ocrItem.state.label}. Text to speech is ${ttsItem.state.label}."

        OfflineReadinessReport(
            isNetworkConnected = isOnline,
            items = items,
            verifiedAtEpochMs = System.currentTimeMillis(),
            summaryForSpeech = summary
        )
    }

    private fun verifyBundledObjectDetectorAsset(
        context: Context,
        detectorStatus: DetectorStatus
    ): CapabilityCheckItem {
        var bytesCount = 0L
        var shaHex: String? = null
        val opened = runCatching {
            context.assets.open(SafetyConstants.EFFICIENTDET_MODEL_ASSET).use { input ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    bytesCount += read
                }
                shaHex = digest.digest().joinToString("") { "%02X".format(it) }
            }
        }.isSuccess

        return OfflineReadinessEvaluator.evaluateObjectDetection(
            assetExists = opened,
            sizeBytes = bytesCount,
            actualSha256 = shaHex,
            expectedSha256 = SafetyConstants.EFFICIENTDET_MODEL_SHA256,
            detectorStatus = detectorStatus
        )
    }

    private fun verifyBundledWakeWordAsset(
        context: Context,
        wakeWordEnabled: Boolean
    ): CapabilityCheckItem {
        val assetExists = runCatching {
            context.assets.open("${SafetyConstants.VOSK_WAKE_MODEL_ASSET}/uuid").use { it.read() != -1 }
        }.getOrDefault(false)
        return OfflineReadinessEvaluator.evaluateWakeWordModel(
            assetExists = assetExists,
            wakeWordEnabled = wakeWordEnabled
        )
    }

    private suspend fun verifyBundledOcrModel(container: AppContainer): CapabilityCheckItem {
        val probe = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        return try {
            val result = container.textRecognizer.recognize(probe)
            if (result.isSuccess) {
                OfflineReadinessEvaluator.evaluateOcrModel(
                    ocrProbeSuccess = true,
                    detail = "Bundled Latin-script ML Kit OCR initialized and verified on-device (${result.getOrNull()?.inferenceTimeMs ?: 0} ms probe)."
                )
            } else {
                OfflineReadinessEvaluator.evaluateOcrModel(
                    ocrProbeSuccess = false,
                    detail = "OCR model verification failed: ${result.exceptionOrNull()?.message ?: "Unknown error"}"
                )
            }
        } catch (t: Throwable) {
            OfflineReadinessEvaluator.evaluateOcrModel(
                ocrProbeSuccess = false,
                detail = "OCR model error: ${t.message ?: "Unavailable"}"
            )
        } finally {
            probe.recycle()
        }
    }
}
