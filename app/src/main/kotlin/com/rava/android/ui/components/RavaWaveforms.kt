package com.rava.android.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rava.android.ui.theme.RavaBlue
import com.rava.android.ui.theme.RavaBlueBright
import com.rava.android.ui.theme.RavaBlueDeep
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Screen 1 (Disconnected Home): Dual-side converging blue vertical bar waveform
 * sweeping symmetrically from both edges down to two glowing center dots.
 */
@Composable
fun ConvergingWaveformCanvas(
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(210.dp),
) {
    val transition = rememberInfiniteTransition(label = "convergingWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )

    Canvas(modifier = modifier) {
        val barCount = 69
        val midIndex = barCount / 2
        val gap = size.width / (barCount - 1)
        val centerY = size.height / 2f
        val barWidth = (gap * 0.44f).coerceIn(2.2f, 4.2f)
        val maxHalfHeight = size.height * 0.47f

        for (i in 0 until barCount) {
            val distFromCenter = abs(i - midIndex)
            if (distFromCenter <= 3) continue // Center open gap matching reference

            val t = ((distFromCenter - 4).toFloat() / (midIndex - 4).toFloat()).coerceIn(0f, 1f)
            val breath = 0.90f + 0.10f * sin(phase - t * 4.5f)
            val envelope = t.pow(2.15f) * breath
            val halfH = (maxHalfHeight * envelope).coerceAtLeast(2.2f)
            val x = i * gap

            if (distFromCenter == 4) {
                // Glowing tip dot on each side of the center gap
                drawCircle(
                    color = RavaBlueBright,
                    radius = barWidth * 1.15f,
                    center = Offset(x, centerY),
                )
            } else {
                val alpha = (0.48f + 0.52f * t).coerceIn(0.48f, 1f)
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            RavaBlueDeep.copy(alpha = alpha * 0.6f),
                            RavaBlueBright.copy(alpha = alpha),
                            RavaBlueDeep.copy(alpha = alpha * 0.6f),
                        ),
                        startY = centerY - halfH,
                        endY = centerY + halfH,
                    ),
                    start = Offset(x, centerY - halfH),
                    end = Offset(x, centerY + halfH),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * Screen 6 (Connected Dashboard): Full-width organic multi-peak vertical bar waveform.
 */
@Composable
fun ConnectedWaveformCanvas(
    isActive: Boolean = true,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(175.dp),
) {
    val transition = rememberInfiniteTransition(label = "connectedWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )

    Canvas(modifier = modifier) {
        val barCount = 72
        val gap = size.width / (barCount - 1)
        val centerY = size.height / 2f
        val barWidth = (gap * 0.44f).coerceIn(2.2f, 4.0f)
        val maxHalfHeight = size.height * 0.45f
        val activityGain = if (isActive) 1.0f else 0.45f

        for (i in 0 until barCount) {
            val u = i.toFloat() / (barCount - 1).toFloat() // 0..1
            // Two main harmonic peaks around 0.34 and 0.72 + smaller ripples matching reference
            val peak1 = exp(-((u - 0.34f) / 0.13f).pow(2)) * 0.98f
            val peak2 = exp(-((u - 0.73f) / 0.10f).pow(2)) * 0.62f
            val peak3 = exp(-((u - 0.11f) / 0.08f).pow(2)) * 0.34f
            val midBridge = exp(-((u - 0.54f) / 0.16f).pow(2)) * 0.36f
            val ripple = 0.84f + 0.16f * sin(phase + u * 16f) * sin(phase * 0.5f + u * 7f)

            val amp = ((peak1 + peak2 + peak3 + midBridge) * ripple * activityGain).coerceIn(0.03f, 1f)
            val halfH = (maxHalfHeight * amp).coerceAtLeast(2.2f)
            val x = i * gap

            drawLine(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        RavaBlueDeep.copy(alpha = 0.75f),
                        RavaBlueBright,
                        RavaBlueDeep.copy(alpha = 0.75f),
                    ),
                    startY = centerY - halfH,
                    endY = centerY + halfH,
                ),
                start = Offset(x, centerY - halfH),
                end = Offset(x, centerY + halfH),
                strokeWidth = barWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * Compact centered pulse waveform used on Compatibility, Confirm Pairing (top/bottom),
 * Audio Settings, and Subscription screens.
 */
@Composable
fun CenteredBarWaveformCanvas(
    height: Dp = 74.dp,
    barCount: Int = 55,
    dualPeak: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val transition = rememberInfiniteTransition(label = "centeredWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )

    Canvas(modifier = modifier.height(height)) {
        val gap = size.width / (barCount - 1)
        val centerY = size.height / 2f
        val barWidth = (gap * 0.44f).coerceIn(2.0f, 3.8f)
        val maxHalfHeight = size.height * 0.46f

        for (i in 0 until barCount) {
            val u = i.toFloat() / (barCount - 1).toFloat()
            val baseEnv = if (dualPeak) {
                exp(-((u - 0.28f) / 0.11f).pow(2)) * 0.95f +
                    exp(-((u - 0.70f) / 0.12f).pow(2)) * 0.85f +
                    exp(-((u - 0.50f) / 0.18f).pow(2)) * 0.30f
            } else {
                exp(-((u - 0.50f) / 0.11f).pow(2)) * 0.96f +
                    exp(-((u - 0.25f) / 0.08f).pow(2)) * 0.24f +
                    exp(-((u - 0.75f) / 0.08f).pow(2)) * 0.24f
            }
            val edgeFade = sin(u * PI).toFloat().coerceAtLeast(0f).pow(0.6f)
            val anim = 0.86f + 0.14f * sin(phase + u * 14f)
            val amp = (baseEnv * edgeFade * anim).coerceIn(0.02f, 1f)
            val halfH = (maxHalfHeight * amp).coerceAtLeast(1.8f)
            val x = i * gap

            if (amp < 0.06f) {
                drawCircle(color = RavaBlue.copy(alpha = 0.55f), radius = barWidth * 0.55f, center = Offset(x, centerY))
            } else {
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(RavaBlueDeep.copy(alpha = 0.65f), RavaBlueBright, RavaBlueDeep.copy(alpha = 0.65f)),
                        startY = centerY - halfH,
                        endY = centerY + halfH,
                    ),
                    start = Offset(x, centerY - halfH),
                    end = Offset(x, centerY + halfH),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * Screen 15 (About RAVA): Layered glowing smooth sine waves behind/below the centered `rava` logo.
 */
@Composable
fun SineGlowWaveformCanvas(
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(92.dp),
) {
    val transition = rememberInfiniteTransition(label = "sineGlow")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h * 0.56f
        val layers = listOf(
            Triple(0.38f, 1.0f, 3.2f),
            Triple(0.30f, 0.45f, 2.2f),
            Triple(0.22f, 0.22f, 1.6f),
            Triple(0.16f, 0.14f, 1.2f),
        )
        layers.forEachIndexed { idx, (ampFactor, alpha, strokePx) ->
            val path = Path()
            val steps = 120
            for (s in 0..steps) {
                val u = s.toFloat() / steps.toFloat()
                val x = u * w
                val env = sin(u * PI).toFloat().pow(1.2f)
                val y = midY + sin(u * 4.2f * PI + phase + idx * 0.45f).toFloat() * (h * ampFactor) * env
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = RavaBlueBright.copy(alpha = alpha),
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * Screen 18 (Battery Guide): Crisp electric-blue outlined battery with centered lightning bolt.
 */
@Composable
fun RavaBatteryBoltGraphic(
    modifier: Modifier = Modifier.size(width = 86.dp, height = 140.dp),
) {
    Canvas(modifier = modifier) {
        val stroke = 6.dp.toPx()
        val capW = size.width * 0.38f
        val capH = size.height * 0.08f
        val bodyTop = capH + stroke * 0.4f
        val bodyH = size.height - bodyTop - stroke * 0.5f

        // Battery terminal cap
        drawRoundRect(
            color = RavaBlue,
            topLeft = Offset((size.width - capW) / 2f, 0f),
            size = Size(capW, capH + 2.dp.toPx()),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )

        // Outer rounded rectangle
        drawRoundRect(
            color = RavaBlue,
            topLeft = Offset(stroke / 2f, bodyTop),
            size = Size(size.width - stroke, bodyH),
            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
            style = Stroke(width = stroke, join = StrokeJoin.Round),
        )

        // Centered lightning bolt
        val cx = size.width / 2f
        val cy = bodyTop + bodyH / 2f
        val bolt = Path().apply {
            moveTo(cx + 4.dp.toPx(), cy - 28.dp.toPx())
            lineTo(cx - 16.dp.toPx(), cy + 3.dp.toPx())
            lineTo(cx - 1.dp.toPx(), cy + 3.dp.toPx())
            lineTo(cx - 5.dp.toPx(), cy + 28.dp.toPx())
            lineTo(cx + 16.dp.toPx(), cy - 4.dp.toPx())
            lineTo(cx + 1.dp.toPx(), cy - 4.dp.toPx())
            close()
        }
        drawPath(path = bolt, color = RavaBlue)
    }
}

/**
 * Screen 9 (SIM Management): Clean 4-bar cellular signal indicator reflecting real signalLevel (0..4).
 */
@Composable
fun RavaSignalBarsGraphic(
    level: Int,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier.size(width = 24.dp, height = 18.dp),
) {
    Canvas(modifier = modifier) {
        val bars = 4
        val barW = 2.6.dp.toPx()
        val gap = (size.width - bars * barW) / (bars - 1)
        val clamped = level.coerceIn(0, 4)
        for (i in 0 until bars) {
            val hFrac = 0.28f + 0.24f * i
            val h = size.height * hFrac
            val x = i * (barW + gap) + barW / 2f
            drawLine(
                color = if (i < clamped) activeColor else inactiveColor,
                start = Offset(x, size.height),
                end = Offset(x, size.height - h),
                strokeWidth = barW,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * Screen 7 (Settings — Subscription row): Crisp thin-stroke crown icon matching Reference Screen 7.
 */
@Composable
fun RavaCrownIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(22.dp),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokePx = 1.8.dp.toPx()
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.78f)
            lineTo(w * 0.08f, h * 0.30f)
            lineTo(w * 0.32f, h * 0.52f)
            lineTo(w * 0.50f, h * 0.22f)
            lineTo(w * 0.68f, h * 0.52f)
            lineTo(w * 0.92f, h * 0.30f)
            lineTo(w * 0.88f, h * 0.78f)
            close()
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
