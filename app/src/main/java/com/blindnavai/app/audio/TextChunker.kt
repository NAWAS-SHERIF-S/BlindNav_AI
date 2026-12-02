package com.blindnavai.app.audio

object TextChunker {

    /**
     * Splits long recognized text into natural speech chunks bounded by [maxChunkChars],
     * respecting paragraph breaks, sentence boundaries, and word boundaries.
     */
    fun splitIntoSpeechChunks(
        text: String,
        maxChunkChars: Int = 260
    ): List<String> {
        val cleaned = text.replace("\r\n", "\n").trim()
        if (cleaned.isEmpty()) return emptyList()
        val limit = maxChunkChars.coerceAtLeast(40)

        val chunks = mutableListOf<String>()
        val paragraphs = cleaned.split(Regex("\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        for (paragraph in paragraphs) {
            if (paragraph.length <= limit) {
                chunks.add(paragraph)
                continue
            }

            val sentences = splitIntoSentences(paragraph)
            val current = StringBuilder()

            for (sentence in sentences) {
                if (sentence.length > limit) {
                    if (current.isNotEmpty()) {
                        chunks.add(current.toString().trim())
                        current.clear()
                    }
                    chunks.addAll(splitOversizedSentence(sentence, limit))
                    continue
                }

                if (current.isEmpty()) {
                    current.append(sentence)
                } else if (current.length + 1 + sentence.length <= limit) {
                    current.append(' ').append(sentence)
                } else {
                    chunks.add(current.toString().trim())
                    current.clear()
                    current.append(sentence)
                }
            }

            if (current.isNotEmpty()) {
                chunks.add(current.toString().trim())
            }
        }

        return chunks
    }

    private fun splitIntoSentences(paragraph: String): List<String> {
        val parts = paragraph.split(Regex("(?<=[.!?;])\\s+"))
        return parts.map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun splitOversizedSentence(sentence: String, limit: Int): List<String> {
        val result = mutableListOf<String>()
        var remaining = sentence.trim()
        while (remaining.length > limit) {
            var splitIdx = remaining.lastIndexOf(' ', startIndex = limit)
            if (splitIdx <= 0) {
                splitIdx = limit
            }
            result.add(remaining.substring(0, splitIdx).trim())
            remaining = remaining.substring(splitIdx).trim()
        }
        if (remaining.isNotEmpty()) {
            result.add(remaining)
        }
        return result
    }
}

sealed class ReadingPlaybackState {
    data object Idle : ReadingPlaybackState()
    data class Playing(
        val chunkIndex: Int,
        val totalChunks: Int,
        val currentChunk: String
    ) : ReadingPlaybackState()

    data class Paused(
        val chunkIndex: Int,
        val totalChunks: Int,
        val currentChunk: String
    ) : ReadingPlaybackState()

    data class Completed(val totalChunks: Int) : ReadingPlaybackState()
}

/**
 * Pure Kotlin state machine tracking chunk index for pause/resume/repeat across long documents.
 */
class ChunkedReadingController {

    private var chunks: List<String> = emptyList()
    private var currentIndex: Int = 0
    private var isPlaying: Boolean = false
    private var isPaused: Boolean = false
    private var sessionId: Long = 0L

    @Synchronized
    fun start(text: String, maxChunkChars: Int = 260): Pair<Long, String>? {
        val parsed = TextChunker.splitIntoSpeechChunks(text, maxChunkChars)
        if (parsed.isEmpty()) {
            stop()
            return null
        }
        chunks = parsed
        currentIndex = 0
        isPlaying = true
        isPaused = false
        sessionId += 1L
        return sessionId to chunks[0]
    }

    @Synchronized
    fun onChunkCompleted(completedSessionId: Long, completedIndex: Int): Pair<Long, String>? {
        if (!isPlaying || isPaused || completedSessionId != sessionId || completedIndex != currentIndex) {
            return null
        }
        val next = currentIndex + 1
        if (next >= chunks.size) {
            isPlaying = false
            isPaused = false
            return null
        }
        currentIndex = next
        return sessionId to chunks[next]
    }

    @Synchronized
    fun pause(): Boolean {
        if (!isPlaying || chunks.isEmpty()) return false
        isPlaying = false
        isPaused = true
        sessionId += 1L
        return true
    }

    @Synchronized
    fun resume(): Pair<Long, String>? {
        if (!isPaused || chunks.isEmpty() || currentIndex !in chunks.indices) return null
        isPaused = false
        isPlaying = true
        sessionId += 1L
        return sessionId to chunks[currentIndex]
    }

    @Synchronized
    fun repeat(): Pair<Long, String>? {
        if (chunks.isEmpty()) return null
        currentIndex = 0
        isPaused = false
        isPlaying = true
        sessionId += 1L
        return sessionId to chunks[0]
    }

    @Synchronized
    fun stop() {
        isPlaying = false
        isPaused = false
        currentIndex = 0
        sessionId += 1L
    }

    @Synchronized
    fun clearDocument() {
        stop()
        chunks = emptyList()
    }

    @Synchronized
    fun currentState(): ReadingPlaybackState {
        if (chunks.isEmpty()) return ReadingPlaybackState.Idle
        return when {
            isPlaying -> ReadingPlaybackState.Playing(
                chunkIndex = currentIndex,
                totalChunks = chunks.size,
                currentChunk = chunks[currentIndex]
            )

            isPaused -> ReadingPlaybackState.Paused(
                chunkIndex = currentIndex,
                totalChunks = chunks.size,
                currentChunk = chunks[currentIndex]
            )

            currentIndex >= chunks.size - 1 -> ReadingPlaybackState.Completed(chunks.size)
            else -> ReadingPlaybackState.Idle
        }
    }

    @Synchronized
    fun hasDocument(): Boolean = chunks.isNotEmpty()
}
