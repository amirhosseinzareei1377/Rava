package com.rava.core.audio

import com.rava.core.audio.provider.AudioProviderType
import com.rava.core.audio.provider.CellularAudioProviderRegistry
import com.rava.core.audio.provider.UnavailableCellularAudioProvider
import com.rava.core.audio.telemetry.AudioPipelineMetrics
import com.rava.core.audio.webrtc.OpusSdpOptimizer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioArchitectureTest {

    @Test
    fun opusSdpOptimizerAppliesMonoFecDtxAnd10msFrameDuration() {
        val sampleSdp = listOf(
            "v=0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111",
            "a=rtpmap:111 opus/48000/2",
            "a=fmtp:111 minptime=10;useinbandfec=0",
        ).joinToString("\r\n")

        val optimized = OpusSdpOptimizer.optimizeSdp(
            sampleSdp,
            OpusSdpOptimizer.OpusVoiceProfile(
                frameDurationMs = 10,
                targetBitrateBps = 28_000,
                enableFec = true,
                enableDtx = true,
            ),
        )
        assertTrue(optimized.contains("a=ptime:10"))
        assertTrue(optimized.contains("useinbandfec=1"))
        assertTrue(optimized.contains("usedtx=1"))
        assertTrue(optimized.contains("stereo=0;sprop-stereo=0"))
        assertTrue(optimized.contains("maxaveragebitrate=28000"))
    }

    @Test
    fun registryFallsBackHonestlyToUnavailableWhenNoProviderAuthorized() = runTest {
        val registry = CellularAudioProviderRegistry(listOf(UnavailableCellularAudioProvider("No hardware")))
        val selection = registry.evaluateAndSelect()
        assertEquals(AudioProviderType.NONE_UNAVAILABLE, selection.capabilities.providerType)
        assertFalse(selection.capabilities.isBidirectionalCellularAudioSupported)
    }

    @Test
    fun telemetryNeverClaims100msTargetVerifiedBeforeMeasuring() {
        val empty = AudioPipelineMetrics()
        assertFalse(empty.lanUnder100msTargetVerified)
        val measured = AudioPipelineMetrics(
            captureLatencyMs = 10.0,
            encodingLatencyMs = 4.0,
            transportOneWayMs = 8.0,
            jitterBufferLatencyMs = 20.0,
            decodingLatencyMs = 4.0,
            playbackLatencyMs = 12.0,
            measuredSampleCount = 100,
        )
        assertTrue(measured.lanUnder100msTargetVerified)
    }

    @Test
    fun opusCodecBitrateTiersAndOpusHeadAreSpecCompliant() {
        assertEquals(48_000, com.rava.core.audio.codec.RavaOpusCodecEngine.bitrateForQualityTier("HIGH"))
        assertEquals(28_000, com.rava.core.audio.codec.RavaOpusCodecEngine.bitrateForQualityTier("AUTO"))
        assertEquals(16_000, com.rava.core.audio.codec.RavaOpusCodecEngine.bitrateForQualityTier("ECO"))

        val head = com.rava.core.audio.codec.RavaOpusCodecEngine.buildOpusHead(16_000, 1)
        assertEquals(19, head.size)
        assertEquals("OpusHead", String(head, 0, 8, Charsets.US_ASCII))
        assertEquals(1, head[8].toInt())
        assertEquals(1, head[9].toInt())
    }
}
