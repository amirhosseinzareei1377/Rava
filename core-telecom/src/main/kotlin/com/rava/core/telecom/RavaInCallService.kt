package com.rava.core.telecom

import android.annotation.SuppressLint
import android.os.Build
import android.os.OutcomeReceiver
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.telecom.VideoProfile
import com.rava.core.protocol.proto.CallState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Authorized Android Telecom InCallService (requires user-granted ROLE_DIALER).
 * Bridges live cellular call lifecycle and audio endpoint selection (API 34+ CallEndpoint
 * and API 30-33 CallAudioState) to RavaInCallBridge.
 */
class RavaInCallService : InCallService() {

    companion object {
        @Volatile
        var activeInstance: RavaInCallService? = null
            private set

        private val _activeAudioRoute = MutableStateFlow("EARPIECE")
        val activeAudioRoute: StateFlow<String> = _activeAudioRoute.asStateFlow()

        private val _availableEndpoints = MutableStateFlow<List<String>>(emptyList())
        val availableEndpoints: StateFlow<List<String>> = _availableEndpoints.asStateFlow()
    }

    private val callsById = ConcurrentHashMap<String, Call>()
    private val idsByCall = ConcurrentHashMap<Call, String>()
    private val callbacksByCall = ConcurrentHashMap<Call, Call.Callback>()

    @Volatile
    private var lastEndpointsApi34: List<CallEndpoint> = emptyList()

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
    }

    override fun onDestroy() {
        for ((call, cb) in callbacksByCall) {
            call.unregisterCallback(cb)
        }
        callbacksByCall.clear()
        callsById.clear()
        idsByCall.clear()
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        val callId = UUID.randomUUID().toString()
        callsById[callId] = call
        idsByCall[call] = callId

        val callback = object : Call.Callback() {
            override fun onStateChanged(c: Call, state: Int) {
                notifyCallChanged(callId, c)
            }

            override fun onDetailsChanged(c: Call, details: Call.Details) {
                notifyCallChanged(callId, c)
            }
        }
        callbacksByCall[call] = callback
        call.registerCallback(callback)
        notifyCallChanged(callId, call)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        val callId = idsByCall.remove(call)
        callbacksByCall.remove(call)?.let { call.unregisterCallback(it) }
        if (callId != null) {
            callsById.remove(callId)
            notifyCallChanged(callId, call, forcedEnded = true)
        }
    }

    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            _activeAudioRoute.value = mapEndpointType(callEndpoint.endpointType)
        }
    }

    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            lastEndpointsApi34 = availableEndpoints
            _availableEndpoints.value = availableEndpoints.map { "${mapEndpointType(it.endpointType)}:${it.endpointName}" }
        }
    }

    @Deprecated("Deprecated in API 34 in favor of onCallEndpointChanged")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        super.onCallAudioStateChanged(audioState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            _activeAudioRoute.value = when (audioState.route) {
                CallAudioState.ROUTE_BLUETOOTH -> "BLUETOOTH"
                CallAudioState.ROUTE_WIRED_HEADSET -> "USB_OR_WIRED_HEADSET"
                CallAudioState.ROUTE_SPEAKER -> "SPEAKER"
                else -> "EARPIECE"
            }
        }
    }

    /**
     * Routes cellular call audio to an authorized external USB-C UAC or Bluetooth HFP bridge endpoint.
     */
    fun routeToAuthorizedBridge(preferUsb: Boolean): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val targetType = if (preferUsb) CallEndpoint.TYPE_WIRED_HEADSET else CallEndpoint.TYPE_BLUETOOTH
            val target = lastEndpointsApi34.firstOrNull { it.endpointType == targetType } ?: return false
            requestCallEndpointChange(
                target,
                mainExecutor,
                object : OutcomeReceiver<Void, CallEndpointException> {
                    override fun onResult(result: Void?) = Unit
                    override fun onError(error: CallEndpointException) = Unit
                },
            )
            true
        } else {
            @Suppress("DEPRECATION")
            setAudioRoute(if (preferUsb) CallAudioState.ROUTE_WIRED_HEADSET else CallAudioState.ROUTE_BLUETOOTH)
            true
        }
    }

    fun answer(callId: String): Boolean {
        val call = callsById[callId] ?: return false
        call.answer(VideoProfile.STATE_AUDIO_ONLY)
        return true
    }

    fun reject(callId: String, reason: String): Boolean {
        val call = callsById[callId] ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            call.reject(Call.REJECT_REASON_DECLINED)
        } else {
            @Suppress("DEPRECATION")
            call.reject(reason.isNotBlank(), reason.ifBlank { null })
        }
        return true
    }

    fun disconnect(callId: String): Boolean {
        val call = callsById[callId] ?: return false
        call.disconnect()
        return true
    }

    fun hold(callId: String): Boolean {
        val call = callsById[callId] ?: return false
        call.hold()
        return true
    }

    fun unhold(callId: String): Boolean {
        val call = callsById[callId] ?: return false
        call.unhold()
        return true
    }

    fun playDtmf(callId: String, digit: Char): Boolean {
        val call = callsById[callId] ?: return false
        call.playDtmfTone(digit)
        call.stopDtmfTone()
        return true
    }

    fun toggleMute(muted: Boolean): Boolean {
        setMuted(muted)
        return true
    }

    private fun notifyCallChanged(callId: String, call: Call, forcedEnded: Boolean = false) {
        val details = call.details
        val rawTelecomState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            details.state
        } else {
            @Suppress("DEPRECATION")
            call.state
        }
        val state = if (forcedEnded) CallState.ENDED else mapTelecomState(rawTelecomState)
        val number = details?.handle?.schemeSpecificPart.orEmpty()
        val displayName = details?.callerDisplayName.orEmpty().ifBlank { number }
        val isIncoming = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            details?.callDirection == Call.Details.DIRECTION_INCOMING
        } else {
            state == CallState.RINGING
        }
        val isWifi = details?.hasProperty(Call.Details.PROPERTY_WIFI) == true
        val isVolte = details?.hasProperty(Call.Details.PROPERTY_HIGH_DEF_AUDIO) == true
        val cause = details?.disconnectCause?.label?.toString().orEmpty()

        RavaInCallBridge.dispatchTelecomUpdate(
            callId = callId,
            state = state,
            remoteNumber = number,
            callerDisplayName = displayName,
            subscriptionId = -1,
            isMuted = false,
            isHeld = state == CallState.HELD,
            isIncoming = isIncoming,
            isVolte = isVolte,
            isWifiCalling = isWifi,
            connectedAtEpochMs = details?.connectTimeMillis ?: 0L,
            disconnectCause = cause,
            audioRoute = _activeAudioRoute.value,
        )
    }

    @SuppressLint("InlinedApi")
    private fun mapEndpointType(type: Int): String = when (type) {
        CallEndpoint.TYPE_BLUETOOTH -> "BLUETOOTH"
        CallEndpoint.TYPE_WIRED_HEADSET -> "USB_OR_WIRED_HEADSET"
        CallEndpoint.TYPE_SPEAKER -> "SPEAKER"
        CallEndpoint.TYPE_EARPIECE -> "EARPIECE"
        CallEndpoint.TYPE_STREAMING -> "STREAMING"
        else -> "UNKNOWN"
    }

    private fun mapTelecomState(telecomState: Int): CallState = when (telecomState) {
        Call.STATE_NEW, Call.STATE_SELECT_PHONE_ACCOUNT -> CallState.IDLE
        Call.STATE_DIALING, Call.STATE_PULLING_CALL -> CallState.DIALING
        Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> CallState.RINGING
        Call.STATE_CONNECTING -> CallState.CONNECTING
        Call.STATE_ACTIVE -> CallState.ACTIVE
        Call.STATE_HOLDING -> CallState.HELD
        Call.STATE_DISCONNECTING -> CallState.DISCONNECTING
        Call.STATE_DISCONNECTED -> CallState.ENDED
        else -> CallState.IDLE
    }
}

/**
 * Lightweight singleton callback bridge connecting Android's system-instantiated
 * RavaInCallService to Hilt-managed AuthoritativeCallController.
 */
object RavaInCallBridge {
    @Volatile
    var controller: AuthoritativeCallController? = null

    fun dispatchTelecomUpdate(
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
    ) {
        controller?.onTelecomCallUpdated(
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
        )
    }
}
