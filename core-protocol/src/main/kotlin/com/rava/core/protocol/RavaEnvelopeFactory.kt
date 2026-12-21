package com.rava.core.protocol

import com.rava.core.protocol.proto.ErrorCode
import com.rava.core.protocol.proto.ErrorPayload
import com.rava.core.protocol.proto.MessageType
import com.rava.core.protocol.proto.RavaEnvelope
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Factory for RAVA Link v1 envelopes ensuring mandatory header fields,
 * monotonic per-session sequence numbering, and UUIDv4 idempotency keys.
 */
class RavaEnvelopeFactory(
    private val localDeviceId: String,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    companion object {
        const val PROTOCOL_VERSION_V1: Int = 1
        const val MAX_CONTROL_FRAME_BYTES: Int = 65_536
    }

    private val sequenceCounter = AtomicLong(0L)

    fun resetSessionSequence() {
        sequenceCounter.set(0L)
    }

    fun nextSequenceNumber(): Long = sequenceCounter.incrementAndGet()

    fun newBuilder(
        sessionId: String,
        messageType: MessageType,
        correlationId: String = "",
        messageId: String = UUID.randomUUID().toString(),
    ): RavaEnvelope.Builder = RavaEnvelope.newBuilder()
        .setProtocolVersion(PROTOCOL_VERSION_V1)
        .setMessageId(messageId)
        .setSessionId(sessionId)
        .setDeviceId(localDeviceId)
        .setSequenceNumber(nextSequenceNumber())
        .setTimestamp(clockMs())
        .setMessageType(messageType)
        .setCorrelationId(correlationId)

    fun buildError(
        sessionId: String,
        correlationId: String,
        code: ErrorCode,
        message: String,
        retryable: Boolean = false,
        retryAfterMs: Int = 0,
    ): RavaEnvelope = newBuilder(
        sessionId = sessionId,
        messageType = MessageType.ERROR,
        correlationId = correlationId,
    ).setError(
        ErrorPayload.newBuilder()
            .setCode(code)
            .setMessage(message)
            .setRetryable(retryable)
            .setRetryAfterMs(retryAfterMs)
            .build()
    ).build()
}
