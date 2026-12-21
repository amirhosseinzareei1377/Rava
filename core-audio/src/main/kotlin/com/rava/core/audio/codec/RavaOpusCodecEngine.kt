package com.rava.core.audio.codec

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Hardware/OS Voice DSP controller attaching Acoustic Echo Cancellation (AEC),
 * Noise Suppression (NS), and Automatic Gain Control (AGC) to an authorized AudioRecord session.
 */
class VoiceEffectController : AutoCloseable {
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    data class AttachedEffectsState(
        val aecAttached: Boolean,
        val nsAttached: Boolean,
        val agcAttached: Boolean,
    )

    fun attach(
        audioSessionId: Int,
        enableAec: Boolean,
        enableNs: Boolean,
        enableAgc: Boolean,
    ): AttachedEffectsState {
        close()
        var aecOk = false
        var nsOk = false
        var agcOk = false

        if (enableAec && runCatching { AcousticEchoCanceler.isAvailable() }.getOrDefault(false)) {
            runCatching {
                aec = AcousticEchoCanceler.create(audioSessionId)?.apply {
                    enabled = true
                    aecOk = enabled
                }
            }
        }
        if (enableNs && runCatching { NoiseSuppressor.isAvailable() }.getOrDefault(false)) {
            runCatching {
                ns = NoiseSuppressor.create(audioSessionId)?.apply {
                    enabled = true
                    nsOk = enabled
                }
            }
        }
        if (enableAgc && runCatching { AutomaticGainControl.isAvailable() }.getOrDefault(false)) {
            runCatching {
                agc = AutomaticGainControl.create(audioSessionId)?.apply {
                    enabled = true
                    agcOk = enabled
                }
            }
        }
        return AttachedEffectsState(aecAttached = aecOk, nsAttached = nsOk, agcAttached = agcOk)
    }

    override fun close() {
        runCatching { aec?.release() }
        runCatching { ns?.release() }
        runCatching { agc?.release() }
        aec = null
        ns = null
        agc = null
    }
}

/**
 * Low-latency Mono Voice Opus codec engine using Android's native MediaCodec (`audio/opus`).
 * Supports 16 kHz / 48 kHz mono PCM16 frames (10 ms or 20 ms) and dynamic bitrate selection.
 */
class RavaOpusCodecEngine : AutoCloseable {

    data class CodecConfig(
        val sampleRateHz: Int = 16_000,
        val channelCount: Int = 1,
        val bitrateBps: Int = 32_000,
        val frameDurationMs: Int = 20,
    ) {
        val samplesPerFrame: Int get() = (sampleRateHz * frameDurationMs) / 1000
    }

    private var encoder: MediaCodec? = null
    private var decoder: MediaCodec? = null
    private var config: CodecConfig = CodecConfig()

    @Volatile
    var isInitialized: Boolean = false
        private set

    fun initialize(cfg: CodecConfig): Boolean {
        close()
        config = cfg
        return runCatching {
            val encFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_OPUS,
                cfg.sampleRateHz,
                cfg.channelCount,
            ).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, cfg.bitrateBps.coerceIn(12_000, 64_000))
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, cfg.samplesPerFrame * 2 * 4)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS).apply {
                configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            val decFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_OPUS,
                cfg.sampleRateHz,
                cfg.channelCount,
            ).apply {
                // Standard OpusHead RFC 7845 minimal CSD-0 header for raw MediaCodec Opus decoder
                val opusHead = buildOpusHead(cfg.sampleRateHz, cfg.channelCount)
                setByteBuffer("csd-0", ByteBuffer.wrap(opusHead))
                setByteBuffer("csd-1", ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(0L).apply { flip() })
                setByteBuffer("csd-2", ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(80_000_000L).apply { flip() })
            }
            val dec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS).apply {
                configure(decFormat, null, null, 0)
                start()
            }

            encoder = enc
            decoder = dec
            isInitialized = true
            true
        }.getOrElse {
            close()
            false
        }
    }

    /**
     * Encodes one mono PCM16 voice frame into an Opus packet.
     * Returns null when codec is buffering or uninitialized.
     */
    fun encodePcmFrame(pcm16: ShortArray, presentationTimeUs: Long): ByteArray? {
        val enc = encoder ?: return null
        return runCatching {
            val inIdx = enc.dequeueInputBuffer(5_000L)
            if (inIdx >= 0) {
                val inputBuf = enc.getInputBuffer(inIdx) ?: return null
                inputBuf.clear()
                inputBuf.order(ByteOrder.LITTLE_ENDIAN)
                for (sample in pcm16) {
                    inputBuf.putShort(sample)
                }
                enc.queueInputBuffer(inIdx, 0, pcm16.size * 2, presentationTimeUs, 0)
            }
            val info = MediaCodec.BufferInfo()
            val outIdx = enc.dequeueOutputBuffer(info, 5_000L)
            if (outIdx >= 0) {
                val outBuf = enc.getOutputBuffer(outIdx)
                val packet = if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    ByteArray(info.size).also { dst ->
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        outBuf.get(dst)
                    }
                } else {
                    null
                }
                enc.releaseOutputBuffer(outIdx, false)
                packet
            } else {
                null
            }
        }.getOrNull()
    }

    /**
     * Decodes one incoming Opus packet into mono PCM16 samples.
     */
    fun decodeOpusPacket(opusPacket: ByteArray, presentationTimeUs: Long): ShortArray? {
        val dec = decoder ?: return null
        return runCatching {
            val inIdx = dec.dequeueInputBuffer(5_000L)
            if (inIdx >= 0) {
                val inputBuf = dec.getInputBuffer(inIdx) ?: return null
                inputBuf.clear()
                inputBuf.put(opusPacket)
                dec.queueInputBuffer(inIdx, 0, opusPacket.size, presentationTimeUs, 0)
            }
            val info = MediaCodec.BufferInfo()
            val outIdx = dec.dequeueOutputBuffer(info, 5_000L)
            if (outIdx >= 0) {
                val outBuf = dec.getOutputBuffer(outIdx)
                val samples = if (outBuf != null && info.size >= 2) {
                    val count = info.size / 2
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    val le = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN)
                    ShortArray(count) { le.short }
                } else {
                    null
                }
                dec.releaseOutputBuffer(outIdx, false)
                samples
            } else {
                null
            }
        }.getOrNull()
    }

    override fun close() {
        isInitialized = false
        runCatching { encoder?.stop(); encoder?.release() }
        runCatching { decoder?.stop(); decoder?.release() }
        encoder = null
        decoder = null
    }

    companion object {
        fun bitrateForQualityTier(tier: String): Int = when (tier.uppercase()) {
            "HIGH" -> 48_000
            "ECO" -> 16_000
            else -> 28_000 // AUTO
        }

        internal fun buildOpusHead(sampleRateHz: Int, channelCount: Int): ByteArray {
            val buf = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("OpusHead".toByteArray(Charsets.US_ASCII))
            buf.put(1) // Version
            buf.put(channelCount.toByte())
            buf.putShort(312) // Pre-skip samples
            buf.putInt(sampleRateHz)
            buf.putShort(0) // Output gain
            buf.put(0) // Channel mapping family 0
            return buf.array()
        }
    }
}
