package com.rava.core.audio.nativeengine

import java.util.concurrent.atomic.AtomicLong

/**
 * Safe RAII-style Kotlin bridge to the C++ Oboe + Adaptive Jitter Buffer engine.
 * Guarantees single-destruction semantics via AtomicLong handle swap.
 */
class NativeAudioBridge : AutoCloseable {

    data class NativeTelemetrySnapshot(
        val playbackLatencyMs: Double,
        val estimatedJitterMs: Double,
        val jitterBufferDelayMs: Double,
        val packetsReceived: Long,
        val packetsLost: Long,
        val plcFramesGenerated: Long,
        val clockDriftPpm: Double,
    )

    companion object {
        @Volatile private var libraryLoaded = false

        fun ensureLoaded(): Boolean {
            if (libraryLoaded) return true
            return try {
                System.loadLibrary("rava_audio_engine")
                libraryLoaded = true
                true
            } catch (_: UnsatisfiedLinkError) {
                false
            }
        }
    }

    private val handle = AtomicLong(0L)

    fun initialize(sampleRateHz: Int = 16_000, frameDurationMs: Int = 20, authorizedOutputDeviceId: Int = 0): Boolean {
        if (!ensureLoaded()) return false
        close()
        val ptr = nativeCreate(sampleRateHz, frameDurationMs, authorizedOutputDeviceId)
        handle.set(ptr)
        return ptr != 0L
    }

    fun start(): Boolean {
        val ptr = handle.get()
        return ptr != 0L && nativeStart(ptr)
    }

    fun stop() {
        val ptr = handle.get()
        if (ptr != 0L) nativeStop(ptr)
    }

    fun pushPacket(sequenceNumber: Int, arrivalTimeMs: Long, pcm16: ShortArray) {
        val ptr = handle.get()
        if (ptr != 0L) nativePushPacket(ptr, sequenceNumber, arrivalTimeMs, pcm16)
    }

    fun getTelemetry(): NativeTelemetrySnapshot {
        val ptr = handle.get()
        if (ptr == 0L) return NativeTelemetrySnapshot(0.0, 0.0, 0.0, 0, 0, 0, 0.0)
        val raw = nativeGetTelemetry(ptr)
        return NativeTelemetrySnapshot(
            playbackLatencyMs = raw[0],
            estimatedJitterMs = raw[1],
            jitterBufferDelayMs = raw[2],
            packetsReceived = raw[3].toLong(),
            packetsLost = raw[4].toLong(),
            plcFramesGenerated = raw[5].toLong(),
            clockDriftPpm = raw[6],
        )
    }

    override fun close() {
        val ptr = handle.getAndSet(0L)
        if (ptr != 0L) {
            nativeDestroy(ptr)
        }
    }

    private external fun nativeCreate(sampleRateHz: Int, frameDurationMs: Int, authorizedOutputDeviceId: Int): Long
    private external fun nativeStart(handle: Long): Boolean
    private external fun nativeStop(handle: Long)
    private external fun nativePushPacket(handle: Long, seq: Int, arrivalTimeMs: Long, pcmArray: ShortArray)
    private external fun nativeGetTelemetry(handle: Long): DoubleArray
    private external fun nativeDestroy(handle: Long)
}
