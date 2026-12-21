package com.rava.core.messaging

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat

/**
 * Authorized Dual-SIM SMS Gateway supporting Persian/Arabic Unicode multipart segmentation
 * and per-part Sent / Delivery status tracking.
 */
class SmsGatewayManager(
    private val context: Context,
) {
    companion object {
        const val ACTION_SMS_SENT = "com.rava.android.SMS_SENT"
        const val ACTION_SMS_DELIVERED = "com.rava.android.SMS_DELIVERED"
        const val EXTRA_LOCAL_MESSAGE_ID = "extra_local_message_id"
        const val EXTRA_PART_INDEX = "extra_part_index"
        const val EXTRA_PART_COUNT = "extra_part_count"
    }

    data class SmsDispatchReceipt(
        val localMessageId: String,
        val partCount: Int,
        val subscriptionId: Int,
    )

    fun sendSms(
        localMessageId: String,
        recipientNumber: String,
        body: String,
        subscriptionId: Int,
    ): Result<SmsDispatchReceipt> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return Result.failure(SecurityException("SEND_SMS permission not granted"))
        }
        if (recipientNumber.isBlank() || body.isBlank()) {
            return Result.failure(IllegalArgumentException("Recipient and body must be non-blank"))
        }

        val smsManager = resolveSmsManager(subscriptionId)
            ?: return Result.failure(IllegalStateException("SmsManager unavailable for subscription $subscriptionId"))

        // divideMessage handles GSM-7 (160/153) AND Persian/Arabic UCS-2 UTF-16 (70/67) automatically.
        val parts = smsManager.divideMessage(body)
        val partCount = parts.size
        val sentIntents = ArrayList<PendingIntent>(partCount)
        val deliveryIntents = ArrayList<PendingIntent>(partCount)

        for (index in 0 until partCount) {
            val reqCodeBase = (localMessageId.hashCode() and 0x0FFFFFFF) + index * 2
            val sentIntent = Intent(ACTION_SMS_SENT).apply {
                setPackage(context.packageName)
                putExtra(EXTRA_LOCAL_MESSAGE_ID, localMessageId)
                putExtra(EXTRA_PART_INDEX, index)
                putExtra(EXTRA_PART_COUNT, partCount)
            }
            val delivIntent = Intent(ACTION_SMS_DELIVERED).apply {
                setPackage(context.packageName)
                putExtra(EXTRA_LOCAL_MESSAGE_ID, localMessageId)
                putExtra(EXTRA_PART_INDEX, index)
                putExtra(EXTRA_PART_COUNT, partCount)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            sentIntents.add(PendingIntent.getBroadcast(context, reqCodeBase, sentIntent, flags))
            deliveryIntents.add(PendingIntent.getBroadcast(context, reqCodeBase + 1, delivIntent, flags))
        }

        return runCatching {
            if (partCount == 1) {
                smsManager.sendTextMessage(recipientNumber, null, parts[0], sentIntents[0], deliveryIntents[0])
            } else {
                smsManager.sendMultipartTextMessage(recipientNumber, null, parts, sentIntents, deliveryIntents)
            }
            SmsDispatchReceipt(localMessageId, partCount, subscriptionId)
        }
    }

    private fun resolveSmsManager(subscriptionId: Int): SmsManager? {
        val base = context.getSystemService(SmsManager::class.java) ?: return null
        return if (subscriptionId >= 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            base.createForSubscriptionId(subscriptionId)
        } else if (subscriptionId >= 0) {
            @Suppress("DEPRECATION")
            SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
        } else {
            base
        }
    }
}
