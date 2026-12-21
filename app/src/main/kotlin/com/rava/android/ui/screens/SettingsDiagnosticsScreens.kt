package com.rava.android.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.HeadsetMic
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.PhoneIphone
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rava.android.BuildConfig
import com.rava.android.service.GatewayRuntimeState
import com.rava.android.ui.RavaRoutes
import com.rava.android.ui.components.CenteredBarWaveformCanvas
import com.rava.android.ui.components.RavaBatteryBoltGraphic
import com.rava.android.ui.components.RavaBorderedSegmentControl
import com.rava.android.ui.components.RavaCrownIcon
import com.rava.android.ui.components.RavaForwardArrow
import com.rava.android.ui.components.RavaHairlineDivider
import com.rava.android.ui.components.RavaPillSwitch
import com.rava.android.ui.components.RavaPrimaryButton
import com.rava.android.ui.components.RavaRadioRing
import com.rava.android.ui.components.RavaReferenceRow
import com.rava.android.ui.components.RavaSignalBarsGraphic
import com.rava.android.ui.components.RavaStatusDotText
import com.rava.android.ui.components.RavaStepNumberRow
import com.rava.android.ui.components.RavaTopBar
import com.rava.android.ui.components.RavaWordmark
import com.rava.android.ui.components.SineGlowWaveformCanvas
import com.rava.android.ui.theme.RavaBlue
import com.rava.android.ui.theme.RavaCoralRed
import com.rava.android.ui.theme.RavaGreen
import com.rava.android.ui.theme.RavaOrange
import com.rava.android.ui.theme.faDigits
import com.rava.android.ui.theme.localizedTransportShort
import com.rava.core.data.db.DiagnosticEventEntity
import com.rava.core.data.db.PairedDeviceEntity
import com.rava.core.data.prefs.RavaSettings
import com.rava.core.transport.TransportConnectionState

/**
 * Screen 7 — تنظیمات (Minimalist Hairline Menu matching Reference)
 */
@Composable
fun SettingsMenuScreen(
    isFa: Boolean,
    onCloseOrBack: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showSettings = true, onOpenSettings = onCloseOrBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isFa) "تنظیمات" else "Settings",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(22.dp))

            val menuItems = listOf(
                Triple(RavaRoutes.DEVICES, if (isFa) "دستگاه‌ها" else "Devices", Icons.Outlined.PhoneIphone),
                Triple(RavaRoutes.SIMS, if (isFa) "سیم‌کارت" else "SIM Card", Icons.Outlined.SimCard),
                Triple(RavaRoutes.AUDIO_CALL, if (isFa) "صدا و تماس" else "Audio & Call", Icons.Outlined.Call),
                Triple(RavaRoutes.CONNECTION_TYPE, if (isFa) "نوع اتصال" else "Connection Type", Icons.Rounded.Sensors),
                Triple(RavaRoutes.PRIVACY, if (isFa) "حریم خصوصی" else "Privacy", Icons.Outlined.Shield),
                Triple(RavaRoutes.DIAGNOSTICS, if (isFa) "عیب‌یابی" else "Diagnostics", Icons.Outlined.Build),
                Triple(RavaRoutes.SUBSCRIPTION, if (isFa) "اشتراک" else "Subscription", Icons.Outlined.WorkspacePremium),
                Triple(RavaRoutes.ABOUT, if (isFa) "درباره راوا" else "About RAVA", Icons.Outlined.Info),
                Triple(RavaRoutes.APPEARANCE_LANGUAGE, if (isFa) "ظاهر و زبان" else "Appearance & Language", Icons.Rounded.Language),
            )

            menuItems.forEach { (route, title, icon) ->
                RavaReferenceRow(
                    title = title,
                    icon = if (route == RavaRoutes.SUBSCRIPTION) null else icon,
                    leadingContent = if (route == RavaRoutes.SUBSCRIPTION) {
                        { RavaCrownIcon(tint = MaterialTheme.colorScheme.onBackground) }
                    } else {
                        null
                    },
                    showDivider = true,
                    onClick = { onNavigate(route) },
                ) {
                    RavaForwardArrow()
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Screen 8 — دستگاه‌ها (Real Paired Devices from Room DB)
 */
@Composable
fun DevicesScreen(
    state: GatewayRuntimeState,
    devices: List<PairedDeviceEntity>,
    isFa: Boolean,
    onBack: () -> Unit,
    onAddDevice: () -> Unit,
    onRevokeAll: () -> Unit,
) {
    val isLiveConnected = state.transportConnectionState == TransportConnectionState.CONNECTED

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
                text = if (isFa) "دستگاه‌ها" else "Devices",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(24.dp))

            if (devices.isEmpty()) {
                RavaReferenceRow(
                    title = if (isFa) "دستگاهی متصل نیست" else "No paired devices yet",
                    icon = Icons.Outlined.PhoneIphone,
                    iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                    titleColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                devices.forEachIndexed { idx, dev ->
                    val online = isLiveConnected && (idx == 0 || dev.deviceName == state.connectedIphoneName)
                    RavaReferenceRow(
                        title = dev.deviceName,
                        icon = Icons.Outlined.PhoneIphone,
                        iconTint = RavaBlue,
                    ) {
                        RavaStatusDotText(
                            text = if (online) (if (isFa) "متصل" else "Connected") else (if (isFa) "آفلاین" else "Offline"),
                            dotColor = if (online) RavaGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            RavaReferenceRow(
                title = if (isFa) "افزودن دستگاه" else "Add Device",
                onClick = onAddDevice,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(24.dp),
                )
            }

            RavaReferenceRow(
                title = if (isFa) "لغو اتصال" else "Disconnect & Unpair",
                titleColor = RavaCoralRed,
                showDivider = true,
                onClick = onRevokeAll,
            ) {
                Icon(
                    imageVector = Icons.Outlined.LinkOff,
                    contentDescription = null,
                    tint = RavaCoralRed,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * Screen 9 — سیم‌کارت (Real Dual-SIM Manager + Default Voice SIM Radio Selector)
 */
@Composable
fun SimScreen(
    state: GatewayRuntimeState,
    settings: RavaSettings,
    isFa: Boolean,
    onBack: () -> Unit,
    onSelectDefaultSim: (Int) -> Unit,
    onOpenPermissions: () -> Unit,
) {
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
                text = if (isFa) "سیم‌کارت" else "SIM Card",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(24.dp))

            if (state.sims.isEmpty()) {
                RavaReferenceRow(
                    title = if (isFa) "سیم‌کارتی خوانده نشد (اعطای مجوز تلفن)" else "No SIM detected (Grant Phone Permission)",
                    icon = Icons.Outlined.SimCard,
                    onClick = onOpenPermissions,
                ) {
                    RavaForwardArrow()
                }
            } else {
                state.sims.forEach { sim ->
                    RavaReferenceRow(
                        title = sim.carrierName.ifBlank { sim.displayName },
                        icon = Icons.Outlined.SimCard,
                    ) {
                        RavaSignalBarsGraphic(
                            level = sim.signalLevel,
                            activeColor = MaterialTheme.colorScheme.onBackground,
                            inactiveColor = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(34.dp))
            Text(
                text = if (isFa) "خط پیش‌فرض تماس" else "Default Calling SIM",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))

            state.sims.forEach { sim ->
                RavaReferenceRow(
                    title = sim.carrierName.ifBlank { sim.displayName },
                    onClick = { onSelectDefaultSim(sim.subscriptionId) },
                ) {
                    RavaRadioRing(selected = settings.defaultVoiceSimSubscriptionId == sim.subscriptionId)
                }
            }

            RavaReferenceRow(
                title = if (isFa) "هر بار بپرس" else "Ask every time",
                onClick = { onSelectDefaultSim(-1) },
            ) {
                RavaRadioRing(selected = settings.defaultVoiceSimSubscriptionId == -1)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Screen 10 — صدا و تماس (Waveform + Bordered Quality Selector + NS/AEC Switches + Advanced Drawer)
 */
@Composable
fun AudioCallSettingsScreen(
    settings: RavaSettings,
    isFa: Boolean,
    onBack: () -> Unit,
    onSelectQuality: (String) -> Unit,
    onToggleNoiseSuppression: (Boolean) -> Unit,
    onToggleEchoCancellation: (Boolean) -> Unit,
    onUpdateAdvanced: (agc: Boolean, dtx: Boolean, fec: Boolean, frameMs: Int) -> Unit,
) {
    var showAdvanced by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isFa) "صدا و تماس" else "Audio & Call",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(Modifier.height(20.dp))

            CenteredBarWaveformCanvas(height = 104.dp, barCount = 60, dualPeak = true)

            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(22.dp))
            Text(
                text = if (isFa) "کیفیت صدا" else "Audio Quality",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(12.dp))

            RavaBorderedSegmentControl(
                options = listOf(
                    "HIGH" to if (isFa) "بالا" else "High",
                    "AUTO" to if (isFa) "خودکار" else "Auto",
                    "ECO" to if (isFa) "اقتصادی" else "Eco",
                ),
                selected = settings.audioQualityTier,
                onSelect = onSelectQuality,
            )

            Spacer(Modifier.height(16.dp))
            RavaHairlineDivider()

            RavaReferenceRow(title = if (isFa) "کاهش نویز" else "Noise Suppression") {
                RavaPillSwitch(checked = settings.noiseSuppressionEnabled, onCheckedChange = onToggleNoiseSuppression)
            }

            RavaReferenceRow(title = if (isFa) "حذف پژواک" else "Echo Cancellation") {
                RavaPillSwitch(checked = settings.aecEnabled, onCheckedChange = onToggleEchoCancellation)
            }

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RavaForwardArrow(tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 18.dp)
                Text(
                    text = if (isFa) "تنظیمات پیشرفته" else "Advanced Settings",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = showAdvanced) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    RavaReferenceRow(title = if (isFa) "تنظیم خودکار بهره (AGC)" else "Automatic Gain Control") {
                        RavaPillSwitch(checked = settings.agcEnabled) {
                            onUpdateAdvanced(it, settings.dtxEnabled, settings.fecEnabled, settings.audioFrameDurationMs)
                        }
                    }
                    RavaReferenceRow(title = if (isFa) "اصلاح خطای Opus FEC" else "Opus FEC") {
                        RavaPillSwitch(checked = settings.fecEnabled) {
                            onUpdateAdvanced(settings.agcEnabled, settings.dtxEnabled, it, settings.audioFrameDurationMs)
                        }
                    }
                    RavaReferenceRow(title = if (isFa) "انتقال ناپیوسته سکوت (DTX)" else "Opus DTX") {
                        RavaPillSwitch(checked = settings.dtxEnabled) {
                            onUpdateAdvanced(settings.agcEnabled, it, settings.fecEnabled, settings.audioFrameDurationMs)
                        }
                    }
                    RavaReferenceRow(
                        title = if (isFa) "فریم ۱۰ میلی‌ثانیه" else "10 ms Frame Duration",
                        showDivider = false,
                    ) {
                        RavaPillSwitch(checked = settings.audioFrameDurationMs == 10) { is10 ->
                            onUpdateAdvanced(settings.agcEnabled, settings.dtxEnabled, settings.fecEnabled, if (is10) 10 else 20)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/**
 * Screen 11 — نوع اتصال (Radio List with Icons + Footer Caption)
 */
@Composable
fun ConnectionTypeScreen(
    settings: RavaSettings,
    isFa: Boolean,
    onBack: () -> Unit,
    onSelectMode: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isFa) "نوع اتصال" else "Connection Type",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(24.dp))

            val modes = listOf(
                Triple("AUTOMATIC", if (isFa) "خودکار" else "Automatic", Icons.Rounded.Sync),
                Triple("LOCAL_WIFI", if (isFa) "وای‌فای" else "Wi-Fi", Icons.Rounded.Wifi),
                Triple("BLE_GATT", if (isFa) "بلوتوث" else "Bluetooth", Icons.Rounded.Bluetooth),
                Triple("INTERNET_WEBRTC", if (isFa) "اینترنت" else "Internet", Icons.Rounded.SignalCellularAlt),
            )

            modes.forEach { (key, title, icon) ->
                RavaReferenceRow(
                    title = title,
                    icon = icon,
                    onClick = { onSelectMode(key) },
                ) {
                    RavaRadioRing(selected = settings.preferredTransportMode == key)
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                text = if (isFa) "انتخاب بر اساس کیفیت شبکه" else "Automatically selects best route by network quality",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Screen 12 — حریم خصوصی (Centered Shield Icon + 4 Pill Switches + Coral Clear Data Action)
 */
@Composable
fun PrivacyScreen(
    settings: RavaSettings,
    isFa: Boolean,
    onBack: () -> Unit,
    onUpdatePrivacy: (sms: Boolean, showBody: Boolean, appLock: Boolean, contacts: Boolean) -> Unit,
    onClearData: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(48.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = if (isFa) "حریم خصوصی" else "Privacy",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(20.dp))

            RavaReferenceRow(title = if (isFa) "همگام‌سازی پیامک‌ها" else "Sync SMS Messages") {
                RavaPillSwitch(checked = settings.allowSensitiveOtpForwarding) {
                    onUpdatePrivacy(it, !settings.hideOtpOnLockScreen, settings.appLockEnabled, settings.contactsSyncConsent)
                }
            }

            RavaReferenceRow(title = if (isFa) "نمایش متن پیام" else "Show Message Preview") {
                RavaPillSwitch(checked = !settings.hideOtpOnLockScreen) {
                    onUpdatePrivacy(settings.allowSensitiveOtpForwarding, it, settings.appLockEnabled, settings.contactsSyncConsent)
                }
            }

            RavaReferenceRow(title = if (isFa) "قفل برنامه" else "App Lock") {
                RavaPillSwitch(checked = settings.appLockEnabled) {
                    onUpdatePrivacy(settings.allowSensitiveOtpForwarding, !settings.hideOtpOnLockScreen, it, settings.contactsSyncConsent)
                }
            }

            RavaReferenceRow(title = if (isFa) "همگام‌سازی مخاطبین" else "Sync Contacts") {
                RavaPillSwitch(checked = settings.contactsSyncConsent) {
                    onUpdatePrivacy(settings.allowSensitiveOtpForwarding, !settings.hideOtpOnLockScreen, settings.appLockEnabled, it)
                }
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = if (isFa) "پاک کردن داده‌ها" else "Clear Local Data",
                style = MaterialTheme.typography.titleMedium,
                color = RavaCoralRed,
                modifier = Modifier
                    .clickable(onClick = onClearData)
                    .padding(vertical = 8.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Screen 13 — عیب‌یابی (Live Real Metrics + Recheck CTA + Expandable Technical Report & Battery Guide)
 */
@Composable
fun DiagnosticsScreen(
    state: GatewayRuntimeState,
    events: List<DiagnosticEventEntity>,
    isFa: Boolean,
    onOpenSettings: () -> Unit,
    onRecheck: () -> Unit,
    onOpenBatteryGuide: () -> Unit,
    onOpenWirelessDebugging: () -> Unit = {},
) {
    var reportExpanded by remember { mutableStateOf(false) }
    val audioReady = state.audioCapabilities?.isBidirectionalCellularAudioSupported == true
    val rttText = "${state.rttMs} ms".faDigits(isFa)
    val lossText = "${"%.1f".format(state.packetLossPercent)}%".faDigits(isFa)

    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showSettings = true, onOpenSettings = onOpenSettings)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isFa) "عیب‌یابی" else "Diagnostics",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            RavaStatusDotText(
                text = if (audioReady) {
                    if (isFa) "صدای تماس در دسترس است" else "Call audio is available"
                } else {
                    if (isFa) "صدای تماس در دسترس نیست" else "Call audio is unavailable"
                },
                dotColor = if (audioReady) RavaGreen else RavaOrange,
                textColor = MaterialTheme.colorScheme.onBackground,
            )

            Spacer(Modifier.height(24.dp))

            RavaReferenceRow(
                title = if (isFa) "اتصال" else "Connection",
                icon = Icons.Rounded.Wifi,
            ) {
                Text(
                    text = localizedTransportShort(state.activeTransport, isFa),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            RavaReferenceRow(
                title = if (isFa) "تأخیر شبکه" else "Network Latency",
                icon = Icons.Outlined.Timer,
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = rttText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            RavaReferenceRow(
                title = if (isFa) "افت بسته" else "Packet Loss",
                icon = Icons.Outlined.Layers,
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = lossText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            Spacer(Modifier.height(30.dp))

            RavaPrimaryButton(
                text = if (isFa) "بررسی دوباره" else "Check Again",
                onClick = onRecheck,
            )

            Spacer(Modifier.height(16.dp))

            // Expandable Technical Report Accordion
            RavaReferenceRow(
                title = if (isFa) "گزارش فنی" else "Technical Report",
                icon = if (reportExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                onClick = { reportExpanded = !reportExpanded },
            )

            AnimatedVisibility(visible = reportExpanded) {
                Column(modifier = Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val hw = state.compatibilityReport?.hardwareProfile
                    Text(
                        text = "Model: ${hw?.manufacturer.orEmpty()} ${hw?.model.orEmpty()} • Android ${hw?.androidRelease.orEmpty()} (API ${hw?.androidSdkInt ?: 0})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Provider: ${state.audioCapabilities?.providerName ?: "Unavailable"} • Battery: ${state.batteryPercent}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    events.take(4).forEach { ev ->
                        Text(
                            text = "• [${ev.category}] ${ev.code}: ${ev.summary}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    state.validationReport?.checks?.forEach { chk ->
                        Text(
                            text = "• [${chk.outcome.name}] ${if (isFa) chk.titleFa else chk.titleEn}: ${chk.evidence}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    RavaReferenceRow(
                        title = if (isFa) "اشکال‌زدایی بی‌سیم و سازگاری صدا" else "Wireless Debugging & Audio Audit",
                        showDivider = false,
                        onClick = onOpenWirelessDebugging,
                    ) {
                        RavaForwardArrow()
                    }
                    RavaHairlineDivider()
                }
            }

            RavaReferenceRow(
                title = if (isFa) "راهنمای باتری" else "Battery Guide",
                icon = Icons.Rounded.KeyboardArrowDown,
                showDivider = false,
                onClick = onOpenBatteryGuide,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Screen 14 — اشتراک (rava+ Logo + Animated Bar Wave + Current Plan + Monthly/Yearly Radio + CTA)
 */
@Composable
fun SubscriptionScreen(
    settings: RavaSettings,
    isFa: Boolean,
    onBack: () -> Unit,
    onSelectPlan: (String) -> Unit,
    onViewPlans: () -> Unit,
    onRestorePurchase: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isFa) "اشتراک" else "Subscription",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(22.dp))

            RavaWordmark(fontSize = 54.sp, showPlus = true)
            Spacer(Modifier.height(10.dp))
            CenteredBarWaveformCanvas(height = 64.dp, barCount = 46)
            Spacer(Modifier.height(20.dp))

            RavaReferenceRow(title = if (isFa) "طرح فعلی" else "Current Plan") {
                Text(
                    text = if (isFa) "رایگان" else "Free",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            RavaReferenceRow(
                title = if (isFa) "ماهانه" else "Monthly",
                leadingContent = {
                    RavaRadioRing(selected = settings.selectedSubscriptionPlan == "MONTHLY")
                },
                onClick = { onSelectPlan("MONTHLY") },
            )

            RavaReferenceRow(
                title = if (isFa) "سالانه" else "Yearly",
                leadingContent = {
                    RavaRadioRing(selected = settings.selectedSubscriptionPlan == "YEARLY")
                },
                onClick = { onSelectPlan("YEARLY") },
            )

            Spacer(Modifier.height(28.dp))

            RavaPrimaryButton(
                text = if (isFa) "مشاهده طرح‌ها" else "View Plans",
                onClick = onViewPlans,
            )

            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRestorePurchase)
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RavaForwardArrow(tint = MaterialTheme.colorScheme.onBackground, size = 18.dp)
                Text(
                    text = if (isFa) "بازیابی خرید" else "Restore Purchase",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Screen 15 — درباره راوا (rava Wordmark + Glowing Sine Wave + Version + 4 Links)
 */
@Composable
fun AboutScreen(
    isFa: Boolean,
    onOpenSettings: () -> Unit,
    onOpenConnectionGuide: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenSupport: () -> Unit,
    onOpenTerms: () -> Unit,
) {
    val cleanVersion = BuildConfig.VERSION_NAME.substringBefore("-").split(".").take(2).joinToString(".")

    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showSettings = true, onOpenSettings = onOpenSettings)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isFa) "درباره راوا" else "About RAVA",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            Spacer(Modifier.height(28.dp))

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                SineGlowWaveformCanvas(modifier = Modifier.fillMaxWidth().height(98.dp))
                Box(modifier = Modifier.offset(y = (-10).dp)) {
                    RavaWordmark(fontSize = 40.sp)
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isFa) "نسخه ${cleanVersion.faDigits(true)}" else "Version $cleanVersion",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            Spacer(Modifier.height(34.dp))

            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                RavaReferenceRow(
                    title = if (isFa) "راهنمای اتصال" else "Connection Guide",
                    icon = Icons.Outlined.Link,
                    onClick = onOpenConnectionGuide,
                )
                RavaReferenceRow(
                    title = if (isFa) "پشتیبانی" else "Support",
                    icon = Icons.Outlined.HeadsetMic,
                    onClick = onOpenSupport,
                )
                RavaReferenceRow(
                    title = if (isFa) "حریم خصوصی" else "Privacy",
                    icon = Icons.Outlined.Shield,
                    onClick = onOpenPrivacy,
                )
                RavaReferenceRow(
                    title = if (isFa) "شرایط استفاده" else "Terms of Use",
                    icon = Icons.Outlined.Description,
                    showDivider = false,
                    onClick = onOpenTerms,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Screen 17 — ظاهر و زبان (Theme & Language Radio Sections)
 */
@Composable
fun AppearanceLanguageScreen(
    settings: RavaSettings,
    isFa: Boolean,
    onBack: () -> Unit,
    onSelectTheme: (String) -> Unit,
    onSelectLanguage: (String) -> Unit,
) {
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
                text = if (isFa) "ظاهر و زبان" else "Appearance & Language",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )

            Spacer(Modifier.height(26.dp))
            Text(
                text = if (isFa) "ظاهر" else "Appearance",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(10.dp))
            RavaHairlineDivider()

            RavaReferenceRow(title = if (isFa) "سیستم" else "System", onClick = { onSelectTheme("SYSTEM") }) {
                RavaRadioRing(selected = settings.darkModePreference == "SYSTEM")
            }
            RavaReferenceRow(title = if (isFa) "روشن" else "Light", onClick = { onSelectTheme("LIGHT") }) {
                RavaRadioRing(selected = settings.darkModePreference == "LIGHT")
            }
            RavaReferenceRow(title = if (isFa) "تیره" else "Dark", onClick = { onSelectTheme("DARK") }) {
                RavaRadioRing(selected = settings.darkModePreference == "DARK")
            }

            Spacer(Modifier.height(34.dp))
            Text(
                text = if (isFa) "زبان" else "Language",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(10.dp))
            RavaHairlineDivider()

            RavaReferenceRow(title = "فارسی", onClick = { onSelectLanguage("fa") }) {
                RavaRadioRing(selected = settings.languageTag != "en")
            }
            RavaReferenceRow(title = "English", onClick = { onSelectLanguage("en") }) {
                RavaRadioRing(selected = settings.languageTag == "en")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Screen 18 — راهنمای باتری (Electric Blue Battery Bolt Graphic + 3 Steps + Battery Settings CTA)
 */
@Composable
fun BatteryGuideScreen(
    isFa: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isFa) "راهنمای باتری" else "Battery Guide",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(30.dp))
            RavaBatteryBoltGraphic()
            Spacer(Modifier.height(26.dp))

            RavaHairlineDivider()
            RavaStepNumberRow("1".faDigits(isFa), if (isFa) "تنظیمات گوشی را باز کنید" else "Open Phone Settings")
            RavaStepNumberRow("2".faDigits(isFa), if (isFa) "راوا را انتخاب کنید" else "Select RAVA")
            RavaStepNumberRow("3".faDigits(isFa), if (isFa) "مصرف باتری را بررسی کنید" else "Set Battery to Unrestricted", showDivider = true)

            Spacer(Modifier.weight(1f))

            RavaPrimaryButton(
                text = if (isFa) "تنظیمات باتری" else "Battery Settings",
                onClick = {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    runCatching { context.startActivity(intent) }.onFailure {
                        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                    }
                },
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}
