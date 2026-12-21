package com.rava.core.transport

import com.rava.core.protocol.proto.TransportMode
import com.rava.core.transport.router.AutomaticTransportRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticTransportRouterTest {

    @Test
    fun hysteresisPreventsRapidFlappingAndTriggersMakeBeforeBreakAfterSustain() {
        var now = 100_000L
        val router = AutomaticTransportRouter(clockMs = { now })

        val degradedWifi = TransportHealthMetrics(
            mode = TransportMode.LOCAL_WIFI,
            state = TransportConnectionState.CONNECTED,
            rttMs = 180,
            jitterMs = 30f,
            packetLossPercent = 8f,
            batteryCostScore = 10,
            supportsRealtimeVoice = true,
        )
        val healthyInternet = TransportHealthMetrics(
            mode = TransportMode.INTERNET_WEBRTC,
            state = TransportConnectionState.CONNECTED,
            rttMs = 40,
            jitterMs = 4f,
            packetLossPercent = 0.2f,
            stableDurationMs = 20_000L,
            batteryCostScore = -8,
            supportsRealtimeVoice = true,
        )

        // First observation does NOT switch immediately
        val d1 = router.evaluate(listOf(degradedWifi, healthyInternet), TransportMode.AUTOMATIC, voiceActive = true)
        assertEquals(TransportMode.LOCAL_WIFI, d1.activeMode)
        assertFalse(d1.handoverTriggered)

        // Still inside 8s sustain window -> stays on Wi-Fi
        now += 4_000L
        val d2 = router.evaluate(listOf(degradedWifi, healthyInternet), TransportMode.AUTOMATIC, voiceActive = true)
        assertEquals(TransportMode.LOCAL_WIFI, d2.activeMode)

        // After 8s sustained win -> triggers make-before-break handover
        now += 5_000L
        val d3 = router.evaluate(listOf(degradedWifi, healthyInternet), TransportMode.AUTOMATIC, voiceActive = true)
        assertEquals(TransportMode.INTERNET_WEBRTC, d3.activeMode)
        assertTrue(d3.handoverTriggered)
        assertTrue(d3.makeBeforeBreakRequired)
    }

    @Test
    fun bleGattIsNeverSelectedForActiveVoice() {
        val router = AutomaticTransportRouter()
        val ble = TransportHealthMetrics(
            mode = TransportMode.BLE_GATT,
            state = TransportConnectionState.CONNECTED,
            rttMs = 30,
            batteryCostScore = 12,
            supportsRealtimeVoice = false,
        )
        val wifi = TransportHealthMetrics(
            mode = TransportMode.LOCAL_WIFI,
            state = TransportConnectionState.CONNECTED,
            rttMs = 15,
            batteryCostScore = 10,
            supportsRealtimeVoice = true,
        )
        val decision = router.evaluate(listOf(ble, wifi), TransportMode.AUTOMATIC, voiceActive = true)
        assertEquals(TransportMode.LOCAL_WIFI, decision.activeMode)
    }

    @Test
    fun migrationDeduplicatorBlocksReplayedPackets() {
        val router = AutomaticTransportRouter()
        assertTrue(router.shouldProcessDuringMigration("msg-1"))
        assertFalse(router.shouldProcessDuringMigration("msg-1"))
    }
}
