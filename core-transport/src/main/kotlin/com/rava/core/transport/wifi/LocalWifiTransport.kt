package com.rava.core.transport.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.rava.core.protocol.StreamFramer
import com.rava.core.protocol.proto.RavaEnvelope
import com.rava.core.protocol.proto.TransportMode
import com.rava.core.transport.TransportAdapter
import com.rava.core.transport.TransportConnectionState
import com.rava.core.transport.TransportHealthMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * MODE A — LOCAL WI-FI Transport Adapter.
 * - Direct LAN / Wi-Fi Hotspot peer-to-peer communication (IPv4 & IPv6 dual-stack via ServerSocket(0)).
 * - Zero cloud/internet requirement after pairing.
 * - Advertises via Android NSD (_rava-link._tcp.) for iOS Bonjour discovery.
 * - Observes ConnectivityManager network changes for rapid handover/recovery.
 */
class LocalWifiTransport(
    private val context: Context,
    private val serviceInstanceName: String = "RAVA-Gateway",
) : TransportAdapter {
    companion object {
        const val NSD_SERVICE_TYPE = "_rava-link._tcp."
    }

    override val mode = TransportMode.LOCAL_WIFI

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _health = MutableStateFlow(
        TransportHealthMetrics(
            mode = TransportMode.LOCAL_WIFI,
            batteryCostScore = 10,
            supportsRealtimeVoice = true,
        ),
    )
    override val health: StateFlow<TransportHealthMetrics> = _health.asStateFlow()

    private val _inbound = MutableSharedFlow<RavaEnvelope>(extraBufferCapacity = 64)
    override val inboundEnvelopes: SharedFlow<RavaEnvelope> = _inbound.asSharedFlow()

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var activeClient: Socket? = null
    @Volatile private var activeOutput: DataOutputStream? = null
    private var acceptJob: Job? = null
    private var nsdListener: NsdManager.RegistrationListener? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    val boundPort: Int get() = serverSocket?.localPort ?: -1

    override suspend fun start(): Result<Unit> = runCatching {
        stop("restart")
        val ss = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(0)) // Dual-stack wildcard (IPv4 + IPv6)
        }
        serverSocket = ss
        registerNsdService(ss.localPort)
        registerNetworkObserver()

        _health.value = _health.value.copy(state = TransportConnectionState.DISCOVERING)
        acceptJob = scope.launch {
            while (isActive && !ss.isClosed) {
                try {
                    val client = ss.accept().apply {
                        tcpNoDelay = true
                        keepAlive = true
                    }
                    handlePeerSocket(client)
                } catch (_: Exception) {
                    if (!ss.isClosed) {
                        _health.value = _health.value.copy(
                            state = TransportConnectionState.DISCOVERING,
                            lastDisconnectReason = "local_socket_closed",
                        )
                    }
                }
            }
        }
    }

    private fun handlePeerSocket(socket: Socket) {
        activeClient?.runCatching { close() }
        activeClient = socket
        activeOutput = DataOutputStream(socket.getOutputStream())
        val input = DataInputStream(socket.getInputStream())
        _health.value = _health.value.copy(
            state = TransportConnectionState.CONNECTED,
            rttMs = 6,
            estimatedBandwidthKbps = 10_000,
            lastDisconnectReason = "",
        )
        try {
            while (!socket.isClosed) {
                val env = StreamFramer.readFrom(input)
                _inbound.tryEmit(env)
            }
        } catch (ex: Exception) {
            _health.value = _health.value.copy(
                state = TransportConnectionState.DISCOVERING,
                lastDisconnectReason = ex.message ?: "peer_disconnected",
            )
        }
    }

    override suspend fun send(envelope: RavaEnvelope): Result<Unit> = runCatching {
        val out = activeOutput ?: throw IllegalStateException("No local Wi-Fi peer connected")
        synchronized(out) {
            StreamFramer.writeTo(out, envelope)
        }
    }

    override suspend fun stop(reason: String) {
        acceptJob?.cancel()
        acceptJob = null
        unregisterNsdService()
        unregisterNetworkObserver()
        activeClient?.runCatching { close() }
        activeClient = null
        activeOutput = null
        serverSocket?.runCatching { close() }
        serverSocket = null
        _health.value = _health.value.copy(
            state = TransportConnectionState.DISCONNECTED,
            lastDisconnectReason = reason,
        )
    }

    private fun registerNsdService(port: Int) {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return
        val info = NsdServiceInfo().apply {
            serviceName = serviceInstanceName
            serviceType = NSD_SERVICE_TYPE
            setPort(port)
            setAttribute("proto", "rava-link-v1")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        nsdListener = listener
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun unregisterNsdService() {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return
        nsdListener?.let { runCatching { nsd.unregisterService(it) } }
        nsdListener = null
    }

    private fun registerNetworkObserver() {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                _health.value = _health.value.copy(
                    state = TransportConnectionState.DEGRADED,
                    lastDisconnectReason = "wifi_network_lost",
                )
            }
        }
        networkCallback = cb
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    private fun unregisterNetworkObserver() {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        networkCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        networkCallback = null
    }
}
