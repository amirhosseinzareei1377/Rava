package com.rava.core.telecom

import com.rava.core.protocol.proto.CallState

data class AuthoritativeCallSnapshot(
    val callId: String,
    val state: CallState,
    val remoteNumber: String,
    val callerDisplayName: String,
    val subscriptionId: Int,
    val isMuted: Boolean,
    val isHeld: Boolean,
    val isIncoming: Boolean,
    val isVolte: Boolean,
    val isWifiCalling: Boolean,
    val connectedAtEpochMs: Long,
    val disconnectCause: String,
    val audioRoute: String,
    val stateRevision: Long,
) {
    fun durationMs(nowMs: Long = System.currentTimeMillis()): Long =
        if (connectedAtEpochMs > 0L && (state == CallState.ACTIVE || state == CallState.HELD)) {
            (nowMs - connectedAtEpochMs).coerceAtLeast(0L)
        } else {
            0L
        }
}

data class SimSlotSnapshot(
    val subscriptionId: Int,
    val slotIndex: Int,
    val carrierName: String,
    val displayName: String,
    val countryIso: String,
    val phoneNumberMasked: String,
    val isDefaultVoice: Boolean,
    val isDefaultSms: Boolean,
    val isVolteEnabled: Boolean,
    val isWifiCallingEnabled: Boolean,
    val signalStrengthDbm: Int,
    val signalLevel: Int,
)

sealed class CallCommandResult {
    data class Accepted(val snapshot: AuthoritativeCallSnapshot?) : CallCommandResult()
    data class Deduplicated(val operationId: String) : CallCommandResult()
    data class Rejected(val code: String, val reason: String) : CallCommandResult()
}
