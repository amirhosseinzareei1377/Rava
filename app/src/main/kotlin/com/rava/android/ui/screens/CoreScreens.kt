package com.rava.android.ui.screens

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rava.android.service.GatewayRuntimeState
import com.rava.android.ui.QrCodeBitmap
import com.rava.android.ui.components.CenteredBarWaveformCanvas
import com.rava.android.ui.components.ConnectedWaveformCanvas
import com.rava.android.ui.components.ConvergingWaveformCanvas
import com.rava.android.ui.components.RavaForwardArrow
import com.rava.android.ui.components.RavaHairlineDivider
import com.rava.android.ui.components.RavaPrimaryButton
import com.rava.android.ui.components.RavaReferenceRow
import com.rava.android.ui.components.RavaStatusDotText
import com.rava.android.ui.components.RavaStepNumberRow
import com.rava.android.ui.components.RavaTopBar
import com.rava.android.ui.theme.RavaBlue
import com.rava.android.ui.theme.RavaGreen
import com.rava.android.ui.theme.RavaOrange
import com.rava.android.ui.theme.faDigits
import com.rava.android.ui.theme.localizedTransportShort
import com.rava.core.data.db.PairedDeviceEntity
import com.rava.core.transport.TransportConnectionState
import kotlinx.coroutines.delay

/**
 * Screen 1 — اتصال به آیفون (Disconnected Home)
 */
@Composable
fun ConnectHomeScreen(
    isFa: Boolean,
    onOpenSettings: () -> Unit,
    onShowQrCode: () -> Unit,
    onOpenConnectionGuide: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showSettings = true, onOpenSettings = onOpenSettings)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isFa) "اتصال به آیفون" else "Connect to iPhone",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isFa) "راوا را روی هر دو گوشی باز کنید" else "Open RAVA on both phones",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.weight(1f))
        }
    }

    // Full-bleed edge-to-edge converging waveform overlaid smoothly in the center region
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        ConvergingWaveformCanvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(248.dp)
                .padding(bottom = 14.dp),
        )
    }

    // Bottom action area anchored precisely like Reference Screen 1
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (isFa) "روش اتصال" else "Connection method",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(14.dp))
            RavaPrimaryButton(
                text = if (isFa) "نمایش کد اتصال" else "Show Connection Code",
                leadingIcon = Icons.Rounded.QrCode2,
                showTrailingArrow = true,
                onClick = onShowQrCode,
            )
            Spacer(Modifier.height(22.dp))
            Text(
                text = if (isFa) "راهنمای اتصال" else "Connection Guide",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable(onClick = onOpenConnectionGuide)
                    .padding(vertical = 4.dp),
            )
        }
    }
}

/**
 * Screen 2 — اتصال به آیفون (QR Code + Live Countdown Timer)
 */
@Composable
fun PairingQrScreen(
    state: GatewayRuntimeState,
    isFa: Boolean,
    onBack: () -> Unit,
    onGenerateNewCode: () -> Unit,
    onProceedToConfirm: () -> Unit,
) {
    LaunchedEffect(Unit) {
        if (state.activePairingQrUri.isBlank()) {
            onGenerateNewCode()
        }
    }

    var remainingSec by remember(state.activePairingExpiresAtMs) {
        mutableLongStateOf(((state.activePairingExpiresAtMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L))
    }
    LaunchedEffect(state.activePairingExpiresAtMs) {
        while (state.activePairingExpiresAtMs > 0L) {
            val left = ((state.activePairingExpiresAtMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
            remainingSec = left
            if (left == 0L) break
            delay(1_000L)
        }
    }

    val qrBitmap = remember(state.activePairingQrUri) { QrCodeBitmap.generate(state.activePairingQrUri, 640) }
    val timerText = String.format("%02d:%02d", remainingSec / 60, remainingSec % 60).faDigits(isFa)

    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isFa) "اتصال به آیفون" else "Connect to iPhone",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(34.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White,
                modifier = Modifier
                    .size(252.dp)
                    .clickable(onClick = onProceedToConfirm),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "RAVA Pairing QR Code",
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            Spacer(Modifier.height(26.dp))

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = timerText,
                    style = MaterialTheme.typography.displayLarge,
                    color = RavaBlue,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                )
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isFa) "کد را با آیفون اسکن کنید" else "Scan this code with iPhone",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(28.dp))
            RavaHairlineDivider()
            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier
                    .clickable(onClick = onGenerateNewCode)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = if (isFa) "کد جدید" else "New Code",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Screen 3 — تأیید اتصال (6-Digit Cryptographic SAS Confirmation)
 */
@Composable
fun PairingConfirmScreen(
    state: GatewayRuntimeState,
    isFa: Boolean,
    onBack: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val rawSas = state.activePairingSasCode
    val formattedSas = if (rawSas.length == 6) {
        "${rawSas.substring(0, 3)} ${rawSas.substring(3, 6)}".faDigits(isFa)
    } else {
        "--- ---"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isFa) "تأیید اتصال" else "Confirm Pairing",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.weight(0.55f))

            CenteredBarWaveformCanvas(height = 62.dp, barCount = 48)
            Spacer(Modifier.height(12.dp))

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = formattedSas,
                    fontFamily = MaterialTheme.typography.displayLarge.fontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 52.sp,
                    letterSpacing = 3.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(12.dp))
            CenteredBarWaveformCanvas(height = 62.dp, barCount = 48)

            Spacer(Modifier.weight(0.95f))

            Text(
                text = if (isFa) "کد هر دو گوشی یکی است؟" else "Does this code match both phones?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(20.dp))
            RavaPrimaryButton(
                text = if (isFa) "تأیید اتصال" else "Confirm Connection",
                onClick = onConfirm,
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = if (isFa) "لغو" else "Cancel",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Spacer(Modifier.height(26.dp))
        }
    }
}

/**
 * Screen 4 — مجوزها (Real Runtime Permissions + Default Dialer Role)
 */
@Composable
fun PermissionsScreen(
    state: GatewayRuntimeState,
    isFa: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    val hw = state.compatibilityReport?.hardwareProfile

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { onRefresh() }

    val callPerms = remember {
        buildList {
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.ANSWER_PHONE_CALLS)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
                add(Manifest.permission.BLUETOOTH_SCAN)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }
    val contactsPerms = remember { arrayOf(Manifest.permission.READ_CONTACTS) }
    val smsPerms = remember {
        arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
    }

    val callsGranted = hw?.hasDefaultDialerRole == true
    val contactsGranted = hw?.hasContactsPermission == true
    val smsGranted = hw?.hasSmsPermissions == true

    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isFa) "مجوزها" else "Permissions",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isFa) "برای عملکرد کامل، مجوزهای زیر را بدهید" else "Grant these permissions for full functionality",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(34.dp))

            RavaReferenceRow(
                title = if (isFa) "تماس‌ها" else "Calls",
                icon = Icons.Outlined.Call,
                onClick = {
                    permissionLauncher.launch(callPerms)
                    val rm = context.getSystemService(RoleManager::class.java)
                    rm?.createRequestRoleIntent(RoleManager.ROLE_DIALER)?.let {
                        runCatching { context.startActivity(it) }
                    }
                },
            ) {
                if (callsGranted) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = RavaGreen, modifier = Modifier.size(22.dp))
                } else {
                    Text(if (isFa) "اجازه دادن" else "Allow", style = MaterialTheme.typography.titleMedium, color = RavaBlue)
                }
            }

            RavaReferenceRow(
                title = if (isFa) "مخاطبین" else "Contacts",
                icon = Icons.Outlined.Contacts,
                onClick = { permissionLauncher.launch(contactsPerms) },
            ) {
                if (contactsGranted) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = RavaGreen, modifier = Modifier.size(22.dp))
                } else {
                    Text(if (isFa) "اجازه دادن" else "Allow", style = MaterialTheme.typography.titleMedium, color = RavaBlue)
                }
            }

            RavaReferenceRow(
                title = if (isFa) "پیامک‌ها" else "Messages",
                icon = Icons.Outlined.ChatBubbleOutline,
                onClick = { permissionLauncher.launch(smsPerms) },
            ) {
                if (smsGranted) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = RavaGreen, modifier = Modifier.size(22.dp))
                } else {
                    Text(if (isFa) "اجازه دادن" else "Allow", style = MaterialTheme.typography.titleMedium, color = RavaBlue)
                }
            }

            Spacer(Modifier.weight(1f))

            RavaPrimaryButton(
                text = if (isFa) "ادامه" else "Continue",
                showTrailingArrow = true,
                onClick = onContinue,
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}

/**
 * Screen 5 — بررسی سازگاری (Live Real Compatibility & CellularAudioProvider Probe)
 */
@Composable
fun CompatibilityCheckScreen(
    state: GatewayRuntimeState,
    isFa: Boolean,
    onBack: () -> Unit,
    onRecheck: () -> Unit,
) {
    val hw = state.compatibilityReport?.hardwareProfile
    val linkReady = hw?.supportsWifiDirectOrNsd == true || hw?.supportsBlePeripheralMode == true
    val callControlReady = hw?.hasDefaultDialerRole == true || state.compatibilityReport != null
    val audioReady = state.audioCapabilities?.isBidirectionalCellularAudioSupported == true

    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isFa) "بررسی سازگاری" else "Compatibility Check",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isFa) "امکانات موردنیاز را بررسی می‌کنیم" else "Checking required device capabilities",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(30.dp))
            CenteredBarWaveformCanvas(height = 72.dp, barCount = 52)
            Spacer(Modifier.height(26.dp))

            RavaReferenceRow(title = if (isFa) "اتصال آیفون" else "iPhone Connection") {
                if (linkReady) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = RavaGreen, modifier = Modifier.size(22.dp))
                } else {
                    RavaStatusDotText(if (isFa) "در دسترس نیست" else "Unavailable", RavaOrange)
                }
            }

            RavaReferenceRow(title = if (isFa) "کنترل تماس" else "Call Control") {
                if (callControlReady) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = RavaGreen, modifier = Modifier.size(22.dp))
                } else {
                    RavaStatusDotText(if (isFa) "نیاز به مجوز" else "Needs Setup", RavaOrange)
                }
            }

            RavaReferenceRow(title = if (isFa) "صدای مکالمه" else "Call Audio") {
                if (audioReady) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = RavaGreen, modifier = Modifier.size(22.dp))
                } else {
                    RavaStatusDotText(if (isFa) "در دسترس نیست" else "Unavailable", RavaOrange)
                }
            }

            Spacer(Modifier.weight(1f))

            RavaPrimaryButton(
                text = if (isFa) "بررسی دوباره" else "Check Again",
                leadingIcon = Icons.Rounded.Refresh,
                onClick = onRecheck,
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}

/**
 * Screen 6 — داشبورد متصل (Live Connected iPhone / Active Gateway Screen)
 */
@Composable
fun ConnectedDashboardScreen(
    state: GatewayRuntimeState,
    pairedDevices: List<PairedDeviceEntity>,
    isFa: Boolean,
    onOpenSettings: () -> Unit,
    onCheckAudioIssue: () -> Unit,
) {
    val isConnected = state.transportConnectionState == TransportConnectionState.CONNECTED
    val deviceTitle = state.connectedIphoneName.ifBlank {
        pairedDevices.firstOrNull()?.deviceName.orEmpty().ifBlank {
            if (isFa) "درگاه راوا" else "RAVA Gateway"
        }
    }
    val transportLabel = localizedTransportShort(state.activeTransport, isFa)
    val connectionLine = if (isConnected) {
        if (isFa) "متصل از طریق $transportLabel" else "Connected via $transportLabel"
    } else if (state.gatewayRunning) {
        if (isFa) "آماده روی $transportLabel" else "Standby on $transportLabel"
    } else {
        if (isFa) "غیرفعال" else "Disconnected"
    }

    val hw = state.compatibilityReport?.hardwareProfile
    val callControlActive = hw?.hasDefaultDialerRole == true || state.gatewayRunning
    val audioActive = state.audioCapabilities?.isBidirectionalCellularAudioSupported == true
    val smsActive = hw?.hasSmsPermissions == true

    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showSettings = true, onOpenSettings = onOpenSettings)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = deviceTitle,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(6.dp))
            RavaStatusDotText(
                text = connectionLine,
                dotColor = if (isConnected) RavaGreen else RavaOrange,
                textColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(22.dp))

        // Full-bleed edge-to-edge live connected waveform in natural flow
        ConnectedWaveformCanvas(
            isActive = isConnected || state.gatewayRunning,
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp),
        )

        Spacer(Modifier.height(26.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            RavaReferenceRow(
                title = if (isFa) "کنترل تماس" else "Call Control",
                icon = Icons.Outlined.Call,
            ) {
                Text(
                    text = if (callControlActive) (if (isFa) "فعال" else "Active") else (if (isFa) "غیرفعال" else "Off"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            RavaReferenceRow(
                title = if (isFa) "صدای مکالمه" else "Call Audio",
                icon = Icons.Rounded.GraphicEq,
            ) {
                if (audioActive) {
                    Text(
                        text = if (isFa) "فعال" else "Active",
                        style = MaterialTheme.typography.bodyLarge,
                        color = RavaGreen,
                    )
                } else {
                    RavaStatusDotText(
                        text = if (isFa) "در دسترس نیست" else "Unavailable",
                        dotColor = RavaOrange,
                        textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            RavaReferenceRow(
                title = if (isFa) "پیامک" else "SMS",
                icon = Icons.Outlined.ChatBubbleOutline,
            ) {
                Text(
                    text = if (smsActive) (if (isFa) "فعال" else "Active") else (if (isFa) "غیرفعال" else "Off"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (smsActive) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(24.dp))

            Row(
                modifier = Modifier
                    .clickable(onClick = onCheckAudioIssue)
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RavaForwardArrow(tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 18.dp)
                Text(
                    text = if (isFa) "بررسی مشکل صدا" else "Check Audio Issue",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Screen 16 — راهنمای اتصال (Connection Guide)
 */
@Composable
fun ConnectionGuideScreen(
    isFa: Boolean,
    onBack: () -> Unit,
    onShowQrCode: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        RavaTopBar(showBack = true, onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isFa) "راهنمای اتصال" else "Connection Guide",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )

            Spacer(Modifier.height(32.dp))

            RavaStepNumberRow("1".faDigits(isFa), if (isFa) "راوا را در آیفون باز کنید" else "Open RAVA on your iPhone")
            RavaStepNumberRow("2".faDigits(isFa), if (isFa) "کد را اسکن کنید" else "Scan the QR code")
            RavaStepNumberRow("3".faDigits(isFa), if (isFa) "اتصال را تأیید کنید" else "Confirm the pairing code", showDivider = true)

            Spacer(Modifier.weight(1f))

            RavaPrimaryButton(
                text = if (isFa) "نمایش کد اتصال" else "Show Connection Code",
                onClick = onShowQrCode,
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}
