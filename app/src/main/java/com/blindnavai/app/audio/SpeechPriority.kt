package com.blindnavai.app.audio

enum class SpeechPriority(val level: Int) {
    SYSTEM(1),
    READING(2),
    NAVIGATION(3),
    CRITICAL_SAFETY(4)
}
