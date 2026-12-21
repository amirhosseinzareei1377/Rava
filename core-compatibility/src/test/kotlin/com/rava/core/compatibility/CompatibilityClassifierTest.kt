package com.rava.core.compatibility

import org.junit.Assert.assertEquals
import org.junit.Test

class CompatibilityClassifierTest {

    private fun baseProfile(
        sdk: Int = 34,
        dialer: Boolean = true,
        sms: Boolean = true,
    ) = DeviceHardwareProfile(
        manufacturer = "Samsung",
        brand = "samsung",
        model = "SM-S928B",
        androidSdkInt = sdk,
        androidRelease = "14",
        firmwareVersion = "UP1A",
        socModel = "Snapdragon 8 Gen 3",
        chipsetFamily = ChipsetFamily.QUALCOMM_SNAPDRAGON,
        supportsLowLatencyAudio = true,
        supportsProAudio = true,
        supportsUsbHost = true,
        supportsBlePeripheralMode = true,
        supportsBluetoothHfpAg = true,
        supportsWifiDirectOrNsd = true,
        isBatteryOptimizationIgnored = true,
        batteryRestrictionRisk = BatteryRestrictionRisk.HIGH,
        hasDefaultDialerRole = dialer,
        hasSmsPermissions = sms,
        hasContactsPermission = true,
    )

    @Test
    fun stockDeviceWithoutAuthorizedAudioBridgeNeverClaimsFullSupport() {
        val classifier = CompatibilityClassifier()
        val report = classifier.classify(
            hardware = baseProfile(dialer = true),
            audioProbe = AudioCapabilityProbeSummary(
                providerName = "UnavailableCellularAudioProvider",
                canCaptureDownlink = false,
                canInjectUplink = false,
                requiresUserSetup = false,
                limitationReason = "Stock Android blocks CAPTURE_AUDIO_OUTPUT & MODIFY_AUDIO_ROUTING",
            ),
        )
        assertEquals(CompatibilityClassification.CALL_CONTROL_ONLY, report.classification)
    }

    @Test
    fun deviceWithVerifiedUsbBridgeAndDialerRoleClassifiesFullySupported() {
        val classifier = CompatibilityClassifier()
        val report = classifier.classify(
            hardware = baseProfile(dialer = true),
            audioProbe = AudioCapabilityProbeSummary(
                providerName = "UsbAudioBridgeProvider",
                canCaptureDownlink = true,
                canInjectUplink = true,
                requiresUserSetup = false,
                limitationReason = "",
            ),
        )
        assertEquals(CompatibilityClassification.FULLY_SUPPORTED, report.classification)
    }

    @Test
    fun deviceBelowAndroid11IsUnsupported() {
        val classifier = CompatibilityClassifier()
        val report = classifier.classify(
            hardware = baseProfile(sdk = 29),
            audioProbe = AudioCapabilityProbeSummary("None", false, false, false, "Old SDK"),
        )
        assertEquals(CompatibilityClassification.UNSUPPORTED, report.classification)
    }
}
