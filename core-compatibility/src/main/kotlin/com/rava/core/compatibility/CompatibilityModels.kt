package com.rava.core.compatibility

import kotlinx.serialization.Serializable

enum class CompatibilityClassification {
    FULLY_SUPPORTED,
    CALL_CONTROL_ONLY,
    MESSAGING_ONLY,
    AUDIO_UNAVAILABLE,
    REQUIRES_SETUP,
    UNTESTED,
    UNSUPPORTED,
}

enum class ChipsetFamily(val displayName: String) {
    QUALCOMM_SNAPDRAGON("Qualcomm Snapdragon"),
    SAMSUNG_EXYNOS("Samsung Exynos"),
    MEDIATEK_DIMENSITY("MediaTek Dimensity"),
    MEDIATEK_HELIO("MediaTek Helio"),
    GOOGLE_TENSOR("Google Tensor"),
    UNISOC("Unisoc"),
    HISILICON_KIRIN("HiSilicon Kirin"),
    UNKNOWN("Unknown SoC"),
}

enum class BatteryRestrictionRisk {
    LOW,
    MODERATE,
    HIGH,
    VERY_HIGH,
}

data class DeviceHardwareProfile(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val androidSdkInt: Int,
    val androidRelease: String,
    val firmwareVersion: String,
    val socModel: String,
    val chipsetFamily: ChipsetFamily,
    val supportsLowLatencyAudio: Boolean,
    val supportsProAudio: Boolean,
    val supportsUsbHost: Boolean,
    val supportsBlePeripheralMode: Boolean,
    val supportsBluetoothHfpAg: Boolean,
    val supportsWifiDirectOrNsd: Boolean,
    val isBatteryOptimizationIgnored: Boolean,
    val batteryRestrictionRisk: BatteryRestrictionRisk,
    val hasDefaultDialerRole: Boolean,
    val hasSmsPermissions: Boolean,
    val hasContactsPermission: Boolean,
)

data class AudioCapabilityProbeSummary(
    val providerName: String,
    val canCaptureDownlink: Boolean,
    val canInjectUplink: Boolean,
    val requiresUserSetup: Boolean,
    val limitationReason: String,
)

data class DeviceCompatibilityReport(
    val classification: CompatibilityClassification,
    val hardwareProfile: DeviceHardwareProfile,
    val audioProbe: AudioCapabilityProbeSummary,
    val oemGuidanceKey: String,
    val summaryMessage: String,
    val configVersion: String,
)

@Serializable
data class SignedCompatibilityConfigEnvelope(
    val configVersion: String,
    val publishedAtUtc: String,
    val payloadJson: String,
    val ed25519SignatureBase64: String,
)
