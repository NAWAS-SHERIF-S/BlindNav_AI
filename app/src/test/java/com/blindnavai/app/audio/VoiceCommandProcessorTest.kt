package com.blindnavai.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandProcessorTest {

    @Test
    fun process_recognizesAllSupportedCommandsAndVariations() {
        assertEquals(VoiceCommand.StartNavigation, VoiceCommandProcessor.process("Start navigation"))
        assertEquals(VoiceCommand.StartNavigation, VoiceCommandProcessor.process("Begin navigation please!"))
        assertEquals(VoiceCommand.StopNavigation, VoiceCommandProcessor.process("Stop navigation"))
        assertEquals(VoiceCommand.OpenReadingAssistant, VoiceCommandProcessor.process("Open reading assistant"))
        assertEquals(VoiceCommand.ScanText, VoiceCommandProcessor.process("Read this"))
        assertEquals(VoiceCommand.ScanText, VoiceCommandProcessor.process("Scan text now"))
        assertEquals(VoiceCommand.Repeat, VoiceCommandProcessor.process("Repeat"))
        assertEquals(VoiceCommand.StopSpeaking, VoiceCommandProcessor.process("Stop speaking"))
        assertEquals(VoiceCommand.PauseReading, VoiceCommandProcessor.process("Pause reading"))
        assertEquals(VoiceCommand.ResumeReading, VoiceCommandProcessor.process("Resume reading"))
        assertEquals(VoiceCommand.GoHome, VoiceCommandProcessor.process("Go home"))
        assertEquals(VoiceCommand.OpenSettings, VoiceCommandProcessor.process("Open settings"))
        assertEquals(VoiceCommand.EmergencyAssistance, VoiceCommandProcessor.process("Emergency assistance"))
        assertEquals(VoiceCommand.Help, VoiceCommandProcessor.process("Help"))
        assertEquals(VoiceCommand.MuteAudio, VoiceCommandProcessor.process("Mute"))
        assertEquals(VoiceCommand.UnmuteAudio, VoiceCommandProcessor.process("Unmute"))
    }

    @Test
    fun process_extractsDestinationQueryAndSupportsHypothesesFallback() {
        val dest = VoiceCommandProcessor.process("Navigate to Home Gate!")
        assertEquals(VoiceCommand.NavigateToDestination("home gate"), dest)

        val fallback = VoiceCommandProcessor.processHypotheses(
            listOf("open reading assist ant", "Open reading assistant")
        )
        assertEquals(VoiceCommand.OpenReadingAssistant, fallback)
    }

    @Test
    fun process_returnsUnknownForUnsupportedOrEmptySpeech() {
        assertTrue(VoiceCommandProcessor.process("play jazz music") is VoiceCommand.Unknown)
        assertTrue(VoiceCommandProcessor.process("   ") is VoiceCommand.Unknown)
    }
}
