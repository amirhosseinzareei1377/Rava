package com.rava.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rava.android.service.DeviceValidationReport
import com.rava.android.service.ValidationOutcome
import com.rava.android.ui.components.RavaForwardArrow
import com.rava.android.ui.components.RavaHairlineDivider
import com.rava.android.ui.components.RavaPrimaryButton
import com.rava.android.ui.components.RavaReferenceRow
import com.rava.android.ui.components.RavaStatusDotText
import com.rava.android.ui.components.RavaStepNumberRow
import com.rava.android.ui.components.RavaTopBar
import com.rava.android.ui.theme.RavaCoralRed
import com.rava.android.ui.theme.RavaGreen
import com.rava.android.ui.theme.RavaOrange
import com.rava.android.ui.theme.faDigits
import com.rava.core.compatibility.WirelessDebuggingInspector
import com.rava.core.compatibility.WirelessDebuggingSnapshot

/**
 * Persian-language Wireless Debugging onboarding, status diagnostics, privacy disclosure,
 * and revocation workflow. Strictly matches RAVA's existing OLED minimalist design system.
 *
 * Security & Honesty:
 * - Strictly separate from RAVA device pairing (QR + SAS).
 * - Never executes ADB shell/app_process elevation or bypasses OS permissions.
 */
@Composable
fun WirelessDebuggingOnboardingScreen(
    snapshot: WirelessDebuggingSnapshot,
    validationReport: DeviceValidationReport?,
    isFa: Boolean,
    onBack: () -> Unit,
    onRunVerification: () -> Unit,
) {
    val context = LocalContext.current
    val inspector = WirelessDebuggingInspector(context)

    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isFa) "اشکال‌زدایی بی‌سیم و سازگاری صدا" else "Wireless Debugging & Audio Audit",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isFa) snapshot.statusDetailFa else snapshot.statusDetailEn,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(22.dp))
            RavaHairlineDivider()

            // Live status detection rows
            RavaReferenceRow(
                title = if (isFa) "گزینه‌های توسعه‌دهنده" else "Developer Options",
                icon = Icons.Outlined.DeveloperMode,
            ) {
                if (snapshot.developerOptionsEnabled) {
                    RavaStatusDotText(if (isFa) "فعال" else "Enabled", RavaGreen)
                } else {
                    RavaStatusDotText(if (isFa) "خاموش" else "Off", RavaOrange)
                }
            }

            RavaReferenceRow(
                title = if (isFa) "اشکال‌زدایی بی‌سیم (Wi-Fi)" else "Wireless Debugging",
            ) {
                if (snapshot.wirelessDebuggingEnabled) {
                    RavaStatusDotText(if (isFa) "روشن" else "On", RavaGreen)
                } else {
                    RavaStatusDotText(if (isFa) "خاموش" else "Off", RavaOrange)
                }
            }

            RavaReferenceRow(
                title = if (isFa) "سرویس محلی mDNS" else "Local mDNS Listener",
            ) {
                val active = snapshot.pairingServiceAdvertised || snapshot.connectServiceAdvertised
                RavaStatusDotText(
                    text = if (active) (if (isFa) "قابل مشاهده" else "Visible") else (if (isFa) "غیرفعال" else "Idle"),
                    dotColor = if (active) RavaGreen else RavaOrange,
                )
            }

            RavaReferenceRow(
                title = if (isFa) "دسترسی رسمی صدای مکالمه" else "Authorized Cellular Audio",
            ) {
                val ready = validationReport?.audioAudit?.isBidirectionalCellularAudioReady == true
                if (ready) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = RavaGreen)
                } else {
                    RavaStatusDotText(if (isFa) "مسدود در اندروید استاندارد" else "Blocked by OS", RavaOrange)
                }
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = if (isFa) "راهنمای تنظیمات و لغو مجوز" else "Setup & Revocation Guide",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            RavaHairlineDivider()

            RavaStepNumberRow(
                "1".faDigits(isFa),
                if (isFa) "در بخش «درباره گوشی» روی شماره ساخت ۷ بار بزنید تا گزینه‌های توسعه‌دهنده فعال شود"
                else "Tap Build Number 7 times in About Phone to enable Developer Options",
            )
            RavaStepNumberRow(
                "2".faDigits(isFa),
                if (isFa) "در «گزینه‌های توسعه‌دهنده»، وضعیت اشکال‌زدایی بی‌سیم را فقط هنگام نیاز بررسی کنید"
                else "Review Wireless Debugging status in Developer Options only when needed",
            )
            RavaStepNumberRow(
                "3".faDigits(isFa),
                if (isFa) "برای لغو کامل دسترسی‌ها، «لغو مجوزهای اشکال‌زدایی» را در تنظیمات توسعه‌دهنده بزنید"
                else "To revoke authorization, use Revoke Debugging Authorizations in Developer Options",
            )

            Spacer(Modifier.height(14.dp))
            RavaReferenceRow(
                title = if (isFa) "باز کردن تنظیمات توسعه‌دهنده" else "Open Developer Options",
                icon = Icons.Outlined.DeveloperMode,
                onClick = {
                    runCatching { context.startActivity(inspector.createDeveloperOptionsIntent()) }
                        .onFailure { runCatching { context.startActivity(inspector.createAboutPhoneIntent()) } }
                },
            ) {
                RavaForwardArrow()
            }

            RavaReferenceRow(
                title = if (isFa) "لغو مجوزهای اشکال‌زدایی در اندروید" else "Revoke Debugging Authorizations",
                icon = Icons.Outlined.SettingsBackupRestore,
                iconTint = RavaCoralRed,
                titleColor = RavaCoralRed,
                onClick = {
                    runCatching { context.startActivity(inspector.createDeveloperOptionsIntent()) }
                },
            ) {
                RavaForwardArrow(tint = RavaCoralRed)
            }

            // Clear privacy & security disclosure
            Spacer(Modifier.height(20.dp))
            RavaReferenceRow(
                title = if (isFa) "شفافیت امنیتی و حریم خصوصی" else "Security & Privacy Disclosure",
                icon = Icons.Outlined.VerifiedUser,
                showDivider = false,
            )
            Text(
                text = if (isFa) {
                    "• جفت‌سازی امن راوا (کد QR و کد ۶ رقمی SAS) کاملاً از اشکال‌زدایی اندروید جداست.\n" +
                        "• راوا هیچ دستور shell یا ADB برای دور زدن محدودیت‌های امنیتی اندروید اجرا نمی‌کند.\n" +
                        "• روشن بودن گزینه‌های توسعه‌دهنده ممکن است با برخی اپلیکیشن‌های بانکی تداخل داشته باشد.\n" +
                        "• صدای واقعی مکالمه سیم‌کارت در اندروید استاندارد بدون پل صوتی مجاز (USB-C / HFP) یا مجوز سیستمی سازنده مسدود است و با بلندگو-میکروفون شبیه‌سازی نمی‌شود."
                } else {
                    "• RAVA cryptographic pairing (QR + SAS) is completely separate from Android debugging.\n" +
                        "• RAVA never executes ADB/shell elevation or bypasses OS security boundaries.\n" +
                        "• Keeping Developer Options enabled may conflict with banking apps.\n" +
                        "• Stock Android restricts direct cellular Rx/Tx PCM capture without an authorized audio bridge or OEM system privilege; acoustic speakerphone loopback is never used."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Automated 9-point validation results
            if (validationReport != null) {
                Spacer(Modifier.height(22.dp))
                RavaHairlineDivider()
                Spacer(Modifier.height(14.dp))
                Text(
                    text = if (isFa) "نتیجه اعتبارسنجی خودکار دستگاه" else "Automated Device Validation",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    validationReport.checks.forEach { item ->
                        val color = when (item.outcome) {
                            ValidationOutcome.PASS -> RavaGreen
                            ValidationOutcome.BLOCKED -> RavaCoralRed
                            ValidationOutcome.REQUIRES_SETUP -> RavaOrange
                            ValidationOutcome.NOT_VERIFIED -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            RavaStatusDotText(
                                text = if (isFa) "${item.titleFa} — ${item.outcome.name}" else "${item.titleEn} — ${item.outcome.name}",
                                dotColor = color,
                                textColor = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = item.evidence,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            RavaPrimaryButton(
                text = if (isFa) "بررسی مجدد سازگاری و صدا" else "Re-run Audio & Debug Check",
                leadingIcon = Icons.Rounded.Refresh,
                onClick = onRunVerification,
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}
