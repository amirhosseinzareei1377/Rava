package com.rava.core.compatibility

/**
 * Honest device compatibility classifier.
 * Never infers FULL compatibility from Build.MODEL alone; strictly relies on verified
 * runtime OS level, Telecom role, permissions, and live CellularAudioProvider probe results.
 */
class CompatibilityClassifier(
    private val configVersion: String = "2026.12.21-baseline.1",
) {
    companion object {
        const val MIN_SUPPORTED_SDK = 30 // Android 11
    }

    fun classify(
        hardware: DeviceHardwareProfile,
        audioProbe: AudioCapabilityProbeSummary,
    ): DeviceCompatibilityReport {
        val guidanceKey = resolveOemGuidanceKey(hardware.manufacturer, hardware.brand)

        if (hardware.androidSdkInt < MIN_SUPPORTED_SDK) {
            return DeviceCompatibilityReport(
                classification = CompatibilityClassification.UNSUPPORTED,
                hardwareProfile = hardware,
                audioProbe = audioProbe,
                oemGuidanceKey = guidanceKey,
                summaryMessage = "Android 11 (API 30) or newer is required.",
                configVersion = configVersion,
            )
        }

        val hasFullAudio = audioProbe.canCaptureDownlink && audioProbe.canInjectUplink

        val classification = when {
            hasFullAudio && hardware.hasDefaultDialerRole -> CompatibilityClassification.FULLY_SUPPORTED
            audioProbe.requiresUserSetup -> CompatibilityClassification.REQUIRES_SETUP
            hardware.hasDefaultDialerRole && !hasFullAudio -> CompatibilityClassification.CALL_CONTROL_ONLY
            !hardware.hasDefaultDialerRole && hardware.hasSmsPermissions -> CompatibilityClassification.MESSAGING_ONLY
            !hasFullAudio -> CompatibilityClassification.AUDIO_UNAVAILABLE
            else -> CompatibilityClassification.UNTESTED
        }

        val summary = when (classification) {
            CompatibilityClassification.FULLY_SUPPORTED ->
                "Verified bidirectional cellular audio via ${audioProbe.providerName} and Telecom dialer role."
            CompatibilityClassification.REQUIRES_SETUP ->
                "Authorized audio bridge detected or pending setup: ${audioProbe.limitationReason}"
            CompatibilityClassification.CALL_CONTROL_ONLY ->
                "Call control (answer/reject/dial/hold/DTMF) works, but bidirectional cellular audio is unavailable: ${audioProbe.limitationReason}"
            CompatibilityClassification.MESSAGING_ONLY ->
                "SMS synchronization is authorized; default dialer role and cellular audio bridge are not active."
            CompatibilityClassification.AUDIO_UNAVAILABLE ->
                "Bidirectional cellular audio is blocked by OS permissions without an authorized bridge: ${audioProbe.limitationReason}"
            CompatibilityClassification.UNTESTED ->
                "Device configuration has not completed live capability verification."
            CompatibilityClassification.UNSUPPORTED ->
                "Unsupported Android version."
        }

        return DeviceCompatibilityReport(
            classification = classification,
            hardwareProfile = hardware,
            audioProbe = audioProbe,
            oemGuidanceKey = guidanceKey,
            summaryMessage = summary,
            configVersion = configVersion,
        )
    }

    private fun resolveOemGuidanceKey(manufacturer: String, brand: String): String {
        val key = "$manufacturer $brand".lowercase()
        return when {
            key.contains("samsung") -> "oem_guide_samsung"
            key.contains("xiaomi") || key.contains("redmi") || key.contains("poco") -> "oem_guide_xiaomi"
            key.contains("google") -> "oem_guide_pixel"
            key.contains("oneplus") || key.contains("oppo") || key.contains("realme") -> "oem_guide_oplus"
            key.contains("vivo") -> "oem_guide_vivo"
            key.contains("honor") || key.contains("huawei") -> "oem_guide_honor_huawei"
            else -> "oem_guide_generic"
        }
    }
}
