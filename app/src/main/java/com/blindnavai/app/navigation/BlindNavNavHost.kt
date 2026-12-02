package com.blindnavai.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.data.local.UserPreferences
import com.blindnavai.app.ui.screens.EmergencyAssistScreen
import com.blindnavai.app.ui.screens.HelpScreen
import com.blindnavai.app.ui.screens.HistoryScreen
import com.blindnavai.app.ui.screens.HomeScreen
import com.blindnavai.app.ui.screens.NavigationAssistScreen
import com.blindnavai.app.ui.screens.OfflineReadinessScreen
import com.blindnavai.app.ui.screens.OnboardingScreen
import com.blindnavai.app.ui.screens.PlacesCompassScreen
import com.blindnavai.app.ui.screens.PrivacyScreen
import com.blindnavai.app.ui.screens.ReadingAssistScreen
import com.blindnavai.app.ui.screens.SettingsScreen
import com.blindnavai.app.ui.screens.SplashScreen
import com.blindnavai.app.ui.screens.VoiceCommandScreen
import com.blindnavai.app.ui.viewmodel.BlindNavViewModelFactory
import com.blindnavai.app.ui.viewmodel.EmergencyAssistViewModel
import com.blindnavai.app.ui.viewmodel.GlobalActionEvent
import com.blindnavai.app.ui.viewmodel.HistoryViewModel
import com.blindnavai.app.ui.viewmodel.MainViewModel
import com.blindnavai.app.ui.viewmodel.NavigationAssistViewModel
import com.blindnavai.app.ui.viewmodel.OfflineReadinessViewModel
import com.blindnavai.app.ui.viewmodel.PlacesCompassViewModel
import com.blindnavai.app.ui.viewmodel.ReadingAssistViewModel
import com.blindnavai.app.ui.viewmodel.SettingsViewModel

@Composable
fun BlindNavNavHost(
    mainViewModel: MainViewModel,
    viewModelFactory: BlindNavViewModelFactory,
    preferences: UserPreferences?,
    onRequestVoicePermissionAndListen: () -> Unit,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val voiceState by mainViewModel.voiceState.collectAsStateWithLifecycle()
    val speechCapability by mainViewModel.speechCapability.collectAsStateWithLifecycle()
    val isSpeaking by mainViewModel.isSpeaking.collectAsStateWithLifecycle()

    var scanSignal by remember { mutableIntStateOf(0) }
    var torchSignal by remember { mutableIntStateOf(0) }
    var savePlaceSignal by remember { mutableIntStateOf(0) }
    var startNavSignal by remember { mutableIntStateOf(0) }
    var stopNavSignal by remember { mutableIntStateOf(0) }
    var destinationSignal by remember { mutableIntStateOf(0) }
    var pendingDestinationQuery by remember { mutableStateOf<String?>(null) }

    fun navigateTo(route: BlindNavRoute, announce: Boolean = true) {
        navController.navigate(route.route) {
            launchSingleTop = true
        }
        if (announce) {
            mainViewModel.speakScreenAnnouncement(
                "Opened ${route.spokenLabel}",
                SpeechPriority.SYSTEM
            )
        }
    }

    LaunchedEffect(Unit) {
        mainViewModel.globalEvents.collect { event ->
            when (event) {
                is GlobalActionEvent.NavigateTo -> navigateTo(event.route, announce = false)
                GlobalActionEvent.StartNavigation -> {
                    if (navController.currentDestination?.route != BlindNavRoute.Navigate.route) {
                        navigateTo(BlindNavRoute.Navigate, announce = false)
                    }
                    startNavSignal += 1
                }

                GlobalActionEvent.StopNavigation -> {
                    stopNavSignal += 1
                }

                GlobalActionEvent.TriggerScan -> {
                    if (navController.currentDestination?.route != BlindNavRoute.Read.route) {
                        navigateTo(BlindNavRoute.Read, announce = false)
                    }
                    scanSignal += 1
                }

                is GlobalActionEvent.NavigateToDestination -> {
                    if (navController.currentDestination?.route != BlindNavRoute.Places.route) {
                        navigateTo(BlindNavRoute.Places, announce = false)
                    }
                    pendingDestinationQuery = event.destinationQuery
                    destinationSignal += 1
                }

                GlobalActionEvent.ToggleTorch -> {
                    torchSignal += 1
                }

                GlobalActionEvent.SavePlace -> {
                    if (navController.currentDestination?.route != BlindNavRoute.Places.route) {
                        navigateTo(BlindNavRoute.Places, announce = false)
                    }
                    savePlaceSignal += 1
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = BlindNavRoute.Splash.route,
        modifier = modifier
    ) {
        composable(BlindNavRoute.Splash.route) {
            SplashScreen(
                isOnboardingCompleted = preferences?.safetyDisclaimerAccepted,
                onNavigateNext = { completed ->
                    val target = if (completed) {
                        BlindNavRoute.Home.route
                    } else {
                        BlindNavRoute.Onboarding.route
                    }
                    navController.navigate(target) {
                        popUpTo(BlindNavRoute.Splash.route) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(BlindNavRoute.Onboarding.route) {
            OnboardingScreen(
                onReadDisclaimerAloud = mainViewModel::readSafetyDisclaimerAloud,
                onCompleteOnboarding = {
                    mainViewModel.completeOnboarding()
                    navController.navigate(BlindNavRoute.Home.route) {
                        popUpTo(BlindNavRoute.Onboarding.route) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(BlindNavRoute.Home.route) {
            HomeScreen(
                voiceState = voiceState,
                isSpeaking = isSpeaking,
                onNavigate = { route -> navigateTo(route, announce = true) },
                onStartVoiceCommand = onRequestVoicePermissionAndListen,
                onStopSpeaking = mainViewModel::stopSpeaking
            )
        }

        composable(BlindNavRoute.Navigate.route) {
            val vm: NavigationAssistViewModel = viewModel(factory = viewModelFactory)
            NavigationAssistScreen(
                viewModel = vm,
                voiceState = voiceState,
                isSpeaking = isSpeaking,
                startNavSignal = startNavSignal,
                stopNavSignal = stopNavSignal,
                torchSignal = torchSignal,
                onConsumeStartNavSignal = { startNavSignal = 0 },
                onConsumeStopNavSignal = { stopNavSignal = 0 },
                onConsumeTorchSignal = { torchSignal = 0 },
                onStartVoiceCommand = onRequestVoicePermissionAndListen,
                onStopSpeaking = mainViewModel::stopSpeaking,
                onBack = { navController.popBackStack() }
            )
        }

        composable(BlindNavRoute.Read.route) {
            val vm: ReadingAssistViewModel = viewModel(factory = viewModelFactory)
            ReadingAssistScreen(
                viewModel = vm,
                voiceState = voiceState,
                isSpeaking = isSpeaking,
                scanSignal = scanSignal,
                torchSignal = torchSignal,
                onConsumeScanSignal = { scanSignal = 0 },
                onConsumeTorchSignal = { torchSignal = 0 },
                onStartVoiceCommand = onRequestVoicePermissionAndListen,
                onStopSpeaking = mainViewModel::stopSpeaking,
                onBack = { navController.popBackStack() }
            )
        }

        composable(BlindNavRoute.Voice.route) {
            VoiceCommandScreen(
                voiceState = voiceState,
                speechCapability = speechCapability,
                isSpeaking = isSpeaking,
                onStartVoiceCommand = onRequestVoicePermissionAndListen,
                onStopVoiceListening = mainViewModel::stopVoiceListening,
                onStopSpeaking = mainViewModel::stopSpeaking,
                onRunCommandDirectly = mainViewModel::executeCommandDirectly,
                onBack = { navController.popBackStack() }
            )
        }

        composable(BlindNavRoute.Places.route) {
            val vm: PlacesCompassViewModel = viewModel(factory = viewModelFactory)
            PlacesCompassScreen(
                viewModel = vm,
                voiceState = voiceState,
                isSpeaking = isSpeaking,
                savePlaceSignal = savePlaceSignal,
                destinationQuery = pendingDestinationQuery,
                destinationSignal = destinationSignal,
                onConsumeSavePlaceSignal = { savePlaceSignal = 0 },
                onConsumeDestinationSignal = {
                    destinationSignal = 0
                    pendingDestinationQuery = null
                },
                onStartVoiceCommand = onRequestVoicePermissionAndListen,
                onStopSpeaking = mainViewModel::stopSpeaking,
                onBack = { navController.popBackStack() }
            )
        }

        composable(BlindNavRoute.Emergency.route) {
            val emergencyVm: EmergencyAssistViewModel = viewModel(factory = viewModelFactory)
            EmergencyAssistScreen(
                viewModel = emergencyVm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(BlindNavRoute.History.route) {
            val vm: HistoryViewModel = viewModel(factory = viewModelFactory)
            HistoryScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(BlindNavRoute.Settings.route) {
            val vm: SettingsViewModel = viewModel(factory = viewModelFactory)
            SettingsScreen(
                viewModel = vm,
                onReplayOnboarding = {
                    navController.navigate(BlindNavRoute.Onboarding.route) {
                        launchSingleTop = true
                    }
                },
                onOpenOfflineReadiness = {
                    navigateTo(BlindNavRoute.OfflineReadiness, announce = true)
                },
                onOpenPrivacy = {
                    navigateTo(BlindNavRoute.Privacy, announce = true)
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BlindNavRoute.OfflineReadiness.route) {
            val vm: OfflineReadinessViewModel = viewModel(factory = viewModelFactory)
            OfflineReadinessScreen(
                viewModel = vm,
                onOpenTtsSettings = {
                    navigateTo(BlindNavRoute.Settings, announce = true)
                },
                onOpenVoiceFallback = {
                    navigateTo(BlindNavRoute.Voice, announce = true)
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BlindNavRoute.Privacy.route) {
            val settingsVm: SettingsViewModel = viewModel(factory = viewModelFactory)
            val context = androidx.compose.ui.platform.LocalContext.current
            PrivacyScreen(
                onSpeakSummary = mainViewModel::speakScreenAnnouncement,
                onOpenOfflineReadiness = {
                    navigateTo(BlindNavRoute.OfflineReadiness, announce = true)
                },
                onClearAllLocalData = {
                    settingsVm.clearAllLocalData(context)
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(BlindNavRoute.Help.route) {
            HelpScreen(
                onSpeakGuide = mainViewModel::speakScreenAnnouncement,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
