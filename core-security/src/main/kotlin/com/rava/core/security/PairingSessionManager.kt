package com.rava.core.security

import java.net.URLEncoder
import java.util.Base64
import java.util.UUID

/**
 * Coordinates short-lived, mutually authenticated QR/SAS pairing sessions.
 * Completely independent of Android Developer Options / Wireless ADB debugging.
 */
class PairingSessionManager(
    private val pairingTtlMs: Long = 120_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    data class ActivePairingSession(
        val pairingTokenId: String,
        val ephemeralKeyPair: SessionCryptoEngine.EphemeralKeyPair,
        val nonce: ByteArray,
        val createdAtMs: Long,
        val expiresAtMs: Long,
        val qrPayloadUri: String,
    ) {
        fun isExpired(nowMs: Long): Boolean = nowMs > expiresAtMs
    }

    private var currentSession: ActivePairingSession? = null

    @Synchronized
    fun createPairingSession(
        gatewayDeviceId: String,
        gatewayDeviceName: String,
        localHintHost: String? = null,
        localHintPort: Int? = null,
    ): ActivePairingSession {
        val now = clockMs()
        val expiresAt = now + pairingTtlMs
        val tokenId = UUID.randomUUID().toString()
        val keyPair = SessionCryptoEngine.generateEphemeralX25519()
        val nonce = SessionCryptoEngine.randomBytes(16)

        val pubB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(keyPair.publicKey)
        val nonceB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(nonce)
        val encodedName = URLEncoder.encode(gatewayDeviceName, "UTF-8")

        val uriBuilder = StringBuilder("rava://pair/v1")
            .append("?token=").append(tokenId)
            .append("&dev=").append(gatewayDeviceId)
            .append("&name=").append(encodedName)
            .append("&pk=").append(pubB64)
            .append("&nonce=").append(nonceB64)
            .append("&exp=").append(expiresAt)

        if (!localHintHost.isNullOrBlank() && localHintPort != null) {
            uriBuilder.append("&host=").append(URLEncoder.encode(localHintHost, "UTF-8"))
            uriBuilder.append("&port=").append(localHintPort)
        }

        val session = ActivePairingSession(
            pairingTokenId = tokenId,
            ephemeralKeyPair = keyPair,
            nonce = nonce,
            createdAtMs = now,
            expiresAtMs = expiresAt,
            qrPayloadUri = uriBuilder.toString(),
        )
        currentSession = session
        return session
    }

    @Synchronized
    fun verifyPeerPairingRequest(
        pairingTokenId: String,
        peerEphemeralPublicKey: ByteArray,
    ): Result<SessionCryptoEngine.DerivedSessionKeys> {
        val session = currentSession
            ?: return Result.failure(IllegalStateException("No active pairing session"))
        val now = clockMs()
        if (session.isExpired(now)) {
            currentSession = null
            return Result.failure(IllegalStateException("Pairing session expired"))
        }
        if (session.pairingTokenId != pairingTokenId) {
            return Result.failure(SecurityException("Pairing token mismatch"))
        }
        val transcript = SessionCryptoEngine.computeTranscriptHash(
            session.pairingTokenId.toByteArray(Charsets.UTF_8),
            session.nonce,
            session.ephemeralKeyPair.publicKey,
            peerEphemeralPublicKey,
        )
        val keys = SessionCryptoEngine.deriveSessionKeys(
            localPrivateKey = session.ephemeralKeyPair.privateKey,
            remotePublicKey = peerEphemeralPublicKey,
            transcriptHash = transcript,
        )
        return Result.success(keys)
    }

    @Synchronized
    fun clearPairingSession() {
        currentSession?.ephemeralKeyPair?.privateKey?.fill(0)
        currentSession = null
    }
}
