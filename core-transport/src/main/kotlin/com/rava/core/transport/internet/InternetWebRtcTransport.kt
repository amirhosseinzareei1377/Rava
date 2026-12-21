package com.rava.core.transport.internet

import com.rava.core.protocol.StreamFramer
import com.rava.core.protocol.proto.RavaEnvelope
import com.rava.core.protocol.proto.TransportMode
import com.rava.core.transport.TransportAdapter
import com.rava.core.transport.TransportConnectionState
import com.rava.core.transport.TransportHealthMetrics
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.webrtc.PeerConnection
import java.util.concurrent.TimeUnit

data class InternetTransportConfig(
    val signalingWssUrl: String,
    val sessionToken: String,
    val stunUrls: List<String> = listOf("stun:stun.cloudflare.com:3478"),
    val turnUrls: List<String> = emptyList(), // External standards-compliant TURN service (e.g., Cloudflare Calls TURN / coturn)
    val turnUsername: String = "",
    val turnCredential: String = "",
)

/**
 * MODE C — INTERNET Transport Adapter (WebSocket Signaling + Native WebRTC ICE/STUN/TURN).
 * Uses an external standards-compliant TURN server when relay fallback is required;
 * never assumes ordinary Cloudflare Workers can replace a full UDP/TCP TURN relay.
 */
class InternetWebRtcTransport(
    private val configProvider: () -> InternetTransportConfig?,
) : TransportAdapter {
    override val mode = TransportMode.INTERNET_WEBRTC

    private val httpClient = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .build()

    private val _health = MutableStateFlow(
        TransportHealthMetrics(
            mode = TransportMode.INTERNET_WEBRTC,
            batteryCostScore = -8,
            supportsRealtimeVoice = true,
        ),
    )
    override val health: StateFlow<TransportHealthMetrics> = _health.asStateFlow()

    private val _inbound = MutableSharedFlow<RavaEnvelope>(extraBufferCapacity = 64)
    override val inboundEnvelopes: SharedFlow<RavaEnvelope> = _inbound.asSharedFlow()

    @Volatile private var webSocket: WebSocket? = null

    fun buildIceServers(cfg: InternetTransportConfig): List<PeerConnection.IceServer> {
        val list = mutableListOf<PeerConnection.IceServer>()
        for (stun in cfg.stunUrls) {
            list.add(PeerConnection.IceServer.builder(stun).createIceServer())
        }
        if (cfg.turnUrls.isNotEmpty() && cfg.turnUsername.isNotBlank() && cfg.turnCredential.isNotBlank()) {
            list.add(
                PeerConnection.IceServer.builder(cfg.turnUrls)
                    .setUsername(cfg.turnUsername)
                    .setPassword(cfg.turnCredential)
                    .createIceServer(),
            )
        }
        return list
    }

    override suspend fun start(): Result<Unit> = runCatching {
        val cfg = configProvider() ?: throw IllegalStateException("Internet signaling not configured (local-only mode)")
        require(cfg.signalingWssUrl.startsWith("wss://")) { "Signaling URL must enforce TLS (wss://)" }
        _health.value = _health.value.copy(state = TransportConnectionState.CONNECTING)

        val request = Request.Builder()
            .url(cfg.signalingWssUrl)
            .header("Authorization", "Bearer ${cfg.sessionToken}")
            .build()

        webSocket = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    _health.value = _health.value.copy(
                        state = TransportConnectionState.CONNECTED,
                        rttMs = 60,
                        estimatedBandwidthKbps = 2_000,
                        lastDisconnectReason = "",
                    )
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    runCatching { StreamFramer.decode(bytes.toByteArray()) }
                        .onSuccess { _inbound.tryEmit(it) }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    _health.value = _health.value.copy(
                        state = TransportConnectionState.DISCONNECTED,
                        lastDisconnectReason = "wss_closing_${code}_$reason",
                    )
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    _health.value = _health.value.copy(
                        state = TransportConnectionState.DEGRADED,
                        lastDisconnectReason = t.message ?: "wss_failure",
                    )
                }
            },
        )
    }

    override suspend fun send(envelope: RavaEnvelope): Result<Unit> = runCatching {
        val ws = webSocket ?: throw IllegalStateException("Internet signaling WebSocket not connected")
        val ok = ws.send(StreamFramer.encode(envelope).toByteString())
        if (!ok) throw IllegalStateException("WebSocket send queue rejected envelope")
    }

    override suspend fun stop(reason: String) {
        webSocket?.close(1000, reason)
        webSocket = null
        _health.value = _health.value.copy(
            state = TransportConnectionState.DISCONNECTED,
            lastDisconnectReason = reason,
        )
    }
}
