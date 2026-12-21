package com.rava.core.transport.router

import com.rava.core.protocol.proto.TransportMode
import com.rava.core.transport.TransportConnectionState
import com.rava.core.transport.TransportHealthMetrics
import java.util.LinkedHashMap

/**
 * MODE D — AUTOMATIC TRANSPORT ROUTER
 * Continuously scores Local Wi-Fi, BLE GATT, and Internet WebRTC routes across packet loss,
 * jitter, RTT, stability, voice capability, and battery impact.
 *
 * Enforces hysteresis (+15 score delta sustained for 8s, 20s cooldown) to prevent flapping,
 * and deduplicates message_ids during make-before-break path migration.
 */
class AutomaticTransportRouter(
    private val scoreDeltaThreshold: Double = 15.0,
    private val sustainWindowMs: Long = 8_000L,
    private val handoverCooldownMs: Long = 20_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    data class RoutingDecision(
        val activeMode: TransportMode,
        val handoverTriggered: Boolean,
        val makeBeforeBreakRequired: Boolean,
        val scores: Map<TransportMode, Double>,
        val reason: String,
    )

    private var currentActive: TransportMode = TransportMode.LOCAL_WIFI
    private var pendingCandidate: TransportMode? = null
    private var candidateFirstBeatMs: Long = 0L
    private var lastHandoverMs: Long = 0L

    private val migrationDedupCache = object : LinkedHashMap<String, Long>(512, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 512
    }

    fun scoreRoute(metrics: TransportHealthMetrics, voiceActive: Boolean): Double {
        if (metrics.state != TransportConnectionState.CONNECTED) return -1_000.0
        if (voiceActive && !metrics.supportsRealtimeVoice) return -500.0

        var score = 100.0
        score -= metrics.packetLossPercent * 5.0
        score -= (metrics.rttMs - 20).coerceAtLeast(0) * 0.2
        score -= (metrics.jitterMs - 5f).coerceAtLeast(0f) * 1.0
        if (metrics.stableDurationMs >= 15_000L) score += 15.0
        score += metrics.batteryCostScore
        return score.coerceIn(-100.0, 140.0)
    }

    @Synchronized
    fun evaluate(
        candidates: List<TransportHealthMetrics>,
        preferredMode: TransportMode,
        voiceActive: Boolean,
    ): RoutingDecision {
        val now = clockMs()
        val scores = candidates.associate { it.mode to scoreRoute(it, voiceActive) }

        if (preferredMode != TransportMode.AUTOMATIC) {
            val changed = currentActive != preferredMode
            currentActive = preferredMode
            return RoutingDecision(preferredMode, changed, false, scores, "manual_mode_$preferredMode")
        }

        val currentMetrics = candidates.firstOrNull { it.mode == currentActive }
        val bestEntry = scores.maxByOrNull { it.value }
            ?: return RoutingDecision(currentActive, false, false, scores, "no_candidates")

        val bestMode = bestEntry.key
        val bestScore = bestEntry.value
        val currentScore = scores[currentActive] ?: -1_000.0

        // Immediate failover when active route is disconnected or ineligible for voice
        val activeBroken = currentMetrics == null ||
            currentMetrics.state != TransportConnectionState.CONNECTED ||
            (voiceActive && !currentMetrics.supportsRealtimeVoice)

        if (activeBroken && bestMode != currentActive && bestScore > -100.0) {
            currentActive = bestMode
            pendingCandidate = null
            lastHandoverMs = now
            return RoutingDecision(bestMode, true, makeBeforeBreakRequired = false, scores, "immediate_failover")
        }

        if (bestMode == currentActive || bestScore - currentScore < scoreDeltaThreshold) {
            pendingCandidate = null
            return RoutingDecision(currentActive, false, false, scores, "stay_hysteresis")
        }

        // Enforce cooldown between non-emergency handovers
        if (lastHandoverMs > 0L && now - lastHandoverMs < handoverCooldownMs) {
            return RoutingDecision(currentActive, false, false, scores, "cooldown_active")
        }

        if (pendingCandidate != bestMode) {
            pendingCandidate = bestMode
            candidateFirstBeatMs = now
            return RoutingDecision(currentActive, false, false, scores, "candidate_observing")
        }

        return if (now - candidateFirstBeatMs >= sustainWindowMs) {
            currentActive = bestMode
            pendingCandidate = null
            lastHandoverMs = now
            RoutingDecision(bestMode, true, makeBeforeBreakRequired = true, scores, "make_before_break_handover")
        } else {
            RoutingDecision(currentActive, false, false, scores, "candidate_sustaining")
        }
    }

    /**
     * Prevents duplicated control messages or replayed packets when both old and new transports
     * overlap during a make-before-break handover.
     */
    @Synchronized
    fun shouldProcessDuringMigration(messageId: String): Boolean {
        if (migrationDedupCache.containsKey(messageId)) return false
        migrationDedupCache[messageId] = clockMs()
        return true
    }
}
