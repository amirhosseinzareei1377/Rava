package com.rava.core.protocol

import com.rava.core.protocol.proto.RavaEnvelope
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Length-prefixed stream framing for RAVA Link v1 over TLS sockets, WebSockets, and WebRTC DataChannels.
 * Wire layout: [uint32_be length][RavaEnvelope protobuf bytes]
 */
object StreamFramer {

    fun encode(envelope: RavaEnvelope): ByteArray {
        val payload = envelope.toByteArray()
        require(payload.size <= RavaEnvelopeFactory.MAX_CONTROL_FRAME_BYTES) {
            "Envelope exceeds max frame size (${payload.size} > ${RavaEnvelopeFactory.MAX_CONTROL_FRAME_BYTES})"
        }
        return ByteBuffer.allocate(4 + payload.size)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(payload.size)
            .put(payload)
            .array()
    }

    fun decode(framedBytes: ByteArray): RavaEnvelope {
        require(framedBytes.size >= 4) { "Truncated frame header" }
        val length = ByteBuffer.wrap(framedBytes, 0, 4).order(ByteOrder.BIG_ENDIAN).int
        require(length in 1..RavaEnvelopeFactory.MAX_CONTROL_FRAME_BYTES) {
            "Invalid frame length: $length"
        }
        require(framedBytes.size == 4 + length) {
            "Frame length mismatch: expected ${4 + length}, got ${framedBytes.size}"
        }
        return RavaEnvelope.parseFrom(framedBytes.copyOfRange(4, framedBytes.size))
    }

    @Throws(IOException::class)
    fun writeTo(output: DataOutputStream, envelope: RavaEnvelope) {
        val framed = encode(envelope)
        output.write(framed)
        output.flush()
    }

    @Throws(IOException::class)
    fun readFrom(input: DataInputStream): RavaEnvelope {
        val length = input.readInt()
        if (length <= 0 || length > RavaEnvelopeFactory.MAX_CONTROL_FRAME_BYTES) {
            throw IOException("Rejected invalid RAVA Link frame length: $length")
        }
        val payload = ByteArray(length)
        input.readFully(payload)
        return RavaEnvelope.parseFrom(payload)
    }
}
