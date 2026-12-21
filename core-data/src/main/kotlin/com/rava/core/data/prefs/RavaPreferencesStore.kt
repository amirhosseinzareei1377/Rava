package com.rava.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ravaDataStore by preferencesDataStore(name = "rava_settings")

data class RavaSettings(
    val preferredTransportMode: String = "AUTOMATIC",
    val localOnlyMode: Boolean = true,
    val audioQualityTier: String = "HIGH", // HIGH, AUTO, ECO
    val audioFrameDurationMs: Int = 20, // 10 or 20
    val dynamicBitrateEnabled: Boolean = true,
    val aecEnabled: Boolean = true,
    val noiseSuppressionEnabled: Boolean = true,
    val agcEnabled: Boolean = true,
    val dtxEnabled: Boolean = true,
    val fecEnabled: Boolean = true,
    val allowSensitiveOtpForwarding: Boolean = false,
    val hideOtpOnLockScreen: Boolean = true,
    val appLockEnabled: Boolean = false,
    val contactsSyncConsent: Boolean = false,
    val contactAvatarsConsent: Boolean = false,
    val defaultVoiceSimSubscriptionId: Int = -1, // -1 = ask every time
    val selectedSubscriptionPlan: String = "YEARLY", // MONTHLY, YEARLY
    val languageTag: String = "fa", // Persian-first default
    val darkModePreference: String = "DARK", // SYSTEM, LIGHT, DARK (matches OLED dark visual identity)
    val signalingEndpointUrl: String = "",
    val turnServerUrl: String = "",
)

class RavaPreferencesStore(
    private val context: Context,
) {
    private object Keys {
        val TRANSPORT_MODE = stringPreferencesKey("transport_mode")
        val LOCAL_ONLY = booleanPreferencesKey("local_only")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val AUDIO_FRAME_MS = intPreferencesKey("audio_frame_ms")
        val DYNAMIC_BITRATE = booleanPreferencesKey("dynamic_bitrate")
        val AEC = booleanPreferencesKey("aec")
        val NS = booleanPreferencesKey("ns")
        val AGC = booleanPreferencesKey("agc")
        val DTX = booleanPreferencesKey("dtx")
        val FEC = booleanPreferencesKey("fec")
        val OTP_FORWARDING = booleanPreferencesKey("otp_forwarding")
        val HIDE_OTP_LOCK = booleanPreferencesKey("hide_otp_lock")
        val APP_LOCK = booleanPreferencesKey("app_lock")
        val CONTACTS_CONSENT = booleanPreferencesKey("contacts_consent")
        val AVATARS_CONSENT = booleanPreferencesKey("avatars_consent")
        val DEFAULT_VOICE_SIM = intPreferencesKey("default_voice_sim")
        val SUBSCRIPTION_PLAN = stringPreferencesKey("subscription_plan")
        val LANGUAGE = stringPreferencesKey("language")
        val DARK_MODE = stringPreferencesKey("dark_mode")
        val SIGNALING_URL = stringPreferencesKey("signaling_url")
        val TURN_URL = stringPreferencesKey("turn_url")
    }

    val settingsFlow: Flow<RavaSettings> = context.ravaDataStore.data.map { prefs: Preferences ->
        RavaSettings(
            preferredTransportMode = prefs[Keys.TRANSPORT_MODE] ?: "AUTOMATIC",
            localOnlyMode = prefs[Keys.LOCAL_ONLY] ?: true,
            audioQualityTier = prefs[Keys.AUDIO_QUALITY] ?: "HIGH",
            audioFrameDurationMs = prefs[Keys.AUDIO_FRAME_MS] ?: 20,
            dynamicBitrateEnabled = prefs[Keys.DYNAMIC_BITRATE] ?: true,
            aecEnabled = prefs[Keys.AEC] ?: true,
            noiseSuppressionEnabled = prefs[Keys.NS] ?: true,
            agcEnabled = prefs[Keys.AGC] ?: true,
            dtxEnabled = prefs[Keys.DTX] ?: true,
            fecEnabled = prefs[Keys.FEC] ?: true,
            allowSensitiveOtpForwarding = prefs[Keys.OTP_FORWARDING] ?: false,
            hideOtpOnLockScreen = prefs[Keys.HIDE_OTP_LOCK] ?: true,
            appLockEnabled = prefs[Keys.APP_LOCK] ?: false,
            contactsSyncConsent = prefs[Keys.CONTACTS_CONSENT] ?: false,
            contactAvatarsConsent = prefs[Keys.AVATARS_CONSENT] ?: false,
            defaultVoiceSimSubscriptionId = prefs[Keys.DEFAULT_VOICE_SIM] ?: -1,
            selectedSubscriptionPlan = prefs[Keys.SUBSCRIPTION_PLAN] ?: "YEARLY",
            languageTag = prefs[Keys.LANGUAGE] ?: "fa",
            darkModePreference = prefs[Keys.DARK_MODE] ?: "DARK",
            signalingEndpointUrl = prefs[Keys.SIGNALING_URL] ?: "",
            turnServerUrl = prefs[Keys.TURN_URL] ?: "",
        )
    }

    suspend fun updateTransportMode(mode: String) {
        context.ravaDataStore.edit { it[Keys.TRANSPORT_MODE] = mode }
    }

    suspend fun updateLocalOnlyMode(enabled: Boolean) {
        context.ravaDataStore.edit { it[Keys.LOCAL_ONLY] = enabled }
    }

    suspend fun updateAudioQualityTier(tier: String) {
        val frameMs = when (tier) {
            "HIGH" -> 10
            else -> 20
        }
        context.ravaDataStore.edit {
            it[Keys.AUDIO_QUALITY] = tier
            it[Keys.AUDIO_FRAME_MS] = frameMs
        }
    }

    suspend fun updateAudioFrameDuration(frameMs: Int) {
        val safe = if (frameMs == 10) 10 else 20
        context.ravaDataStore.edit { it[Keys.AUDIO_FRAME_MS] = safe }
    }

    suspend fun updateAudioToggles(aec: Boolean, ns: Boolean, agc: Boolean, dtx: Boolean, fec: Boolean) {
        context.ravaDataStore.edit {
            it[Keys.AEC] = aec
            it[Keys.NS] = ns
            it[Keys.AGC] = agc
            it[Keys.DTX] = dtx
            it[Keys.FEC] = fec
        }
    }

    suspend fun updatePrivacy(
        allowOtpForwarding: Boolean,
        hideOtpOnLockScreen: Boolean,
        contactsConsent: Boolean,
        avatarsConsent: Boolean,
        appLockEnabled: Boolean = false,
    ) {
        context.ravaDataStore.edit {
            it[Keys.OTP_FORWARDING] = allowOtpForwarding
            it[Keys.HIDE_OTP_LOCK] = hideOtpOnLockScreen
            it[Keys.CONTACTS_CONSENT] = contactsConsent
            it[Keys.AVATARS_CONSENT] = avatarsConsent
            it[Keys.APP_LOCK] = appLockEnabled
        }
    }

    suspend fun updateDefaultVoiceSim(subscriptionId: Int) {
        context.ravaDataStore.edit { it[Keys.DEFAULT_VOICE_SIM] = subscriptionId }
    }

    suspend fun updateSubscriptionPlan(plan: String) {
        context.ravaDataStore.edit { it[Keys.SUBSCRIPTION_PLAN] = plan }
    }

    suspend fun updateLanguage(tag: String) {
        context.ravaDataStore.edit { it[Keys.LANGUAGE] = tag }
    }

    suspend fun updateDarkMode(mode: String) {
        context.ravaDataStore.edit { it[Keys.DARK_MODE] = mode }
    }

    suspend fun updateSignalingEndpoints(signalingUrl: String, turnUrl: String) {
        context.ravaDataStore.edit {
            it[Keys.SIGNALING_URL] = signalingUrl.trim()
            it[Keys.TURN_URL] = turnUrl.trim()
        }
    }
}
