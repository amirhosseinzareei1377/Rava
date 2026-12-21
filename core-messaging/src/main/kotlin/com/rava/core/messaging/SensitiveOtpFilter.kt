package com.rava.core.messaging

/**
 * Privacy-preserving classifier for sensitive OTP / banking / verification SMS messages.
 *
 * Security & privacy invariants:
 * - Never extracts or transmits authentication codes to third-party services or analytics.
 * - Requires explicit separate opt-in consent before forwarding sensitive messages to the paired iPhone.
 * - Hides sensitive verification content from lock-screen previews by default.
 */
object SensitiveOtpFilter {

    private val SENSITIVE_KEYWORDS = listOf(
        "کد تایید",
        "کد تأیید",
        "کد ورود",
        "رمز یکبار مصرف",
        "رمز یک‌بار مصرف",
        "رمز پویا",
        "رمز دوم",
        "otp",
        "verification code",
        "security code",
        "one-time password",
        "passcode",
        "2fa",
    )

    private val CODE_DIGIT_PATTERN = Regex("""\b\d{4,8}\b""")

    data class SensitivityAssessment(
        val isSensitiveOtp: Boolean,
        val lockScreenPreview: String,
    )

    fun assess(body: String, hideOnLockScreen: Boolean = true): SensitivityAssessment {
        val normalized = IranianPhoneNormalizer.toAsciiDigits(body)
        val lower = normalized.lowercase()
        val hasKeyword = SENSITIVE_KEYWORDS.any { lower.contains(it) }
        val hasNumericToken = CODE_DIGIT_PATTERN.containsMatchIn(normalized)
        val isOtp = hasKeyword && hasNumericToken

        val preview = if (isOtp && hideOnLockScreen) {
            "پیام حاوی کد امنیتی (مخفی در صفحه قفل)"
        } else {
            body.take(80)
        }
        return SensitivityAssessment(isSensitiveOtp = isOtp, lockScreenPreview = preview)
    }

    fun canForwardToPairedDevice(
        assessment: SensitivityAssessment,
        userOptedInToSensitiveMessages: Boolean,
    ): Boolean = !assessment.isSensitiveOtp || userOptedInToSensitiveMessages
}
