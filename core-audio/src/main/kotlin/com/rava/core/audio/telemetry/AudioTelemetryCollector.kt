package com.rava.core.audio.telemetry

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Live real-time audio telemetry collector.
 * Strictly reports measured values; never fabricates latency/quality targets as achieved.
 */
data class AudioPipelineMetrics(
    val captureLatencyMs: Double? = null,
    val encodingLatencyMs: Double? = null,
    val transportOneWayMs: Double? = null,
    val jitterBufferLatencyMs: Double? = null,
    val decodingLatencyMs: Double? = null,
    val playbackLatencyMs: Double? = null,
    val packetLossPercent: Float = 0f,
    val jitterMs: Float = 0f,
    val clockDriftPpm: Double = 0.0,
    val frameDurationMs: Int = 20,
    val bitrateBps: Int = 32_000,
    val measuredSampleCount: Long = 0L,
) {
    val estimatedEndToEndOneWayMs: Double?
        get() {
            val parts = listOf(
                captureLatencyMs,
                encodingLatencyMs,
                transportOneWayMs,
                jitterBufferLatencyMs,
                decodingLatencyMs,
                playbackLatencyMs,
            )
            return if (parts.all { it != null }) parts.sumOf { it!! } else null
        }

    val lanUnder100msTargetVerified: Boolean
        get() = measuredSampleCount >= 50 && (estimatedEndToEndOneWayMs ?: Double.MAX_VALUE) < 100.0
}

class AudioTelemetryCollector {
    private val _metrics = MutableStateFlow(AudioPipelineMetrics())
    val metrics: StateFlow<AudioPipelineMetrics> = _metrics.asStateFlow()

    fun update(transform: (AudioPipelineMetrics) -> AudioPipelineMetrics) {
        _metrics.value = transform(_metrics.value)
    }

    fun reset() {
        _metrics.value = AudioPipelineMetrics()
    }
}
