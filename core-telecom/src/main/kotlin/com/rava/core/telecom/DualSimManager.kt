package com.rava.core.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * Queries active dual-SIM subscriptions, PhoneAccountHandles, VoLTE/VoWiFi status,
 * signal strength, and originates explicit user-requested calls via TelecomManager.
 */
class DualSimManager(
    private val context: Context,
) {
    @SuppressLint("MissingPermission")
    fun listActiveSims(): List<SimSlotSnapshot> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val subMgr = context.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        val tm = context.getSystemService(TelephonyManager::class.java)
        val defaultVoice = SubscriptionManager.getDefaultVoiceSubscriptionId()
        val defaultSms = SubscriptionManager.getDefaultSmsSubscriptionId()

        val subs = subMgr.activeSubscriptionInfoList.orEmpty()
        return subs.map { info ->
            val subTm = tm?.createForSubscriptionId(info.subscriptionId)
            val signal = subTm?.signalStrength
            val level = signal?.level ?: 0
            val dbm = signal?.cellSignalStrengths?.firstOrNull()?.dbm ?: -120
            val rawNum = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { subMgr.getPhoneNumber(info.subscriptionId) }.getOrDefault("")
            } else {
                @Suppress("DEPRECATION")
                info.number.orEmpty()
            }

            SimSlotSnapshot(
                subscriptionId = info.subscriptionId,
                slotIndex = info.simSlotIndex,
                carrierName = info.carrierName?.toString().orEmpty(),
                displayName = info.displayName?.toString().orEmpty().ifBlank { "SIM ${info.simSlotIndex + 1}" },
                countryIso = info.countryIso.orEmpty(),
                phoneNumberMasked = maskPhoneNumber(rawNum),
                isDefaultVoice = info.subscriptionId == defaultVoice,
                isDefaultSms = info.subscriptionId == defaultSms,
                isVolteEnabled = false, // Updated dynamically from active Call.Details / CarrierConfig
                isWifiCallingEnabled = false,
                signalStrengthDbm = dbm,
                signalLevel = level,
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun placeCallWithSim(destinationNumber: String, subscriptionId: Int): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        val telecom = context.getSystemService(TelecomManager::class.java) ?: return false
        val extras = Bundle()
        resolvePhoneAccountHandle(telecom, subscriptionId)?.let { handle ->
            extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
        }
        return try {
            telecom.placeCall(Uri.fromParts("tel", destinationNumber, null), extras)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun resolvePhoneAccountHandle(telecom: TelecomManager, subscriptionId: Int): PhoneAccountHandle? {
        if (subscriptionId < 0) return null
        val handles = runCatching { telecom.callCapablePhoneAccounts }.getOrDefault(emptyList())
        return handles.firstOrNull { it.id.contains(subscriptionId.toString()) } ?: handles.firstOrNull()
    }

    private fun maskPhoneNumber(raw: String): String {
        val clean = raw.trim()
        if (clean.length < 6) return clean
        return "${clean.take(4)}****${clean.takeLast(3)}"
    }
}
