package com.rava.core.transport

import com.rava.core.protocol.proto.RavaEnvelope
import com.rava.core.protocol.proto.TransportMode
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

enum class TransportConnectionState {
    DISCONNECTED,
    DISCOVERING,
    CONNECTING,
    CONNECTED,
    DEGRADED,
}

data class TransportHealthMetrics(
    val mode: TransportMode,
    val state: TransportConnectionState = TransportConnectionState.DISCONNECTED,
    val rttMs: Int = 0,
    val jitterMs: Float = 0f,
    val packetLossPercent: Float = 0f,
    val estimatedBandwidthKbps: Int = 0,
    val stableDurationMs: Long = 0L,
    val batteryCostScore: Int = 0, // Higher = cheaper on battery
    val supportsRealtimeVoice: Boolean = false,
    val lastDisconnectReason: String = "",
)

/**
 * Independent transport adapter contract shared across Mode A (Local Wi-Fi),
 * Mode B (BLE GATT), and Mode C (Internet WebRTC).
 */
interface TransportAdapter {
    val mode: TransportMode
    val health: StateFlow<TransportHealthMetrics>
    val inboundEnvelopes: SharedFlow<RavaEnvelope>

    suspend fun start(): Result<Unit>
    suspend fun stop(reason: String = "manual_stop")
    suspend fun send(envelope: RavaEnvelope): Result<Unit>
}
