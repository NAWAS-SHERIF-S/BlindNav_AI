package com.blindnavai.app.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingOrderReconstructorTest {

    @Test
    fun reconstruct_ordersTwoColumnBookPageLeftColumnThenRightColumn() {
        val blocks = listOf(
            // Deliberately scrambled order from OCR
            PositionedTextBlock("Right top paragraph.", left = 540, top = 100, right = 950, bottom = 220),
            PositionedTextBlock("Left bottom paragraph.", left = 50, top = 260, right = 460, bottom = 380),
            PositionedTextBlock("Right bottom paragraph.", left = 540, top = 260, right = 950, bottom = 380),
            PositionedTextBlock("Left top paragraph.", left = 50, top = 100, right = 460, bottom = 220)
        )

        val doc = ReadingOrderReconstructor.reconstruct(blocks)
        assertTrue(doc.detectedMultiColumn)
        assertEquals(
            listOf(
                "Left top paragraph.",
                "Left bottom paragraph.",
                "Right top paragraph.",
                "Right bottom paragraph."
            ),
            doc.orderedBlocks
        )
    }

    @Test
    fun reconstruct_ordersDocumentHeaderAndHorizontalSignboardRowMajor() {
        val signboardBlocks = listOf(
            PositionedTextBlock("GATE 4", left = 420, top = 110, right = 700, bottom = 190),
            PositionedTextBlock("EXIT   ONLY", left = 60, top = 100, right = 340, bottom = 185),
            PositionedTextBlock("KEEP CLEAR", left = 180, top = 240, right = 580, bottom = 320)
        )

        val doc = ReadingOrderReconstructor.reconstruct(signboardBlocks)
        assertFalse(doc.detectedMultiColumn)
        assertEquals(
            listOf("EXIT ONLY", "GATE 4", "KEEP CLEAR"),
            doc.orderedBlocks
        )
    }
}
