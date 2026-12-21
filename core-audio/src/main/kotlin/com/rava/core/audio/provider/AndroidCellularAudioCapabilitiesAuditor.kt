package com.rava.core.audio.provider

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import androidx.core.content.ContextCompat

enum class AuditCheckStatus {
    PASS,
    BLOCKED_BY_OS,
    REQUIRES_HARDWARE,
    REQUIRES_USER_ACTION,
    UNAVAILABLE,
}

data class ApiCapabilityAuditItem(
    val id: String,
    val title: String,
    val status: AuditCheckStatus,
    val detail: String,
)

/**
 * Evidence-based runtime compatibility assessment across all documented Android Telecom,
 * AudioManager, AudioRecord/AudioTrack, Call Streaming, Companion Device, and Opus codec APIs.
 *
 * Explicitly separates:
 * 1. Managing a cellular call (Telecom / ROLE_DIALER)
 * 2. Reading cellular call state (InCallService)
 * 3. Accessing remote party cellular downlink audio
 * 4. Delivering iPhone microphone audio into cellular uplink
 */
data class CellularAudioAuditReport(
    val canManageCalls: Boolean,
    val canReadCallState: Boolean,
    val canCaptureCellularDownlink: Boolean,
    val canDeliverCellularUplink: Boolean,
    val opusEncoderAvailable: Boolean,
    val opusDecoderAvailable: Boolean,
    val hardwareAecAvailable: Boolean,
    val hardwareNsAvailable: Boolean,
    val hardwareAgcAvailable: Boolean,
    val nativeOutputSampleRateHz: Int,
    val nativeFramesPerBuffer: Int,
    val availableCommunicationDevices: List<String>,
    val callStreamingSystemApiRestricted: Boolean,
    val acousticLoopbackRejected: Boolean = true,
    val checks: List<ApiCapabilityAuditItem>,
) {
    val isBidirectionalCellularAudioReady: Boolean
        get() = canCaptureCellularDownlink && canDeliverCellularUplink
}

class AndroidCellularAudioCapabilitiesAuditor(
    private val context: Context,
) {
    fun runAudit(selectedCapabilities: CellularAudioCapabilities): CellularAudioAuditReport {
        val pm = context.packageManager
        val audioManager = context.getSystemService(AudioManager::class.java)
        val roleManager = context.getSystemService(RoleManager::class.java)

        val hasTelecomFeature = pm.hasSystemFeature(PackageManager.FEATURE_TELECOM)
        val hasDialerRole = roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true
        val hasCompanionFeature = pm.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)
        val hasRecordAudio = hasPerm(Manifest.permission.RECORD_AUDIO)
        val hasCaptureOutput = hasPerm(SystemTelephonyAudioProvider.PERM_CAPTURE_AUDIO_OUTPUT)
        val hasModifyRouting = hasPerm(SystemTelephonyAudioProvider.PERM_MODIFY_AUDIO_ROUTING)
        val hasCallInterception = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hasPerm(SystemTelephonyAudioProvider.PERM_CALL_AUDIO_INTERCEPTION)
        } else {
            false
        }

        // Documented Android 14+ CallStreamingService verification:
        // CallControl.startCallStreaming() is public for VoIP call producers, while receiving streamed
        // cellular audio via CallStreamingService / ROLE_SYSTEM_CALL_STREAMING is @SystemApi-only.
        val hasBindCallStreamingPerm = hasPerm("android.permission.BIND_CALL_STREAMING_SERVICE")
        val callStreamingRestricted = !hasBindCallStreamingPerm

        val commDevices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && audioManager != null) {
            runCatching {
                audioManager.availableCommunicationDevices.map { dev ->
                    "${deviceTypeName(dev.type)} (${dev.productName})"
                }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val allAudioDevices = audioManager?.getDevices(
            AudioManager.GET_DEVICES_INPUTS or AudioManager.GET_DEVICES_OUTPUTS,
        ).orEmpty()
        val hasTelephonyHalDevice = allAudioDevices.any { it.type == AudioDeviceInfo.TYPE_TELEPHONY }
        val hasUsbBridge = allAudioDevices.any {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        val hasBtSco = allAudioDevices.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
        val hasBleHeadset = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            allAudioDevices.any { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }

        val (opusEnc, opusDec) = probeOpusCodecs()
        val hwAec = runCatching { AcousticEchoCanceler.isAvailable() }.getOrDefault(false)
        val hwNs = runCatching { NoiseSuppressor.isAvailable() }.getOrDefault(false)
        val hwAgc = runCatching { AutomaticGainControl.isAvailable() }.getOrDefault(false)

        val nativeRate = audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48_000
        val nativeFrames = audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull() ?: 192

        val checks = listOf(
            ApiCapabilityAuditItem(
                id = "telecom_framework",
                title = "Android Telecom & InCallService",
                status = when {
                    !hasTelecomFeature -> AuditCheckStatus.UNAVAILABLE
                    hasDialerRole -> AuditCheckStatus.PASS
                    else -> AuditCheckStatus.REQUIRES_USER_ACTION
                },
                detail = if (hasDialerRole) {
                    "ROLE_DIALER active: call control & state sync authorized (does not grant raw cellular PCM)."
                } else {
                    "Telecom feature present; user must grant ROLE_DIALER for full call control."
                },
            ),
            ApiCapabilityAuditItem(
                id = "call_streaming_api",
                title = "Android 14+ Call Streaming (CallStreamingService)",
                status = if (callStreamingRestricted) AuditCheckStatus.BLOCKED_BY_OS else AuditCheckStatus.PASS,
                detail = if (callStreamingRestricted) {
                    "CallStreamingService & ROLE_SYSTEM_CALL_STREAMING are @SystemApi privileged; public CallControl.startCallStreaming() applies to VoIP apps, not PSTN capture."
                } else {
                    "System call streaming permission present."
                },
            ),
            ApiCapabilityAuditItem(
                id = "companion_device_manager",
                title = "CompanionDeviceManager & CALL_COMPANION_APP",
                status = if (hasCompanionFeature) AuditCheckStatus.PASS else AuditCheckStatus.UNAVAILABLE,
                detail = "Supports call metadata/control & endpoint switching; does not expose raw cellular voice Rx/Tx audio streams.",
            ),
            ApiCapabilityAuditItem(
                id = "cellular_downlink_capture",
                title = "Authorized Cellular Downlink (Rx)",
                status = when {
                    selectedCapabilities.canCaptureAuthorizedDownlink -> AuditCheckStatus.PASS
                    !hasCaptureOutput -> AuditCheckStatus.BLOCKED_BY_OS
                    else -> AuditCheckStatus.REQUIRES_HARDWARE
                },
                detail = if (selectedCapabilities.canCaptureAuthorizedDownlink) {
                    "Authorized downlink via ${selectedCapabilities.providerName}."
                } else {
                    "Blocked on stock Android: CAPTURE_AUDIO_OUTPUT=$hasCaptureOutput, CALL_AUDIO_INTERCEPTION=$hasCallInterception, RECORD_AUDIO=$hasRecordAudio (mic-only)."
                },
            ),
            ApiCapabilityAuditItem(
                id = "cellular_uplink_injection",
                title = "Authorized Cellular Uplink (Tx)",
                status = when {
                    selectedCapabilities.canDeliverAuthorizedUplink -> AuditCheckStatus.PASS
                    !hasModifyRouting -> AuditCheckStatus.BLOCKED_BY_OS
                    else -> AuditCheckStatus.REQUIRES_HARDWARE
                },
                detail = if (selectedCapabilities.canDeliverAuthorizedUplink) {
                    "Authorized uplink via ${selectedCapabilities.providerName}."
                } else {
                    "Blocked on stock Android: MODIFY_AUDIO_ROUTING=$hasModifyRouting, TYPE_TELEPHONY=$hasTelephonyHalDevice. Acoustic speakerphone loopback is prohibited."
                },
            ),
            ApiCapabilityAuditItem(
                id = "audio_routing_devices",
                title = "AudioManager Communication Routing",
                status = if (hasUsbBridge || hasBtSco || hasBleHeadset) AuditCheckStatus.PASS else AuditCheckStatus.REQUIRES_HARDWARE,
                detail = "USB=$hasUsbBridge, BT_SCO=$hasBtSco, BLE_HEADSET=$hasBleHeadset, TYPE_TELEPHONY=$hasTelephonyHalDevice, native=${nativeRate}Hz/${nativeFrames}f.",
            ),
            ApiCapabilityAuditItem(
                id = "opus_codec_dsp",
                title = "Opus Codec & Hardware Voice DSP",
                status = if (opusEnc && opusDec) AuditCheckStatus.PASS else AuditCheckStatus.UNAVAILABLE,
                detail = "Opus enc=$opusEnc dec=$opusDec | AEC=$hwAec NS=$hwNs AGC=$hwAgc.",
            ),
        )

        return CellularAudioAuditReport(
            canManageCalls = hasTelecomFeature && hasDialerRole,
            canReadCallState = hasTelecomFeature,
            canCaptureCellularDownlink = selectedCapabilities.canCaptureAuthorizedDownlink,
            canDeliverCellularUplink = selectedCapabilities.canDeliverAuthorizedUplink,
            opusEncoderAvailable = opusEnc,
            opusDecoderAvailable = opusDec,
            hardwareAecAvailable = hwAec,
            hardwareNsAvailable = hwNs,
            hardwareAgcAvailable = hwAgc,
            nativeOutputSampleRateHz = nativeRate,
            nativeFramesPerBuffer = nativeFrames,
            availableCommunicationDevices = commDevices,
            callStreamingSystemApiRestricted = callStreamingRestricted,
            acousticLoopbackRejected = true,
            checks = checks,
        )
    }

    private fun hasPerm(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun probeOpusCodecs(): Pair<Boolean, Boolean> {
        var enc = false
        var dec = false
        runCatching {
            val list = MediaCodecList(MediaCodecList.ALL_CODECS)
            for (info in list.codecInfos) {
                if (info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_OPUS, ignoreCase = true) }) {
                    if (info.isEncoder) enc = true else dec = true
                }
            }
        }
        return enc to dec
    }

    private fun deviceTypeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "EARPIECE"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "SPEAKER"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BT_SCO"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB_HEADSET"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB_DEVICE"
        AudioDeviceInfo.TYPE_TELEPHONY -> "TELEPHONY_HAL"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "BLE_HEADSET"
        else -> "TYPE_$type"
    }
}
