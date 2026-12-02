package com.blindnavai.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextChunkerTest {

    @Test
    fun splitIntoSpeechChunks_respectsBoundsParagraphsAndSentences() {
        val longBookPage = """
            Chapter One: Orientation Basics. Walking through unfamiliar spaces requires steady attention and clear cues. Always rely primarily on your white cane or guide dog.

            Paragraph Two continues with additional practical instructions for indoor navigation, reading printed labels, and checking doorway signs carefully without rushing.
        """.trimIndent()

        val chunks = TextChunker.splitIntoSpeechChunks(longBookPage, maxChunkChars = 110)
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 110 })
        assertTrue(chunks.first().startsWith("Chapter One"))
    }

    @Test
    fun chunkedReadingController_preservesPositionOnPauseAndResumesFromPausedChunk() {
        val controller = ChunkedReadingController()
        val text = "First sentence here. Second sentence follows. Third sentence concludes."

        val first = controller.start(text, maxChunkChars = 42)
        assertNotNull(first)
        val session1 = first!!.first
        assertEquals("First sentence here.", first.second)

        val second = controller.onChunkCompleted(session1, 0)
        assertNotNull(second)
        assertEquals("Second sentence follows.", second!!.second)

        // Pause at chunk 1 ("Second sentence follows.")
        assertTrue(controller.pause())
        val pausedState = controller.currentState()
        assertTrue(pausedState is ReadingPlaybackState.Paused)
        assertEquals(1, (pausedState as ReadingPlaybackState.Paused).chunkIndex)

        // Stale completion callback from old session must be ignored while paused
        assertNull(controller.onChunkCompleted(session1, 1))

        // Resume must speak chunk 1 ("Second sentence follows."), then advance to chunk 2
        val resumed = controller.resume()
        assertNotNull(resumed)
        assertEquals("Second sentence follows.", resumed!!.second)

        val third = controller.onChunkCompleted(resumed.first, 1)
        assertNotNull(third)
        assertEquals("Third sentence concludes.", third!!.second)

        // Finish last chunk -> null next chunk, Completed state
        assertNull(controller.onChunkCompleted(resumed.first, 2))
        assertTrue(controller.currentState() is ReadingPlaybackState.Completed)

        // Repeat restarts from chunk 0
        val repeated = controller.repeat()
        assertNotNull(repeated)
        assertEquals("First sentence here.", repeated!!.second)

        controller.stop()
        assertFalse(controller.pause())
    }
}
