package com.blindnavai.app.utilities

import android.speech.tts.TextToSpeech
import com.blindnavai.app.audio.SpeechRecognitionCapability
import com.blindnavai.app.audio.TtsLanguageHelper
import com.blindnavai.app.audio.TtsLanguageStatus
import com.blindnavai.app.data.local.TextSizePreference
import com.blindnavai.app.ml.DetectorStatus
import com.blindnavai.app.ui.theme.createBlindNavTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class OfflineReadinessEvaluatorTest {

    @Test
    fun evaluateObjectDetection_verifiesAssetAndSha256() {
        val ready = OfflineReadinessEvaluator.evaluateObjectDetection(
            assetExists = true,
            sizeBytes = 4_602_795L,
            actualSha256 = SafetyConstants.EFFICIENTDET_MODEL_SHA256.lowercase(),
            expectedSha256 = SafetyConstants.EFFICIENTDET_MODEL_SHA256,
            detectorStatus = DetectorStatus.Uninitialized
        )
        assertEquals(ReadinessState.READY, ready.state)

        val mismatch = OfflineReadinessEvaluator.evaluateObjectDetection(
            assetExists = true,
            sizeBytes = 4_602_795L,
            actualSha256 = "0000",
            expectedSha256 = SafetyConstants.EFFICIENTDET_MODEL_SHA256,
            detectorStatus = DetectorStatus.Uninitialized
        )
        assertEquals(ReadinessState.UNAVAILABLE, mismatch.state)

        val error = OfflineReadinessEvaluator.evaluateObjectDetection(
            assetExists = true,
            sizeBytes = 4_602_795L,
            actualSha256 = SafetyConstants.EFFICIENTDET_MODEL_SHA256,
            expectedSha256 = SafetyConstants.EFFICIENTDET_MODEL_SHA256,
            detectorStatus = DetectorStatus.Error("Init failed")
        )
        assertEquals(ReadinessState.LIMITED, error.state)
    }

    @Test
    fun evaluateAirplaneMode_handlesUnavailableSpeechAndOfflineGpsGracefully() {
        val offlineSpeechFallback = OfflineReadinessEvaluator.evaluateSpeechRecognition(
            capability = SpeechRecognitionCapability.ONLINE_FALLBACK,
            isNetworkConnected = false
        )
        assertEquals(ReadinessState.UNAVAILABLE, offlineSpeechFallback.state)
        assertTrue(offlineSpeechFallback.detail.contains("on-screen buttons"))

        val onDeviceSpeechOffline = OfflineReadinessEvaluator.evaluateSpeechRecognition(
            capability = SpeechRecognitionCapability.ON_DEVICE,
            isNetworkConnected = false
        )
        assertEquals(ReadinessState.READY, onDeviceSpeechOffline.state)

        val airplaneModeGps = OfflineReadinessEvaluator.evaluateGpsAndRouting(
            hasLocationPermission = true,
            isGpsProviderEnabled = true,
            hasCompassSensor = true,
            isNetworkConnected = false
        )
        assertEquals(ReadinessState.LIMITED, airplaneModeGps.state)
        assertTrue(airplaneModeGps.detail.contains("Airplane Mode"))
        assertTrue(airplaneModeGps.detail.contains("compass guidance work offline"))
    }

    @Test
    fun evaluateTtsVoicesAndLocaleResolution_workCorrectly() {
        assertEquals(Locale.UK, TtsLanguageHelper.resolveLocale("en-GB", Locale.US))
        assertEquals(Locale.US, TtsLanguageHelper.resolveLocale("", Locale.US))
        assertTrue(TtsLanguageHelper.isAvailabilitySupported(TextToSpeech.LANG_AVAILABLE))
        assertFalse(TtsLanguageHelper.isAvailabilitySupported(TextToSpeech.LANG_MISSING_DATA))

        val offlineReady = OfflineReadinessEvaluator.evaluateTtsVoices(
            TtsLanguageStatus(
                isEngineReady = true,
                isOfflineVoiceInstalled = true,
                installedOfflineVoiceCount = 4,
                statusDetail = "Installed offline voice"
            )
        )
        assertEquals(ReadinessState.READY, offlineReady.state)

        val missingOffline = OfflineReadinessEvaluator.evaluateTtsVoices(
            TtsLanguageStatus(
                isEngineReady = true,
                isOfflineVoiceInstalled = false,
                installedOfflineVoiceCount = 0,
                statusDetail = "Network voice only"
            )
        )
        assertEquals(ReadinessState.LIMITED, missingOffline.state)
    }

    @Test
    fun textSizePreference_scalesTypographyProportionally() {
        val normal = createBlindNavTypography(TextSizePreference.NORMAL.scaleFactor)
        val extraLarge = createBlindNavTypography(TextSizePreference.EXTRA_LARGE.scaleFactor)
        assertTrue(extraLarge.bodyLarge.fontSize.value > normal.bodyLarge.fontSize.value)
        assertEquals(18f * 1.30f, extraLarge.bodyLarge.fontSize.value, 0.01f)
    }
}
