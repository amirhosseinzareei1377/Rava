package com.rava.core.compatibility

import android.Manifest
import android.app.role.RoleManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat

/**
 * Inspects real runtime hardware, OS, SoC, audio, Bluetooth, Telecom, and battery restriction state.
 * Never infers capabilities solely from Build.MODEL.
 */
class DeviceHardwareDetector(
    private val context: Context,
) {
    fun detect(): DeviceHardwareProfile {
        val pm = context.packageManager
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val brand = Build.BRAND.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val socRaw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "${Build.SOC_MANUFACTURER.orEmpty()} ${Build.SOC_MODEL.orEmpty()}".trim()
        } else {
            Build.HARDWARE.orEmpty()
        }

        val chipset = classifyChipset(socRaw, Build.BOARD.orEmpty(), Build.HARDWARE.orEmpty())
        val powerManager = context.getSystemService(PowerManager::class.java)
        val ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true

        val roleManager = context.getSystemService(RoleManager::class.java)
        val isDialer = roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true

        val btManager = context.getSystemService(BluetoothManager::class.java)
        val btAdapter = btManager?.adapter
        val blePeripheral = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) &&
            (btAdapter?.bluetoothLeAdvertiser != null)

        val hasSms = hasPermission(Manifest.permission.SEND_SMS) &&
            hasPermission(Manifest.permission.RECEIVE_SMS) &&
            hasPermission(Manifest.permission.READ_SMS)
        val hasContacts = hasPermission(Manifest.permission.READ_CONTACTS)

        return DeviceHardwareProfile(
            manufacturer = manufacturer,
            brand = brand,
            model = model,
            androidSdkInt = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            firmwareVersion = Build.DISPLAY.orEmpty(),
            socModel = socRaw.ifBlank { Build.HARDWARE.orEmpty() },
            chipsetFamily = chipset,
            supportsLowLatencyAudio = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY),
            supportsProAudio = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO),
            supportsUsbHost = pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST),
            supportsBlePeripheralMode = blePeripheral,
            supportsBluetoothHfpAg = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH),
            supportsWifiDirectOrNsd = pm.hasSystemFeature(PackageManager.FEATURE_WIFI),
            isBatteryOptimizationIgnored = ignoringBattery,
            batteryRestrictionRisk = resolveBatteryRisk(manufacturer, brand),
            hasDefaultDialerRole = isDialer,
            hasSmsPermissions = hasSms,
            hasContactsPermission = hasContacts,
        )
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        fun classifyChipset(soc: String, board: String, hardware: String): ChipsetFamily {
            val combined = "$soc $board $hardware".lowercase()
            return when {
                combined.contains("tensor") || combined.contains("gs101") || combined.contains("gs201") || combined.contains("zuma") ->
                    ChipsetFamily.GOOGLE_TENSOR
                combined.contains("exynos") || combined.contains("s5e") || combined.contains("universal") ->
                    ChipsetFamily.SAMSUNG_EXYNOS
                combined.contains("kirin") || combined.contains("hisilicon") || combined.contains("hi36") ->
                    ChipsetFamily.HISILICON_KIRIN
                combined.contains("unisoc") || combined.contains("sprd") || combined.contains("ums") ->
                    ChipsetFamily.UNISOC
                combined.contains("dimensity") || combined.contains("mt68") || combined.contains("mt69") ->
                    ChipsetFamily.MEDIATEK_DIMENSITY
                combined.contains("helio") || combined.contains("mt67") || combined.contains("mediatek") ->
                    ChipsetFamily.MEDIATEK_HELIO
                combined.contains("qualcomm") || combined.contains("snapdragon") || combined.contains("qcom") || combined.contains("sm") || combined.contains("sdm") ->
                    ChipsetFamily.QUALCOMM_SNAPDRAGON
                else -> ChipsetFamily.UNKNOWN
            }
        }

        fun resolveBatteryRisk(manufacturer: String, brand: String): BatteryRestrictionRisk {
            val key = "$manufacturer $brand".lowercase()
            return when {
                key.contains("xiaomi") || key.contains("redmi") || key.contains("poco") ||
                    key.contains("huawei") || key.contains("honor") -> BatteryRestrictionRisk.VERY_HIGH
                key.contains("samsung") || key.contains("oppo") || key.contains("oneplus") ||
                    key.contains("realme") || key.contains("vivo") -> BatteryRestrictionRisk.HIGH
                key.contains("google") || key.contains("motorola") || key.contains("nothing") -> BatteryRestrictionRisk.LOW
                else -> BatteryRestrictionRisk.MODERATE
            }
        }
    }
}
