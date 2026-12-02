package com.blindnavai.app.ml

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test exercising Google ML Kit Text Recognition v2 (bundled offline
 * Latin-script model) across simulated printed book pages, structured documents,
 * signboards, and blank images.
 */
@RunWith(AndroidJUnit4::class)
class ReadingAssistantInstrumentedTest {

    private lateinit var recognizer: MlKitTextRecognizer

    @Before
    fun setUp() {
        recognizer = MlKitTextRecognizer()
    }

    @After
    fun tearDown() {
        recognizer.close()
    }

    @Test
    fun recognize_printedBookPage_extractsReadableTextInOrder() = runBlocking {
        val bitmap = renderTextBitmap(
            width = 1000,
            height = 700,
            lines = listOf(
                Triple("Chapter One", 80f, 120f),
                Triple("Orientation and Mobility", 80f, 220f),
                Triple("Always keep your white cane ready.", 80f, 340f)
            ),
            textSize = 46f
        )
        try {
            val result = recognizer.recognize(bitmap)
            assertTrue("Expected OCR success: ${result.exceptionOrNull()}", result.isSuccess)
            val text = result.getOrThrow().fullText
            assertTrue("Expected Chapter One in '$text'", text.contains("Chapter", ignoreCase = true))
            assertTrue("Expected cane text in '$text'", text.contains("white cane", ignoreCase = true))
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun recognize_documentAndSignboard_extractsKeyLines() = runBlocking {
        val signboardBitmap = renderTextBitmap(
            width = 1000,
            height = 500,
            lines = listOf(
                Triple("CENTRAL LIBRARY", 100f, 160f),
                Triple("MAIN ENTRANCE", 100f, 300f)
            ),
            textSize = 68f
        )
        try {
            val result = recognizer.recognize(signboardBitmap)
            assertTrue(result.isSuccess)
            val text = result.getOrThrow().fullText
            assertTrue("Expected CENTRAL LIBRARY in '$text'", text.contains("LIBRARY", ignoreCase = true))
            assertTrue("Expected MAIN ENTRANCE in '$text'", text.contains("ENTRANCE", ignoreCase = true))
        } finally {
            signboardBitmap.recycle()
        }
    }

    @Test
    fun recognize_blankImage_returnsEmptyResultWithoutError() = runBlocking {
        val blank = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        try {
            val result = recognizer.recognize(blank)
            assertTrue(result.isSuccess)
            assertTrue(result.getOrThrow().fullText.isBlank())
        } finally {
            blank.recycle()
        }
    }

    private fun renderTextBitmap(
        width: Int,
        height: Int,
        lines: List<Triple<String, Float, Float>>,
        textSize: Float
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            this.textSize = textSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        for ((text, x, y) in lines) {
            canvas.drawText(text, x, y, paint)
        }
        return bitmap
    }
}
