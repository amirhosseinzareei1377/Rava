package com.rava.core.messaging

/**
 * Normalizes Iranian mobile & landline numbers across Persian/Arabic numerals,
 * international (+98 / 0098) format, and local (09 / 0xx) format for contact
 * matching and duplicate resolution.
 */
object IranianPhoneNormalizer {

    fun toAsciiDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - '\u06F0'.code)).toChar())
                in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - '\u0660'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Converts Iranian phone numbers into canonical E.164 format (+989121234567).
     * Non-Iranian international numbers retain their cleaned '+' prefix.
     */
    fun toE164(raw: String): String {
        val ascii = toAsciiDigits(raw).trim()
        val hasPlus = ascii.startsWith("+")
        val digits = ascii.filter { it.isDigit() }
        if (digits.isEmpty()) return ""

        return when {
            // 0098912... -> +98912...
            digits.startsWith("0098") && digits.length >= 13 -> "+98${digits.substring(4)}"
            // +980912... (common user typo) -> +98912...
            digits.startsWith("9809") && digits.length == 13 -> "+98${digits.substring(3)}"
            // 98912... -> +98912...
            digits.startsWith("989") && digits.length == 12 -> "+$digits"
            // 9821... (landline) -> +9821...
            digits.startsWith("98") && digits.length in 10..12 -> "+$digits"
            // 0912... (local Iranian mobile) -> +98912...
            digits.startsWith("09") && digits.length == 11 -> "+98${digits.substring(1)}"
            // 912... (10-digit mobile without leading 0) -> +98912...
            digits.startsWith("9") && digits.length == 10 -> "+98$digits"
            // 021... (local Iranian landline with area code) -> +9821...
            digits.startsWith("0") && !digits.startsWith("00") && digits.length in 10..11 -> "+98${digits.substring(1)}"
            // Other international numbers
            digits.startsWith("00") && digits.length > 6 -> "+${digits.substring(2)}"
            hasPlus -> "+$digits"
            else -> digits
        }
    }

    /**
     * Converts Iranian E.164 numbers (+98912...) to local 09 format (0912...) for Persian UI display.
     */
    fun toLocalIranianFormat(raw: String): String {
        val e164 = toE164(raw)
        return if (e164.startsWith("+98") && e164.length >= 12) {
            "0${e164.substring(3)}"
        } else {
            e164
        }
    }

    fun areEquivalent(a: String, b: String): Boolean {
        val na = toE164(a)
        val nb = toE164(b)
        return na.isNotEmpty() && na == nb
    }
}
