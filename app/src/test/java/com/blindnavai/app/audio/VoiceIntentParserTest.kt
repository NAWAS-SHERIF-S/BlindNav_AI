package com.blindnavai.app.audio

import com.blindnavai.app.navigation.BlindNavRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceIntentParserTest {

    @Test
    fun parse_naturalLanguageDestinationVariations_extractDestinationDynamically() {
        val phrases = listOf(
            "Route me to Pollachi",
            "Take me to Pollachi",
            "Navigate to Pollachi",
            "Get directions to Pollachi",
            "Hey BlindNav please take me to Pollachi now",
            "Could you find route to Pollachi"
        )

        phrases.forEach { phrase ->
            val intent = VoiceIntentParser.parse(phrase)
            assertEquals(
                "Expected destination Pollachi for: $phrase",
                VoiceIntent.NavigateToDestination("Pollachi"),
                intent
            )
        }

        val multiWord = VoiceIntentParser.parse("Navigate to Coimbatore Railway Station please")
        assertEquals(
            VoiceIntent.NavigateToDestination("Coimbatore Railway Station"),
            multiWord
        )
    }

    @Test
    fun parse_genericDestinationAndFollowUpEntity_workTogether() {
        val promptIntent = VoiceIntentParser.parse("Open GPS navigation")
        assertEquals(VoiceIntent.NavigateToDestination(null), promptIntent)

        val followUp = VoiceIntentParser.parse(
            rawTranscript = "Pollachi Bus Stand",
            expectation = ConversationExpectation.DESTINATION_NAME
        )
        assertEquals(VoiceIntent.NavigateToDestination("Pollachi Bus Stand"), followUp)

        val interrupted = VoiceIntentParser.parse(
            rawTranscript = "cancel",
            expectation = ConversationExpectation.DESTINATION_NAME
        )
        assertEquals(VoiceIntent.Negative, interrupted)
    }

    @Test
    fun parse_confirmationYesAndNo_respectExpectation() {
        listOf("yes", "Yeah", "confirm", "go ahead", "ok please").forEach { phrase ->
            assertEquals(
                VoiceIntent.Affirmative,
                VoiceIntentParser.parse(phrase, ConversationExpectation.YES_NO)
            )
        }
        listOf("no", "nope", "cancel", "never mind").forEach { phrase ->
            assertEquals(
                VoiceIntent.Negative,
                VoiceIntentParser.parse(phrase, ConversationExpectation.YES_NO)
            )
        }
    }

    @Test
    fun parse_coversEveryCoreFeatureAndControl() {
        assertEquals(VoiceIntent.StartObstacleDetection, VoiceIntentParser.parse("Start navigation"))
        assertEquals(VoiceIntent.StopObstacleDetection, VoiceIntentParser.parse("Stop obstacle detection"))
        assertEquals(VoiceIntent.MuteAlerts, VoiceIntentParser.parse("Mute alerts"))
        assertEquals(VoiceIntent.UnmuteAlerts, VoiceIntentParser.parse("Unmute alerts"))
        assertEquals(VoiceIntent.RepeatLastAnnouncement, VoiceIntentParser.parse("Repeat"))

        assertEquals(VoiceIntent.OpenReadingAssistant, VoiceIntentParser.parse("Open reading assistant"))
        assertEquals(VoiceIntent.ScanAndReadText, VoiceIntentParser.parse("Read this"))
        assertEquals(VoiceIntent.OpenGalleryImport, VoiceIntentParser.parse("Import image from gallery"))
        assertEquals(VoiceIntent.PauseReading, VoiceIntentParser.parse("Pause reading"))
        assertEquals(VoiceIntent.ResumeReading, VoiceIntentParser.parse("Resume reading"))
        assertEquals(VoiceIntent.StopSpeaking, VoiceIntentParser.parse("Stop speaking"))
        assertEquals(VoiceIntent.SaveReadingToHistory, VoiceIntentParser.parse("Save to history"))

        assertEquals(VoiceIntent.WhereAmI, VoiceIntentParser.parse("Where am I"))
        assertEquals(VoiceIntent.SaveCurrentPlace("Home Gate"), VoiceIntentParser.parse("Save place as Home Gate"))

        assertEquals(VoiceIntent.CallEmergency112, VoiceIntentParser.parse("Dial 112"))
        assertEquals(VoiceIntent.CallPrimaryContact, VoiceIntentParser.parse("Call primary contact"))
        assertEquals(VoiceIntent.ShareEmergencyLocation, VoiceIntentParser.parse("Share my location"))
        assertEquals(VoiceIntent.OpenEmergency, VoiceIntentParser.parse("Emergency assistance"))

        assertEquals(VoiceIntent.SearchHistory("bus schedule"), VoiceIntentParser.parse("Search history for bus schedule"))
        assertEquals(VoiceIntent.ReplayLatestHistory, VoiceIntentParser.parse("Read last scan"))
        assertEquals(VoiceIntent.OpenHistory, VoiceIntentParser.parse("Open reading history"))

        assertEquals(VoiceIntent.SetFlashlight(true), VoiceIntentParser.parse("Turn on flashlight"))
        assertEquals(VoiceIntent.SetFlashlight(false), VoiceIntentParser.parse("Turn off flashlight"))
        assertEquals(VoiceIntent.SetFlashlight(null), VoiceIntentParser.parse("Flashlight"))
        assertEquals(VoiceIntent.AdjustVolume(VolumeDirection.UP), VoiceIntentParser.parse("Volume up"))
        assertEquals(VoiceIntent.AdjustVolume(VolumeDirection.DOWN), VoiceIntentParser.parse("Volume down"))
        assertEquals(VoiceIntent.AdjustVolume(VolumeDirection.MAX), VoiceIntentParser.parse("Max volume"))
        assertEquals(VoiceIntent.AdjustSpeechSpeed(SpeedDirection.FASTER), VoiceIntentParser.parse("Speak faster"))
        assertEquals(VoiceIntent.AdjustSpeechSpeed(SpeedDirection.SLOWER), VoiceIntentParser.parse("Speak slower"))
        assertEquals(VoiceIntent.AdjustSpeechSpeed(SpeedDirection.NORMAL), VoiceIntentParser.parse("Normal speed"))
        assertEquals(VoiceIntent.SetWakeWordEnabled(false), VoiceIntentParser.parse("Disable wake word"))
        assertEquals(VoiceIntent.SetHighContrast(true), VoiceIntentParser.parse("Enable high contrast"))

        assertEquals(
            VoiceIntent.OpenScreen(BlindNavRoute.OfflineReadiness),
            VoiceIntentParser.parse("Check offline readiness")
        )
        assertEquals(
            VoiceIntent.OpenScreen(BlindNavRoute.Privacy),
            VoiceIntentParser.parse("Open privacy policy")
        )
        assertEquals(
            VoiceIntent.OpenScreen(BlindNavRoute.Settings),
            VoiceIntentParser.parse("Open settings")
        )
        assertEquals(
            VoiceIntent.OpenScreen(BlindNavRoute.Home),
            VoiceIntentParser.parse("Go home")
        )
        assertEquals(VoiceIntent.GoBack, VoiceIntentParser.parse("Go back"))
        assertEquals(VoiceIntent.Help, VoiceIntentParser.parse("What can I say"))

        assertEquals(VoiceIntent.StartRouteAssistance, VoiceIntentParser.parse("Start route assistance"))
        assertEquals(VoiceIntent.StopRouteAssistance, VoiceIntentParser.parse("Stop route assistance"))
        assertEquals(VoiceIntent.ChangeDestination, VoiceIntentParser.parse("Change destination"))
        assertEquals(VoiceIntent.RepeatDirections, VoiceIntentParser.parse("Repeat directions"))
        assertEquals(VoiceIntent.DistanceToDestination, VoiceIntentParser.parse("How far is my destination?"))
        assertEquals(VoiceIntent.WhatCanYouSee, VoiceIntentParser.parse("What can you see?"))
        assertEquals(VoiceIntent.MuteAlerts, VoiceIntentParser.parse("Mute navigation"))
        assertEquals(VoiceIntent.ResumeAudio, VoiceIntentParser.parse("Resume audio"))
    }

    @Test
    fun parseHypotheses_fallsBackToSecondRecognizedCandidateWhenNeeded() {
        val result = VoiceIntentParser.parseHypotheses(
            listOf("mumble noise", "navigate to madurai")
        )
        assertEquals(VoiceIntent.NavigateToDestination("madurai"), result)

        val unknown = VoiceIntentParser.parse("quantum flux capacitor")
        assertTrue(unknown is VoiceIntent.Unknown)
        assertNull((VoiceIntentParser.parse("Open settings") as? VoiceIntent.NavigateToDestination))
    }
}
