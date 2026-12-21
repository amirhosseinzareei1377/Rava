package com.rava.core.protocol

import com.rava.core.protocol.proto.ErrorCode
import com.rava.core.protocol.proto.RavaEnvelope
import java.util.LinkedHashMap

/**
 * Enforces RAVA Link v1 reliability invariants:
 * - Backward-compatible version negotiation
 * - 64-packet sliding-window replay protection on sequence_number
 * - Idempotency & duplicate detection keyed by message_id
 * - Explicit ACK timeout tracking
 */
class ReliabilityEngine(
    private val maxCachedIds: Int = 1_024,
    private val idempotencyTtlMs: Long = 10 * 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private var activeSessionId: String = ""
    private var highestSeq: Long = 0L
    private var replayWindowBitmap: Long = 0L

    private data class CachedDecision(
        val timestampMs: Long,
        val cachedResponse: RavaEnvelope?,
    )

    private val processedMessageIds = object : LinkedHashMap<String, CachedDecision>(maxCachedIds, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedDecision>?): Boolean {
            return size > maxCachedIds
        }
    }

    private val pendingAcks = LinkedHashMap<String, PendingOperation>()

    data class PendingOperation(
        val messageId: String,
        val sentAtMs: Long,
        val timeoutMs: Long,
        val retryCount: Int,
        val envelope: RavaEnvelope,
    )

    sealed class ValidationOutcome {
        data object Accept : ValidationOutcome()
        data class Duplicate(val cachedResponse: RavaEnvelope?) : ValidationOutcome()
        data class Reject(val errorCode: ErrorCode, val detail: String) : ValidationOutcome()
    }

    @Synchronized
    fun negotiateVersion(peerMin: Int, peerMax: Int, localMin: Int = 1, localMax: Int = 1): Int? {
        val negotiated = minOf(localMax, peerMax)
        val floor = maxOf(localMin, peerMin)
        return if (negotiated >= floor) negotiated else null
    }

    @Synchronized
    fun resetForSession(sessionId: String) {
        activeSessionId = sessionId
        highestSeq = 0L
        replayWindowBitmap = 0L
        pendingAcks.clear()
    }

    @Synchronized
    fun validateInbound(envelope: RavaEnvelope): ValidationOutcome {
        if (envelope.protocolVersion != RavaEnvelopeFactory.PROTOCOL_VERSION_V1) {
            return ValidationOutcome.Reject(
                ErrorCode.ERR_UNSUPPORTED_PROTOCOL_VERSION,
                "Unsupported protocol_version=${envelope.protocolVersion}",
            )
        }
        if (envelope.messageId.isBlank()) {
            return ValidationOutcome.Reject(ErrorCode.ERR_INVALID_PAYLOAD, "Missing message_id")
        }

        // Check replay window when bound to an active session
        if (activeSessionId.isNotEmpty() && envelope.sessionId == activeSessionId) {
            val seq = envelope.sequenceNumber
            if (seq <= 0L) {
                return ValidationOutcome.Reject(ErrorCode.ERR_REPLAY_DETECTED, "Non-positive sequence_number")
            }
            if (!checkAndAdvanceReplayWindow(seq)) {
                return ValidationOutcome.Reject(
                    ErrorCode.ERR_REPLAY_DETECTED,
                    "Replay or stale sequence_number=$seq (highest=$highestSeq)",
                )
            }
        }

        // Check idempotency cache
        val now = clockMs()
        val existing = processedMessageIds[envelope.messageId]
        if (existing != null && now - existing.timestampMs <= idempotencyTtlMs) {
            return ValidationOutcome.Duplicate(existing.cachedResponse)
        }

        // Complete any pending outbound ACK if correlated
        if (envelope.correlationId.isNotBlank()) {
            pendingAcks.remove(envelope.correlationId)
        }

        return ValidationOutcome.Accept
    }

    @Synchronized
    fun recordProcessed(messageId: String, response: RavaEnvelope? = null) {
        processedMessageIds[messageId] = CachedDecision(clockMs(), response)
    }

    @Synchronized
    fun trackPendingAck(envelope: RavaEnvelope, timeoutMs: Long = 4_000L, retryCount: Int = 0) {
        pendingAcks[envelope.messageId] = PendingOperation(
            messageId = envelope.messageId,
            sentAtMs = clockMs(),
            timeoutMs = timeoutMs,
            retryCount = retryCount,
            envelope = envelope,
        )
    }

    @Synchronized
    fun drainTimedOutOperations(): List<PendingOperation> {
        val now = clockMs()
        val expired = mutableListOf<PendingOperation>()
        val iter = pendingAcks.entries.iterator()
        while (iter.hasNext()) {
            val op = iter.next().value
            if (now - op.sentAtMs >= op.timeoutMs) {
                expired.add(op)
                iter.remove()
            }
        }
        return expired
    }

    private fun checkAndAdvanceReplayWindow(seq: Long): Boolean {
        if (seq > highestSeq) {
            val shift = seq - highestSeq
            replayWindowBitmap = if (shift >= 64L) {
                1L
            } else {
                (replayWindowBitmap shl shift.toInt()) or 1L
            }
            highestSeq = seq
            return true
        }
        val diff = highestSeq - seq
        if (diff >= 64L) {
            return false // Below 64-packet sliding window
        }
        val mask = 1L shl diff.toInt()
        if ((replayWindowBitmap and mask) != 0L) {
            return false // Already seen
        }
        replayWindowBitmap = replayWindowBitmap or mask
        return true
    }
}
