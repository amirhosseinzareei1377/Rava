package com.rava.android.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rava.android.service.GatewayRuntimeState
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
import com.rava.android.ui.theme.RavaTheme
import com.rava.core.audio.provider.AudioProviderType
import com.rava.core.audio.provider.CellularAudioCapabilities
import com.rava.core.compatibility.AudioCapabilityProbeSummary
import com.rava.core.compatibility.BatteryRestrictionRisk
import com.rava.core.compatibility.ChipsetFamily
import com.rava.core.compatibility.CompatibilityClassification
import com.rava.core.compatibility.DeviceCompatibilityReport
import com.rava.core.compatibility.DeviceHardwareProfile
import com.rava.core.data.db.DiagnosticEventEntity
import com.rava.core.data.db.PairedDeviceEntity
import com.rava.core.data.prefs.RavaSettings
import com.rava.core.protocol.proto.TransportMode
import com.rava.core.telecom.SimSlotSnapshot
import com.rava.core.transport.TransportConnectionState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Renders all 18 implemented Jetpack Compose screens natively on JVM via Robolectric Native Graphics
 * and writes high-resolution PNG screenshots to `docs/screenshots/` for side-by-side comparison
 * against all 18 supplied UI references.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class Rava18ScreensScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("../docs/screenshots").canonicalFile.apply {
        mkdirs()
    }

    private fun testHardware(smsGranted: Boolean = false) = DeviceHardwareProfile(
        manufacturer = "Samsung",
        brand = "samsung",
        model = "SM-S731B",
        androidSdkInt = 35,
        androidRelease = "15",
        firmwareVersion = "BP1A",
        socModel = "s5e9945",
        chipsetFamily = ChipsetFamily.SAMSUNG_EXYNOS,
        supportsLowLatencyAudio = true,
        supportsProAudio = false,
        supportsUsbHost = true,
        supportsBlePeripheralMode = true,
        supportsBluetoothHfpAg = true,
        supportsWifiDirectOrNsd = true,
        isBatteryOptimizationIgnored = true,
        batteryRestrictionRisk = BatteryRestrictionRisk.HIGH,
        hasDefaultDialerRole = true,
        hasSmsPermissions = smsGranted,
        hasContactsPermission = true,
    )

    private fun testRuntimeState(smsGranted: Boolean = false) = GatewayRuntimeState(
        gatewayRunning = true,
        connectedIphoneName = "iPhone 16 Pro",
        activeTransport = TransportMode.LOCAL_WIFI,
        transportConnectionState = TransportConnectionState.CONNECTED,
        batteryPercent = 82,
        isCharging = false,
        rttMs = 24,
        jitterMs = 2.1f,
        packetLossPercent = 0.2f,
        activePairingQrUri = "rava://pair/v1?token=test-session&dev=SM-S731B&pk=abc123&nonce=xyz",
        activePairingSasCode = "382516",
        activePairingExpiresAtMs = System.currentTimeMillis() + 102_000L,
        sims = listOf(
            SimSlotSnapshot(1, 0, "همراه اول", "SIM 1", "ir", "0912****123", true, true, true, false, -85, 4),
            SimSlotSnapshot(2, 1, "ایرانسل", "SIM 2", "ir", "0935****456", false, false, true, false, -92, 3),
        ),
        audioCapabilities = CellularAudioCapabilities(
            providerType = AudioProviderType.NONE_UNAVAILABLE,
            providerName = "No Authorized Cellular Audio Provider",
            canCaptureAuthorizedDownlink = false,
            canDeliverAuthorizedUplink = false,
            requiresExternalHardware = false,
            requiresSystemPrivileges = false,
            supportedFormats = emptyList(),
            limitationReason = "Stock Android restricts direct cellular Rx/Tx PCM access",
        ),
        compatibilityReport = DeviceCompatibilityReport(
            classification = CompatibilityClassification.CALL_CONTROL_ONLY,
            hardwareProfile = testHardware(smsGranted),
            audioProbe = AudioCapabilityProbeSummary("Unavailable", false, false, false, "Blocked by OS"),
            oemGuidanceKey = "oem_guide_samsung",
            summaryMessage = "Call control active; cellular audio unavailable",
            configVersion = "2026.12.21-baseline.1",
        ),
    )

    private fun testDevices() = listOf(
        PairedDeviceEntity("ios-1", "iPhone 16 Pro", "iPhone17,1", "pk1", 1000L, 2000L),
        PairedDeviceEntity("ios-2", "iPhone 13", "iPhone14,5", "pk2", 1000L, 1500L),
    )

    private fun testEvents() = listOf(
        DiagnosticEventEntity(1L, System.currentTimeMillis(), "COMPAT", "CALL_CONTROL_ONLY", "Stock Android blocks direct telephony PCM"),
    )

    private fun capture(filename: String, content: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            RavaTheme(darkModePreference = "DARK", isRtl = true) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    content()
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.mainClock.advanceTimeByFrame()

        val decorView = composeRule.activity.window.decorView
        val width = decorView.width.coerceAtLeast(1080)
        val height = decorView.height.coerceAtLeast(2400)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        composeRule.activityRule.scenario.onActivity { act ->
            val v = act.window.decorView
            v.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY),
            )
            v.layout(0, 0, width, height)
            v.draw(canvas)
        }
        val outFile = File(outDir, filename)
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bitmap.recycle()
        assert(outFile.exists() && outFile.length() > 1_000L)
    }

    @Test
    fun render01_connectHome() = capture("01_connect_home.png") {
        ConnectHomeScreen(isFa = true, onOpenSettings = {}, onShowQrCode = {}, onOpenConnectionGuide = {})
    }

    @Test
    fun render02_pairingQr() = capture("02_pairing_qr.png") {
        PairingQrScreen(state = testRuntimeState(), isFa = true, onBack = {}, onGenerateNewCode = {}, onProceedToConfirm = {})
    }

    @Test
    fun render03_pairingConfirm() = capture("03_pairing_confirm.png") {
        PairingConfirmScreen(state = testRuntimeState(), isFa = true, onBack = {}, onConfirm = {}, onCancel = {})
    }

    @Test
    fun render04_permissions() = capture("04_permissions.png") {
        PermissionsScreen(state = testRuntimeState(), isFa = true, onBack = {}, onRefresh = {}, onContinue = {})
    }

    @Test
    fun render05_compatibility() = capture("05_compatibility.png") {
        CompatibilityCheckScreen(state = testRuntimeState(), isFa = true, onBack = {}, onRecheck = {})
    }

    @Test
    fun render06_connectedHome() = capture("06_connected_home.png") {
        ConnectedDashboardScreen(state = testRuntimeState(smsGranted = true), pairedDevices = testDevices(), isFa = true, onOpenSettings = {}, onCheckAudioIssue = {})
    }

    @Test
    fun render07_settings() = capture("07_settings.png") {
        SettingsMenuScreen(isFa = true, onCloseOrBack = {}, onNavigate = {})
    }

    @Test
    fun render08_devices() = capture("08_devices.png") {
        DevicesScreen(state = testRuntimeState(), devices = testDevices(), isFa = true, onBack = {}, onAddDevice = {}, onRevokeAll = {})
    }

    @Test
    fun render09_sim() = capture("09_sim.png") {
        SimScreen(state = testRuntimeState(), settings = RavaSettings(), isFa = true, onBack = {}, onSelectDefaultSim = {}, onOpenPermissions = {})
    }

    @Test
    fun render10_audioCall() = capture("10_audio_call.png") {
        AudioCallSettingsScreen(settings = RavaSettings(), isFa = true, onBack = {}, onSelectQuality = {}, onToggleNoiseSuppression = {}, onToggleEchoCancellation = {}, onUpdateAdvanced = { _, _, _, _ -> })
    }

    @Test
    fun render11_connectionType() = capture("11_connection_type.png") {
        ConnectionTypeScreen(settings = RavaSettings(), isFa = true, onBack = {}, onSelectMode = {})
    }

    @Test
    fun render12_privacy() = capture("12_privacy.png") {
        PrivacyScreen(
            settings = RavaSettings(allowSensitiveOtpForwarding = true, hideOtpOnLockScreen = true, appLockEnabled = true, contactsSyncConsent = false),
            isFa = true,
            onBack = {},
            onUpdatePrivacy = { _, _, _, _ -> },
            onClearData = {},
        )
    }

    @Test
    fun render13_diagnostics() = capture("13_diagnostics.png") {
        DiagnosticsScreen(state = testRuntimeState(), events = testEvents(), isFa = true, onOpenSettings = {}, onRecheck = {}, onOpenBatteryGuide = {})
    }

    @Test
    fun render14_subscription() = capture("14_subscription.png") {
        SubscriptionScreen(settings = RavaSettings(), isFa = true, onBack = {}, onSelectPlan = {}, onViewPlans = {}, onRestorePurchase = {})
    }

    @Test
    fun render15_about() = capture("15_about.png") {
        AboutScreen(isFa = true, onOpenSettings = {}, onOpenConnectionGuide = {}, onOpenPrivacy = {}, onOpenSupport = {}, onOpenTerms = {})
    }

    @Test
    fun render16_connectionGuide() = capture("16_connection_guide.png") {
        ConnectionGuideScreen(isFa = true, onBack = {}, onShowQrCode = {})
    }

    @Test
    fun render17_appearanceLanguage() = capture("17_appearance_language.png") {
        AppearanceLanguageScreen(settings = RavaSettings(), isFa = true, onBack = {}, onSelectTheme = {}, onSelectLanguage = {})
    }

    @Test
    fun render18_batteryGuide() = capture("18_battery_guide.png") {
        BatteryGuideScreen(isFa = true, onBack = {})
    }
}
