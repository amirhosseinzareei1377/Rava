package com.rava.core.telecom

import com.rava.core.protocol.proto.CallState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthoritativeCallControllerTest {

    private class FakeTelecomExecutor : AuthoritativeCallController.TelecomActionExecutor {
        var placedCalls = 0
        var answeredCalls = 0
        var rejectedCalls = 0
        override fun placeOutgoingCall(destinationNumber: String, subscriptionId: Int): Boolean { placedCalls++; return true }
        override fun answerCall(callId: String): Boolean { answeredCalls++; return true }
        override fun rejectCall(callId: String, reason: String): Boolean { rejectedCalls++; return true }
        override fun endCall(callId: String): Boolean = true
        override fun holdCall(callId: String): Boolean = true
        override fun resumeCall(callId: String): Boolean = true
        override fun setMuted(muted: Boolean): Boolean = true
        override fun sendDtmf(callId: String, digit: Char): Boolean = true
    }

    @Test
    fun emergencyNumbersAreAlwaysBlockedOnRemoteBridge() {
        val exec = FakeTelecomExecutor()
        val controller = AuthoritativeCallController(EmergencyNumberGuard { false }, exec)

        for (emerg in listOf("110", "115", "125", "112", "911", "۱۱۵")) {
            val res = controller.requestOutgoingCall("op-$emerg", emerg, 1, explicitUserInitiated = true)
            assertTrue(res is CallCommandResult.Rejected)
            assertEquals("ERR_EMERGENCY_CALL_BLOCKED_ON_BRIDGE", (res as CallCommandResult.Rejected).code)
        }
        assertEquals(0, exec.placedCalls)
    }

    @Test
    fun unattendedOutgoingCallsAreRejected() {
        val exec = FakeTelecomExecutor()
        val controller = AuthoritativeCallController(EmergencyNumberGuard { false }, exec)
        val res = controller.requestOutgoingCall("op-auto", "+989121234567", 1, explicitUserInitiated = false)
        assertTrue(res is CallCommandResult.Rejected)
        assertEquals(0, exec.placedCalls)
    }

    @Test
    fun duplicateCallActionsAreIdempotentAndSimultaneousAnswerReconciles() {
        val exec = FakeTelecomExecutor()
        val controller = AuthoritativeCallController(EmergencyNumberGuard { false }, exec)
        controller.onTelecomCallUpdated(
            callId = "call-1",
            state = CallState.RINGING,
            remoteNumber = "+989121234567",
            callerDisplayName = "Ali",
            subscriptionId = 1,
            isMuted = false,
            isHeld = false,
            isIncoming = true,
            isVolte = true,
            isWifiCalling = false,
            connectedAtEpochMs = 0L,
            disconnectCause = "",
            audioRoute = "EARPIECE",
        )

        assertTrue(controller.answerCall("ans-1", "call-1") is CallCommandResult.Accepted)
        assertTrue(controller.answerCall("ans-1", "call-1") is CallCommandResult.Deduplicated)
        assertEquals(1, exec.answeredCalls)

        // Android transitions to ACTIVE; simultaneous iPhone answer with new opId reconciles cleanly
        controller.onTelecomCallUpdated(
            callId = "call-1",
            state = CallState.ACTIVE,
            remoteNumber = "+989121234567",
            callerDisplayName = "Ali",
            subscriptionId = 1,
            isMuted = false,
            isHeld = false,
            isIncoming = true,
            isVolte = true,
            isWifiCalling = false,
            connectedAtEpochMs = 1000L,
            disconnectCause = "",
            audioRoute = "USB_OR_WIRED_HEADSET",
        )
        assertTrue(controller.answerCall("ans-2", "call-1") is CallCommandResult.Accepted)
        assertEquals(1, exec.answeredCalls)
    }
}
