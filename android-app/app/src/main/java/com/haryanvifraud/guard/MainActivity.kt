package com.haryanvifraud.guard

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.haryanvifraud.guard.ui.navigation.NavRoutes
import com.haryanvifraud.guard.ui.screens.DiagnosticScreen
import com.haryanvifraud.guard.ui.screens.HomeDashboardScreen
import com.haryanvifraud.guard.ui.screens.IncomingCallScreen
import com.haryanvifraud.guard.ui.screens.LiveCallAnalysisScreen
import com.haryanvifraud.guard.ui.screens.OnboardingScreen
import com.haryanvifraud.guard.ui.screens.PostCallReportScreen
import com.haryanvifraud.guard.ui.screens.SettingsScreen
import com.haryanvifraud.guard.ui.theme.FraudGuardTheme
import com.haryanvifraud.guard.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialTarget = intent?.getStringExtra("navigate_to")

        setContent {
            FraudGuardTheme {
                val vm: MainViewModel = viewModel()
                val prefs by vm.preferences.collectAsState()
                val connectivity by vm.connectivity.collectAsState()
                val liveState by vm.liveState.collectAsState()
                val recentReports by vm.recentReports.collectAsState()
                val callEvent by vm.callEvents.collectAsState()
                val diagRunning by vm.diagnosticRunning.collectAsState()
                val diagSteps by vm.diagnosticSteps.collectAsState()
                val selectedReport by vm.selectedReport.collectAsState()

                val navController = rememberNavController()

                val folderPickerLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { uri ->
                    if (uri != null) {
                        vm.onRecordingDirectoryPicked(uri)
                    }
                }

                val startDestination = when {
                    initialTarget == "live" -> NavRoutes.LIVE_ANALYSIS
                    !prefs.onboardingCompleted -> NavRoutes.ONBOARDING
                    else -> NavRoutes.HOME
                }

                NavHost(navController = navController, startDestination = startDestination) {
                    composable(NavRoutes.ONBOARDING) {
                        OnboardingScreen(
                            prefs = prefs,
                            onPickDirectory = { folderPickerLauncher.launch(null) },
                            onSaveBackend = { url, token -> vm.saveBackendConfig(url, token) },
                            onSaveMonitoring = { en, interval, notif, vib, consent ->
                                vm.saveMonitoringPreferences(en, interval, notif, vib, consent)
                            },
                            onComplete = {
                                vm.completeOnboarding()
                                navController.navigate(NavRoutes.HOME) {
                                    popUpTo(NavRoutes.ONBOARDING) { inclusive = true }
                                }
                            },
                            onOpenDiagnostic = { navController.navigate(NavRoutes.DIAGNOSTIC) }
                        )
                    }

                    composable(NavRoutes.HOME) {
                        HomeDashboardScreen(
                            prefs = prefs,
                            connectivity = connectivity,
                            liveState = liveState,
                            recentReports = recentReports,
                            onToggleMonitoring = { enabled ->
                                vm.saveMonitoringPreferences(
                                    enabled = enabled,
                                    intervalSeconds = prefs.analysisIntervalSeconds,
                                    notificationsEnabled = prefs.notificationsEnabled,
                                    vibrationEnabled = prefs.vibrationEnabled,
                                    consentGranted = prefs.consentGranted
                                )
                            },
                            onRefreshConnectivity = { vm.checkBackendConnectivity() },
                            onStartManualMonitoring = {
                                vm.startManualMonitoring(isTestMode = false)
                                navController.navigate(NavRoutes.LIVE_ANALYSIS)
                            },
                            onStartDevTestMode = {
                                vm.startManualMonitoring(isTestMode = true)
                                navController.navigate(NavRoutes.LIVE_ANALYSIS)
                            },
                            onOpenLiveScreen = { navController.navigate(NavRoutes.LIVE_ANALYSIS) },
                            onOpenIncomingCall = { navController.navigate(NavRoutes.INCOMING_CALL) },
                            onOpenDiagnostic = { navController.navigate(NavRoutes.DIAGNOSTIC) },
                            onOpenSettings = { navController.navigate(NavRoutes.SETTINGS) },
                            onOpenReport = { report ->
                                vm.openReport(report)
                                navController.navigate(NavRoutes.POST_CALL_REPORT)
                            }
                        )
                    }

                    composable(NavRoutes.DIAGNOSTIC) {
                        DiagnosticScreen(
                            isRunning = diagRunning,
                            steps = diagSteps,
                            onRunDiagnostic = { vm.runRecordingFeasibilityDiagnostic() },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(NavRoutes.INCOMING_CALL) {
                        IncomingCallScreen(
                            callEvent = callEvent,
                            prefs = prefs,
                            liveState = liveState,
                            onConsentChange = { consent ->
                                vm.saveMonitoringPreferences(
                                    enabled = prefs.liveMonitoringEnabled,
                                    intervalSeconds = prefs.analysisIntervalSeconds,
                                    notificationsEnabled = prefs.notificationsEnabled,
                                    vibrationEnabled = prefs.vibrationEnabled,
                                    consentGranted = consent
                                )
                            },
                            onStartMonitoring = {
                                vm.startManualMonitoring(isTestMode = false)
                                navController.navigate(NavRoutes.LIVE_ANALYSIS)
                            },
                            onStopMonitoring = { vm.stopMonitoring(withdrawConsent = false) },
                            onOpenLiveAnalysis = { navController.navigate(NavRoutes.LIVE_ANALYSIS) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(NavRoutes.LIVE_ANALYSIS) {
                        LiveCallAnalysisScreen(
                            state = liveState,
                            onSelectCandidate = { vm.selectDisambiguatedRecording(it) },
                            onSpeakText = { vm.speakText(it) },
                            onStopMonitoring = { vm.stopMonitoring(withdrawConsent = false) },
                            onWithdrawConsent = {
                                vm.stopMonitoring(withdrawConsent = true)
                                navController.popBackStack()
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(NavRoutes.POST_CALL_REPORT) {
                        PostCallReportScreen(
                            report = selectedReport,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(NavRoutes.SETTINGS) {
                        SettingsScreen(
                            prefs = prefs,
                            onPickDirectory = { folderPickerLauncher.launch(null) },
                            onSaveBackend = { url, token -> vm.saveBackendConfig(url, token) },
                            onSaveMonitoring = { en, interval, notif, vib, consent ->
                                vm.saveMonitoringPreferences(en, interval, notif, vib, consent)
                            },
                            onSaveOverlayAndVoice = { overlay, ask, defExp, autoExp, voice, autoSpeak ->
                                vm.saveOverlayAndVoiceSettings(overlay, ask, defExp, autoExp, voice, autoSpeak)
                            },
                            onResetOverlayPosition = { vm.resetOverlayPosition() },
                            onSaveLimits = { mb, dur, lang -> vm.updateAdvancedLimits(mb, dur, lang) },
                            onOpenDiagnostic = { navController.navigate(NavRoutes.DIAGNOSTIC) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}
