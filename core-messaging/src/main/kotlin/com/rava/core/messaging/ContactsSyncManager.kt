package com.rava.core.messaging

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/**
 * Consent-gated incremental contacts synchronizer with Iranian E.164 normalization
 * and duplicate phone-number resolution. Never uploads contact lists to any backend or analytics.
 */
class ContactsSyncManager(
    private val context: Context,
) {
    data class NormalizedContact(
        val contactId: String,
        val displayName: String,
        val normalizedNumbers: List<String>,
        val rawNumbers: List<String>,
        val updatedAtEpochMs: Long,
    )

    fun readContactsIncremental(
        sinceEpochMs: Long,
        userConsentGranted: Boolean,
        limit: Int = 200,
    ): Result<List<NormalizedContact>> {
        if (!userConsentGranted) {
            return Result.failure(SecurityException("Contacts synchronization requires explicit user consent"))
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return Result.failure(SecurityException("READ_CONTACTS permission not granted"))
        }

        val grouped = LinkedHashMap<String, MutableContactBuilder>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.CONTACT_LAST_UPDATED_TIMESTAMP,
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.CONTACT_LAST_UPDATED_TIMESTAMP} > ?"
        val selectionArgs = arrayOf(sinceEpochMs.toString())
        val sortOrder = "${ContactsContract.CommonDataKinds.Phone.CONTACT_LAST_UPDATED_TIMESTAMP} ASC"

        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val updIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_LAST_UPDATED_TIMESTAMP)

                while (cursor.moveToNext() && grouped.size < limit) {
                    val contactId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx).orEmpty()
                    val rawNumber = cursor.getString(numIdx).orEmpty().trim()
                    val updated = cursor.getLong(updIdx)
                    val normalized = IranianPhoneNormalizer.toE164(rawNumber)
                    if (normalized.isEmpty()) continue

                    val entry = grouped.getOrPut(contactId) {
                        MutableContactBuilder(contactId, name, updated)
                    }
                    if (entry.normalizedNumbers.add(normalized)) {
                        entry.rawNumbers.add(rawNumber)
                    }
                    if (updated > entry.updatedAt) entry.updatedAt = updated
                }
            }
            grouped.values.map {
                NormalizedContact(
                    contactId = it.contactId,
                    displayName = it.displayName,
                    normalizedNumbers = it.normalizedNumbers.toList(),
                    rawNumbers = it.rawNumbers.toList(),
                    updatedAtEpochMs = it.updatedAt,
                )
            }
        }
    }

    private class MutableContactBuilder(
        val contactId: String,
        val displayName: String,
        var updatedAt: Long,
        val normalizedNumbers: LinkedHashSet<String> = LinkedHashSet(),
        val rawNumbers: MutableList<String> = mutableListOf(),
    )
}
