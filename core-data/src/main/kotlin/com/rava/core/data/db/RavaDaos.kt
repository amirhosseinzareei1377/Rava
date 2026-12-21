package com.rava.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PairedDeviceDao {
    @Query("SELECT * FROM paired_devices WHERE revoked = 0 ORDER BY last_seen_ms DESC")
    fun observeActiveDevices(): Flow<List<PairedDeviceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: PairedDeviceEntity)

    @Query("UPDATE paired_devices SET revoked = 1 WHERE device_id = :deviceId")
    suspend fun revokeDevice(deviceId: String)

    @Query("UPDATE paired_devices SET last_seen_ms = :timestampMs WHERE device_id = :deviceId")
    suspend fun touchLastSeen(deviceId: String, timestampMs: Long)

    @Query("DELETE FROM paired_devices WHERE device_id = :deviceId")
    suspend fun deletePermanently(deviceId: String)
}

@Dao
interface CallRecordDao {
    @Query("SELECT * FROM call_records ORDER BY started_at_ms DESC LIMIT :limit")
    fun observeRecentCalls(limit: Int = 100): Flow<List<CallRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: CallRecordEntity)

    @Query("DELETE FROM call_records")
    suspend fun clearAll()
}

@Dao
interface SmsMessageDao {
    @Query("SELECT * FROM sms_messages ORDER BY timestamp_ms DESC LIMIT :limit")
    fun observeRecentMessages(limit: Int = 200): Flow<List<SmsMessageEntity>>

    @Query("SELECT * FROM sms_messages WHERE thread_id = :threadId ORDER BY timestamp_ms ASC")
    fun observeThread(threadId: String): Flow<List<SmsMessageEntity>>

    @Query("SELECT * FROM sms_messages WHERE body LIKE '%' || :query || '%' OR address LIKE '%' || :query || '%' ORDER BY timestamp_ms DESC LIMIT 50")
    fun search(query: String): Flow<List<SmsMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: SmsMessageEntity)

    @Query("UPDATE sms_messages SET delivery_status = :status WHERE message_id = :messageId")
    suspend fun updateDeliveryStatus(messageId: String, status: String)

    @Query("UPDATE sms_messages SET is_read = 1 WHERE thread_id = :threadId")
    suspend fun markThreadRead(threadId: String)

    @Query("DELETE FROM sms_messages WHERE message_id = :messageId")
    suspend fun deleteLocalMessage(messageId: String)

    @Query("DELETE FROM sms_messages")
    suspend fun clearAllLocal()
}

@Dao
interface DiagnosticEventDao {
    @Query("SELECT * FROM diagnostic_events ORDER BY timestamp_ms DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<DiagnosticEventEntity>>

    @Insert
    suspend fun insert(event: DiagnosticEventEntity)

    @Query("DELETE FROM diagnostic_events WHERE timestamp_ms < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long)
}
