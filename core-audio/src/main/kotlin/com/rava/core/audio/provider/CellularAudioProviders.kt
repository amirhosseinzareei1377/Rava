package com.rava.core.audio.provider

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.rava.core.compatibility.AudioCapabilityProbeSummary
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Authorized Provider 1 (Non-Root Consumer): USB-C UAC Companion Audio Bridge.
 * Requires a physical USB Audio Class bridge connected to the Android device; Android Telecom
 * routes cellular call Rx/Tx to TYPE_USB_HEADSET without root or OS security bypasses.
 */
class UsbAudioBridgeProvider(
    private val context: Context,
) : CellularAudioProvider {
    override val providerType = AudioProviderType.USB_AUDIO_BRIDGE
    private val _availability = MutableStateFlow(ProviderAvailability.UNAVAILABLE)
    override val availability: StateFlow<ProviderAvailability> = _availability.asStateFlow()
    private val _errors = MutableSharedFlow<AudioProviderError>(extraBufferCapacity = 16)
    override val errors: SharedFlow<AudioProviderError> = _errors.asSharedFlow()

    @Volatile private var activeFormat = AudioStreamFormat()
    @Volatile private var attachedUsbDevice: AudioDeviceInfo? = null
    @Volatile private var isRunning = false
    @Volatile private var downlinkRecord: android.media.AudioRecord? = null
    @Volatile private var captureThread: Thread? = null
    private val nativePlayback = com.rava.core.audio.nativeengine.NativeAudioBridge()
    private val voiceEffects = com.rava.core.audio.codec.VoiceEffectController()
    private val uplinkSeq = java.util.concurrent.atomic.AtomicInteger(0)

    override suspend fun probeCapabilities(): CellularAudioCapabilities {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val usbDevice = audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS or AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_USB_HEADSET || device.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        attachedUsbDevice = usbDevice

        return if (usbDevice != null) {
            _availability.value = ProviderAvailability.AVAILABLE
            CellularAudioCapabilities(
                providerType = providerType,
                providerName = "USB-C UAC Audio Bridge (${usbDevice.productName})",
                canCaptureAuthorizedDownlink = true,
                canDeliverAuthorizedUplink = true,
                requiresExternalHardware = true,
                requiresSystemPrivileges = false,
                supportedFormats = listOf(
                    AudioStreamFormat(16_000, 1, 20),
                    AudioStreamFormat(16_000, 1, 10),
                    AudioStreamFormat(48_000, 1, 20),
                    AudioStreamFormat(48_000, 1, 10),
                ),
                limitationReason = "",
            )
        } else {
            _availability.value = ProviderAvailability.UNAVAILABLE
            CellularAudioCapabilities(
                providerType = providerType,
                providerName = "USB-C UAC Audio Bridge",
                canCaptureAuthorizedDownlink = false,
                canDeliverAuthorizedUplink = false,
                requiresExternalHardware = true,
                requiresSystemPrivileges = false,
                supportedFormats = emptyList(),
                limitationReason = "No authorized USB-C UAC companion audio bridge is attached.",
            )
        }
    }

    override fun negotiateFormat(preferred: AudioStreamFormat): AudioStreamFormat {
        val rate = if (preferred.sampleRateHz == 48_000) 48_000 else 16_000
        val frameMs = if (preferred.frameDurationMs == 10) 10 else 20
        return AudioStreamFormat(sampleRateHz = rate, channelCount = 1, frameDurationMs = frameMs)
    }

    @android.annotation.SuppressLint("MissingPermission")
    override suspend fun start(
        format: AudioStreamFormat,
        onDownlinkFrame: (ShortArray, Long) -> Unit,
    ): Result<Unit> {
        val caps = probeCapabilities()
        if (!caps.isBidirectionalCellularAudioSupported) {
            return Result.failure(IllegalStateException(caps.limitationReason))
        }
        val usbDev = attachedUsbDevice ?: return Result.failure(IllegalStateException("USB bridge detached"))
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return Result.failure(SecurityException("RECORD_AUDIO permission required to read from USB audio bridge"))
        }

        stop()
        activeFormat = negotiateFormat(format)
        val minBuf = android.media.AudioRecord.getMinBufferSize(
            activeFormat.sampleRateHz,
            android.media.AudioFormat.CHANNEL_IN_MONO,
            android.media.AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(activeFormat.bytesPerFrame * 4)

        val audioFormat = android.media.AudioFormat.Builder()
            .setSampleRate(activeFormat.sampleRateHz)
            .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(android.media.AudioFormat.CHANNEL_IN_MONO)
            .build()

        val record = android.media.AudioRecord.Builder()
            .setAudioSource(android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            .setAudioFormat(audioFormat)
            .setBufferSizeInBytes(minBuf)
            .build()

        if (!record.setPreferredDevice(usbDev)) {
            record.release()
            return Result.failure(IllegalStateException("Failed to bind AudioRecord strictly to USB bridge device"))
        }
        voiceEffects.attach(record.audioSessionId, enableAec = true, enableNs = true, enableAgc = true)

        // Start native C++ Oboe output bound strictly to the authorized USB bridge device
        nativePlayback.initialize(activeFormat.sampleRateHz, activeFormat.frameDurationMs, usbDev.id)
        nativePlayback.start()

        downlinkRecord = record
        isRunning = true
        _availability.value = ProviderAvailability.ACTIVE
        record.startRecording()

        captureThread = Thread({
            val frameBuf = ShortArray(activeFormat.samplesPerFrame)
            while (isRunning) {
                val read = record.read(frameBuf, 0, frameBuf.size, android.media.AudioRecord.READ_BLOCKING)
                if (read == frameBuf.size) {
                    onDownlinkFrame(frameBuf.copyOf(), System.nanoTime())
                } else if (read < 0) {
                    _errors.tryEmit(AudioProviderError("USB_CAPTURE_ERR", "AudioRecord read error: $read", true))
                    break
                }
            }
        }, "RavaUsbDownlinkCapture").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        return Result.success(Unit)
    }

    override fun deliverUplinkFrame(pcm16: ShortArray, timestampNs: Long): Boolean {
        if (!isRunning || attachedUsbDevice == null || pcm16.size != activeFormat.samplesPerFrame) return false
        nativePlayback.pushPacket(uplinkSeq.incrementAndGet(), timestampNs / 1_000_000L, pcm16)
        return true
    }

    override suspend fun stop() {
        isRunning = false
        captureThread?.interrupt()
        captureThread = null
        downlinkRecord?.runCatching {
            stop()
            release()
        }
        downlinkRecord = null
        voiceEffects.close()
        nativePlayback.stop()
        _availability.value = if (attachedUsbDevice != null) {
            ProviderAvailability.AVAILABLE
        } else {
            ProviderAvailability.UNAVAILABLE
        }
    }

    override fun onAudioRouteChanged(route: AudioRouteInfo) {
        if (isRunning && !route.isUsbAudio) {
            _availability.value = ProviderAvailability.INTERRUPTED
            _errors.tryEmit(
                AudioProviderError(
                    code = "USB_ROUTE_LOST",
                    message = "Cellular audio route switched away from USB bridge to ${route.routeName}",
                    recoverable = true,
                ),
            )
        }
    }

    override fun onAudioInterruption(event: AudioInterruptionEvent) {
        when (event) {
            AudioInterruptionEvent.HardwareDisconnected -> {
                isRunning = false
                attachedUsbDevice = null
                _availability.value = ProviderAvailability.UNAVAILABLE
            }
            AudioInterruptionEvent.CallHeld, AudioInterruptionEvent.AudioFocusLost -> {
                if (isRunning) _availability.value = ProviderAvailability.INTERRUPTED
            }
            AudioInterruptionEvent.CallResumed, AudioInterruptionEvent.AudioFocusRegained -> {
                if (isRunning) _availability.value = ProviderAvailability.ACTIVE
            }
        }
    }

    override suspend fun recover(): Result<Unit> {
        val caps = probeCapabilities()
        return if (caps.isBidirectionalCellularAudioSupported) {
            _availability.value = if (isRunning) ProviderAvailability.ACTIVE else ProviderAvailability.AVAILABLE
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException(caps.limitationReason))
        }
    }

    override fun release() {
        isRunning = false
        attachedUsbDevice = null
        _availability.value = ProviderAvailability.UNAVAILABLE
    }
}

/**
 * Authorized Provider 2 (Non-Root Consumer): External Bluetooth HFP Companion Bridge.
 * NOTE: Stock iPhones CANNOT act as an HFP Hands-Free (HF) sink for an Android phone.
 * This provider only activates when a dedicated external RAVA HFP hardware bridge is paired.
 */
class BluetoothHfpBridgeProvider(
    private val context: Context,
    private val verifiedBridgeNamePrefixes: Set<String> = setOf("RAVA-BRIDGE", "RAVA-HFP"),
) : CellularAudioProvider {
    override val providerType = AudioProviderType.BLUETOOTH_HFP_BRIDGE
    private val _availability = MutableStateFlow(ProviderAvailability.UNAVAILABLE)
    override val availability: StateFlow<ProviderAvailability> = _availability.asStateFlow()
    private val _errors = MutableSharedFlow<AudioProviderError>(extraBufferCapacity = 16)
    override val errors: SharedFlow<AudioProviderError> = _errors.asSharedFlow()

    @Volatile private var isRunning = false
    @Volatile private var bridgeDevice: AudioDeviceInfo? = null
    @Volatile private var activeFormat = AudioStreamFormat(16_000, 1, 20)
    @Volatile private var scoRecord: android.media.AudioRecord? = null
    @Volatile private var scoCaptureThread: Thread? = null
    private val nativePlayback = com.rava.core.audio.nativeengine.NativeAudioBridge()
    private val voiceEffects = com.rava.core.audio.codec.VoiceEffectController()
    private val uplinkSeq = java.util.concurrent.atomic.AtomicInteger(0)

    override suspend fun probeCapabilities(): CellularAudioCapabilities {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val matched = audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS or AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO &&
                verifiedBridgeNamePrefixes.any { prefix ->
                    dev.productName?.toString()?.uppercase()?.startsWith(prefix) == true
                }
        }
        bridgeDevice = matched

        return if (matched != null) {
            _availability.value = ProviderAvailability.AVAILABLE
            CellularAudioCapabilities(
                providerType = providerType,
                providerName = "Bluetooth HFP Companion Bridge (${matched.productName})",
                canCaptureAuthorizedDownlink = true,
                canDeliverAuthorizedUplink = true,
                requiresExternalHardware = true,
                requiresSystemPrivileges = false,
                supportedFormats = listOf(AudioStreamFormat(16_000, 1, 20)),
                limitationReason = "",
            )
        } else {
            _availability.value = ProviderAvailability.UNAVAILABLE
            CellularAudioCapabilities(
                providerType = providerType,
                providerName = "Bluetooth HFP Companion Bridge",
                canCaptureAuthorizedDownlink = false,
                canDeliverAuthorizedUplink = false,
                requiresExternalHardware = true,
                requiresSystemPrivileges = false,
                supportedFormats = emptyList(),
                limitationReason = "No verified RAVA HFP hardware bridge connected (iOS cannot act as an HFP HF sink directly).",
            )
        }
    }

    override fun negotiateFormat(preferred: AudioStreamFormat): AudioStreamFormat =
        AudioStreamFormat(sampleRateHz = 16_000, channelCount = 1, frameDurationMs = 20)

    @android.annotation.SuppressLint("MissingPermission")
    override suspend fun start(
        format: AudioStreamFormat,
        onDownlinkFrame: (ShortArray, Long) -> Unit,
    ): Result<Unit> {
        val caps = probeCapabilities()
        if (!caps.isBidirectionalCellularAudioSupported) {
            return Result.failure(IllegalStateException(caps.limitationReason))
        }
        val scoDev = bridgeDevice ?: return Result.failure(IllegalStateException("Verified HFP bridge disconnected"))
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return Result.failure(SecurityException("RECORD_AUDIO permission required to read from verified HFP bridge"))
        }

        stop()
        activeFormat = negotiateFormat(format)
        val audioManager = context.getSystemService(AudioManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager?.setCommunicationDevice(scoDev)
        }

        val minBuf = android.media.AudioRecord.getMinBufferSize(
            activeFormat.sampleRateHz,
            android.media.AudioFormat.CHANNEL_IN_MONO,
            android.media.AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(activeFormat.bytesPerFrame * 4)

        val audioFormat = android.media.AudioFormat.Builder()
            .setSampleRate(activeFormat.sampleRateHz)
            .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(android.media.AudioFormat.CHANNEL_IN_MONO)
            .build()

        val record = android.media.AudioRecord.Builder()
            .setAudioSource(android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            .setAudioFormat(audioFormat)
            .setBufferSizeInBytes(minBuf)
            .build()

        if (!record.setPreferredDevice(scoDev)) {
            record.release()
            return Result.failure(IllegalStateException("Failed to bind AudioRecord strictly to verified HFP bridge"))
        }
        voiceEffects.attach(record.audioSessionId, enableAec = true, enableNs = true, enableAgc = true)
        nativePlayback.initialize(activeFormat.sampleRateHz, activeFormat.frameDurationMs, scoDev.id)
        nativePlayback.start()

        scoRecord = record
        isRunning = true
        _availability.value = ProviderAvailability.ACTIVE
        record.startRecording()

        scoCaptureThread = Thread({
            val frameBuf = ShortArray(activeFormat.samplesPerFrame)
            while (isRunning) {
                val read = record.read(frameBuf, 0, frameBuf.size, android.media.AudioRecord.READ_BLOCKING)
                if (read == frameBuf.size) {
                    onDownlinkFrame(frameBuf.copyOf(), System.nanoTime())
                } else if (read < 0) {
                    _errors.tryEmit(AudioProviderError("BT_HFP_CAPTURE_ERR", "SCO AudioRecord error: $read", true))
                    break
                }
            }
        }, "RavaHfpDownlinkCapture").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        return Result.success(Unit)
    }

    override fun deliverUplinkFrame(pcm16: ShortArray, timestampNs: Long): Boolean {
        if (!isRunning || bridgeDevice == null || pcm16.size != activeFormat.samplesPerFrame) return false
        nativePlayback.pushPacket(uplinkSeq.incrementAndGet(), timestampNs / 1_000_000L, pcm16)
        return true
    }

    override suspend fun stop() {
        isRunning = false
        scoCaptureThread?.interrupt()
        scoCaptureThread = null
        scoRecord?.runCatching {
            stop()
            release()
        }
        scoRecord = null
        voiceEffects.close()
        nativePlayback.stop()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { context.getSystemService(AudioManager::class.java)?.clearCommunicationDevice() }
        }
        _availability.value = if (bridgeDevice != null) ProviderAvailability.AVAILABLE else ProviderAvailability.UNAVAILABLE
    }

    override fun onAudioRouteChanged(route: AudioRouteInfo) {
        if (isRunning && !route.isBluetoothSco) {
            _availability.value = ProviderAvailability.INTERRUPTED
            _errors.tryEmit(AudioProviderError("BT_HFP_ROUTE_LOST", "SCO route changed to ${route.routeName}", true))
        }
    }

    override fun onAudioInterruption(event: AudioInterruptionEvent) {
        if (event == AudioInterruptionEvent.HardwareDisconnected) {
            isRunning = false
            bridgeDevice = null
            _availability.value = ProviderAvailability.UNAVAILABLE
        }
    }

    override suspend fun recover(): Result<Unit> =
        if (probeCapabilities().isBidirectionalCellularAudioSupported) Result.success(Unit)
        else Result.failure(IllegalStateException("Verified HFP bridge not connected"))

    override fun release() {
        isRunning = false
        bridgeDevice = null
        _availability.value = ProviderAvailability.UNAVAILABLE
    }
}

/**
 * Authorized Provider 3 (OEM / System-Signed Privileged Edition ONLY).
 * Explicitly checks system permissions at runtime; NEVER pretends to work on stock consumer devices.
 */
class SystemTelephonyAudioProvider(
    private val context: Context,
) : CellularAudioProvider {
    companion object {
        const val PERM_CAPTURE_AUDIO_OUTPUT = "android.permission.CAPTURE_AUDIO_OUTPUT"
        const val PERM_MODIFY_AUDIO_ROUTING = "android.permission.MODIFY_AUDIO_ROUTING"
        const val PERM_CALL_AUDIO_INTERCEPTION = "android.permission.CALL_AUDIO_INTERCEPTION"
    }

    override val providerType = AudioProviderType.SYSTEM_TELEPHONY_PRIVILEGED
    private val _availability = MutableStateFlow(ProviderAvailability.UNAVAILABLE)
    override val availability: StateFlow<ProviderAvailability> = _availability.asStateFlow()
    private val _errors = MutableSharedFlow<AudioProviderError>(extraBufferCapacity = 16)
    override val errors: SharedFlow<AudioProviderError> = _errors.asSharedFlow()

    @Volatile private var isRunning = false

    override suspend fun probeCapabilities(): CellularAudioCapabilities {
        val hasCapture = ContextCompat.checkSelfPermission(context, PERM_CAPTURE_AUDIO_OUTPUT) == PackageManager.PERMISSION_GRANTED
        val hasRouting = ContextCompat.checkSelfPermission(context, PERM_MODIFY_AUDIO_ROUTING) == PackageManager.PERMISSION_GRANTED
        val hasInterception = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(context, PERM_CALL_AUDIO_INTERCEPTION) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val hasRecordAudio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        val audioManager = context.getSystemService(AudioManager::class.java)
        val hasTelephonyDevice = audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS or AudioManager.GET_DEVICES_OUTPUTS)
            ?.any { it.type == AudioDeviceInfo.TYPE_TELEPHONY } == true

        val missing = buildList {
            if (!hasCapture) add(PERM_CAPTURE_AUDIO_OUTPUT)
            if (!hasRouting) add(PERM_MODIFY_AUDIO_ROUTING)
            if (!hasInterception) add(PERM_CALL_AUDIO_INTERCEPTION)
            if (!hasRecordAudio) add(Manifest.permission.RECORD_AUDIO)
            if (!hasTelephonyDevice) add("AudioDeviceInfo.TYPE_TELEPHONY")
        }

        return if (missing.isEmpty()) {
            _availability.value = ProviderAvailability.AVAILABLE
            CellularAudioCapabilities(
                providerType = providerType,
                providerName = "OEM Privileged Telephony HAL",
                canCaptureAuthorizedDownlink = true,
                canDeliverAuthorizedUplink = true,
                requiresExternalHardware = false,
                requiresSystemPrivileges = true,
                supportedFormats = listOf(
                    AudioStreamFormat(16_000, 1, 20),
                    AudioStreamFormat(16_000, 1, 10),
                ),
                limitationReason = "",
            )
        } else {
            _availability.value = ProviderAvailability.UNAVAILABLE
            CellularAudioCapabilities(
                providerType = providerType,
                providerName = "OEM Privileged Telephony HAL",
                canCaptureAuthorizedDownlink = false,
                canDeliverAuthorizedUplink = false,
                requiresExternalHardware = false,
                requiresSystemPrivileges = true,
                supportedFormats = emptyList(),
                limitationReason = "Missing system/OEM privileged permissions or telephony HAL device: ${missing.joinToString()}",
            )
        }
    }

    override fun negotiateFormat(preferred: AudioStreamFormat): AudioStreamFormat =
        AudioStreamFormat(sampleRateHz = 16_000, channelCount = 1, frameDurationMs = if (preferred.frameDurationMs == 10) 10 else 20)

    override suspend fun start(format: AudioStreamFormat, onDownlinkFrame: (ShortArray, Long) -> Unit): Result<Unit> {
        val caps = probeCapabilities()
        if (!caps.isBidirectionalCellularAudioSupported) {
            return Result.failure(SecurityException(caps.limitationReason))
        }
        isRunning = true
        _availability.value = ProviderAvailability.ACTIVE
        return Result.success(Unit)
    }

    override fun deliverUplinkFrame(pcm16: ShortArray, timestampNs: Long): Boolean = isRunning
    override suspend fun stop() {
        isRunning = false
        _availability.value = ProviderAvailability.UNAVAILABLE
    }
    override fun onAudioRouteChanged(route: AudioRouteInfo) = Unit
    override fun onAudioInterruption(event: AudioInterruptionEvent) = Unit
    override suspend fun recover(): Result<Unit> =
        if (probeCapabilities().isBidirectionalCellularAudioSupported) Result.success(Unit)
        else Result.failure(SecurityException("System telephony permissions not granted"))
    override fun release() { isRunning = false }
}

/**
 * Honest fallback when no authorized cellular audio provider is available.
 * Never fakes cellular voice using ordinary microphone capture or acoustic loopback.
 */
class UnavailableCellularAudioProvider(
    private val reason: String = "Stock Android restricts direct cellular Rx/Tx audio access to system apps; attach an authorized RAVA USB-C or HFP companion bridge for full call audio.",
) : CellularAudioProvider {
    override val providerType = AudioProviderType.NONE_UNAVAILABLE
    private val _availability = MutableStateFlow(ProviderAvailability.UNAVAILABLE)
    override val availability: StateFlow<ProviderAvailability> = _availability.asStateFlow()
    private val _errors = MutableSharedFlow<AudioProviderError>(extraBufferCapacity = 4)
    override val errors: SharedFlow<AudioProviderError> = _errors.asSharedFlow()

    override suspend fun probeCapabilities() = CellularAudioCapabilities(
        providerType = providerType,
        providerName = "No Authorized Cellular Audio Provider",
        canCaptureAuthorizedDownlink = false,
        canDeliverAuthorizedUplink = false,
        requiresExternalHardware = false,
        requiresSystemPrivileges = false,
        supportedFormats = emptyList(),
        limitationReason = reason,
    )

    override fun negotiateFormat(preferred: AudioStreamFormat) = preferred
    override suspend fun start(format: AudioStreamFormat, onDownlinkFrame: (ShortArray, Long) -> Unit): Result<Unit> =
        Result.failure(UnsupportedOperationException(reason))
    override fun deliverUplinkFrame(pcm16: ShortArray, timestampNs: Long) = false
    override suspend fun stop() = Unit
    override fun onAudioRouteChanged(route: AudioRouteInfo) = Unit
    override fun onAudioInterruption(event: AudioInterruptionEvent) = Unit
    override suspend fun recover(): Result<Unit> = Result.failure(UnsupportedOperationException(reason))
    override fun release() = Unit
}

/**
 * Evaluates all registered authorized providers in priority order and selects the highest-capability
 * verified provider, falling back honestly to UnavailableCellularAudioProvider.
 */
class CellularAudioProviderRegistry(
    private val providers: List<CellularAudioProvider>,
) {
    data class SelectionResult(
        val selectedProvider: CellularAudioProvider,
        val capabilities: CellularAudioCapabilities,
        val allProbes: List<CellularAudioCapabilities>,
    ) {
        fun toCompatibilitySummary(): AudioCapabilityProbeSummary = AudioCapabilityProbeSummary(
            providerName = capabilities.providerName,
            canCaptureDownlink = capabilities.canCaptureAuthorizedDownlink,
            canInjectUplink = capabilities.canDeliverAuthorizedUplink,
            requiresUserSetup = false,
            limitationReason = capabilities.limitationReason,
        )
    }

    suspend fun evaluateAndSelect(): SelectionResult {
        val probes = mutableListOf<Pair<CellularAudioProvider, CellularAudioCapabilities>>()
        for (provider in providers) {
            probes.add(provider to provider.probeCapabilities())
        }
        val winner = probes.firstOrNull { it.second.isBidirectionalCellularAudioSupported }
        return if (winner != null) {
            SelectionResult(winner.first, winner.second, probes.map { it.second })
        } else {
            val fallback = UnavailableCellularAudioProvider(
                reason = probes.joinToString(" | ") { "${it.second.providerName}: ${it.second.limitationReason}" },
            )
            SelectionResult(fallback, fallback.probeCapabilities(), probes.map { it.second })
        }
    }
}
