package com.rava.core.messaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagingAndNormalizerTest {

    @Test
    fun iranianPhoneNormalizerHandlesLocalInternationalAndPersianDigits() {
        assertEquals("+989121234567", IranianPhoneNormalizer.toE164("09121234567"))
        assertEquals("+989121234567", IranianPhoneNormalizer.toE164("+98 912 123 4567"))
        assertEquals("+989121234567", IranianPhoneNormalizer.toE164("00989121234567"))
        assertEquals("+989121234567", IranianPhoneNormalizer.toE164("۰۹۱۲۱۲۳۴۵۶۷"))
        assertEquals("+982188776655", IranianPhoneNormalizer.toE164("021-88776655"))
        assertEquals("09121234567", IranianPhoneNormalizer.toLocalIranianFormat("+989121234567"))
        assertTrue(IranianPhoneNormalizer.areEquivalent("۰۹۱۲-۱۲۳-۴۵۶۷", "+989121234567"))
    }

    @Test
    fun sensitiveOtpFilterDetectsPersianAndEnglishCodesAndEnforcesOptIn() {
        val persianOtp = SensitiveOtpFilter.assess("بانک ملی: رمز پویا شما 482910 می باشد")
        assertTrue(persianOtp.isSensitiveOtp)
        assertFalse(persianOtp.lockScreenPreview.contains("482910"))
        assertFalse(SensitiveOtpFilter.canForwardToPairedDevice(persianOtp, userOptedInToSensitiveMessages = false))
        assertTrue(SensitiveOtpFilter.canForwardToPairedDevice(persianOtp, userOptedInToSensitiveMessages = true))

        val normalSms = SensitiveOtpFilter.assess("سلام، ساعت ۵ می بینمت")
        assertFalse(normalSms.isSensitiveOtp)
        assertTrue(SensitiveOtpFilter.canForwardToPairedDevice(normalSms, userOptedInToSensitiveMessages = false))
    }
}
