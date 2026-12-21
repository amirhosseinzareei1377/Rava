package com.rava.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PairedDeviceEntity::class,
        CallRecordEntity::class,
        SmsMessageEntity::class,
        CompatibilityConfigEntity::class,
        DiagnosticEventEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class RavaDatabase : RoomDatabase() {
    abstract fun pairedDeviceDao(): PairedDeviceDao
    abstract fun callRecordDao(): CallRecordDao
    abstract fun smsMessageDao(): SmsMessageDao
    abstract fun diagnosticEventDao(): DiagnosticEventDao

    companion object {
        const val DATABASE_NAME = "rava_gateway.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE paired_devices ADD COLUMN otp_consent_granted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE paired_devices ADD COLUMN last_key_rotation_ms INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE call_records ADD COLUMN volte_active INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
