package com.blindnavai.app.ml

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blindnavai.app.utilities.SafetyConstants
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test exercising the real bundled EfficientDet-Lite0 TFLite model
 * via MediaPipe Tasks Vision on real sample images.
 */
@RunWith(AndroidJUnit4::class)
class EfficientDetInstrumentedTest {

    private lateinit var detector: EfficientDetObstacleDetector

    @Before
    fun setUp() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        detector = EfficientDetObstacleDetector(targetContext)
    }

    @After
    fun tearDown() {
        detector.close()
    }

    @Test
    fun detectImage_onGraceHopperSample_detectsPersonWithValidBox() {
        val bitmap = loadSampleBitmap("sample_images/grace_hopper.jpg")
        try {
            val result = detector.detectImage(
                bitmap = bitmap,
                scoreThreshold = SafetyConstants.DEFAULT_OBSTACLE_CONFIDENCE,
                preferHardwareAcceleration = false
            )
            assertTrue("Expected successful inference: ${result.exceptionOrNull()}", result.isSuccess)
            val analysis = result.getOrThrow()

            assertEquals(DetectorDelegate.CPU, analysis.delegateUsed)
            assertTrue(analysis.timestampMs > 0L)
            assertTrue(
                "Expected person detection in grace_hopper.jpg, got: ${analysis.obstacles.map { it.label }}",
                analysis.obstacles.any { it.label.equals("person", ignoreCase = true) && it.confidence >= 0.5f }
            )
            val person = analysis.obstacles.first { it.label.equals("person", ignoreCase = true) }
            assertTrue(person.box.width > 0.1f && person.box.height > 0.1f)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun detectImage_onCatAndDogSample_detectsAnimalClasses() {
        val bitmap = loadSampleBitmap("sample_images/cat_and_dog.jpg")
        try {
            val result = detector.detectImage(
                bitmap = bitmap,
                scoreThreshold = SafetyConstants.DEFAULT_OBSTACLE_CONFIDENCE,
                preferHardwareAcceleration = false
            )
            assertTrue("Expected successful inference: ${result.exceptionOrNull()}", result.isSuccess)
            val analysis = result.getOrThrow()

            val labels = analysis.obstacles.map { it.label.lowercase() }
            assertTrue(
                "Expected cat or dog detection in cat_and_dog.jpg, got: $labels",
                labels.contains("dog") || labels.contains("cat")
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun detectImage_withNearImpossibleThreshold_filtersAllDetections() {
        val bitmap = loadSampleBitmap("sample_images/cat_and_dog.jpg")
        try {
            val result = detector.detectImage(
                bitmap = bitmap,
                scoreThreshold = 0.999f,
                preferHardwareAcceleration = false
            )
            assertTrue(result.isSuccess)
            assertTrue(result.getOrThrow().obstacles.isEmpty())
        } finally {
            bitmap.recycle()
        }
    }

    private fun loadSampleBitmap(assetPath: String): Bitmap {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        return testContext.assets.open(assetPath).use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: error("Failed to decode sample asset: $assetPath")
    }
}
