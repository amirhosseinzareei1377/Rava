package com.rava.core.protocol

import com.rava.core.protocol.proto.ErrorCode
import com.rava.core.protocol.proto.HeartbeatPayload
import com.rava.core.protocol.proto.MessageType
import com.rava.core.protocol.proto.TransportMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RavaProtocolTest {

    @Test
    fun streamFramerRoundTripPreservesEnvelope() {
        val factory = RavaEnvelopeFactory("android-dev-1")
        val env = factory.newBuilder("sess-1", MessageType.HEARTBEAT)
            .setHeartbeat(
                HeartbeatPayload.newBuilder()
                    .setClientMonotonicMs(12345L)
                    .setActiveTransport(TransportMode.LOCAL_WIFI)
                    .build()
            ).build()

        val encoded = StreamFramer.encode(env)
        val decoded = StreamFramer.decode(encoded)
        assertEquals(env.messageId, decoded.messageId)
        assertEquals(env.sequenceNumber, decoded.sequenceNumber)
        assertEquals(MessageType.HEARTBEAT, decoded.messageType)
    }

    @Test
    fun bleFragmenterHandlesMinimumMtuAndDetectsCrcCorruption() {
        val fragmenter = BleMtuFragmenter()
        val payload = ByteArray(30) { it.toByte() }

        val frames = fragmenter.fragment(payload, negotiatedMtu = 23)
        assertEquals(3, frames.size)

        var completed: ByteArray? = null
        for (f in frames) {
            when (val res = fragmenter.feedFragment(f)) {
                is BleMtuFragmenter.ReassemblyResult.Complete -> completed = res.payload
                is BleMtuFragmenter.ReassemblyResult.Invalid -> throw AssertionError(res.reason)
                BleMtuFragmenter.ReassemblyResult.Incomplete -> Unit
            }
        }
        assertArrayEquals(payload, completed)

        // Corrupt a payload byte and verify CRC rejection
        val badFrames = fragmenter.fragment(payload, negotiatedMtu = 23)
        badFrames[0][BleMtuFragmenter.HEADER_BYTES] = (badFrames[0][BleMtuFragmenter.HEADER_BYTES].toInt() xor 0xFF).toByte()
        val result = fragmenter.feedFragment(badFrames[0])
        assertTrue(result is BleMtuFragmenter.ReassemblyResult.Invalid)
    }

    @Test
    fun reliabilityEngineDetectsReplayAndDeduplicatesIdempotentMessageId() {
        val factory = RavaEnvelopeFactory("ios-dev-1")
        val engine = ReliabilityEngine()
        engine.resetForSession("sess-42")

        val env1 = factory.newBuilder("sess-42", MessageType.HEARTBEAT, messageId = "op-1").build()
        assertEquals(ReliabilityEngine.ValidationOutcome.Accept, engine.validateInbound(env1))
        engine.recordProcessed("op-1")

        // Exact replay of same sequence number must be rejected
        val replayResult = engine.validateInbound(env1)
        assertTrue(replayResult is ReliabilityEngine.ValidationOutcome.Reject)
        assertEquals(ErrorCode.ERR_REPLAY_DETECTED, (replayResult as ReliabilityEngine.ValidationOutcome.Reject).errorCode)

        // Retransmission with higher sequence number but same message_id returns Duplicate
        val retry = factory.newBuilder("sess-42", MessageType.HEARTBEAT, messageId = "op-1").build()
        assertTrue(engine.validateInbound(retry) is ReliabilityEngine.ValidationOutcome.Duplicate)
    }

    @Test
    fun versionNegotiationRejectsIncompatibleMajor() {
        val engine = ReliabilityEngine()
        assertEquals(1, engine.negotiateVersion(peerMin = 1, peerMax = 1))
        assertNull(engine.negotiateVersion(peerMin = 2, peerMax = 3))
    }
}
