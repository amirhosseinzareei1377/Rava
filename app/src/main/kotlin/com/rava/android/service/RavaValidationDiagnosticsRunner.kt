package com.rava.android.service

import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import com.rava.android.receiver.BootCompletedReceiver
import com.rava.core.audio.nativeengine.NativeAudioBridge
import com.rava.core.audio.provider.AndroidCellularAudioCapabilitiesAuditor
import com.rava.core.audio.provider.CellularAudioAuditReport
import com.rava.core.audio.provider.CellularAudioCapabilities
import com.rava.core.compatibility.WirelessDebuggingInspector
import com.rava.core.compatibility.WirelessDebuggingSnapshot
import com.rava.core.transport.TransportConnectionState
import com.rava.core.transport.wifi.LocalWifiTransport

enum class ValidationOutcome {
    PASS,
    BLOCKED,
    REQUIRES_SETUP,
    NOT_VERIFIED,
}

data class ValidationCheckItem(
    val id: String,
    val titleFa: String,
    val titleEn: String,
    val outcome: ValidationOutcome,
    val evidence: String,
)

data class DeviceValidationReport(
    val generatedAtEpochMs: Long,
    val audioAudit: CellularAudioAuditReport,
    val wirelessDebugging: WirelessDebuggingSnapshot,
    val checks: List<ValidationCheckItem>,
)

/**
 * Automated real-device validation runner.
 * Reports honest, measured capabilities without ever fabricating cellular audio readiness.
 */
class RavaValidationDiagnosticsRunner(
    private val context: Context,
    private val audioAuditor: AndroidCellularAudioCapabilitiesAuditor,
    private val wirelessDebuggingInspector: WirelessDebuggingInspector,
) {
    suspend fun runFullValidation(
        capabilities: CellularAudioCapabilities,
        localWifiTransport: LocalWifiTransport,
        rttMs: Int,
        packetLossPercent: Float,
    ): DeviceValidationReport {
        val audit = audioAuditor.runAudit(capabilities)
        val wdSnap = wirelessDebuggingInspector.probePassiveDiagnostics(scanWindowMs = 800L)

        // Check native C++ Oboe/JitterBuffer JNI library availability cleanly
        val nativeLoaded = NativeAudioBridge.ensureLoaded()

        // Check Bluetooth adapter state
        val btManager = context.getSystemService(BluetoothManager::class.java)
        val btAdapter = btManager?.adapter
        val btEnabled = btAdapter?.isEnabled == true
        val bleAdvertisingSupported = btAdapter?.bluetoothLeAdvertiser != null

        // Check background execution & boot recovery readiness
        val powerManager = context.getSystemService(PowerManager::class.java)
        val batteryExempt = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        val bootState = runCatching {
            context.packageManager.getComponentEnabledSetting(
                ComponentName(context, BootCompletedReceiver::class.java),
            )
        }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val bootEnabled = bootState != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

        val wifiHealth = localWifiTransport.health.value
        val wifiReady = localWifiTransport.boundPort > 0 || wifiHealth.state == TransportConnectionState.CONNECTED

        val checks = listOf(
            ValidationCheckItem(
                id = "cellular_downlink",
                titleFa = "دریافت صدای تماس (Downlink)",
                titleEn = "Cellular Downlink Availability",
                outcome = if (audit.canCaptureCellularDownlink) ValidationOutcome.PASS else ValidationOutcome.BLOCKED,
                evidence = audit.checks.firstOrNull { it.id == "cellular_downlink_capture" }?.detail.orEmpty(),
            ),
            ValidationCheckItem(
                id = "cellular_uplink",
                titleFa = "ارسال صدای میکروفون به تماس (Uplink)",
                titleEn = "Cellular Uplink Availability",
                outcome = if (audit.canDeliverCellularUplink) ValidationOutcome.PASS else ValidationOutcome.BLOCKED,
                evidence = audit.checks.firstOrNull { it.id == "cellular_uplink_injection" }?.detail.orEmpty(),
            ),
            ValidationCheckItem(
                id = "bidirectional_readiness",
                titleFa = "آمادگی صدای دوطرفه مکالمه",
                titleEn = "Bidirectional Audio Readiness",
                outcome = if (audit.isBidirectionalCellularAudioReady) ValidationOutcome.PASS else ValidationOutcome.BLOCKED,
                evidence = if (audit.isBidirectionalCellularAudioReady) {
                    "Verified authorized provider: ${capabilities.providerName}"
                } else {
                    "Blocked on stock Android without an authorized hardware bridge or OEM system signature (acoustic speakerphone forwarding rejected)."
                },
            ),
            ValidationCheckItem(
                id = "call_streaming_api",
                titleFa = "API استریم تماس اندروید ۱۴+",
                titleEn = "Android 14+ Call Streaming API",
                outcome = if (!audit.callStreamingSystemApiRestricted) ValidationOutcome.PASS else ValidationOutcome.BLOCKED,
                evidence = audit.checks.firstOrNull { it.id == "call_streaming_api" }?.detail.orEmpty(),
            ),
            ValidationCheckItem(
                id = "opus_native_engine",
                titleFa = "موتور C++ Oboe و کدک Opus",
                titleEn = "Native C++ Engine & Opus Codec",
                outcome = if (nativeLoaded && audit.opusEncoderAvailable && audit.opusDecoderAvailable) {
                    ValidationOutcome.PASS
                } else {
                    ValidationOutcome.NOT_VERIFIED
                },
                evidence = "JNI=$nativeLoaded | Opus enc=${audit.opusEncoderAvailable} dec=${audit.opusDecoderAvailable} | AEC=${audit.hardwareAecAvailable} NS=${audit.hardwareNsAvailable} AGC=${audit.hardwareAgcAvailable}",
            ),
            ValidationCheckItem(
                id = "network_audio_link",
                titleFa = "اتصال شبکه صوتی وای‌فای محلی",
                titleEn = "Network Audio Connectivity",
                outcome = if (wifiReady) ValidationOutcome.PASS else ValidationOutcome.REQUIRES_SETUP,
                evidence = "Wi-Fi state=${wifiHealth.state}, port=${localWifiTransport.boundPort}, RTT=${rttMs}ms, loss=${"%.1f".format(packetLossPercent)}%",
            ),
            ValidationCheckItem(
                id = "bluetooth_stability",
                titleFa = "پایداری بلوتوث و BLE",
                titleEn = "Bluetooth & BLE Stability",
                outcome = if (btEnabled && bleAdvertisingSupported) ValidationOutcome.PASS else ValidationOutcome.REQUIRES_SETUP,
                evidence = "BT enabled=$btEnabled, BLE peripheral advertiser=$bleAdvertisingSupported",
            ),
            ValidationCheckItem(
                id = "background_and_reboot",
                titleFa = "اجرای پس‌زمینه و بازیابی پس از ریستارت",
                titleEn = "Background & Reboot Recovery",
                outcome = if (batteryExempt && bootEnabled) ValidationOutcome.PASS else ValidationOutcome.REQUIRES_SETUP,
                evidence = "Battery optimization ignored=$batteryExempt, BootReceiver enabled=$bootEnabled",
            ),
            ValidationCheckItem(
                id = "wireless_debugging_status",
                titleFa = "وضعیت اشکال‌زدایی بی‌سیم (جدا از جفت‌سازی)",
                titleEn = "Wireless Debugging Status (Separate)",
                outcome = if (wdSnap.wirelessDebuggingEnabled) ValidationOutcome.PASS else ValidationOutcome.NOT_VERIFIED,
                evidence = "devOpts=${wdSnap.developerOptionsEnabled}, wifiDebug=${wdSnap.wirelessDebuggingEnabled}, mDNS=${wdSnap.pairingServiceAdvertised || wdSnap.connectServiceAdvertised}, grantsCellularAudio=false",
            ),
        )

        return DeviceValidationReport(
            generatedAtEpochMs = System.currentTimeMillis(),
            audioAudit = audit,
            wirelessDebugging = wdSnap,
            checks = checks,
        )
    }
}
