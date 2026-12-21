package com.rava.core.compatibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WirelessDebuggingSnapshotTest {

    @Test
    fun wirelessDebuggingNeverClaimsCellularAudioAuthorization() {
        val snap = WirelessDebuggingSnapshot(
            state = WirelessDebuggingState.WIRELESS_DEBUGGING_ADVERTISING,
            developerOptionsEnabled = true,
            usbDebuggingEnabled = true,
            wirelessDebuggingEnabled = true,
            pairingServiceAdvertised = true,
            connectServiceAdvertised = true,
        )
        assertTrue(snap.authorizationSeparateFromRavaPairing)
        assertFalse(snap.grantsCellularAudioAccess)
    }
}
