package com.rava.android.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.rava.android.ui.screens.AboutScreen
import com.rava.android.ui.screens.AppearanceLanguageScreen
import com.rava.android.ui.screens.AudioCallSettingsScreen
import com.rava.android.ui.screens.BatteryGuideScreen
import com.rava.android.ui.screens.CompatibilityCheckScreen
import com.rava.android.ui.screens.ConnectHomeScreen
import com.rava.android.ui.screens.ConnectedDashboardScreen
import com.rava.android.ui.screens.ConnectionGuideScreen
import com.rava.android.ui.screens.ConnectionTypeScreen
import com.rava.android.ui.screens.DevicesScreen
import com.rava.android.ui.screens.DiagnosticsScreen
import com.rava.android.ui.screens.PairingConfirmScreen
import com.rava.android.ui.screens.PairingQrScreen
import com.rava.android.ui.screens.PermissionsScreen
import com.rava.android.ui.screens.PrivacyScreen
import com.rava.android.ui.screens.SettingsMenuScreen
import com.rava.android.ui.screens.SimScreen
import com.rava.android.ui.screens.SubscriptionScreen
import com.rava.android.ui.screens.WirelessDebuggingOnboardingScreen
import com.rava.android.ui.theme.RavaTheme
import com.rava.core.transport.TransportConnectionState

/**
 * Exact 18-screen navigation routes matching all 18 UI reference screens.
 * No bottom navigation bar — minimalist top-bar (`rava` + settings gear / back arrow) matching reference.
 */
object RavaRoutes {
    const val CONNECT_HOME = "connect_home"             // Screen 1: اتصال به آیفون (Disconnected)
    const val PAIRING_QR = "pairing_qr"                 // Screen 2: اتصال به آیفون (QR + Timer)
    const val PAIRING_CONFIRM = "pairing_confirm"       // Screen 3: تأیید اتصال (6-digit SAS)
    const val PERMISSIONS = "permissions"               // Screen 4: مجوزها
    const val COMPATIBILITY = "compatibility"           // Screen 5: بررسی سازگاری
    const val CONNECTED_HOME = "connected_home"         // Screen 6: داشبورد متصل (iPhone...)
    const val SETTINGS = "settings"                     // Screen 7: تنظیمات
    const val DEVICES = "devices"                       // Screen 8: دستگاه‌ها
    const val SIMS = "sims"                             // Screen 9: سیم‌کارت
    const val AUDIO_CALL = "audio_call"                 // Screen 10: صدا و تماس
    const val CONNECTION_TYPE = "connection_type"       // Screen 11: نوع اتصال
    const val PRIVACY = "privacy"                       // Screen 12: حریم خصوصی
    const val DIAGNOSTICS = "diagnostics"               // Screen 13: عیب‌یابی
    const val SUBSCRIPTION = "subscription"             // Screen 14: اشتراک (rava+)
    const val ABOUT = "about"                           // Screen 15: درباره راوا
    const val CONNECTION_GUIDE = "connection_guide"     // Screen 16: راهنمای اتصال
    const val APPEARANCE_LANGUAGE = "appearance_lang"   // Screen 17: ظاهر و زبان
    const val BATTERY_GUIDE = "battery_guide"           // Screen 18: راهنمای باتری
    const val WIRELESS_DEBUGGING = "wireless_debugging" // Diagnostics sub-flow: اشکال‌زدایی بی‌سیم و سازگاری صدا
}

@Composable
fun RavaAppRoot(
    debugRouteOverride: String? = null,
    viewModel: RavaViewModel = hiltViewModel(),
) {
    val state by viewModel.runtimeState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val pairedDevices by viewModel.pairedDevices.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
    val banner by viewModel.toastBanner.collectAsStateWithLifecycle()

    val isFa = settings.languageTag != "en"
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val hasActiveConnection = state.transportConnectionState == TransportConnectionState.CONNECTED ||
        pairedDevices.isNotEmpty()
    val startRoute = remember(hasActiveConnection) {
        if (hasActiveConnection) RavaRoutes.CONNECTED_HOME else RavaRoutes.CONNECT_HOME
    }

    LaunchedEffect(debugRouteOverride) {
        if (!debugRouteOverride.isNullOrBlank()) {
            navController.navigate(debugRouteOverride) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(banner) {
        if (!banner.isNullOrBlank()) {
            snackbarHostState.showSnackbar(banner!!)
            viewModel.dismissBanner()
        }
    }

    RavaTheme(darkModePreference = settings.darkModePreference, isRtl = isFa) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = startRoute,
                modifier = Modifier.padding(innerPadding),
            ) {
                // Screen 1: Disconnected Home
                composable(RavaRoutes.CONNECT_HOME) {
                    ConnectHomeScreen(
                        isFa = isFa,
                        onOpenSettings = { navController.navigate(RavaRoutes.SETTINGS) },
                        onShowQrCode = {
                            viewModel.startGateway()
                            viewModel.startPairing()
                            navController.navigate(RavaRoutes.PAIRING_QR)
                        },
                        onOpenConnectionGuide = { navController.navigate(RavaRoutes.CONNECTION_GUIDE) },
                    )
                }

                // Screen 2: QR Pairing Code + Countdown
                composable(RavaRoutes.PAIRING_QR) {
                    PairingQrScreen(
                        state = state,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onGenerateNewCode = viewModel::startPairing,
                        onProceedToConfirm = { navController.navigate(RavaRoutes.PAIRING_CONFIRM) },
                    )
                }

                // Screen 3: SAS 6-digit Pairing Confirmation
                composable(RavaRoutes.PAIRING_CONFIRM) {
                    PairingConfirmScreen(
                        state = state,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onConfirm = {
                            viewModel.startGateway()
                            navController.navigate(RavaRoutes.PERMISSIONS)
                        },
                        onCancel = {
                            viewModel.cancelPairing()
                            navController.popBackStack(RavaRoutes.CONNECT_HOME, inclusive = false)
                        },
                    )
                }

                // Screen 4: Permissions
                composable(RavaRoutes.PERMISSIONS) {
                    PermissionsScreen(
                        state = state,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onRefresh = viewModel::refreshCompatibility,
                        onContinue = { navController.navigate(RavaRoutes.COMPATIBILITY) },
                    )
                }

                // Screen 5: Compatibility Check
                composable(RavaRoutes.COMPATIBILITY) {
                    CompatibilityCheckScreen(
                        state = state,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onRecheck = viewModel::refreshCompatibility,
                    )
                }

                // Screen 6: Connected Home Dashboard
                composable(RavaRoutes.CONNECTED_HOME) {
                    ConnectedDashboardScreen(
                        state = state,
                        pairedDevices = pairedDevices,
                        isFa = isFa,
                        onOpenSettings = { navController.navigate(RavaRoutes.SETTINGS) },
                        onCheckAudioIssue = { navController.navigate(RavaRoutes.DIAGNOSTICS) },
                    )
                }

                // Screen 7: Settings Menu
                composable(RavaRoutes.SETTINGS) {
                    SettingsMenuScreen(
                        isFa = isFa,
                        onCloseOrBack = { navController.popBackStack() },
                        onNavigate = { navController.navigate(it) },
                    )
                }

                // Screen 8: Devices
                composable(RavaRoutes.DEVICES) {
                    DevicesScreen(
                        state = state,
                        devices = pairedDevices,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onAddDevice = {
                            viewModel.startPairing()
                            navController.navigate(RavaRoutes.PAIRING_QR)
                        },
                        onRevokeAll = viewModel::revokeAllActiveDevices,
                    )
                }

                // Screen 9: SIM Management
                composable(RavaRoutes.SIMS) {
                    SimScreen(
                        state = state,
                        settings = settings,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onSelectDefaultSim = viewModel::setDefaultVoiceSim,
                        onOpenPermissions = { navController.navigate(RavaRoutes.PERMISSIONS) },
                    )
                }

                // Screen 10: Audio & Call Settings
                composable(RavaRoutes.AUDIO_CALL) {
                    AudioCallSettingsScreen(
                        settings = settings,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onSelectQuality = viewModel::setAudioQualityTier,
                        onToggleNoiseSuppression = { ns ->
                            viewModel.updateAudioToggles(settings.aecEnabled, ns, settings.agcEnabled, settings.dtxEnabled, settings.fecEnabled)
                        },
                        onToggleEchoCancellation = { aec ->
                            viewModel.updateAudioToggles(aec, settings.noiseSuppressionEnabled, settings.agcEnabled, settings.dtxEnabled, settings.fecEnabled)
                        },
                        onUpdateAdvanced = { agc, dtx, fec, frameMs ->
                            viewModel.updateAudioToggles(settings.aecEnabled, settings.noiseSuppressionEnabled, agc, dtx, fec)
                            viewModel.setAudioFrameMs(frameMs)
                        },
                    )
                }

                // Screen 11: Connection Type
                composable(RavaRoutes.CONNECTION_TYPE) {
                    ConnectionTypeScreen(
                        settings = settings,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onSelectMode = viewModel::setTransportMode,
                    )
                }

                // Screen 12: Privacy
                composable(RavaRoutes.PRIVACY) {
                    PrivacyScreen(
                        settings = settings,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onUpdatePrivacy = { sms, showBody, appLock, contacts ->
                            viewModel.updatePrivacy(
                                allowOtp = sms,
                                hideLock = !showBody,
                                contacts = contacts,
                                avatars = settings.contactAvatarsConsent,
                                appLock = appLock,
                            )
                        },
                        onClearData = viewModel::clearLocalData,
                    )
                }

                // Screen 13: Diagnostics
                composable(RavaRoutes.DIAGNOSTICS) {
                    DiagnosticsScreen(
                        state = state,
                        events = diagnostics,
                        isFa = isFa,
                        onOpenSettings = { navController.navigate(RavaRoutes.SETTINGS) },
                        onRecheck = {
                            viewModel.runSelfHealReconnect()
                            viewModel.runFullValidation()
                        },
                        onOpenBatteryGuide = { navController.navigate(RavaRoutes.BATTERY_GUIDE) },
                        onOpenWirelessDebugging = {
                            viewModel.runFullValidation()
                            navController.navigate(RavaRoutes.WIRELESS_DEBUGGING)
                        },
                    )
                }

                // Screen 14: Subscription (rava+)
                composable(RavaRoutes.SUBSCRIPTION) {
                    SubscriptionScreen(
                        settings = settings,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onSelectPlan = viewModel::setSubscriptionPlan,
                        onViewPlans = { viewModel.showNotice(if (isFa) "حالت محلی رایگان است؛ سرویس ابری اختیاری فعال نشده." else "Local mode is free; optional cloud plans not active.") },
                        onRestorePurchase = { viewModel.showNotice(if (isFa) "خریدی برای بازیابی یافت نشد." else "No previous purchase found.") },
                    )
                }

                // Screen 15: About RAVA
                composable(RavaRoutes.ABOUT) {
                    AboutScreen(
                        isFa = isFa,
                        onOpenSettings = { navController.navigate(RavaRoutes.SETTINGS) },
                        onOpenConnectionGuide = { navController.navigate(RavaRoutes.CONNECTION_GUIDE) },
                        onOpenPrivacy = { navController.navigate(RavaRoutes.PRIVACY) },
                        onOpenSupport = { viewModel.showNotice(if (isFa) "پشتیبانی فنی راوا: rava-support" else "RAVA Support") },
                        onOpenTerms = { viewModel.showNotice(if (isFa) "شرایط استفاده و شفافیت فنی در مستندات راوا" else "RAVA Terms of Service") },
                    )
                }

                // Screen 16: Connection Guide
                composable(RavaRoutes.CONNECTION_GUIDE) {
                    ConnectionGuideScreen(
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onShowQrCode = {
                            viewModel.startPairing()
                            navController.navigate(RavaRoutes.PAIRING_QR)
                        },
                    )
                }

                // Screen 17: Appearance & Language
                composable(RavaRoutes.APPEARANCE_LANGUAGE) {
                    AppearanceLanguageScreen(
                        settings = settings,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onSelectTheme = viewModel::setDarkMode,
                        onSelectLanguage = viewModel::setLanguage,
                    )
                }

                // Screen 18: Battery Guide
                composable(RavaRoutes.BATTERY_GUIDE) {
                    BatteryGuideScreen(
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                    )
                }

                // Wireless Debugging & Cellular Audio Audit sub-flow
                composable(RavaRoutes.WIRELESS_DEBUGGING) {
                    WirelessDebuggingOnboardingScreen(
                        snapshot = state.wirelessDebugging,
                        validationReport = state.validationReport,
                        isFa = isFa,
                        onBack = { navController.popBackStack() },
                        onRunVerification = viewModel::runFullValidation,
                    )
                }
            }
        }
    }
}
