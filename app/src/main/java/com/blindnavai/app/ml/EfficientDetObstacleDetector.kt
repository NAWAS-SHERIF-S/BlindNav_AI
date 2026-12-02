package com.blindnavai.app.ml

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.blindnavai.app.utilities.SafetyConstants
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetectorResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Real on-device MediaPipe Tasks Vision ObjectDetector backed by the bundled
 * COCO-trained EfficientDet-Lite0 model (`models/efficientdet_lite0.tflite`).
 *
 * Supports:
 * - Asynchronous non-blocking [RunningMode.LIVE_STREAM] inference (`detectLiveStreamAsync`)
 * - Deterministic [RunningMode.IMAGE] inference (`detectImage`) for static sample tests
 * - Reliable CPU default with optional GPU acceleration and automatic CPU fallback
 */
class EfficientDetObstacleDetector(context: Context) {

    private val appContext = context.applicationContext
    private val lock = Any()

    private var liveDetector: ObjectDetector? = null
    private var imageDetector: ObjectDetector? = null
    private var liveThreshold: Float = SafetyConstants.DEFAULT_OBSTACLE_CONFIDENCE
    private var livePreferGpu: Boolean = false
    private var imageThreshold: Float = SafetyConstants.DEFAULT_OBSTACLE_CONFIDENCE
    private var imagePreferGpu: Boolean = false
    private var activeDelegate: DetectorDelegate = DetectorDelegate.CPU

    private var lastSubmittedTimestampMs: Long = 0L
    private var pendingStartUptimeMs: Long = 0L
    private var pendingBitmap: Bitmap? = null
    private var pendingCallback: ((Result<ObstacleAnalysisResult>) -> Unit)? = null

    private val _status = MutableStateFlow<DetectorStatus>(DetectorStatus.Uninitialized)
    val status: StateFlow<DetectorStatus> = _status.asStateFlow()

    fun isBusy(): Boolean = synchronized(lock) { pendingBitmap != null }

    fun detectLiveStreamAsync(
        bitmap: Bitmap,
        frameTimestampMs: Long,
        scoreThreshold: Float,
        preferHardwareAcceleration: Boolean,
        onResult: (Result<ObstacleAnalysisResult>) -> Unit
    ): Boolean {
        val clampedThreshold = scoreThreshold.coerceIn(0.20f, 0.90f)
        val initResult = ensureLiveDetector(clampedThreshold, preferHardwareAcceleration)
        if (initResult.isFailure) {
            bitmap.recycle()
            onResult(
                Result.failure(
                    initResult.exceptionOrNull()
                        ?: IllegalStateException("EfficientDet-Lite0 live detector unavailable.")
                )
            )
            return false
        }

        val detector = synchronized(lock) {
            if (pendingBitmap != null) {
                return@synchronized null
            }
            val safeTimestamp = maxOf(frameTimestampMs, lastSubmittedTimestampMs + 1L)
            lastSubmittedTimestampMs = safeTimestamp
            pendingStartUptimeMs = SystemClock.uptimeMillis()
            pendingBitmap = bitmap
            pendingCallback = onResult
            liveDetector to safeTimestamp
        } ?: run {
            bitmap.recycle()
            return false
        }

        val (activeDetector, safeTimestamp) = detector
        if (activeDetector == null) {
            clearPendingAndRecycle()?.invoke(
                Result.failure(IllegalStateException("ObjectDetector is not initialized."))
            )
            return false
        }

        return try {
            val mpImage = BitmapImageBuilder(bitmap).build()
            activeDetector.detectAsync(mpImage, safeTimestamp)
            true
        } catch (t: Throwable) {
            val callback = clearPendingAndRecycle()
            _status.value = DetectorStatus.Error(t.message ?: "Live inference submission failed.")
            callback?.invoke(Result.failure(t))
            false
        }
    }

    /**
     * Synchronous [RunningMode.IMAGE] inference intended for deterministic static-image
     * execution and on-device sample image tests.
     */
    fun detectImage(
        bitmap: Bitmap,
        scoreThreshold: Float = SafetyConstants.DEFAULT_OBSTACLE_CONFIDENCE,
        preferHardwareAcceleration: Boolean = false
    ): Result<ObstacleAnalysisResult> = synchronized(lock) {
        val clampedThreshold = scoreThreshold.coerceIn(0.20f, 0.90f)
        val initResult = ensureImageDetector(clampedThreshold, preferHardwareAcceleration)
        if (initResult.isFailure) {
            return Result.failure(
                initResult.exceptionOrNull()
                    ?: IllegalStateException("EfficientDet-Lite0 image detector unavailable.")
            )
        }

        val activeDetector = imageDetector
            ?: return Result.failure(IllegalStateException("Image ObjectDetector is not initialized."))

        return runCatching {
            val startMs = SystemClock.elapsedRealtime()
            val mpImage = BitmapImageBuilder(bitmap).build()
            val result = activeDetector.detect(mpImage)
            val elapsedMs = SystemClock.elapsedRealtime() - startMs
            buildAnalysisResult(
                result = result,
                imageWidth = bitmap.width,
                imageHeight = bitmap.height,
                inferenceTimeMs = elapsedMs,
                timestampMs = SystemClock.uptimeMillis(),
                delegate = activeDelegate
            )
        }.onFailure { error ->
            _status.value = DetectorStatus.Error(error.message ?: "Image inference failed.")
        }
    }

    private fun ensureLiveDetector(
        scoreThreshold: Float,
        preferHardwareAcceleration: Boolean
    ): Result<Unit> = synchronized(lock) {
        if (liveDetector != null &&
            abs(liveThreshold - scoreThreshold) < 0.02f &&
            livePreferGpu == preferHardwareAcceleration
        ) {
            return Result.success(Unit)
        }

        runCatching { liveDetector?.close() }
        liveDetector = null
        liveThreshold = scoreThreshold
        livePreferGpu = preferHardwareAcceleration

        return createDetectorWithFallback(
            runningMode = RunningMode.LIVE_STREAM,
            scoreThreshold = scoreThreshold,
            preferHardwareAcceleration = preferHardwareAcceleration
        ).onSuccess { (detector, delegate, note) ->
            liveDetector = detector
            activeDelegate = delegate
            _status.value = DetectorStatus.Ready(delegate = delegate, note = note)
        }.onFailure { error ->
            _status.value = DetectorStatus.Error(
                error.message ?: "Failed to initialize EfficientDet-Lite0 model."
            )
        }.map { Unit }
    }

    private fun ensureImageDetector(
        scoreThreshold: Float,
        preferHardwareAcceleration: Boolean
    ): Result<Unit> = synchronized(lock) {
        if (imageDetector != null &&
            abs(imageThreshold - scoreThreshold) < 0.02f &&
            imagePreferGpu == preferHardwareAcceleration
        ) {
            return Result.success(Unit)
        }

        runCatching { imageDetector?.close() }
        imageDetector = null
        imageThreshold = scoreThreshold
        imagePreferGpu = preferHardwareAcceleration

        return createDetectorWithFallback(
            runningMode = RunningMode.IMAGE,
            scoreThreshold = scoreThreshold,
            preferHardwareAcceleration = preferHardwareAcceleration
        ).onSuccess { (detector, delegate, note) ->
            imageDetector = detector
            activeDelegate = delegate
            _status.value = DetectorStatus.Ready(delegate = delegate, note = note)
        }.onFailure { error ->
            _status.value = DetectorStatus.Error(
                error.message ?: "Failed to initialize EfficientDet-Lite0 model."
            )
        }.map { Unit }
    }

    private fun createDetectorWithFallback(
        runningMode: RunningMode,
        scoreThreshold: Float,
        preferHardwareAcceleration: Boolean
    ): Result<Triple<ObjectDetector, DetectorDelegate, String?>> {
        if (preferHardwareAcceleration) {
            val gpuAttempt = runCatching {
                buildObjectDetector(
                    runningMode = runningMode,
                    scoreThreshold = scoreThreshold,
                    delegate = Delegate.GPU
                )
            }
            if (gpuAttempt.isSuccess) {
                return Result.success(Triple(gpuAttempt.getOrThrow(), DetectorDelegate.GPU, null))
            }
            val cpuFallback = runCatching {
                buildObjectDetector(
                    runningMode = runningMode,
                    scoreThreshold = scoreThreshold,
                    delegate = Delegate.CPU
                )
            }
            return cpuFallback.map { detector ->
                Triple(
                    detector,
                    DetectorDelegate.CPU,
                    "GPU acceleration unsupported on this device; using CPU."
                )
            }
        }

        return runCatching {
            val detector = buildObjectDetector(
                runningMode = runningMode,
                scoreThreshold = scoreThreshold,
                delegate = Delegate.CPU
            )
            Triple(detector, DetectorDelegate.CPU, null)
        }
    }

    private fun buildObjectDetector(
        runningMode: RunningMode,
        scoreThreshold: Float,
        delegate: Delegate
    ): ObjectDetector {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(SafetyConstants.EFFICIENTDET_MODEL_ASSET)
            .setDelegate(delegate)
            .build()

        val builder = ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(runningMode)
            .setMaxResults(8)
            .setScoreThreshold(scoreThreshold)

        if (runningMode == RunningMode.LIVE_STREAM) {
            builder.setResultListener(::onLiveStreamResult)
            builder.setErrorListener(::onLiveStreamError)
        }

        return ObjectDetector.createFromOptions(appContext, builder.build())
    }

    private fun onLiveStreamResult(result: ObjectDetectorResult, inputImage: MPImage) {
        val width = inputImage.width
        val height = inputImage.height
        val elapsedMs: Long
        val delegateUsed: DetectorDelegate
        val callback: ((Result<ObstacleAnalysisResult>) -> Unit)?

        synchronized(lock) {
            elapsedMs = (SystemClock.uptimeMillis() - pendingStartUptimeMs).coerceAtLeast(0L)
            delegateUsed = activeDelegate
            callback = pendingCallback
            pendingCallback = null
            pendingBitmap?.recycle()
            pendingBitmap = null
        }

        val analysis = buildAnalysisResult(
            result = result,
            imageWidth = width,
            imageHeight = height,
            inferenceTimeMs = elapsedMs,
            timestampMs = result.timestampMs(),
            delegate = delegateUsed
        )
        callback?.invoke(Result.success(analysis))
    }

    private fun onLiveStreamError(error: RuntimeException) {
        val callback = clearPendingAndRecycle()
        val msg = error.message ?: "Live stream inference error."
        _status.value = DetectorStatus.Error(msg)
        callback?.invoke(Result.failure(error))
    }

    private fun clearPendingAndRecycle(): ((Result<ObstacleAnalysisResult>) -> Unit)? = synchronized(lock) {
        val callback = pendingCallback
        pendingCallback = null
        pendingBitmap?.recycle()
        pendingBitmap = null
        callback
    }

    private fun buildAnalysisResult(
        result: ObjectDetectorResult,
        imageWidth: Int,
        imageHeight: Int,
        inferenceTimeMs: Long,
        timestampMs: Long,
        delegate: DetectorDelegate
    ): ObstacleAnalysisResult {
        val rawDetections = result.detections().mapNotNull { detection ->
            val topCategory = detection.categories().maxByOrNull { it.score() } ?: return@mapNotNull null
            val rect = detection.boundingBox()
            val label = topCategory.categoryName().ifBlank { "object" }
            RawObjectDetection(
                label = label,
                confidence = topCategory.score(),
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom
            )
        }

        val assessed = SpatialHazardAssessor.assess(
            rawDetections = rawDetections,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            timestampMs = timestampMs
        )

        return ObstacleAnalysisResult(
            obstacles = assessed,
            primaryAlert = assessed.firstOrNull(),
            inferenceTimeMs = inferenceTimeMs,
            timestampMs = timestampMs,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            delegateUsed = delegate
        )
    }

    fun close() = synchronized(lock) {
        clearPendingAndRecycle()
        runCatching { liveDetector?.close() }
        runCatching { imageDetector?.close() }
        liveDetector = null
        imageDetector = null
        _status.value = DetectorStatus.Uninitialized
    }
}
