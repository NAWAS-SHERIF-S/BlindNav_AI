package com.blindnavai.app.navigation

sealed class BlindNavRoute(val route: String, val spokenLabel: String) {
    data object Splash : BlindNavRoute("splash", "BlindNav AI")
    data object Onboarding : BlindNavRoute("onboarding", "First launch setup and safety guide")
    data object Home : BlindNavRoute("home", "Home dashboard")
    data object Navigate : BlindNavRoute("navigate", "Live navigation assistant")
    data object Read : BlindNavRoute("read", "Reading assistant")
    data object Voice : BlindNavRoute("voice", "Voice command assistant")
    data object Places : BlindNavRoute("places", "GPS navigation and compass")
    data object Emergency : BlindNavRoute("emergency", "Emergency assistance")
    data object History : BlindNavRoute("history", "Reading history")
    data object Settings : BlindNavRoute("settings", "Settings")
    data object OfflineReadiness : BlindNavRoute("offline_readiness", "Offline readiness status")
    data object Privacy : BlindNavRoute("privacy", "Privacy information")
    data object Help : BlindNavRoute("help", "Help and usage instructions")
}
