package com.rava.core.compatibility

import com.google.crypto.tink.subtle.Ed25519Verify
import java.security.GeneralSecurityException
import java.util.Base64

/**
 * Verifies Ed25519-signed declarative JSON compatibility updates.
 * Strictly data-only: RAVA NEVER downloads or executes remote code.
 */
class SignedConfigVerifier(
    private val trustedEd25519PublicKey: ByteArray,
) {
    fun verify(envelope: SignedCompatibilityConfigEnvelope): Boolean {
        if (trustedEd25519PublicKey.size != 32) return false
        return try {
            val signatureBytes = Base64.getDecoder().decode(envelope.ed25519SignatureBase64)
            val signedMessage = "${envelope.configVersion}|${envelope.publishedAtUtc}|${envelope.payloadJson}"
                .toByteArray(Charsets.UTF_8)
            Ed25519Verify(trustedEd25519PublicKey).verify(signatureBytes, signedMessage)
            true
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: GeneralSecurityException) {
            false
        }
    }
}
