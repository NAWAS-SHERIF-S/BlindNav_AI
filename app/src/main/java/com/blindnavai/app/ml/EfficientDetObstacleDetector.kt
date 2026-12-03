package com.blindnavai.app.ml

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.blindnavai.app.utilities.SafetyConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.tensorflow.lite.Interpreter
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Real on-device TensorFlow Lite object detector backed by the bundled COCO-trained
 * EfficientDet-Lite0 model (`models/efficientdet_lite0.tflite`).
 *
 * Uses TensorFlow Lite XNNPACK CPU runtime (supporting arm64-v8a, armeabi-v7a, x86, and x86_64)
 * with embedded metadata labels (`labels.txt`), BiFPN anchor decoding, and class-wise NMS.
 */
class EfficientDetObstacleDetector(context: Context) {

    private val appContext = context.applicationContext
    private val lock = Any()
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "EfficientDetLite0Worker").apply { isDaemon = true }
    }
    private val isBusyFlag = AtomicBoolean(false)

    private var interpreter: Interpreter? = null
    private var labels: List<String> = emptyList()
    private var scoresOutputIndex: Int = 0
    private var boxesOutputIndex: Int = 1
    private var numAnchors: Int = EXPECTED_ANCHORS
    private var numClasses: Int = 90
    private var inputBuffer: ByteBuffer? = null
    private var inputPixels: IntArray = IntArray(INPUT_SIZE * INPUT_SIZE)

    private val anchors: FloatArray by lazy { generateEfficientDetAnchors() }

    private val _status = MutableStateFlow<DetectorStatus>(DetectorStatus.Uninitialized)
    val status: StateFlow<DetectorStatus> = _status.asStateFlow()

    fun isBusy(): Boolean = isBusyFlag.get()

    fun detectLiveStreamAsync(
        bitmap: Bitmap,
        frameTimestampMs: Long,
        scoreThreshold: Float,
        preferHardwareAcceleration: Boolean,
        onResult: (Result<ObstacleAnalysisResult>) -> Unit
    ): Boolean {
        if (!isBusyFlag.compareAndSet(false, true)) {
            bitmap.recycle()
            return false
        }

        executor.execute {
            try {
                val result = runInferenceInternal(
                    bitmap = bitmap,
                    scoreThreshold = scoreThreshold.coerceIn(0.20f, 0.90f),
                    preferHardwareAcceleration = preferHardwareAcceleration,
                    timestampMs = frameTimestampMs
                )
                onResult(result)
            } finally {
                bitmap.recycle()
                isBusyFlag.set(false)
            }
        }
        return true
    }

    /**
     * Synchronous image inference intended for deterministic static-image evaluation
     * and instrumentation tests.
     */
    fun detectImage(
        bitmap: Bitmap,
        scoreThreshold: Float = SafetyConstants.DEFAULT_OBSTACLE_CONFIDENCE,
        preferHardwareAcceleration: Boolean = false
    ): Result<ObstacleAnalysisResult> {
        return runInferenceInternal(
            bitmap = bitmap,
            scoreThreshold = scoreThreshold.coerceIn(0.20f, 0.90f),
            preferHardwareAcceleration = preferHardwareAcceleration,
            timestampMs = SystemClock.uptimeMillis()
        )
    }

    private fun runInferenceInternal(
        bitmap: Bitmap,
        scoreThreshold: Float,
        preferHardwareAcceleration: Boolean,
        timestampMs: Long
    ): Result<ObstacleAnalysisResult> = synchronized(lock) {
        val initResult = ensureInterpreterLocked(preferHardwareAcceleration)
        if (initResult.isFailure) {
            return Result.failure(
                initResult.exceptionOrNull()
                    ?: IllegalStateException("EfficientDet-Lite0 model failed to initialize.")
            )
        }

        val activeInterpreter = interpreter
            ?: return Result.failure(IllegalStateException("TensorFlow Lite Interpreter unavailable."))

        return runCatching {
            val startMs = SystemClock.elapsedRealtime()
            val preparedInput = fillInputBuffer(bitmap)

            val scoresArray = Array(1) { Array(numAnchors) { FloatArray(numClasses) } }
            val boxesArray = Array(1) { Array(numAnchors) { FloatArray(4) } }
            val outputs = HashMap<Int, Any>(2).apply {
                put(scoresOutputIndex, scoresArray)
                put(boxesOutputIndex, boxesArray)
            }

            activeInterpreter.runForMultipleInputsOutputs(arrayOf(preparedInput), outputs)
            val elapsedMs = SystemClock.elapsedRealtime() - startMs

            val decoded = decodeAndNms(
                scores = scoresArray[0],
                boxes = boxesArray[0],
                imageWidth = bitmap.width,
                imageHeight = bitmap.height,
                scoreThreshold = scoreThreshold
            )

            val assessed = SpatialHazardAssessor.assess(
                rawDetections = decoded,
                imageWidth = bitmap.width,
                imageHeight = bitmap.height,
                timestampMs = timestampMs
            )

            ObstacleAnalysisResult(
                obstacles = assessed,
                primaryAlert = assessed.firstOrNull(),
                inferenceTimeMs = elapsedMs,
                timestampMs = timestampMs,
                imageWidth = bitmap.width,
                imageHeight = bitmap.height,
                delegateUsed = DetectorDelegate.CPU
            )
        }.onFailure { error ->
            _status.value = DetectorStatus.Error(error.message ?: "EfficientDet-Lite0 inference error.")
        }
    }

    private fun ensureInterpreterLocked(preferHardwareAcceleration: Boolean): Result<Unit> {
        if (interpreter != null) return Result.success(Unit)

        return runCatching {
            val modelBuffer = loadModelAssetBuffer()
            labels = extractEmbeddedLabels(modelBuffer)

            val options = Interpreter.Options().apply {
                setNumThreads(4)
                setUseXNNPACK(true)
            }
            val created = Interpreter(modelBuffer, options)

            val outCount = created.outputTensorCount
            for (i in 0 until outCount) {
                val shape = created.getOutputTensor(i).shape()
                if (shape.size == 3 && shape[2] == 4) {
                    boxesOutputIndex = i
                    numAnchors = shape[1]
                } else if (shape.size == 3) {
                    scoresOutputIndex = i
                    numAnchors = shape[1]
                    numClasses = shape[2]
                }
            }

            inputBuffer = ByteBuffer.allocateDirect(INPUT_SIZE * INPUT_SIZE * 3).apply {
                order(ByteOrder.nativeOrder())
            }
            interpreter = created

            val note = if (preferHardwareAcceleration) {
                "Using XNNPACK CPU delegate across device ABIs."
            } else null
            _status.value = DetectorStatus.Ready(delegate = DetectorDelegate.CPU, note = note)
        }.onFailure { error ->
            _status.value = DetectorStatus.Error(
                error.message ?: "Unable to initialize EfficientDet-Lite0."
            )
        }
    }

    private fun loadModelAssetBuffer(): MappedByteBuffer {
        appContext.assets.openFd(SafetyConstants.EFFICIENTDET_MODEL_ASSET).use { afd ->
            afd.createInputStream().channel.use { channel ->
                return channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.length)
            }
        }
    }

    private fun extractEmbeddedLabels(modelBuffer: MappedByteBuffer): List<String> {
        return runCatching {
            val dup = modelBuffer.duplicate()
            dup.rewind()
            val bytes = ByteArray(dup.remaining())
            dup.get(bytes)
            // TFLite metadata zip archive lives at the tail of the model file
            val zipMagicOffset = findLastZipMagic(bytes) ?: return@runCatching emptyList()
            ZipInputStream(ByteArrayInputStream(bytes, zipMagicOffset, bytes.size - zipMagicOffset)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name.endsWith("labels.txt")) {
                        return@runCatching zis.bufferedReader().readLines()
                    }
                    entry = zis.nextEntry
                }
                emptyList()
            }
        }.getOrDefault(emptyList())
    }

    private fun findLastZipMagic(bytes: ByteArray): Int? {
        for (i in (bytes.size - 4) downTo 0) {
            if (bytes[i] == 0x50.toByte() &&
                bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x03.toByte() &&
                bytes[i + 3] == 0x04.toByte()
            ) {
                // Verify local header starts cleanly before end
                return i
            }
        }
        return null
    }

    private fun fillInputBuffer(source: Bitmap): ByteBuffer {
        val scaled = if (source.width == INPUT_SIZE && source.height == INPUT_SIZE) {
            source
        } else {
            Bitmap.createScaledBitmap(source, INPUT_SIZE, INPUT_SIZE, true)
        }

        val buf = inputBuffer ?: ByteBuffer.allocateDirect(INPUT_SIZE * INPUT_SIZE * 3).apply {
            order(ByteOrder.nativeOrder())
            inputBuffer = this
        }
        buf.rewind()

        scaled.getPixels(inputPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        for (pixel in inputPixels) {
            buf.put(((pixel shr 16) and 0xFF).toByte())
            buf.put(((pixel shr 8) and 0xFF).toByte())
            buf.put((pixel and 0xFF).toByte())
        }
        if (scaled !== source) {
            scaled.recycle()
        }
        buf.rewind()
        return buf
    }

    private fun decodeAndNms(
        scores: Array<FloatArray>,
        boxes: Array<FloatArray>,
        imageWidth: Int,
        imageHeight: Int,
        scoreThreshold: Float
    ): List<RawObjectDetection> {
        val candidates = ArrayList<RawObjectDetection>()
        val count = min(numAnchors, anchors.size / 4)

        for (i in 0 until count) {
            val classScores = scores[i]
            var bestClass = -1
            var bestScore = scoreThreshold
            for (c in classScores.indices) {
                if (classScores[c] >= bestScore) {
                    val labelCandidate = labels.getOrNull(c).orEmpty()
                    if (labelCandidate.isNotBlank() && labelCandidate != "???") {
                        bestScore = classScores[c]
                        bestClass = c
                    }
                }
            }
            if (bestClass < 0) continue

            val aBase = i * 4
            val ay = anchors[aBase]
            val ax = anchors[aBase + 1]
            val ah = anchors[aBase + 2]
            val aw = anchors[aBase + 3]

            val dy = boxes[i][0]
            val dx = boxes[i][1]
            val dh = boxes[i][2].coerceIn(-5f, 5f)
            val dw = boxes[i][3].coerceIn(-5f, 5f)

            val yc = ay + dy * ah
            val xc = ax + dx * aw
            val h = ah * exp(dh)
            val w = aw * exp(dw)

            val ymin = (yc - h / 2f).coerceIn(0f, 1f)
            val xmin = (xc - w / 2f).coerceIn(0f, 1f)
            val ymax = (yc + h / 2f).coerceIn(0f, 1f)
            val xmax = (xc + w / 2f).coerceIn(0f, 1f)

            if (xmax <= xmin || ymax <= ymin) continue

            candidates += RawObjectDetection(
                label = labels.getOrNull(bestClass)?.ifBlank { "object" } ?: "object",
                confidence = bestScore,
                left = xmin * imageWidth,
                top = ymin * imageHeight,
                right = xmax * imageWidth,
                bottom = ymax * imageHeight
            )
        }

        if (candidates.isEmpty()) return emptyList()

        candidates.sortByDescending { it.confidence }
        val selected = ArrayList<RawObjectDetection>(MAX_RESULTS)
        for (candidate in candidates) {
            val suppressed = selected.any { kept ->
                kept.label.equals(candidate.label, ignoreCase = true) &&
                    computeIoU(kept, candidate) > NMS_IOU_THRESHOLD
            }
            if (!suppressed) {
                selected += candidate
                if (selected.size >= MAX_RESULTS) break
            }
        }
        return selected
    }

    private fun computeIoU(a: RawObjectDetection, b: RawObjectDetection): Float {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interW = (interRight - interLeft).coerceAtLeast(0f)
        val interH = (interBottom - interTop).coerceAtLeast(0f)
        val interArea = interW * interH
        if (interArea <= 0f) return 0f

        val areaA = (a.right - a.left).coerceAtLeast(0f) * (a.bottom - a.top).coerceAtLeast(0f)
        val areaB = (b.right - b.left).coerceAtLeast(0f) * (b.bottom - b.top).coerceAtLeast(0f)
        val union = areaA + areaB - interArea
        return if (union <= 0f) 0f else interArea / union
    }

    private fun generateEfficientDetAnchors(): FloatArray {
        val result = FloatArray(EXPECTED_ANCHORS * 4)
        var ptr = 0
        val scales = doubleArrayOf(1.0, 2.0.pow(1.0 / 3.0), 2.0.pow(2.0 / 3.0))
        val aspectRatios = doubleArrayOf(1.0, 2.0, 0.5)

        for (level in 3..7) {
            val stride = (1 shl level).toDouble()
            val grid = ceil(INPUT_SIZE / stride).toInt()
            for (gy in 0 until grid) {
                val yc = ((gy + 0.5) * stride / INPUT_SIZE).toFloat()
                for (gx in 0 until grid) {
                    val xc = ((gx + 0.5) * stride / INPUT_SIZE).toFloat()
                    for (s in scales) {
                        for (ar in aspectRatios) {
                            val sqrtAr = sqrt(ar)
                            val ah = (4.0 * stride / INPUT_SIZE * s / sqrtAr).toFloat()
                            val aw = (4.0 * stride / INPUT_SIZE * s * sqrtAr).toFloat()
                            if (ptr + 3 < result.size) {
                                result[ptr++] = yc
                                result[ptr++] = xc
                                result[ptr++] = ah
                                result[ptr++] = aw
                            }
                        }
                    }
                }
            }
        }
        return result
    }

    fun close() = synchronized(lock) {
        runCatching { interpreter?.close() }
        interpreter = null
        inputBuffer = null
        _status.value = DetectorStatus.Uninitialized
    }

    companion object {
        private const val INPUT_SIZE = 320
        private const val EXPECTED_ANCHORS = 19206
        private const val MAX_RESULTS = 8
        private const val NMS_IOU_THRESHOLD = 0.50f
    }
}
