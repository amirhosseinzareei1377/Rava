package com.rava.core.compatibility

import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WirelessDebuggingState {
    DEVELOPER_OPTIONS_DISABLED,
    WIRELESS_DEBUGGING_DISABLED,
    WIRELESS_DEBUGGING_ENABLED_IDLE,
    WIRELESS_DEBUGGING_ADVERTISING,
}

/**
 * Passive, read-only status snapshot of Android Developer Options & Wireless Debugging.
 *
 * Security & Honesty Guarantees:
 * - Strictly separate from RAVA Link v1 cryptographic device pairing.
 * - NEVER connects to adbd, NEVER executes shell/app_process commands, and NEVER elevates privileges.
 * - Explicitly reports [grantsCellularAudioAccess] = false because stock Android Wireless Debugging
 *   does not authorize unprivileged apps to access cellular Rx/Tx PCM streams.
 */
data class WirelessDebuggingSnapshot(
    val state: WirelessDebuggingState = WirelessDebuggingState.DEVELOPER_OPTIONS_DISABLED,
    val developerOptionsEnabled: Boolean = false,
    val usbDebuggingEnabled: Boolean = false,
    val wirelessDebuggingEnabled: Boolean = false,
    val pairingServiceAdvertised: Boolean = false,
    val connectServiceAdvertised: Boolean = false,
    val androidVersionLabel: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    val authorizationSeparateFromRavaPairing: Boolean = true,
    val grantsCellularAudioAccess: Boolean = false,
    val statusDetailFa: String = "",
    val statusDetailEn: String = "",
)

/**
 * Documented, read-only inspector for Developer Options and Wireless Debugging onboarding,
 * passive mDNS readiness diagnostics, and official Android Settings deep-links for setup/revocation.
 */
class WirelessDebuggingInspector(
    private val context: Context,
) {
    companion object {
        private const val ADB_TLS_PAIRING_SERVICE = "_adb-tls-pairing._tcp."
        private const val ADB_TLS_CONNECT_SERVICE = "_adb-tls-connect._tcp."
    }

    private val _snapshot = MutableStateFlow(readSettingsSnapshot())
    val snapshot: StateFlow<WirelessDebuggingSnapshot> = _snapshot.asStateFlow()

    fun readSettingsSnapshot(
        pairingAdvertised: Boolean = false,
        connectAdvertised: Boolean = false,
    ): WirelessDebuggingSnapshot {
        val resolver = context.contentResolver
        val devEnabled = runCatching {
            Settings.Global.getInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)

        val usbAdbEnabled = runCatching {
            Settings.Global.getInt(resolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)

        val wifiAdbEnabled = runCatching {
            Settings.Global.getInt(resolver, "adb_wifi_enabled", 0) == 1
        }.getOrDefault(false)

        val state = when {
            !devEnabled -> WirelessDebuggingState.DEVELOPER_OPTIONS_DISABLED
            !wifiAdbEnabled && !pairingAdvertised && !connectAdvertised -> WirelessDebuggingState.WIRELESS_DEBUGGING_DISABLED
            pairingAdvertised || connectAdvertised -> WirelessDebuggingState.WIRELESS_DEBUGGING_ADVERTISING
            else -> WirelessDebuggingState.WIRELESS_DEBUGGING_ENABLED_IDLE
        }

        val detailFa = when (state) {
            WirelessDebuggingState.DEVELOPER_OPTIONS_DISABLED ->
                "گزینه‌های توسعه‌دهنده خاموش است. جفت‌سازی راوا از دیباگینگ اندروید کاملاً جداست."
            WirelessDebuggingState.WIRELESS_DEBUGGING_DISABLED ->
                "گزینه‌های توسعه‌دهنده روشن است اما اشکال‌زدایی بی‌سیم (Wireless Debugging) غیرفعال است."
            WirelessDebuggingState.WIRELESS_DEBUGGING_ENABLED_IDLE ->
                "اشکال‌زدایی بی‌سیم در تنظیمات روشن است (سرویس mDNS فعال تشخیص داده نشد). توجه: روشن بودن این گزینه به‌خودی‌خود مجوز رسمی صدای مکالمه سلولی نمی‌دهد."
            WirelessDebuggingState.WIRELESS_DEBUGGING_ADVERTISING ->
                "سرویس اشکال‌زدایی بی‌سیم روی شبکه محلی فعال است. راوا هیچ دسترسی غیرمجاز shell/ADB اجرا نمی‌کند و صرفاً وضعیت را برای عیب‌یابی نمایش می‌دهد."
        }

        val detailEn = when (state) {
            WirelessDebuggingState.DEVELOPER_OPTIONS_DISABLED ->
                "Developer Options are off. RAVA device pairing remains completely separate from Android debugging."
            WirelessDebuggingState.WIRELESS_DEBUGGING_DISABLED ->
                "Developer Options are enabled, but Wireless Debugging is currently off."
            WirelessDebuggingState.WIRELESS_DEBUGGING_ENABLED_IDLE ->
                "Wireless Debugging is enabled in Settings (no active local mDNS broadcast observed). Note: this does not grant authorized cellular call audio access."
            WirelessDebuggingState.WIRELESS_DEBUGGING_ADVERTISING ->
                "Android Wireless Debugging mDNS service is visible on LAN. RAVA does not connect to adbd or escalate to shell privileges."
        }

        return WirelessDebuggingSnapshot(
            state = state,
            developerOptionsEnabled = devEnabled,
            usbDebuggingEnabled = usbAdbEnabled,
            wirelessDebuggingEnabled = wifiAdbEnabled,
            pairingServiceAdvertised = pairingAdvertised,
            connectServiceAdvertised = connectAdvertised,
            authorizationSeparateFromRavaPairing = true,
            grantsCellularAudioAccess = false,
            statusDetailFa = detailFa,
            statusDetailEn = detailEn,
        )
    }

    /**
     * Runs a short, passive NSD scan (read-only) to verify whether Android's Wireless Debugging
     * service is advertising locally, without ever initiating an ADB connection or pairing handshake.
     */
    suspend fun probePassiveDiagnostics(scanWindowMs: Long = 1_400L): WirelessDebuggingSnapshot {
        var pairingSeen = false
        var connectSeen = false
        val nsd = context.getSystemService(NsdManager::class.java)

        if (nsd != null) {
            val pairingListener = createPassiveListener { pairingSeen = true }
            val connectListener = createPassiveListener { connectSeen = true }
            val startedPairing = runCatching {
                nsd.discoverServices(ADB_TLS_PAIRING_SERVICE, NsdManager.PROTOCOL_DNS_SD, pairingListener)
                true
            }.getOrDefault(false)
            val startedConnect = runCatching {
                nsd.discoverServices(ADB_TLS_CONNECT_SERVICE, NsdManager.PROTOCOL_DNS_SD, connectListener)
                true
            }.getOrDefault(false)

            if (startedPairing || startedConnect) {
                delay(scanWindowMs.coerceIn(250L, 3_000L))
            }
            if (startedPairing) runCatching { nsd.stopServiceDiscovery(pairingListener) }
            if (startedConnect) runCatching { nsd.stopServiceDiscovery(connectListener) }
        }

        val updated = readSettingsSnapshot(
            pairingAdvertised = pairingSeen,
            connectAdvertised = connectSeen,
        )
        _snapshot.value = updated
        return updated
    }

    fun createDeveloperOptionsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createAboutPhoneIntent(): Intent =
        Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun createPassiveListener(onFound: () -> Unit): NsdManager.DiscoveryListener =
        object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) = onFound()
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
}
