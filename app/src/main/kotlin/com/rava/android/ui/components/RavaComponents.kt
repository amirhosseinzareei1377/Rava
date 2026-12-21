package com.rava.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rava.android.ui.theme.RavaBlue

/**
 * Iconic lowercase bold-italic `rava` wordmark shown at top-right (RTL start) on all 18 screens.
 */
@Composable
fun RavaWordmark(
    fontSize: TextUnit = 23.sp,
    showPlus: Boolean = false,
    color: Color = MaterialTheme.colorScheme.onBackground,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = "rava",
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.ExtraBold,
                fontStyle = FontStyle.Italic,
                fontSize = fontSize,
                letterSpacing = (-0.8).sp,
                color = color,
            )
            if (showPlus) {
                Text(
                    text = "+",
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = (fontSize.value * 0.62f).sp,
                    color = RavaBlue,
                    modifier = Modifier.offset(x = 2.dp, y = (-4).dp),
                )
            }
        }
    }
}

/**
 * Exact reference top bar:
 * - RTL start (right): `rava` italic wordmark
 * - RTL end (left): either thin Settings gear icon OR thin back arrow
 */
@Composable
fun RavaTopBar(
    showBack: Boolean = false,
    showSettings: Boolean = false,
    onBack: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RavaWordmark(fontSize = 23.sp)

        when {
            showBack && onBack != null -> {
                IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            showSettings && onOpenSettings != null -> {
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            else -> Spacer(Modifier.size(36.dp))
        }
    }
}

@Composable
fun RavaHairlineDivider(
    modifier: Modifier = Modifier,
) {
    HorizontalDivider(
        modifier = modifier.fillMaxWidth(),
        thickness = 0.85.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/**
 * Minimalist hairline menu/status row matching all 18 reference screens:
 * RTL start (right): optional thin white icon + crisp label
 * RTL end (left): custom trailing slot (value, status dot, checkmark, arrow, radio, switch)
 */
@Composable
fun RavaReferenceRow(
    title: String,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onBackground,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(vertical = 17.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (leadingContent != null) {
                    leadingContent()
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = titleColor,
                )
            }
            Spacer(Modifier.width(12.dp))
            trailing()
        }
        if (showDivider) {
            RavaHairlineDivider()
        }
    }
}

@Composable
fun RavaForwardArrow(
    tint: Color = MaterialTheme.colorScheme.onBackground,
    size: Dp = 19.dp,
) {
    // In RTL, ArrowForward points LEFT (←) matching every reference screen
    Icon(
        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(size),
    )
}

@Composable
fun RavaStatusDotText(
    text: String,
    dotColor: Color,
    textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
        )
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
    }
}

/**
 * Exact reference radio ring: thin white hollow ring when unselected,
 * thick electric-blue ring with filled blue inner dot when selected.
 */
@Composable
fun RavaRadioRing(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 2.5.dp else 1.5.dp,
                color = if (selected) RavaBlue else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(RavaBlue),
            )
        }
    }
}

/**
 * Exact reference minimalist iOS-like pill toggle switch (Electric Blue active, slate inactive, crisp white thumb).
 */
@Composable
fun RavaPillSwitch(
    checked: Boolean,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit,
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) RavaBlue else Color(0xFF343844),
        label = "switchTrack",
    )
    // Use LTR inside switch track so thumb animation is consistent
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val thumbOffset by animateDpAsState(
            targetValue = if (checked) 22.dp else 2.dp,
            label = "switchThumb",
        )
        Box(
            modifier = modifier
                .size(width = 48.dp, height = 28.dp)
                .clip(CircleShape)
                .background(trackColor)
                .clickable { onCheckedChange(!checked) }
                .padding(2.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

/**
 * Exact reference electric-blue full-width primary CTA button (`#235CFF`, `16.dp` radius, `54.dp` height).
 */
@Composable
fun RavaPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    showTrailingArrow: Boolean = false,
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = RavaBlue,
            contentColor = Color.White,
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp),
    ) {
        if (leadingIcon != null && showTrailingArrow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(22.dp))
                    Text(text, style = MaterialTheme.typography.labelLarge)
                }
                RavaForwardArrow(tint = Color.White, size = 20.dp)
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (leadingIcon != null) {
                    Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                }
                Text(text, style = MaterialTheme.typography.labelLarge)
                if (showTrailingArrow) {
                    RavaForwardArrow(tint = Color.White, size = 19.dp)
                }
            }
        }
    }
}

/**
 * Numbered step circle (`۱`, `۲`, `۳`) in electric blue `#235CFF` used on Connection Guide & Battery Guide.
 */
@Composable
fun RavaStepNumberRow(
    numberText: String,
    title: String,
    showDivider: Boolean = true,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(RavaBlue),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = numberText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        if (showDivider) {
            RavaHairlineDivider()
        }
    }
}

/**
 * Screen 10 bordered 3-segment quality selector (`بالا` | `خودکار` | `اقتصادی`).
 */
@Composable
fun <T> RavaBorderedSegmentControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(46.dp)) {
            options.forEachIndexed { idx, (key, label) ->
                val isSelected = key == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(
                            if (isSelected) RoundedCornerShape(11.dp) else RoundedCornerShape(0.dp),
                        )
                        .background(if (isSelected) RavaBlue else Color.Transparent)
                        .clickable { onSelect(key) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onBackground,
                    )
                }
                if (idx < options.lastIndex && !isSelected && options[idx + 1].first != selected) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(46.dp)
                            .background(MaterialTheme.colorScheme.outline),
                    )
                }
            }
        }
    }
}
