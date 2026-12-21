package com.rava.core.telecom

import com.rava.core.protocol.proto.CallState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Authoritative Android call controller.
 * - Android Telecom state is the single source of truth.
 * - Prevents duplicate call actions via idempotency keys.
 * - Reconciles simultaneous Android & iPhone actions cleanly.
 * - Blocks emergency calls and unattended outgoing calls from remote bridge execution.
 */
class AuthoritativeCallController(
    private val emergencyGuard: EmergencyNumberGuard,
    private val telecomExecutor: TelecomActionExecutor,
) {
    interface TelecomActionExecutor {
        fun placeOutgoingCall(destinationNumber: String, subscriptionId: Int): Boolean
        fun answerCall(callId: String): Boolean
        fun rejectCall(callId: String, reason: String): Boolean
        fun endCall(callId: String): Boolean
        fun holdCall(callId: String): Boolean
        fun resumeCall(callId: String): Boolean
        fun setMuted(muted: Boolean): Boolean
        fun sendDtmf(callId: String, digit: Char): Boolean
    }

    private val revisionCounter = AtomicLong(0L)
    private val activeCalls = LinkedHashMap<String, AuthoritativeCallSnapshot>()
    private val processedActionIds = object : LinkedHashMap<String, Long>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 256
    }

    private val _callsFlow = MutableStateFlow<List<AuthoritativeCallSnapshot>>(emptyList())
    val callsFlow: StateFlow<List<AuthoritativeCallSnapshot>> = _callsFlow.asStateFlow()

    @Synchronized
    fun onTelecomCallUpdated(
        callId: String,
        state: CallState,
        remoteNumber: String,
        callerDisplayName: String,
        subscriptionId: Int,
        isMuted: Boolean,
        isHeld: Boolean,
        isIncoming: Boolean,
        isVolte: Boolean,
        isWifiCalling: Boolean,
        connectedAtEpochMs: Long,
        disconnectCause: String,
        audioRoute: String,
    ): AuthoritativeCallSnapshot {
        val rev = revisionCounter.incrementAndGet()
        val snapshot = AuthoritativeCallSnapshot(
            callId = callId,
            state = state,
            remoteNumber = remoteNumber,
            callerDisplayName = callerDisplayName,
            subscriptionId = subscriptionId,
            isMuted = isMuted,
            isHeld = isHeld,
            isIncoming = isIncoming,
            isVolte = isVolte,
            isWifiCalling = isWifiCalling,
            connectedAtEpochMs = connectedAtEpochMs,
            disconnectCause = disconnectCause,
            audioRoute = audioRoute,
            stateRevision = rev,
        )
        if (state == CallState.ENDED || state == CallState.FAILED || state == CallState.IDLE) {
            activeCalls.remove(callId)
        } else {
            activeCalls[callId] = snapshot
        }
        _callsFlow.value = activeCalls.values.toList()
        return snapshot
    }

    @Synchronized
    fun requestOutgoingCall(
        operationId: String,
        destinationNumber: String,
        subscriptionId: Int,
        explicitUserInitiated: Boolean,
    ): CallCommandResult {
        if (processedActionIds.containsKey(operationId)) {
            return CallCommandResult.Deduplicated(operationId)
        }
        if (!explicitUserInitiated) {
            return CallCommandResult.Rejected("ERR_INVALID_PAYLOAD", "Automated call origination is strictly prohibited.")
        }
        if (destinationNumber.isBlank()) {
            return CallCommandResult.Rejected("ERR_INVALID_PAYLOAD", "Destination number is blank.")
        }
        if (emergencyGuard.isEmergencyNumber(destinationNumber)) {
            return CallCommandResult.Rejected(
                "ERR_EMERGENCY_CALL_BLOCKED_ON_BRIDGE",
                "Emergency calls must be placed directly via native Android emergency dialer.",
            )
        }

        processedActionIds[operationId] = System.currentTimeMillis()
        val started = telecomExecutor.placeOutgoingCall(destinationNumber, subscriptionId)
        return if (started) {
            CallCommandResult.Accepted(null)
        } else {
            CallCommandResult.Rejected("ERR_PERMISSION_MISSING", "Unable to originate cellular call via TelecomManager.")
        }
    }

    @Synchronized
    fun answerCall(operationId: String, callId: String): CallCommandResult {
        if (processedActionIds.containsKey(operationId)) return CallCommandResult.Deduplicated(operationId)
        val current = activeCalls[callId]
            ?: return CallCommandResult.Rejected("ERR_CALL_NOT_FOUND", "Call $callId not active.")

        // Simultaneous Android + iPhone answer reconciliation: already CONNECTING/ACTIVE is idempotent success
        if (current.state == CallState.CONNECTING || current.state == CallState.ACTIVE) {
            processedActionIds[operationId] = System.currentTimeMillis()
            return CallCommandResult.Accepted(current)
        }
        if (current.state != CallState.RINGING) {
            return CallCommandResult.Rejected("ERR_INVALID_CALL_TRANSITION", "Cannot answer call in state ${current.state}")
        }
        processedActionIds[operationId] = System.currentTimeMillis()
        return if (telecomExecutor.answerCall(callId)) {
            CallCommandResult.Accepted(current)
        } else {
            CallCommandResult.Rejected("ERR_INTERNAL", "Telecom failed to answer call $callId")
        }
    }

    @Synchronized
    fun rejectCall(operationId: String, callId: String, reason: String = ""): CallCommandResult {
        if (processedActionIds.containsKey(operationId)) return CallCommandResult.Deduplicated(operationId)
        val current = activeCalls[callId]
            ?: return CallCommandResult.Rejected("ERR_CALL_NOT_FOUND", "Call $callId not active.")
        if (current.state != CallState.RINGING) {
            return CallCommandResult.Rejected("ERR_INVALID_CALL_TRANSITION", "Cannot reject call in state ${current.state}")
        }
        processedActionIds[operationId] = System.currentTimeMillis()
        return if (telecomExecutor.rejectCall(callId, reason)) {
            CallCommandResult.Accepted(current)
        } else {
            CallCommandResult.Rejected("ERR_INTERNAL", "Telecom failed to reject call $callId")
        }
    }

    @Synchronized
    fun endCall(operationId: String, callId: String): CallCommandResult {
        if (processedActionIds.containsKey(operationId)) return CallCommandResult.Deduplicated(operationId)
        val current = activeCalls[callId]
            ?: return CallCommandResult.Accepted(null) // Already ended on Android
        processedActionIds[operationId] = System.currentTimeMillis()
        telecomExecutor.endCall(callId)
        return CallCommandResult.Accepted(current)
    }

    @Synchronized
    fun holdCall(operationId: String, callId: String): CallCommandResult {
        if (processedActionIds.containsKey(operationId)) return CallCommandResult.Deduplicated(operationId)
        val current = activeCalls[callId] ?: return CallCommandResult.Rejected("ERR_CALL_NOT_FOUND", "Call not found")
        if (current.state == CallState.HELD) return CallCommandResult.Accepted(current)
        if (current.state != CallState.ACTIVE) {
            return CallCommandResult.Rejected("ERR_INVALID_CALL_TRANSITION", "Call must be ACTIVE to hold")
        }
        processedActionIds[operationId] = System.currentTimeMillis()
        return if (telecomExecutor.holdCall(callId)) CallCommandResult.Accepted(current)
        else CallCommandResult.Rejected("ERR_INTERNAL", "Hold failed")
    }

    @Synchronized
    fun resumeCall(operationId: String, callId: String): CallCommandResult {
        if (processedActionIds.containsKey(operationId)) return CallCommandResult.Deduplicated(operationId)
        val current = activeCalls[callId] ?: return CallCommandResult.Rejected("ERR_CALL_NOT_FOUND", "Call not found")
        if (current.state == CallState.ACTIVE) return CallCommandResult.Accepted(current)
        if (current.state != CallState.HELD) {
            return CallCommandResult.Rejected("ERR_INVALID_CALL_TRANSITION", "Call must be HELD to resume")
        }
        processedActionIds[operationId] = System.currentTimeMillis()
        return if (telecomExecutor.resumeCall(callId)) CallCommandResult.Accepted(current)
        else CallCommandResult.Rejected("ERR_INTERNAL", "Resume failed")
    }

    @Synchronized
    fun setMuted(operationId: String, muted: Boolean): CallCommandResult {
        if (processedActionIds.containsKey(operationId)) return CallCommandResult.Deduplicated(operationId)
        processedActionIds[operationId] = System.currentTimeMillis()
        return if (telecomExecutor.setMuted(muted)) CallCommandResult.Accepted(activeCalls.values.firstOrNull())
        else CallCommandResult.Rejected("ERR_INTERNAL", "Mute toggle failed")
    }

    @Synchronized
    fun sendDtmf(operationId: String, callId: String, digit: Char): CallCommandResult {
        if (processedActionIds.containsKey(operationId)) return CallCommandResult.Deduplicated(operationId)
        val valid = digit in '0'..'9' || digit == '*' || digit == '#' || digit in 'A'..'D'
        if (!valid) return CallCommandResult.Rejected("ERR_INVALID_PAYLOAD", "Invalid DTMF digit: $digit")
        val current = activeCalls[callId] ?: return CallCommandResult.Rejected("ERR_CALL_NOT_FOUND", "Call not found")
        processedActionIds[operationId] = System.currentTimeMillis()
        return if (telecomExecutor.sendDtmf(callId, digit)) CallCommandResult.Accepted(current)
        else CallCommandResult.Rejected("ERR_INTERNAL", "DTMF tone failed")
    }
}
