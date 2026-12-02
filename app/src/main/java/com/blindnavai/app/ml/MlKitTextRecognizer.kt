package com.blindnavai.app.ml

import android.graphics.Bitmap
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Real offline Google ML Kit Text Recognition v2 wrapper using the bundled
 * Latin-script model (`com.google.mlkit:text-recognition:16.0.1`).
 */
class MlKitTextRecognizer {

    companion object {
        const val SUPPORTED_OCR_SCRIPT = "Latin script (English & Latin-alphabet languages, offline)"
    }

    private val recognizer: TextRecognizer =
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun recognize(bitmap: Bitmap): Result<RecognizedTextResult> =
        suspendCancellableCoroutine { continuation ->
            val startMs = SystemClock.elapsedRealtime()
            val inputImage = InputImage.fromBitmap(bitmap, 0)

            recognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    if (!continuation.isActive) return@addOnSuccessListener
                    val elapsedMs = SystemClock.elapsedRealtime() - startMs

                    val positionedBlocks = visionText.textBlocks.mapIndexedNotNull { idx, block ->
                        val text = block.text.trim()
                        if (text.isEmpty()) return@mapIndexedNotNull null
                        val rect = block.boundingBox
                        if (rect != null) {
                            PositionedTextBlock(
                                text = text,
                                left = rect.left,
                                top = rect.top,
                                right = rect.right,
                                bottom = rect.bottom
                            )
                        } else {
                            PositionedTextBlock(
                                text = text,
                                left = 0,
                                top = idx * 40,
                                right = 100,
                                bottom = (idx + 1) * 40
                            )
                        }
                    }

                    val reconstructed = ReadingOrderReconstructor.reconstruct(positionedBlocks)
                    continuation.resume(
                        Result.success(
                            RecognizedTextResult(
                                fullText = reconstructed.orderedText,
                                blocks = reconstructed.orderedBlocks,
                                inferenceTimeMs = elapsedMs,
                                detectedMultiColumn = reconstructed.detectedMultiColumn,
                                supportedScript = SUPPORTED_OCR_SCRIPT
                            )
                        )
                    )
                }
                .addOnFailureListener { exception ->
                    if (!continuation.isActive) return@addOnFailureListener
                    continuation.resume(Result.failure(exception))
                }
        }

    fun close() {
        runCatching { recognizer.close() }
    }
}
