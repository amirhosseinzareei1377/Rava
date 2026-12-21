package com.rava.core.security

import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM / Android cryptographic engine for RAVA Link v1:
 * - Ephemeral X25519 key agreement
 * - HKDF-SHA256 directional session key derivation + 6-digit SAS code
 * - AES-256-GCM AEAD transport framing bound to session_id and sequence_number
 */
object SessionCryptoEngine {

    private const val AES_GCM_TAG_BITS = 128
    private const val NONCE_BYTES = 12
    private const val KEY_BYTES = 32
    private val secureRandom = SecureRandom()

    data class EphemeralKeyPair(
        val privateKey: ByteArray,
        val publicKey: ByteArray,
    )

    data class DerivedSessionKeys(
        val androidToIosKey: ByteArray,
        val iosToAndroidKey: ByteArray,
        val confirmationMacKey: ByteArray,
        val sasCode6Digit: String,
    )

    fun generateEphemeralX25519(): EphemeralKeyPair {
        val priv = X25519.generatePrivateKey()
        val pub = X25519.publicFromPrivate(priv)
        return EphemeralKeyPair(priv, pub)
    }

    fun randomBytes(length: Int): ByteArray = ByteArray(length).also { secureRandom.nextBytes(it) }

    fun deriveSessionKeys(
        localPrivateKey: ByteArray,
        remotePublicKey: ByteArray,
        transcriptHash: ByteArray,
    ): DerivedSessionKeys {
        val sharedSecret = X25519.computeSharedSecret(localPrivateKey, remotePublicKey)
        val okm = Hkdf.computeHkdf(
            "HMACSHA256",
            sharedSecret,
            transcriptHash,
            "RAVA-LINK-V1-SESSION-KEYS".toByteArray(Charsets.UTF_8),
            KEY_BYTES * 3 + 4,
        )
        val a2i = okm.copyOfRange(0, KEY_BYTES)
        val i2a = okm.copyOfRange(KEY_BYTES, KEY_BYTES * 2)
        val macKey = okm.copyOfRange(KEY_BYTES * 2, KEY_BYTES * 3)
        val sasInt = ByteBuffer.wrap(okm, KEY_BYTES * 3, 4).order(ByteOrder.BIG_ENDIAN).int and 0x7FFFFFFF
        val sasCode = String.format("%06d", sasInt % 1_000_000)

        sharedSecret.fill(0)
        return DerivedSessionKeys(
            androidToIosKey = a2i,
            iosToAndroidKey = i2a,
            confirmationMacKey = macKey,
            sasCode6Digit = sasCode,
        )
    }

    fun computeTranscriptHash(vararg parts: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        for (part in parts) {
            digest.update(part)
        }
        return digest.digest()
    }

    fun computeConfirmationMac(macKey: ByteArray, transcriptHash: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(macKey, "HmacSHA256"))
        return mac.doFinal(transcriptHash)
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    fun encryptFrame(
        key: ByteArray,
        sessionId: String,
        sequenceNumber: Long,
        plaintext: ByteArray,
    ): ByteArray {
        val nonce = buildDeterministicNonce(sequenceNumber)
        val aad = "$sessionId:$sequenceNumber".toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(AES_GCM_TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(plaintext)
    }

    fun decryptFrame(
        key: ByteArray,
        sessionId: String,
        sequenceNumber: Long,
        ciphertext: ByteArray,
    ): ByteArray {
        val nonce = buildDeterministicNonce(sequenceNumber)
        val aad = "$sessionId:$sequenceNumber".toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(AES_GCM_TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(ciphertext)
    }

    private fun buildDeterministicNonce(sequenceNumber: Long): ByteArray =
        ByteBuffer.allocate(NONCE_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(0x52415641) // "RAVA" domain separator
            .putLong(sequenceNumber)
            .array()
}
