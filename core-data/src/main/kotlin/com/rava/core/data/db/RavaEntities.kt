package com.rava.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "paired_devices")
data class PairedDeviceEntity(
    @PrimaryKey @ColumnInfo(name = "device_id") val deviceId: String,
    @ColumnInfo(name = "device_name") val deviceName: String,
    @ColumnInfo(name = "device_model") val deviceModel: String,
    @ColumnInfo(name = "public_key_base64") val publicKeyBase64: String,
    @ColumnInfo(name = "paired_at_ms") val pairedAtMs: Long,
    @ColumnInfo(name = "last_seen_ms") val lastSeenMs: Long,
    @ColumnInfo(name = "revoked") val revoked: Boolean = false,
    @ColumnInfo(name = "otp_consent_granted", defaultValue = "0") val otpConsentGranted: Boolean = false,
    @ColumnInfo(name = "last_key_rotation_ms", defaultValue = "0") val lastKeyRotationMs: Long = 0L,
)

@Entity(
    tableName = "call_records",
    indices = [Index(value = ["started_at_ms"])],
)
data class CallRecordEntity(
    @PrimaryKey @ColumnInfo(name = "call_id") val callId: String,
    @ColumnInfo(name = "remote_number") val remoteNumber: String,
    @ColumnInfo(name = "normalized_number") val normalizedNumber: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "direction") val direction: String, // INCOMING, OUTGOING, MISSED
    @ColumnInfo(name = "subscription_id") val subscriptionId: Int,
    @ColumnInfo(name = "started_at_ms") val startedAtMs: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "disconnect_cause") val disconnectCause: String,
    @ColumnInfo(name = "volte_active", defaultValue = "0") val volteActive: Boolean = false,
)

@Entity(
    tableName = "sms_messages",
    indices = [Index(value = ["thread_id", "timestamp_ms"]), Index(value = ["normalized_address"])],
)
data class SmsMessageEntity(
    @PrimaryKey @ColumnInfo(name = "message_id") val messageId: String,
    @ColumnInfo(name = "thread_id") val threadId: String,
    @ColumnInfo(name = "address") val address: String,
    @ColumnInfo(name = "normalized_address") val normalizedAddress: String,
    @ColumnInfo(name = "body") val body: String,
    @ColumnInfo(name = "direction") val direction: String, // INCOMING, OUTGOING
    @ColumnInfo(name = "subscription_id") val subscriptionId: Int,
    @ColumnInfo(name = "delivery_status") val deliveryStatus: String,
    @ColumnInfo(name = "is_sensitive_otp") val isSensitiveOtp: Boolean,
    @ColumnInfo(name = "is_read") val isRead: Boolean,
    @ColumnInfo(name = "timestamp_ms") val timestampMs: Long,
)

@Entity(tableName = "compatibility_configs")
data class CompatibilityConfigEntity(
    @PrimaryKey @ColumnInfo(name = "config_version") val configVersion: String,
    @ColumnInfo(name = "published_at_utc") val publishedAtUtc: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "signature_verified") val signatureVerified: Boolean,
    @ColumnInfo(name = "applied_at_ms") val appliedAtMs: Long,
)

/**
 * Privacy-preserving diagnostics log. MUST NEVER store message bodies, contact names,
 * authentication tokens, or raw audio buffers.
 */
@Entity(
    tableName = "diagnostic_events",
    indices = [Index(value = ["timestamp_ms"])],
)
data class DiagnosticEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "timestamp_ms") val timestampMs: Long,
    @ColumnInfo(name = "category") val category: String, // TRANSPORT, AUDIO, TELECOM, SELF_HEAL
    @ColumnInfo(name = "code") val code: String,
    @ColumnInfo(name = "summary") val summary: String,
)
