package com.blindnavai.app.ml

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.sqrt

enum class FrameQualityStatus {
    OK,
    TOO_DARK,
    LOW_CONTRAST_OR_BLOCKED,
    BLURRY
}

data class FrameQualityReport(
    val status: FrameQualityStatus,
    val meanLuminance: Float,
    val luminanceStdDev: Float,
    val laplacianVariance: Float = 0f
)

/**
 * Evaluates camera and document image quality (excessive darkness, uniform/blocked lens,
 * and out-of-focus blur via discrete Laplacian variance) without inventing ML predictions.
 */
object FrameQualityAnalyzer {

    private const val MIN_MEAN_LUMINANCE = 20f
    private const val MIN_CONTRAST_STD_DEV = 6f
    private const val MIN_DOCUMENT_LAPLACIAN_VARIANCE = 22f

    fun analyzeLuminanceSamples(samples: FloatArray): FrameQualityReport {
        if (samples.isEmpty()) {
            return FrameQualityReport(
                status = FrameQualityStatus.LOW_CONTRAST_OR_BLOCKED,
                meanLuminance = 0f,
                luminanceStdDev = 0f
            )
        }

        var sum = 0.0
        for (v in samples) {
            sum += v
        }
        val mean = (sum / samples.size).toFloat()

        var sqDiffSum = 0.0
        for (v in samples) {
            val diff = v - mean
            sqDiffSum += diff * diff
        }
        val stdDev = sqrt(sqDiffSum / samples.size).toFloat()

        val status = when {
            mean < MIN_MEAN_LUMINANCE -> FrameQualityStatus.TOO_DARK
            stdDev < MIN_CONTRAST_STD_DEV -> FrameQualityStatus.LOW_CONTRAST_OR_BLOCKED
            else -> FrameQualityStatus.OK
        }
        return FrameQualityReport(
            status = status,
            meanLuminance = mean,
            luminanceStdDev = stdDev
        )
    }

    /**
     * Computes discrete 2D Laplacian variance over a grayscale grid (`width * height`).
     * Low variance indicates blur or lack of crisp printed edges.
     */
    fun computeLaplacianVariance(
        grid: FloatArray,
        width: Int,
        height: Int
    ): Float {
        if (width < 3 || height < 3 || grid.size < width * height) {
            return 0f
        }
        val interiorCount = (width - 2) * (height - 2)
        val responses = FloatArray(interiorCount)
        var idx = 0
        var sum = 0.0

        for (y in 1 until height - 1) {
            val rowOffset = y * width
            for (x in 1 until width - 1) {
                val center = grid[rowOffset + x]
                val lap = 4f * center -
                    grid[rowOffset + x - 1] -
                    grid[rowOffset + x + 1] -
                    grid[rowOffset - width + x] -
                    grid[rowOffset + width + x]
                responses[idx++] = lap
                sum += lap
            }
        }

        val mean = sum / interiorCount
        var varSum = 0.0
        for (r in responses) {
            val diff = r - mean
            varSum += diff * diff
        }
        return (varSum / interiorCount).toFloat()
    }

    fun analyzeBitmap(bitmap: Bitmap, stridePx: Int = 24): FrameQualityReport {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) {
            return FrameQualityReport(FrameQualityStatus.LOW_CONTRAST_OR_BLOCKED, 0f, 0f)
        }

        val step = stridePx.coerceAtLeast(4)
        val estimatedCount = ((width / step) + 1) * ((height / step) + 1)
        val samples = FloatArray(estimatedCount)
        var count = 0

        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val pixel = bitmap.getPixel(x, y)
                val lum = 0.299f * Color.red(pixel) +
                    0.587f * Color.green(pixel) +
                    0.114f * Color.blue(pixel)
                if (count < samples.size) {
                    samples[count++] = lum
                }
                x += step
            }
            y += step
        }

        return analyzeLuminanceSamples(samples.copyOf(count))
    }

    /**
     * Evaluates document/signboard capture quality including darkness, uniform framing,
     * and Laplacian edge sharpness.
     */
    fun analyzeDocumentQuality(bitmap: Bitmap, gridTargetSize: Int = 140): FrameQualityReport {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) {
            return FrameQualityReport(FrameQualityStatus.LOW_CONTRAST_OR_BLOCKED, 0f, 0f, 0f)
        }

        val stepX = (width / gridTargetSize).coerceAtLeast(1)
        val stepY = (height / gridTargetSize).coerceAtLeast(1)
        val gridW = ((width + stepX - 1) / stepX).coerceAtLeast(1)
        val gridH = ((height + stepY - 1) / stepY).coerceAtLeast(1)
        val grid = FloatArray(gridW * gridH)

        var gy = 0
        var y = 0
        while (y < height && gy < gridH) {
            var gx = 0
            var x = 0
            while (x < width && gx < gridW) {
                val pixel = bitmap.getPixel(x, y)
                grid[gy * gridW + gx] = 0.299f * Color.red(pixel) +
                    0.587f * Color.green(pixel) +
                    0.114f * Color.blue(pixel)
                gx += 1
                x += stepX
            }
            gy += 1
            y += stepY
        }

        val base = analyzeLuminanceSamples(grid)
        val lapVar = computeLaplacianVariance(grid, gridW, gridH)
        val status = when {
            base.status != FrameQualityStatus.OK -> base.status
            lapVar < MIN_DOCUMENT_LAPLACIAN_VARIANCE -> FrameQualityStatus.BLURRY
            else -> FrameQualityStatus.OK
        }
        return base.copy(status = status, laplacianVariance = lapVar)
    }
}
