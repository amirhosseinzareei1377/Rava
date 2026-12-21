package com.rava.core.audio.provider

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

enum class AudioProviderType {
    USB_AUDIO_BRIDGE,
    BLUETOOTH_HFP_BRIDGE,
    SYSTEM_TELEPHONY_PRIVILEGED,
    CARRIER_SIP_FORWARDING,
    NONE_UNAVAILABLE,
}

enum class ProviderAvailability {
    AVAILABLE,
    REQUIRES_USER_SETUP,
    ACTIVE,
    INTERRUPTED,
    UNAVAILABLE,
}

data class AudioStreamFormat(
    val sampleRateHz: Int = 16_000,
    val channelCount: Int = 1,
    val frameDurationMs: Int = 20, // Evaluated: 10 ms or 20 ms
    val pcmBitDepth: Int = 16,
) {
    val samplesPerFrame: Int get() = (sampleRateHz * frameDurationMs) / 1000
    val bytesPerFrame: Int get() = samplesPerFrame * channelCount * (pcmBitDepth / 8)
}

data class CellularAudioCapabilities(
    val providerType: AudioProviderType,
    val providerName: String,
    val canCaptureAuthorizedDownlink: Boolean,
    val canDeliverAuthorizedUplink: Boolean,
    val requiresExternalHardware: Boolean,
    val requiresSystemPrivileges: Boolean,
    val supportedFormats: List<AudioStreamFormat>,
    val limitationReason: String,
) {
    val isBidirectionalCellularAudioSupported: Boolean
        get() = canCaptureAuthorizedDownlink && canDeliverAuthorizedUplink
}

data class AudioRouteInfo(
    val routeName: String,
    val deviceId: Int,
    val isUsbAudio: Boolean,
    val isBluetoothSco: Boolean,
)

sealed class AudioInterruptionEvent {
    data object CallHeld : AudioInterruptionEvent()
    data object CallResumed : AudioInterruptionEvent()
    data object HardwareDisconnected : AudioInterruptionEvent()
    data object AudioFocusLost : AudioInterruptionEvent()
    data object AudioFocusRegained : AudioInterruptionEvent()
}

data class AudioProviderError(
    val code: String,
    val message: String,
    val recoverable: Boolean,
)

/**
 * Modular contract for genuine, authorized bidirectional cellular call audio.
 *
 * Strictly distinguishes:
 * 1. Managing a cellular call (Telecom)
 * 2. Reading call state (Telecom)
 * 3. Accessing the remote party's actual cellular downlink audio
 * 4. Delivering iPhone microphone audio into the cellular uplink
 *
 * Acoustic speakerphone-to-microphone loopback is explicitly prohibited.
 */
interface CellularAudioProvider {
    val providerType: AudioProviderType
    val availability: StateFlow<ProviderAvailability>
    val errors: SharedFlow<AudioProviderError>

    /** Inspects live OS permissions, AudioManager devices, and hardware readiness. */
    suspend fun probeCapabilities(): CellularAudioCapabilities

    /** Negotiates the best mutually supported mono voice PCM format (10 ms or 20 ms). */
    fun negotiateFormat(preferred: AudioStreamFormat): AudioStreamFormat

    /** Starts authorized full-duplex cellular downlink capture and uplink delivery. */
    suspend fun start(
        format: AudioStreamFormat,
        onDownlinkFrame: (pcm16: ShortArray, timestampNs: Long) -> Unit,
    ): Result<Unit>

    /** Delivers iPhone microphone PCM into the authorized cellular uplink path. */
    fun deliverUplinkFrame(pcm16: ShortArray, timestampNs: Long): Boolean

    /** Stops streaming cleanly without releasing underlying capability monitors. */
    suspend fun stop()

    /** Handles Telecom / AudioManager route changes (e.g., USB or HFP bridge disconnect). */
    fun onAudioRouteChanged(route: AudioRouteInfo)

    /** Handles call hold/resume, audio focus loss, or hardware removal. */
    fun onAudioInterruption(event: AudioInterruptionEvent)

    /** Attempts safe pipeline recovery after transient interruption or route change. */
    suspend fun recover(): Result<Unit>

    /** Releases all native and framework audio resources permanently. */
    fun release()
}
