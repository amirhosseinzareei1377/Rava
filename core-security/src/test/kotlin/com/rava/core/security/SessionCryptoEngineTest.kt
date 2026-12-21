package com.rava.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.AEADBadTagException

class SessionCryptoEngineTest {

    @Test
    fun x25519HandshakeDerivesIdenticalKeysAndSasOnBothDevices() {
        val androidKp = SessionCryptoEngine.generateEphemeralX25519()
        val iosKp = SessionCryptoEngine.generateEphemeralX25519()
        val transcript = SessionCryptoEngine.computeTranscriptHash(
            "pair-token-1".toByteArray(),
            androidKp.publicKey,
            iosKp.publicKey,
        )

        val androidKeys = SessionCryptoEngine.deriveSessionKeys(androidKp.privateKey, iosKp.publicKey, transcript)
        val iosKeys = SessionCryptoEngine.deriveSessionKeys(iosKp.privateKey, androidKp.publicKey, transcript)

        assertEquals(6, androidKeys.sasCode6Digit.length)
        assertEquals(androidKeys.sasCode6Digit, iosKeys.sasCode6Digit)
        assertArrayEquals(androidKeys.androidToIosKey, iosKeys.androidToIosKey)
        assertArrayEquals(androidKeys.iosToAndroidKey, iosKeys.iosToAndroidKey)

        val plaintext = "RAVA Link v1 encrypted control frame".toByteArray()
        val ciphertext = SessionCryptoEngine.encryptFrame(androidKeys.androidToIosKey, "sess-1", 42L, plaintext)
        val decrypted = SessionCryptoEngine.decryptFrame(iosKeys.androidToIosKey, "sess-1", 42L, ciphertext)
        assertArrayEquals(plaintext, decrypted)
    }

    @Test(expected = AEADBadTagException::class)
    fun aeadRejectsSequenceMismatch() {
        val kp1 = SessionCryptoEngine.generateEphemeralX25519()
        val kp2 = SessionCryptoEngine.generateEphemeralX25519()
        val keys = SessionCryptoEngine.deriveSessionKeys(kp1.privateKey, kp2.publicKey, byteArrayOf(1, 2, 3))
        val ciphertext = SessionCryptoEngine.encryptFrame(keys.androidToIosKey, "sess-1", 10L, "secret".toByteArray())
        SessionCryptoEngine.decryptFrame(keys.androidToIosKey, "sess-1", 11L, ciphertext)
    }

    @Test
    fun pairingSessionExpiresAfterTtl() {
        var now = 1_000_000L
        val mgr = PairingSessionManager(pairingTtlMs = 120_000L, clockMs = { now })
        val session = mgr.createPairingSession("dev-1", "Galaxy S24")
        assertTrue(session.qrPayloadUri.startsWith("rava://pair/v1?"))
        now += 121_000L
        val peer = SessionCryptoEngine.generateEphemeralX25519()
        val res = mgr.verifyPeerPairingRequest(session.pairingTokenId, peer.publicKey)
        assertTrue(res.isFailure)
    }
}
