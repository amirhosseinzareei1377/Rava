package com.rava.core.telecom

import android.content.Context
import android.telephony.TelephonyManager

/**
 * Ensures emergency numbers NEVER route through RAVA Link bridge and are always directed
 * to the native Android emergency calling mechanism.
 */
class EmergencyNumberGuard(
    private val platformChecker: (String) -> Boolean,
) {
    companion object {
        // Explicit fallback list including Iranian (110 Police, 115 EMS, 125 Fire, 112 Red Crescent) & global emergency numbers.
        private val FALLBACK_EMERGENCY_NUMBERS = setOf(
            "110", "112", "115", "125", "911", "999", "000", "118", "123",
        )

        fun forAndroidContext(context: Context): EmergencyNumberGuard {
            val tm = context.getSystemService(TelephonyManager::class.java)
            return EmergencyNumberGuard { raw ->
                try {
                    tm?.isEmergencyNumber(raw) == true
                } catch (_: SecurityException) {
                    false
                } catch (_: Exception) {
                    false
                }
            }
        }
    }

    fun isEmergencyNumber(rawNumber: String): Boolean {
        val cleaned = normalizeDigitsOnly(rawNumber)
        if (cleaned.isEmpty()) return false
        if (cleaned in FALLBACK_EMERGENCY_NUMBERS) return true
        return platformChecker(rawNumber) || platformChecker(cleaned)
    }

    private fun normalizeDigitsOnly(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                in '0'..'9' -> sb.append(ch)
                in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - '\u06F0'.code)).toChar())
                in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - '\u0660'.code)).toChar())
            }
        }
        return sb.toString()
    }
}
