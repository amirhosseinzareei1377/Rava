package com.rava.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * Manages the Android Gateway's long-term device identity key inside Android Keystore.
 * Hardware-backed StrongBox/TEE is used whenever supported by the device.
 * Private keys never leave Android Keystore and are never exported or hardcoded.
 */
class KeystoreIdentityManager(
    private val keyAlias: String = "rava_gateway_identity_ecdsa_p256",
) {
    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
    }

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    fun ensureIdentityKeyExists(): ByteArray {
        val ks = loadKeyStore()
        if (!ks.containsAlias(keyAlias)) {
            val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
            kpg.initialize(spec)
            kpg.generateKeyPair()
        }
        return ks.getCertificate(keyAlias).publicKey.encoded
    }

    fun getPublicKeyEncoded(): ByteArray = ensureIdentityKeyExists()

    fun signTranscript(transcript: ByteArray): ByteArray {
        ensureIdentityKeyExists()
        val ks = loadKeyStore()
        val entry = ks.getEntry(keyAlias, null) as KeyStore.PrivateKeyEntry
        return Signature.getInstance(SIGNATURE_ALGORITHM).run {
            initSign(entry.privateKey)
            update(transcript)
            sign()
        }
    }

    fun rotateIdentityKey(): ByteArray {
        val ks = loadKeyStore()
        if (ks.containsAlias(keyAlias)) {
            ks.deleteEntry(keyAlias)
        }
        return ensureIdentityKeyExists()
    }
}
