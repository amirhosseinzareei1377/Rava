package com.rava.android.receiver

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.rava.android.service.RavaGatewayService
import com.rava.core.data.db.RavaDatabase
import com.rava.core.data.db.SmsMessageEntity
import com.rava.core.data.prefs.RavaPreferencesStore
import com.rava.core.messaging.IranianPhoneNormalizer
import com.rava.core.messaging.SensitiveOtpFilter
import com.rava.core.messaging.SmsGatewayManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * Recovers the foreground gateway service after device reboot where permitted by Android/OEM policy.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            runCatching { RavaGatewayService.start(context) }
        }
    }
}

/**
 * Captures incoming SMS messages, enforces OTP privacy & lock-screen preview hiding,
 * and persists locally for authorized iPhone synchronization.
 */
@AndroidEntryPoint
class SmsReceivedReceiver : BroadcastReceiver() {

    @Inject lateinit var database: RavaDatabase
    @Inject lateinit var prefsStore: RavaPreferencesStore

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val sender = messages.first().originatingAddress.orEmpty()
        val fullBody = messages.joinToString(separator = "") { it.messageBody.orEmpty() }
        val normalized = IranianPhoneNormalizer.toE164(sender)
        val subId = intent.getIntExtra("subscription", -1)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = prefsStore.settingsFlow.first()
                val assessment = SensitiveOtpFilter.assess(fullBody, hideOnLockScreen = settings.hideOtpOnLockScreen)
                val entity = SmsMessageEntity(
                    messageId = UUID.randomUUID().toString(),
                    threadId = normalized.ifBlank { sender },
                    address = sender,
                    normalizedAddress = normalized,
                    body = fullBody,
                    direction = "INCOMING",
                    subscriptionId = subId,
                    deliveryStatus = if (SensitiveOtpFilter.canForwardToPairedDevice(assessment, settings.allowSensitiveOtpForwarding)) {
                        "RECEIVED_READY"
                    } else {
                        "OTP_HELD_LOCALLY_NO_CONSENT"
                    },
                    isSensitiveOtp = assessment.isSensitiveOtp,
                    isRead = false,
                    timestampMs = System.currentTimeMillis(),
                )
                database.smsMessageDao().upsert(entity)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * Tracks per-part Sent and Delivered receipts for outgoing Dual-SIM SMS messages.
 */
@AndroidEntryPoint
class SmsStatusReceiver : BroadcastReceiver() {

    @Inject lateinit var database: RavaDatabase

    override fun onReceive(context: Context, intent: Intent) {
        val messageId = intent.getStringExtra(SmsGatewayManager.EXTRA_LOCAL_MESSAGE_ID) ?: return
        val newStatus = when (intent.action) {
            SmsGatewayManager.ACTION_SMS_SENT ->
                if (resultCode == Activity.RESULT_OK) "SENT" else "FAILED_$resultCode"
            SmsGatewayManager.ACTION_SMS_DELIVERED ->
                if (resultCode == Activity.RESULT_OK) "DELIVERED" else "DELIVERY_FAILED"
            else -> return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                database.smsMessageDao().updateDeliveryStatus(messageId, newStatus)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
