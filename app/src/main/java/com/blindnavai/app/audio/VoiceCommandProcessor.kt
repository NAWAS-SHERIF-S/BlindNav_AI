package com.blindnavai.app.audio

sealed class VoiceCommand {
    data object StartNavigation : VoiceCommand()
    data object StopNavigation : VoiceCommand()
    data object OpenReadingAssistant : VoiceCommand()
    data object ScanText : VoiceCommand()
    data object Repeat : VoiceCommand()
    data object StopSpeaking : VoiceCommand()
    data object PauseReading : VoiceCommand()
    data object ResumeReading : VoiceCommand()
    data object GoHome : VoiceCommand()
    data object OpenSettings : VoiceCommand()
    data class NavigateToDestination(val destinationQuery: String? = null) : VoiceCommand()
    data object EmergencyAssistance : VoiceCommand()
    data object Help : VoiceCommand()

    data object OpenVoiceAssistant : VoiceCommand()
    data object OpenHistory : VoiceCommand()
    data object MuteAudio : VoiceCommand()
    data object UnmuteAudio : VoiceCommand()
    data object ToggleFlashlight : VoiceCommand()
    data object WhereAmI : VoiceCommand()
    data object SaveCurrentPlace : VoiceCommand()
    data class Unknown(val transcript: String) : VoiceCommand()
}

/**
 * Normalizes speech transcripts and maps spoken variations to deterministic [VoiceCommand]s.
 */
object VoiceCommandProcessor {

    private val destinationPrefixes = listOf(
        "navigate to ",
        "go to destination ",
        "take me to ",
        "directions to ",
        "guide me to ",
        "find place "
    )

    fun normalize(rawTranscript: String): String {
        return rawTranscript
            .lowercase()
            .replace("'", "")
            .replace("’", "")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun processHypotheses(hypotheses: List<String>): VoiceCommand {
        val nonEmpty = hypotheses.map { it.trim() }.filter { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return VoiceCommand.Unknown("")

        for (candidate in nonEmpty) {
            val parsed = process(candidate)
            if (parsed !is VoiceCommand.Unknown) {
                return parsed
            }
        }
        return VoiceCommand.Unknown(nonEmpty.first())
    }

    fun process(rawTranscript: String): VoiceCommand {
        val normalized = normalize(rawTranscript)
        if (normalized.isEmpty()) return VoiceCommand.Unknown(rawTranscript)

        // Check destination-targeted navigation phrases first ("navigate to <place>")
        for (prefix in destinationPrefixes) {
            val idx = normalized.indexOf(prefix)
            if (idx >= 0) {
                val query = normalized.substring(idx + prefix.length).trim()
                if (query.isNotEmpty() && !query.equals("navigation", ignoreCase = true)) {
                    return VoiceCommand.NavigateToDestination(query)
                }
            }
        }

        return when {
            normalized.containsAny("emergency", "sos", "need help", "call for help", "distress") ->
                VoiceCommand.EmergencyAssistance

            normalized.containsAny(
                "stop navigation",
                "stop obstacle",
                "pause navigation",
                "end navigation",
                "stop navigating"
            ) -> VoiceCommand.StopNavigation

            normalized.containsAny(
                "pause reading",
                "pause reader",
                "hold reading",
                "pause text"
            ) -> VoiceCommand.PauseReading

            normalized.containsAny(
                "resume reading",
                "continue reading",
                "unpause reading",
                "keep reading"
            ) -> VoiceCommand.ResumeReading

            normalized.containsAny(
                "stop speaking",
                "stop talking",
                "stop voice",
                "be quiet",
                "quiet",
                "stop"
            ) -> VoiceCommand.StopSpeaking

            normalized.containsAny("unmute", "sound on", "voice on") ->
                VoiceCommand.UnmuteAudio

            normalized.containsAny("mute", "silence") ->
                VoiceCommand.MuteAudio

            normalized.containsAny("repeat", "say again", "what did you say", "read again") ->
                VoiceCommand.Repeat

            normalized.containsAny(
                "read this",
                "scan text",
                "scan document",
                "capture text",
                "scan this",
                "scan now",
                "scan"
            ) -> VoiceCommand.ScanText

            normalized.containsAny(
                "open reading assistant",
                "reading assistant",
                "open reader",
                "open reading",
                "read mode",
                "reading mode",
                "read text"
            ) -> VoiceCommand.OpenReadingAssistant

            normalized.containsAny(
                "start navigation",
                "begin navigation",
                "open navigation",
                "obstacle navigation",
                "start obstacle",
                "navigate"
            ) -> VoiceCommand.StartNavigation

            normalized.containsAny(
                "navigate to destination",
                "gps navigation",
                "open gps",
                "saved places",
                "places",
                "waypoints"
            ) -> VoiceCommand.NavigateToDestination(null)

            normalized.containsAny("go home", "open home", "home screen", "main dashboard", "home") ->
                VoiceCommand.GoHome

            normalized.containsAny("open settings", "settings", "preferences", "speech rate") ->
                VoiceCommand.OpenSettings

            normalized.containsAny("flashlight", "torch", "light on", "light off", "toggle light") ->
                VoiceCommand.ToggleFlashlight

            normalized.containsAny("where am i", "my location", "compass", "heading") ->
                VoiceCommand.WhereAmI

            normalized.containsAny("save place", "save location", "mark place", "add waypoint") ->
                VoiceCommand.SaveCurrentPlace

            normalized.containsAny("history", "saved scans", "reading history") ->
                VoiceCommand.OpenHistory

            normalized.containsAny("voice commands", "voice assistant") ->
                VoiceCommand.OpenVoiceAssistant

            normalized.containsAny("help", "instructions", "usage guide", "what can i say") ->
                VoiceCommand.Help

            else -> VoiceCommand.Unknown(rawTranscript)
        }
    }

    private fun String.containsAny(vararg keywords: String): Boolean =
        keywords.any { keyword -> this.contains(keyword) }
}
