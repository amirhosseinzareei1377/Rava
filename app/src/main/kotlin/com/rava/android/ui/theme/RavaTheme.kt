package com.rava.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.rava.android.R
import com.rava.core.protocol.proto.TransportMode

// Exact reference design palette — Matte OLED Black + Electric Cobalt Blue
val RavaOledBlack = Color(0xFF0A0B0E)
val RavaOledSurface = Color(0xFF111318)
val RavaHairlineDark = Color(0xFF282B33)
val RavaBlue = Color(0xFF235CFF)
val RavaBlueBright = Color(0xFF316BFF)
val RavaBlueDeep = Color(0xFF1A47CC)
val RavaGreen = Color(0xFF22C55E)
val RavaOrange = Color(0xFFF59E0B)
val RavaCoralRed = Color(0xFFE0665E)
val RavaTextPrimaryDark = Color(0xFFF5F7FA)
val RavaTextSecondaryDark = Color(0xFF9EA4B0)

val VazirmatnFamily = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

private val RavaDarkColorScheme = darkColorScheme(
    primary = RavaBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF12234F),
    onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = RavaTextSecondaryDark,
    onSecondary = RavaOledBlack,
    background = RavaOledBlack,
    onBackground = RavaTextPrimaryDark,
    surface = RavaOledBlack,
    onSurface = RavaTextPrimaryDark,
    surfaceVariant = RavaOledSurface,
    onSurfaceVariant = RavaTextSecondaryDark,
    outline = Color(0xFF3A3F4B),
    outlineVariant = RavaHairlineDark,
    error = RavaCoralRed,
)

private val RavaLightColorScheme = lightColorScheme(
    primary = RavaBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6EEFF),
    onPrimaryContainer = Color(0xFF002066),
    secondary = Color(0xFF555E6F),
    onSecondary = Color.White,
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0A0B0E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0A0B0E),
    surfaceVariant = Color(0xFFF3F5F9),
    onSurfaceVariant = Color(0xFF646C7C),
    outline = Color(0xFFD0D6E2),
    outlineVariant = Color(0xFFE4E8F0),
    error = RavaCoralRed,
)

private val RavaTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = VazirmatnFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 52.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = VazirmatnFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 46.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = VazirmatnFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 36.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = VazirmatnFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = VazirmatnFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.5.sp,
        lineHeight = 24.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = VazirmatnFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = VazirmatnFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = VazirmatnFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = VazirmatnFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
    ),
)

@Composable
fun RavaTheme(
    darkModePreference: String = "DARK",
    isRtl: Boolean = true,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (darkModePreference) {
        "LIGHT" -> false
        "DARK" -> true
        else -> isSystemInDarkTheme()
    }
    val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        MaterialTheme(
            colorScheme = if (darkTheme) RavaDarkColorScheme else RavaLightColorScheme,
            typography = RavaTypography,
            content = content,
        )
    }
}

fun String.faDigits(isFa: Boolean): String {
    if (!isFa) return this
    val fa = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    val sb = StringBuilder(length)
    for (ch in this) {
        when {
            ch in '0'..'9' -> sb.append(fa[ch - '0'])
            ch == '.' -> sb.append(',')
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

fun localizedTransportShort(mode: TransportMode, isFa: Boolean): String = when (mode) {
    TransportMode.LOCAL_WIFI -> if (isFa) "وای‌فای" else "Wi-Fi"
    TransportMode.BLE_GATT -> if (isFa) "بلوتوث" else "Bluetooth"
    TransportMode.INTERNET_WEBRTC -> if (isFa) "اینترنت" else "Internet"
    TransportMode.AUTOMATIC -> if (isFa) "خودکار" else "Auto"
    else -> if (isFa) "وای‌فای" else "Wi-Fi"
}
