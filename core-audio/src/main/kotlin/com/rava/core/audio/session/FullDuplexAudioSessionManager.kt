package com.rava.core.audio.session

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.rava.core.audio.codec.RavaOpusCodecEngine
import com.rava.core.audio.provider.AudioInterruptionEvent
import com.rava.core.audio.provider.AudioRouteInfo
import com.rava.core.audio.provider.AudioStreamFormat
import com.rava.core.audio.provider.CellularAudioCapabilities
import com.rava.core.audio.provider.CellularAudioProvider
import com.rava.core.audio.provider.CellularAudioProviderRegistry
import com.rava.core.audio.telemetry.AudioTelemetryCollector
import com.rava.core.audio.webrtc.OpusSdpOptimizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class AudioSessionConfig(
    val qualityTier: String = "AUTO",
    val frameDurationMs: Int = 20,
    val enableAec: Boolean = true,
    val enableNs: Boolean = true,
    val enableAgc: Boolean = true,
    val enableFec: Boolean = true,
    val enableDtx: Boolean = true,
)

enum class FullDuplexSessionState {
    IDLE,
    ACTIVE,
    INTERRUPTED,
    UNAVAILABLE_BLOCKED,
}

data class FullDuplexSessionSnapshot(
    val state: FullDuplexSessionState = FullDuplexSessionState.IDLE,
    val activeProviderName: String = "",
    val negotiatedFormat: AudioStreamFormat? = null,
    val downlinkFramesSent: Long = 0L,
    val uplinkFramesDelivered: Long = 0L,
    val lastErrorReason: String = "",
)

/**
 * Full-duplex cellular audio session orchestrator.
 *
 * Bridges authorized [CellularAudioProvider] instances, [RavaOpusCodecEngine], [OpusSdpOptimizer],
 * [AudioTelemetryCollector], AudioManager focus/route recovery, and call lifecycle events.
 *
 * Strictly enforces Audio Honesty:
 * - Refuses to start or accept SDP offers when no authorized bidirectional provider is available.
 * - Never substitutes ordinary microphone or acoustic speakerphone loopback for cellular audio.
 */
class FullDuplexAudioSessionManager(
    private val context: Context,
    private val providerRegistry: CellularAudioProviderRegistry,
    private val telemetry: AudioTelemetryCollector,
) : AutoCloseable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val opusCodec = RavaOpusCodecEngine()
    private val audioManager: AudioManager? = context.getSystemService(AudioManager::class.java)

    private val _snapshot = MutableStateFlow(FullDuplexSessionSnapshot())
    val snapshot: StateFlow<FullDuplexSessionSnapshot> = _snapshot.asStateFlow()

    @Volatile private var activeProvider: CellularAudioProvider? = null
    @Volatile private var activeCapabilities: CellularAudioCapabilities? = null
    @Volatile private var currentConfig: AudioSessionConfig = AudioSessionConfig()
    @Volatile private var downlinkPacketConsumer: ((opusPacket: ByteArray, timestampNs: Long) -> Unit)? = null

    private val sessionActive = AtomicBoolean(false)
    private val downlinkCounter = AtomicLong(0L)
    private val uplinkCounter = AtomicLong(0L)

    private var focusRequest: AudioFocusRequest? = null
    private var deviceCallbackRegistered = false

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> {
                activeProvider?.onAudioInterruption(AudioInterruptionEvent.AudioFocusLost)
                if (sessionActive.get()) {
                    _snapshot.value = _snapshot.value.copy(
                        state = FullDuplexSessionState.INTERRUPTED,
                        lastErrorReason = "audio_focus_lost",
                    )
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                activeProvider?.onAudioInterruption(AudioInterruptionEvent.AudioFocusRegained)
                if (sessionActive.get()) {
                    scope.launch {
                        val recovered = activeProvider?.recover()?.isSuccess == true
                        _snapshot.value = _snapshot.value.copy(
                            state = if (recovered) FullDuplexSessionState.ACTIVE else FullDuplexSessionState.INTERRUPTED,
                            lastErrorReason = if (recovered) "" else "audio_focus_recovery_failed",
                        )
                    }
                }
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val bridgeAdded = addedDevices.any {
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
            if (bridgeAdded && sessionActive.get()) {
                scope.launch { activeProvider?.recover() }
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val bridgeRemoved = removedDevices.any {
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
            if (bridgeRemoved && sessionActive.get()) {
                activeProvider?.onAudioInterruption(AudioInterruptionEvent.HardwareDisconnected)
                _snapshot.value = _snapshot.value.copy(
                    state = FullDuplexSessionState.INTERRUPTED,
                    lastErrorReason = "authorized_audio_hardware_detached",
                )
            }
        }
    }

    fun setEncodedDownlinkConsumer(consumer: ((opusPacket: ByteArray, timestampNs: Long) -> Unit)?) {
        downlinkPacketConsumer = consumer
    }

    /**
     * Negotiates an incoming WebRTC/Opus SDP offer ONLY if an authorized bidirectional cellular
     * audio provider is verified available on this device.
     */
    suspend fun negotiateAuthorizedAudioOffer(
        remoteSdpOffer: String,
        config: AudioSessionConfig,
    ): Result<String> {
        val selection = providerRegistry.evaluateAndSelect()
        activeCapabilities = selection.capabilities
        if (!selection.capabilities.isBidirectionalCellularAudioSupported) {
            _snapshot.value = FullDuplexSessionSnapshot(
                state = FullDuplexSessionState.UNAVAILABLE_BLOCKED,
                activeProviderName = selection.capabilities.providerName,
                lastErrorReason = selection.capabilities.limitationReason,
            )
            return Result.failure(IllegalStateException(selection.capabilities.limitationReason))
        }
        val profile = OpusSdpOptimizer.OpusVoiceProfile(
            frameDurationMs = if (config.frameDurationMs == 10) 10 else 20,
            targetBitrateBps = RavaOpusCodecEngine.bitrateForQualityTier(config.qualityTier),
            enableFec = config.enableFec,
            enableDtx = config.enableDtx,
            maxPlaybackRateHz = 16_000,
        )
        return Result.success(OpusSdpOptimizer.optimizeSdp(remoteSdpOffer, profile))
    }

    /**
     * Starts full-duplex cellular voice streaming synchronized with an ACTIVE cellular call.
     */
    suspend fun startForActiveCall(config: AudioSessionConfig): Result<AudioStreamFormat> {
        currentConfig = config
        val selection = providerRegistry.evaluateAndSelect()
        activeCapabilities = selection.capabilities
        if (!selection.capabilities.isBidirectionalCellularAudioSupported) {
            _snapshot.value = FullDuplexSessionSnapshot(
                state = FullDuplexSessionState.UNAVAILABLE_BLOCKED,
                activeProviderName = selection.capabilities.providerName,
                lastErrorReason = selection.capabilities.limitationReason,
            )
            return Result.failure(UnsupportedOperationException(selection.capabilities.limitationReason))
        }

        val provider = selection.selectedProvider
        val preferred = AudioStreamFormat(
            sampleRateHz = 16_000,
            channelCount = 1,
            frameDurationMs = if (config.frameDurationMs == 10) 10 else 20,
        )
        val negotiated = provider.negotiateFormat(preferred)
        val bitrate = RavaOpusCodecEngine.bitrateForQualityTier(config.qualityTier)

        opusCodec.initialize(
            RavaOpusCodecEngine.CodecConfig(
                sampleRateHz = negotiated.sampleRateHz,
                channelCount = negotiated.channelCount,
                bitrateBps = bitrate,
                frameDurationMs = negotiated.frameDurationMs,
            ),
        )

        requestVoiceAudioFocus()
        registerDeviceCallbackIfNeeded()

        val startRes = provider.start(negotiated) { pcm16, timestampNs ->
            val encStartNs = System.nanoTime()
            val encoded = opusCodec.encodePcmFrame(pcm16, timestampNs / 1_000L)
            val encMs = (System.nanoTime() - encStartNs) / 1_000_000.0
            if (encoded != null) {
                val count = downlinkCounter.incrementAndGet()
                downlinkPacketConsumer?.invoke(encoded, timestampNs)
                telemetry.update { prev ->
                    prev.copy(
                        encodingLatencyMs = encMs,
                        frameDurationMs = negotiated.frameDurationMs,
                        bitrateBps = bitrate,
                        measuredSampleCount = count,
                    )
                }
            }
        }

        if (startRes.isFailure) {
            abandonVoiceAudioFocus()
            opusCodec.close()
            _snapshot.value = FullDuplexSessionSnapshot(
                state = FullDuplexSessionState.UNAVAILABLE_BLOCKED,
                activeProviderName = selection.capabilities.providerName,
                lastErrorReason = startRes.exceptionOrNull()?.message ?: "provider_start_failed",
            )
            return Result.failure(startRes.exceptionOrNull() ?: IllegalStateException("Audio start failed"))
        }

        activeProvider = provider
        sessionActive.set(true)
        _snapshot.value = FullDuplexSessionSnapshot(
            state = FullDuplexSessionState.ACTIVE,
            activeProviderName = selection.capabilities.providerName,
            negotiatedFormat = negotiated,
            downlinkFramesSent = downlinkCounter.get(),
            uplinkFramesDelivered = uplinkCounter.get(),
            lastErrorReason = "",
        )
        return Result.success(negotiated)
    }

    /**
     * Decodes a remote Opus voice packet received from iPhone and delivers PCM16 into the
     * authorized cellular uplink provider (which routes through NativeAudioBridge jitter buffer).
     */
    fun deliverRemoteOpusUplink(opusPacket: ByteArray, timestampNs: Long): Boolean {
        val provider = activeProvider ?: return false
        if (!sessionActive.get()) return false
        val decStartNs = System.nanoTime()
        val pcm16 = opusCodec.decodeOpusPacket(opusPacket, timestampNs / 1_000L) ?: return false
        val decMs = (System.nanoTime() - decStartNs) / 1_000_000.0
        val delivered = provider.deliverUplinkFrame(pcm16, timestampNs)
        if (delivered) {
            val count = uplinkCounter.incrementAndGet()
            telemetry.update { prev -> prev.copy(decodingLatencyMs = decMs) }
            _snapshot.value = _snapshot.value.copy(
                downlinkFramesSent = downlinkCounter.get(),
                uplinkFramesDelivered = count,
            )
        }
        return delivered
    }

    fun onCallHeld() {
        if (sessionActive.get()) {
            activeProvider?.onAudioInterruption(AudioInterruptionEvent.CallHeld)
            _snapshot.value = _snapshot.value.copy(state = FullDuplexSessionState.INTERRUPTED)
        }
    }

    fun onCallResumed() {
        if (sessionActive.get()) {
            activeProvider?.onAudioInterruption(AudioInterruptionEvent.CallResumed)
            _snapshot.value = _snapshot.value.copy(state = FullDuplexSessionState.ACTIVE)
        }
    }

    fun onRouteChanged(routeName: String) {
        activeProvider?.onAudioRouteChanged(
            AudioRouteInfo(
                routeName = routeName,
                deviceId = 0,
                isUsbAudio = routeName.contains("USB", ignoreCase = true),
                isBluetoothSco = routeName.contains("BLUETOOTH", ignoreCase = true),
            ),
        )
    }

    suspend fun stopSession() {
        sessionActive.set(false)
        activeProvider?.stop()
        activeProvider = null
        opusCodec.close()
        abandonVoiceAudioFocus()
        _snapshot.value = _snapshot.value.copy(
            state = FullDuplexSessionState.IDLE,
            downlinkFramesSent = downlinkCounter.get(),
            uplinkFramesDelivered = uplinkCounter.get(),
        )
    }

    override fun close() {
        sessionActive.set(false)
        activeProvider?.release()
        activeProvider = null
        opusCodec.close()
        abandonVoiceAudioFocus()
        if (deviceCallbackRegistered) {
            runCatching { audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
            deviceCallbackRegistered = false
        }
    }

    private fun requestVoiceAudioFocus() {
        val am = audioManager ?: return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()
        focusRequest = req
        runCatching { am.requestAudioFocus(req) }
    }

    private fun abandonVoiceAudioFocus() {
        val am = audioManager ?: return
        focusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        focusRequest = null
    }

    private fun registerDeviceCallbackIfNeeded() {
        if (deviceCallbackRegistered) return
        val am = audioManager ?: return
        runCatching {
            am.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))
            deviceCallbackRegistered = true
        }
    }
}
