package com.blindnavai.app.audio

import com.blindnavai.app.navigation.BlindNavRoute

enum class VolumeDirection {
    UP,
    DOWN,
    MAX
}

enum class SpeedDirection {
    FASTER,
    SLOWER,
    NORMAL
}

enum class ConversationExpectation {
    NONE,
    YES_NO,
    DESTINATION_NAME,
    HISTORY_SEARCH_QUERY
}

sealed class VoiceIntent {
    // Global Navigation & Information
    data class OpenScreen(val route: BlindNavRoute) : VoiceIntent()
    data object GoBack : VoiceIntent()
    data object Help : VoiceIntent()

    // Navigation Assistant (Object Detection)
    data object StartObstacleDetection : VoiceIntent()
    data object StopObstacleDetection : VoiceIntent()
    data object MuteAlerts : VoiceIntent()
    data object UnmuteAlerts : VoiceIntent()
    data object RepeatLastAnnouncement : VoiceIntent()

    // Reading Assistant & OCR
    data object OpenReadingAssistant : VoiceIntent()
    data object ScanAndReadText : VoiceIntent()
    data object OpenGalleryImport : VoiceIntent()
    data object ReadAloud : VoiceIntent()
    data object PauseReading : VoiceIntent()
    data object ResumeReading : VoiceIntent()
    data object StopSpeaking : VoiceIntent()
    data object SaveReadingToHistory : VoiceIntent()

    // GPS Navigation & Destination Search
    data class NavigateToDestination(val destination: String? = null) : VoiceIntent()
    data object StartRouteAssistance : VoiceIntent()
    data object StopRouteAssistance : VoiceIntent()
    data object ChangeDestination : VoiceIntent()
    data object RepeatDirections : VoiceIntent()
    data object DistanceToDestination : VoiceIntent()
    data object WhereAmI : VoiceIntent()
    data object WhatCanYouSee : VoiceIntent()
    data class SaveCurrentPlace(val label: String? = null) : VoiceIntent()
    data object ResumeAudio : VoiceIntent()

    // Emergency Assistance (Confirmation-Gated)
    data object OpenEmergency : VoiceIntent()
    data object CallPrimaryContact : VoiceIntent()
    data object CallEmergency112 : VoiceIntent()
    data object ShareEmergencyLocation : VoiceIntent()
    data object SpeakDistressAlert : VoiceIntent()

    // History
    data object OpenHistory : VoiceIntent()
    data class SearchHistory(val query: String) : VoiceIntent()
    data object ReplayLatestHistory : VoiceIntent()
    data object ClearHistory : VoiceIntent()

    // Hardware, Volume, Speech Speed & Settings
    data class SetFlashlight(val enabled: Boolean?) : VoiceIntent()
    data class AdjustVolume(val direction: VolumeDirection) : VoiceIntent()
    data class AdjustSpeechSpeed(val direction: SpeedDirection) : VoiceIntent()
    data class SetHighContrast(val enabled: Boolean) : VoiceIntent()
    data class SetWakeWordEnabled(val enabled: Boolean) : VoiceIntent()
    data object TriggerClearAllData : VoiceIntent()

    // Conversational Follow-Ups
    data object Affirmative : VoiceIntent()
    data object Negative : VoiceIntent()
    data class Unknown(val transcript: String) : VoiceIntent()
}

/**
 * Natural-language intent parser extracting actions and dynamic entities (e.g. destination names
 * or history search terms) from spoken phrases across all core features.
 */
object VoiceIntentParser {

    private val leadingFillerRegex = Regex(
        "^(hey blindnav|hey blind nav|blindnav|ok|okay|please|can you|could you|would you|will you|i want to|i need to|lets|let s)\\s+"
    )
    private val trailingFillerRegex = Regex("\\s+(please|now|for me)$")

    private val routePrefixes = listOf(
        "get walking directions to ",
        "walking directions to ",
        "get directions to ",
        "directions to ",
        "directions for ",
        "navigate me to ",
        "navigate to ",
        "route me to ",
        "find route to ",
        "guide me to ",
        "take me to ",
        "walk me to ",
        "walk to ",
        "go to destination ",
        "head to ",
        "go to "
    )

    private val historySearchPrefixes = listOf(
        "search history for ",
        "search history ",
        "find in history ",
        "search reading history for ",
        "search reading history ",
        "search scans for "
    )

    fun normalize(raw: String): String {
        var s = raw
            .lowercase()
            .replace("'", "")
            .replace("’", "")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        repeat(3) {
            s = s.replace(trailingFillerRegex, "").replace(leadingFillerRegex, "").trim()
        }
        return s
    }

    fun parseHypotheses(
        hypotheses: List<String>,
        expectation: ConversationExpectation = ConversationExpectation.NONE
    ): VoiceIntent {
        val nonEmpty = hypotheses.map { it.trim() }.filter { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return VoiceIntent.Unknown("")

        for (candidate in nonEmpty) {
            val parsed = parse(candidate, expectation)
            if (parsed !is VoiceIntent.Unknown) {
                return parsed
            }
        }
        return parse(nonEmpty.first(), expectation)
    }

    fun parse(
        rawTranscript: String,
        expectation: ConversationExpectation = ConversationExpectation.NONE
    ): VoiceIntent {
        val cleanRaw = rawTranscript.trim()
        val normalized = normalize(cleanRaw)
        if (normalized.isEmpty()) return VoiceIntent.Unknown(cleanRaw)

        // Handle conversational yes/no confirmations first when expected
        if (expectation == ConversationExpectation.YES_NO) {
            if (isAffirmative(normalized)) return VoiceIntent.Affirmative
            if (isNegative(normalized)) return VoiceIntent.Negative
        }

        // Check global safety / cancel / confirm even if direct
        if (isNegative(normalized) && normalized in setOf("cancel", "never mind", "abort", "no cancel")) {
            return VoiceIntent.Negative
        }

        // Handle multi-turn entity replies when awaiting specific free-form input
        if (expectation == ConversationExpectation.DESTINATION_NAME &&
            !isControlInterruption(normalized)
        ) {
            val cleanedDest = extractAfterAnyPrefix(cleanRaw, routePrefixes)
                ?.let(::cleanEntityText)
                ?: cleanEntityText(cleanRaw)
            if (cleanedDest.isNotEmpty()) {
                return VoiceIntent.NavigateToDestination(cleanedDest)
            }
        }

        if (expectation == ConversationExpectation.HISTORY_SEARCH_QUERY &&
            !isControlInterruption(normalized)
        ) {
            val cleanedQuery = extractAfterAnyPrefix(cleanRaw, historySearchPrefixes)
                ?.let(::cleanEntityText)
                ?: cleanEntityText(cleanRaw)
            if (cleanedQuery.isNotEmpty()) {
                return VoiceIntent.SearchHistory(cleanedQuery)
            }
        }

        // Direct emergency calling & sharing actions (handled safely with confirmation)
        when {
            normalized.containsAny("call 112", "dial 112", "call emergency services", "dial emergency services") ->
                return VoiceIntent.CallEmergency112

            normalized.containsAny(
                "call emergency contact",
                "call my emergency contact",
                "call primary contact",
                "call trusted contact",
                "dial emergency contact",
                "dial primary contact"
            ) -> return VoiceIntent.CallPrimaryContact

            normalized.containsAny(
                "share my location",
                "share location",
                "send my location",
                "send emergency location",
                "share emergency location",
                "text my location"
            ) -> return VoiceIntent.ShareEmergencyLocation

            normalized.containsAny("speak distress alert", "distress alert", "sound emergency alert") ->
                return VoiceIntent.SpeakDistressAlert

            normalized.containsAny("emergency assistance", "emergency", "sos", "need urgent help") ->
                return VoiceIntent.OpenEmergency
        }

        // Dynamic destination routing ("Route me to Pollachi", "Take me to Pollachi", etc.)
        val extractedDestination = extractDestinationEntity(cleanRaw, normalized)
        if (extractedDestination != null) {
            return VoiceIntent.NavigateToDestination(extractedDestination)
        }

        // History search query ("Search history bus")
        val historyQuery = extractAfterAnyPrefix(cleanRaw, historySearchPrefixes)
        if (!historyQuery.isNullOrBlank()) {
            return VoiceIntent.SearchHistory(cleanEntityText(historyQuery))
        }

        // Place save with optional label
        if (normalized.startsWith("save place as ") || normalized.startsWith("save location as ")) {
            val label = cleanRaw.substringAfter(" as ", "").trim()
            return VoiceIntent.SaveCurrentPlace(label.ifBlank { null })
        }

        return when {
            normalized.containsAny("go back", "previous screen", "navigate back") ->
                VoiceIntent.GoBack

            // Reading & Speech playback controls
            normalized.containsAny("pause reading", "pause reader", "hold reading") ->
                VoiceIntent.PauseReading

            normalized.containsAny("resume reading", "continue reading", "unpause reading", "keep reading") ->
                VoiceIntent.ResumeReading

            normalized.containsAny("stop speaking", "stop talking", "stop voice", "be quiet", "quiet", "stop audio") ->
                VoiceIntent.StopSpeaking

            normalized.containsAny("resume audio", "restore audio", "audio on") ->
                VoiceIntent.ResumeAudio

            normalized.containsAny("unmute alerts", "unmute voice", "unmute navigation", "unmute", "sound on") ->
                VoiceIntent.UnmuteAlerts

            normalized.containsAny("mute alerts", "mute voice", "mute navigation", "mute", "silence") ->
                VoiceIntent.MuteAlerts

            normalized.containsAny("save reading", "save scan", "save this text", "save to history") ->
                VoiceIntent.SaveReadingToHistory

            // Unified Route Assistance & Scene Awareness controls
            normalized.containsAny("start route assistance", "start route guidance", "resume route") ->
                VoiceIntent.StartRouteAssistance

            normalized.containsAny("stop route assistance", "stop route", "cancel route", "cancel directions", "clear route") ->
                VoiceIntent.StopRouteAssistance

            normalized.containsAny("change destination", "new destination", "different destination", "switch destination") ->
                VoiceIntent.ChangeDestination

            normalized.containsAny("repeat directions", "repeat route", "route directions", "directions again") ->
                VoiceIntent.RepeatDirections

            normalized.containsAny(
                "how far is my destination",
                "how far is the destination",
                "distance to destination",
                "how far away",
                "how much farther"
            ) -> VoiceIntent.DistanceToDestination

            normalized.containsAny("what can you see", "what do you see", "describe scene", "whats ahead") ->
                VoiceIntent.WhatCanYouSee

            // History (checked before generic "scan" / "read" keywords)
            normalized.containsAny("replay latest history", "read last scan", "play latest reading", "read latest history") ->
                VoiceIntent.ReplayLatestHistory

            normalized.containsAny("clear reading history", "clear history", "delete all history") ->
                VoiceIntent.ClearHistory

            normalized.containsAny("clear all data", "delete all data", "erase all data") ->
                VoiceIntent.TriggerClearAllData

            normalized.containsAny("history", "saved scans", "reading history") ->
                VoiceIntent.OpenHistory

            normalized.containsAny("open gallery", "import image", "scan from gallery", "pick photo", "gallery") ->
                VoiceIntent.OpenGalleryImport

            normalized.containsAny(
                "scan text",
                "read this",
                "scan this",
                "capture text",
                "scan document",
                "scan sign",
                "read sign",
                "what does this say",
                "run ocr",
                "scan"
            ) -> VoiceIntent.ScanAndReadText

            normalized.containsAny("read aloud", "read text aloud", "play reading") ->
                VoiceIntent.ReadAloud

            normalized.containsAny("repeat", "say again", "say that again", "what did you say", "read again") ->
                VoiceIntent.RepeatLastAnnouncement

            normalized.containsAny("open reading", "reading assistant", "open reader", "book reader", "read mode", "reading mode") ->
                VoiceIntent.OpenReadingAssistant

            // Navigation obstacle detection start/stop
            normalized.containsAny(
                "stop navigation",
                "stop object detection",
                "stop obstacle detection",
                "stop scanning",
                "end navigation",
                "pause navigation"
            ) -> VoiceIntent.StopObstacleDetection

            normalized.containsAny(
                "start navigation",
                "start object detection",
                "start obstacle detection",
                "detect obstacles",
                "open navigation",
                "obstacle navigation",
                "navigation assistant"
            ) -> VoiceIntent.StartObstacleDetection

            // GPS screen without specific query
            normalized.containsAny(
                "navigate to destination",
                "navigate to a destination",
                "gps navigation",
                "open gps",
                "open map",
                "saved places",
                "saved destinations"
            ) -> VoiceIntent.NavigateToDestination(null)

            normalized.containsAny("where am i", "my location", "current location", "compass", "heading") ->
                VoiceIntent.WhereAmI

            normalized.containsAny("save this place", "save place", "save location", "mark place", "add waypoint") ->
                VoiceIntent.SaveCurrentPlace(null)

            // Volume & speech speed
            normalized.containsAny("max volume", "maximum volume", "full volume") ->
                VoiceIntent.AdjustVolume(VolumeDirection.MAX)

            normalized.containsAny("volume up", "turn up volume", "increase volume", "louder", "raise volume") ->
                VoiceIntent.AdjustVolume(VolumeDirection.UP)

            normalized.containsAny("volume down", "turn down volume", "decrease volume", "quieter", "lower volume", "softer") ->
                VoiceIntent.AdjustVolume(VolumeDirection.DOWN)

            normalized.containsAny("speak faster", "faster", "increase speech speed", "speed up", "read faster") ->
                VoiceIntent.AdjustSpeechSpeed(SpeedDirection.FASTER)

            normalized.containsAny("speak slower", "slower", "decrease speech speed", "slow down", "read slower") ->
                VoiceIntent.AdjustSpeechSpeed(SpeedDirection.SLOWER)

            normalized.containsAny("normal speed", "reset speech speed", "default speed") ->
                VoiceIntent.AdjustSpeechSpeed(SpeedDirection.NORMAL)

            // Display & Wake Word Settings
            normalized.containsAny("high contrast on", "enable high contrast", "dark mode on", "enable dark mode") ->
                VoiceIntent.SetHighContrast(true)

            normalized.containsAny("high contrast off", "disable high contrast", "light mode", "warm white mode") ->
                VoiceIntent.SetHighContrast(false)

            normalized.containsAny("enable wake word", "turn on wake word", "wake word on") ->
                VoiceIntent.SetWakeWordEnabled(true)

            normalized.containsAny("disable wake word", "turn off wake word", "wake word off") ->
                VoiceIntent.SetWakeWordEnabled(false)

            // Flashlight
            normalized.containsAny("turn on flashlight", "flashlight on", "torch on", "light on") ->
                VoiceIntent.SetFlashlight(true)

            normalized.containsAny("turn off flashlight", "flashlight off", "torch off", "light off") ->
                VoiceIntent.SetFlashlight(false)

            normalized.containsAny("flashlight", "torch", "toggle light") ->
                VoiceIntent.SetFlashlight(null)

            // App screens
            normalized.containsAny("offline readiness", "check offline", "offline status", "verify models") ->
                VoiceIntent.OpenScreen(BlindNavRoute.OfflineReadiness)

            normalized.containsAny("privacy", "privacy policy", "data policy") ->
                VoiceIntent.OpenScreen(BlindNavRoute.Privacy)

            normalized.containsAny("open settings", "settings", "preferences", "voice settings") ->
                VoiceIntent.OpenScreen(BlindNavRoute.Settings)

            normalized.containsAny("go home", "open home", "home screen", "main dashboard", "home") ->
                VoiceIntent.OpenScreen(BlindNavRoute.Home)

            normalized.containsAny("voice commands", "voice assistant") ->
                VoiceIntent.OpenScreen(BlindNavRoute.Voice)

            normalized.containsAny("help", "instructions", "what can i say", "usage guide") ->
                VoiceIntent.Help

            normalized == "stop" -> VoiceIntent.StopSpeaking
            isAffirmative(normalized) -> VoiceIntent.Affirmative
            isNegative(normalized) -> VoiceIntent.Negative
            else -> VoiceIntent.Unknown(cleanRaw)
        }
    }

    private fun extractDestinationEntity(cleanRaw: String, normalized: String): String? {
        val afterPrefix = extractAfterAnyPrefix(cleanRaw, routePrefixes) ?: return null
        val cleaned = cleanEntityText(afterPrefix)
        if (cleaned.isEmpty()) return null

        val normEntity = normalize(cleaned)
        val reservedTargets = setOf(
            "navigation",
            "navigation assistant",
            "reading assistant",
            "settings",
            "history",
            "home",
            "help",
            "privacy",
            "offline readiness",
            "emergency",
            "a destination",
            "destination"
        )
        if (normEntity in reservedTargets) return null
        if (normalized.contains("reading") && normEntity == "reader") return null
        return cleaned
    }

    private fun extractAfterAnyPrefix(raw: String, prefixes: List<String>): String? {
        val lower = raw.lowercase()
        for (prefix in prefixes) {
            val idx = lower.indexOf(prefix)
            if (idx >= 0) {
                return raw.substring(idx + prefix.length).trim()
            }
        }
        return null
    }

    private fun cleanEntityText(text: String): String {
        return text
            .trim()
            .replace(Regex("[.!?]+$"), "")
            .replace(Regex("(?i)^(to|for)\\s+"), "")
            .replace(Regex("(?i)\\s+(please|now|right now)$"), "")
            .trim()
    }

    private fun isAffirmative(normalized: String): Boolean {
        return normalized in setOf(
            "yes",
            "yeah",
            "yep",
            "confirm",
            "ok",
            "okay",
            "sure",
            "proceed",
            "go ahead",
            "do it",
            "affirmative",
            "yes please",
            "yes confirm"
        )
    }

    private fun isNegative(normalized: String): Boolean {
        return normalized in setOf(
            "no",
            "nope",
            "nah",
            "cancel",
            "never mind",
            "nevermind",
            "abort",
            "stop that",
            "dont",
            "do not",
            "no thanks",
            "no cancel"
        )
    }

    private fun isControlInterruption(normalized: String): Boolean {
        return normalized in setOf(
            "cancel",
            "stop",
            "never mind",
            "go home",
            "go back",
            "help",
            "emergency"
        )
    }

    private fun String.containsAny(vararg keywords: String): Boolean =
        keywords.any { this.contains(it) }
}
