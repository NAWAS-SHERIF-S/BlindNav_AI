package com.blindnavai.app.ml

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class PositionedTextBlock(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class ReconstructedDocument(
    val orderedText: String,
    val orderedBlocks: List<String>,
    val detectedMultiColumn: Boolean
)

/**
 * Reconstructs natural human reading order from spatial OCR bounding boxes for
 * printed book pages, multi-column documents, and horizontal signboards.
 */
object ReadingOrderReconstructor {

    fun reconstruct(rawBlocks: List<PositionedTextBlock>): ReconstructedDocument {
        val cleaned = rawBlocks
            .mapNotNull { block ->
                val normalized = block.text
                    .replace("\r\n", "\n")
                    .lines()
                    .map { it.trim().replace(Regex("\\s+"), " ") }
                    .filter { it.isNotEmpty() }
                    .joinToString("\n")
                if (normalized.isEmpty()) null else block.copy(text = normalized)
            }

        if (cleaned.isEmpty()) {
            return ReconstructedDocument(
                orderedText = "",
                orderedBlocks = emptyList(),
                detectedMultiColumn = false
            )
        }

        if (cleaned.size == 1) {
            return ReconstructedDocument(
                orderedText = cleaned[0].text,
                orderedBlocks = listOf(cleaned[0].text),
                detectedMultiColumn = false
            )
        }

        val twoColumnSplit = tryTwoColumnOrder(cleaned)
        if (twoColumnSplit != null) {
            val orderedTexts = twoColumnSplit.map { it.text }
            return ReconstructedDocument(
                orderedText = orderedTexts.joinToString("\n\n"),
                orderedBlocks = orderedTexts,
                detectedMultiColumn = true
            )
        }

        val rowOrdered = sortRowMajorReadingOrder(cleaned)
        val orderedTexts = rowOrdered.map { it.text }
        return ReconstructedDocument(
            orderedText = orderedTexts.joinToString("\n\n"),
            orderedBlocks = orderedTexts,
            detectedMultiColumn = false
        )
    }

    private fun tryTwoColumnOrder(blocks: List<PositionedTextBlock>): List<PositionedTextBlock>? {
        if (blocks.size < 4) return null
        val minLeft = blocks.minOf { it.left }
        val maxRight = blocks.maxOf { it.right }
        val totalSpan = maxRight - minLeft
        if (totalSpan <= 0) return null

        val midX = minLeft + totalSpan / 2f
        val leftColumn = mutableListOf<PositionedTextBlock>()
        val rightColumn = mutableListOf<PositionedTextBlock>()

        for (block in blocks) {
            when {
                block.right <= midX + (totalSpan * 0.04f) && block.centerX < midX ->
                    leftColumn.add(block)

                block.left >= midX - (totalSpan * 0.04f) && block.centerX > midX ->
                    rightColumn.add(block)

                else -> return null // Spanning header/banner breaks clean 2-column split
            }
        }

        if (leftColumn.size < 2 || rightColumn.size < 2) return null

        val leftMaxRight = leftColumn.maxOf { it.right }
        val rightMinLeft = rightColumn.minOf { it.left }
        if (leftMaxRight > rightMinLeft) return null

        return sortRowMajorReadingOrder(leftColumn) + sortRowMajorReadingOrder(rightColumn)
    }

    private fun sortRowMajorReadingOrder(blocks: List<PositionedTextBlock>): List<PositionedTextBlock> {
        val topSorted = blocks.sortedWith(compareBy<PositionedTextBlock> { it.top }.thenBy { it.left })
        val bands = mutableListOf<MutableList<PositionedTextBlock>>()

        for (block in topSorted) {
            val matchingBand = bands.lastOrNull { band ->
                val anchor = band.first()
                val tolerance = max(min(anchor.height, block.height) * 0.55f, 12f)
                abs(anchor.centerY - block.centerY) <= tolerance
            }
            if (matchingBand != null) {
                matchingBand.add(block)
            } else {
                bands.add(mutableListOf(block))
            }
        }

        return bands.flatMap { band ->
            band.sortedBy { it.left }
        }
    }
}
