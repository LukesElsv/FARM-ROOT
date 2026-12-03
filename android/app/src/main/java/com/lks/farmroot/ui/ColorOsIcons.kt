package com.lks.farmroot.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * 20 custom ColorOS 16 "Luminous Glass Squircle" vector icons for app UI chrome.
 * Bot custom emojis and script log/error formats remain untouched.
 */
enum class CosIcon(val gradStart: Color, val gradEnd: Color) {
    HOME(Color(0xFF4F8CFF), Color(0xFF2855D8)),
    BOTS(Color(0xFF8C6EFF), Color(0xFF5D3FD3)),
    LOGS(Color(0xFFFF9E44), Color(0xFFE6671B)),
    SETTINGS(Color(0xFF6B859E), Color(0xFF42586E)),
    PLAY(Color(0xFF34C759), Color(0xFF1F8E3D)),
    PAUSE(Color(0xFFFFB020), Color(0xFFE07C00)),
    ROCKET(Color(0xFF7B61FF), Color(0xFF4A36C9)),
    EMERGENCY_STOP(Color(0xFFFF4D4F), Color(0xFFC61D23)),
    TIMER_RESET(Color(0xFF22C3B8), Color(0xFF0E8B84)),
    DIAGNOSTICS(Color(0xFF2FD180), Color(0xFF159958)),
    QUIET(Color(0xFF7D66E8), Color(0xFF5339B8)),
    BLUETOOTH(Color(0xFF2E7BFF), Color(0xFF0F4ED4)),
    WIFI(Color(0xFF26B4FF), Color(0xFF0077CC)),
    TELEGRAM(Color(0xFF32B2F5), Color(0xFF1380C7)),
    NOTIFICATIONS(Color(0xFFFFB830), Color(0xFFE27D00)),
    KEY(Color(0xFFE09F4B), Color(0xFFB56E1A)),
    POWER_AUTO(Color(0xFF68D346), Color(0xFF2F9E1E)),
    TERMINAL(Color(0xFF3DD192), Color(0xFF188E5B)),
    BACKUP(Color(0xFF3A9EFF), Color(0xFF1C6CD6)),
    SHIELD(Color(0xFFFF6A4D), Color(0xFFD63222)),
    ARROW_UP(Color(0xFF4CA8FF), Color(0xFF1E75E6)),
    ARROW_DOWN(Color(0xFF6B859E), Color(0xFF435970)),
    EDIT(Color(0xFF9C7AFF), Color(0xFF6742D9)),
    DELETE(Color(0xFFFF5964), Color(0xFFC92836)),
    VPN(Color(0xFF5D54FF), Color(0xFF332BC7)),
    REBOOT_UI(Color(0xFF34A8FF), Color(0xFF176FD4)),
    REBOOT_SOFT(Color(0xFFFF9F2E), Color(0xFFD96F00)),
    REBOOT_HARD(Color(0xFFFF4D5A), Color(0xFFB81D2B))
}

@Composable
fun ColorOsIconBadge(
    icon: CosIcon,
    size: Dp = 26.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val cr = CornerRadius(w * 0.31f, w * 0.31f)
                val bgBrush = Brush.linearGradient(
                    colors = listOf(icon.gradStart, icon.gradEnd),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
                val highlightBrush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.34f), Color.Transparent),
                    startY = 0f,
                    endY = h * 0.55f
                )
                val highlightStroke = Stroke(width = (w * 0.045f).coerceAtLeast(1f))
                val innerSize = Size(w - 2f, h - 2f)
                onDrawBehind {
                    drawRoundRect(
                        brush = bgBrush,
                        topLeft = Offset.Zero,
                        size = this.size,
                        cornerRadius = cr
                    )
                    drawRoundRect(
                        brush = highlightBrush,
                        topLeft = Offset(1f, 1f),
                        size = innerSize,
                        cornerRadius = cr,
                        style = highlightStroke
                    )
                    drawCosGlyph(icon = icon, w = w, h = h, tint = Color.White)
                }
            }
    )
}

private fun DrawScope.drawCosGlyph(icon: CosIcon, w: Float, h: Float, tint: Color) {
    val sw = (w * 0.088f).coerceAtLeast(1.6f)
    val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val cx = w * 0.5f
    val cy = h * 0.5f

    when (icon) {
        CosIcon.HOME -> {
            val p = Path().apply {
                moveTo(w * 0.25f, h * 0.48f)
                lineTo(cx, h * 0.25f)
                lineTo(w * 0.75f, h * 0.48f)
                moveTo(w * 0.32f, h * 0.44f)
                lineTo(w * 0.32f, h * 0.73f)
                lineTo(w * 0.68f, h * 0.73f)
                lineTo(w * 0.68f, h * 0.44f)
            }
            drawPath(p, color = tint, style = stroke)
        }

        CosIcon.BOTS -> {
            // Minimal rounded bot head + antenna
            drawLine(tint, Offset(cx, h * 0.21f), Offset(cx, h * 0.31f), strokeWidth = sw, cap = StrokeCap.Round)
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.26f, h * 0.32f),
                size = Size(w * 0.48f, h * 0.40f),
                cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                style = stroke
            )
            drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.40f, h * 0.52f))
            drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.60f, h * 0.52f))
        }

        CosIcon.LOGS -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.28f, h * 0.24f),
                size = Size(w * 0.44f, h * 0.52f),
                cornerRadius = CornerRadius(w * 0.09f, w * 0.09f),
                style = stroke
            )
            drawLine(tint, Offset(w * 0.37f, h * 0.40f), Offset(w * 0.63f, h * 0.40f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.37f, h * 0.52f), Offset(w * 0.63f, h * 0.52f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.37f, h * 0.64f), Offset(w * 0.54f, h * 0.64f), sw, StrokeCap.Round)
        }

        CosIcon.SETTINGS -> {
            val rOuter = w * 0.23f
            drawCircle(tint, radius = w * 0.10f, center = Offset(cx, cy), style = stroke)
            drawCircle(tint, radius = rOuter, center = Offset(cx, cy), style = stroke)
            for (i in 0 until 6) {
                val a = (i * 60.0) * Math.PI / 180.0
                val p1 = Offset(cx + cos(a).toFloat() * (rOuter - sw * 0.2f), cy + sin(a).toFloat() * (rOuter - sw * 0.2f))
                val p2 = Offset(cx + cos(a).toFloat() * (w * 0.31f), cy + sin(a).toFloat() * (w * 0.31f))
                drawLine(tint, p1, p2, sw, StrokeCap.Round)
            }
        }

        CosIcon.PLAY -> {
            val p = Path().apply {
                moveTo(w * 0.36f, h * 0.28f)
                lineTo(w * 0.73f, cy)
                lineTo(w * 0.36f, h * 0.72f)
                close()
            }
            drawPath(p, color = tint)
        }

        CosIcon.PAUSE -> {
            drawLine(tint, Offset(w * 0.39f, h * 0.30f), Offset(w * 0.39f, h * 0.70f), sw * 1.35f, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.61f, h * 0.30f), Offset(w * 0.61f, h * 0.70f), sw * 1.35f, StrokeCap.Round)
        }

        CosIcon.ROCKET -> {
            val p = Path().apply {
                moveTo(cx, h * 0.22f)
                lineTo(w * 0.65f, h * 0.44f)
                lineTo(w * 0.61f, h * 0.68f)
                lineTo(w * 0.39f, h * 0.68f)
                lineTo(w * 0.35f, h * 0.44f)
                close()
            }
            drawPath(p, color = tint, style = stroke)
            drawLine(tint, Offset(w * 0.43f, h * 0.76f), Offset(w * 0.57f, h * 0.76f), sw, StrokeCap.Round)
        }

        CosIcon.EMERGENCY_STOP -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.30f, h * 0.30f),
                size = Size(w * 0.40f, h * 0.40f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
            )
        }

        CosIcon.TIMER_RESET -> {
            drawArc(
                color = tint,
                startAngle = -60f,
                sweepAngle = 285f,
                useCenter = false,
                topLeft = Offset(w * 0.27f, h * 0.27f),
                size = Size(w * 0.46f, h * 0.46f),
                style = stroke
            )
            drawLine(tint, Offset(w * 0.62f, h * 0.24f), Offset(w * 0.71f, h * 0.34f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.71f, h * 0.34f), Offset(w * 0.58f, h * 0.37f), sw, StrokeCap.Round)
        }

        CosIcon.DIAGNOSTICS -> {
            val p = Path().apply {
                moveTo(w * 0.21f, cy)
                lineTo(w * 0.35f, cy)
                lineTo(w * 0.44f, h * 0.29f)
                lineTo(w * 0.56f, h * 0.71f)
                lineTo(w * 0.65f, cy)
                lineTo(w * 0.79f, cy)
            }
            drawPath(p, color = tint, style = stroke)
        }

        CosIcon.QUIET -> {
            drawArc(
                color = tint,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.31f, h * 0.28f),
                size = Size(w * 0.38f, h * 0.34f),
                style = stroke
            )
            drawLine(tint, Offset(w * 0.27f, h * 0.63f), Offset(w * 0.73f, h * 0.63f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.26f, h * 0.26f), Offset(w * 0.74f, h * 0.74f), sw, StrokeCap.Round)
        }

        CosIcon.BLUETOOTH -> {
            val p = Path().apply {
                moveTo(w * 0.37f, h * 0.36f)
                lineTo(w * 0.64f, h * 0.60f)
                lineTo(w * 0.49f, h * 0.75f)
                lineTo(w * 0.49f, h * 0.25f)
                lineTo(w * 0.64f, h * 0.40f)
                lineTo(w * 0.37f, h * 0.64f)
            }
            drawPath(p, color = tint, style = stroke)
        }

        CosIcon.WIFI -> {
            drawArc(tint, -135f, 90f, false, Offset(w * 0.21f, h * 0.33f), Size(w * 0.58f, h * 0.58f), style = stroke)
            drawArc(tint, -135f, 90f, false, Offset(w * 0.33f, h * 0.45f), Size(w * 0.34f, h * 0.34f), style = stroke)
            drawCircle(tint, radius = w * 0.055f, center = Offset(cx, h * 0.70f))
        }

        CosIcon.TELEGRAM -> {
            val p = Path().apply {
                moveTo(w * 0.23f, h * 0.49f)
                lineTo(w * 0.74f, h * 0.28f)
                lineTo(w * 0.63f, h * 0.72f)
                lineTo(w * 0.47f, h * 0.59f)
                close()
            }
            drawPath(p, color = tint, style = stroke)
            drawLine(tint, Offset(w * 0.47f, h * 0.59f), Offset(w * 0.71f, h * 0.31f), sw * 0.85f, StrokeCap.Round)
        }

        CosIcon.NOTIFICATIONS -> {
            val p = Path().apply {
                moveTo(w * 0.32f, h * 0.58f)
                lineTo(w * 0.32f, h * 0.44f)
                quadraticBezierTo(w * 0.32f, h * 0.27f, cx, h * 0.27f)
                quadraticBezierTo(w * 0.68f, h * 0.27f, w * 0.68f, h * 0.44f)
                lineTo(w * 0.68f, h * 0.58f)
                lineTo(w * 0.74f, h * 0.65f)
                lineTo(w * 0.26f, h * 0.65f)
                close()
            }
            drawPath(p, color = tint, style = stroke)
            drawCircle(tint, radius = w * 0.05f, center = Offset(cx, h * 0.74f))
        }

        CosIcon.KEY -> {
            drawCircle(tint, radius = w * 0.13f, center = Offset(w * 0.37f, cy), style = stroke)
            drawLine(tint, Offset(w * 0.50f, cy), Offset(w * 0.76f, cy), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.68f, cy), Offset(w * 0.68f, h * 0.62f), sw, StrokeCap.Round)
        }

        CosIcon.POWER_AUTO -> {
            val p = Path().apply {
                moveTo(w * 0.55f, h * 0.23f)
                lineTo(w * 0.33f, h * 0.53f)
                lineTo(w * 0.50f, h * 0.53f)
                lineTo(w * 0.45f, h * 0.77f)
                lineTo(w * 0.67f, h * 0.47f)
                lineTo(w * 0.50f, h * 0.47f)
                close()
            }
            drawPath(p, color = tint, style = stroke)
        }

        CosIcon.TERMINAL -> {
            val p = Path().apply {
                moveTo(w * 0.28f, h * 0.36f)
                lineTo(w * 0.46f, cy)
                lineTo(w * 0.28f, h * 0.64f)
            }
            drawPath(p, color = tint, style = stroke)
            drawLine(tint, Offset(w * 0.52f, h * 0.64f), Offset(w * 0.73f, h * 0.64f), sw, StrokeCap.Round)
        }

        CosIcon.BACKUP -> {
            drawArc(tint, 180f, 180f, false, Offset(w * 0.27f, h * 0.27f), Size(w * 0.46f, h * 0.30f), style = stroke)
            drawLine(tint, Offset(cx, h * 0.43f), Offset(cx, h * 0.73f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.39f, h * 0.62f), Offset(cx, h * 0.73f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.61f, h * 0.62f), Offset(cx, h * 0.73f), sw, StrokeCap.Round)
        }

        CosIcon.SHIELD -> {
            val p = Path().apply {
                moveTo(cx, h * 0.23f)
                lineTo(w * 0.72f, h * 0.33f)
                lineTo(w * 0.70f, h * 0.54f)
                quadraticBezierTo(w * 0.68f, h * 0.69f, cx, h * 0.77f)
                quadraticBezierTo(w * 0.32f, h * 0.69f, w * 0.30f, h * 0.54f)
                lineTo(w * 0.28f, h * 0.33f)
                close()
            }
            drawPath(p, color = tint, style = stroke)
        }

        CosIcon.ARROW_UP -> {
            drawLine(tint, Offset(cx, h * 0.72f), Offset(cx, h * 0.28f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.32f, h * 0.45f), Offset(cx, h * 0.28f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.68f, h * 0.45f), Offset(cx, h * 0.28f), sw, StrokeCap.Round)
        }

        CosIcon.ARROW_DOWN -> {
            drawLine(tint, Offset(cx, h * 0.28f), Offset(cx, h * 0.72f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.32f, h * 0.55f), Offset(cx, h * 0.72f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.68f, h * 0.55f), Offset(cx, h * 0.72f), sw, StrokeCap.Round)
        }

        CosIcon.EDIT -> {
            drawLine(tint, Offset(w * 0.30f, h * 0.70f), Offset(w * 0.68f, h * 0.32f), sw * 1.15f, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.28f, h * 0.74f), Offset(w * 0.73f, h * 0.74f), sw * 0.9f, StrokeCap.Round)
        }

        CosIcon.DELETE -> {
            drawLine(tint, Offset(w * 0.29f, h * 0.34f), Offset(w * 0.71f, h * 0.34f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.42f, h * 0.26f), Offset(w * 0.58f, h * 0.26f), sw, StrokeCap.Round)
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.34f, h * 0.36f),
                size = Size(w * 0.32f, h * 0.36f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                style = stroke
            )
        }

        CosIcon.VPN -> {
            drawArc(tint, -60f, 300f, false, Offset(w * 0.27f, h * 0.27f), Size(w * 0.46f, h * 0.46f), style = stroke)
            drawLine(tint, Offset(cx, h * 0.22f), Offset(cx, cy), sw * 1.1f, StrokeCap.Round)
        }

        CosIcon.REBOOT_UI -> {
            drawArc(tint, -45f, 270f, false, Offset(w * 0.27f, h * 0.27f), Size(w * 0.46f, h * 0.46f), style = stroke)
            drawLine(tint, Offset(w * 0.67f, h * 0.24f), Offset(w * 0.73f, h * 0.38f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.58f, h * 0.37f), Offset(w * 0.73f, h * 0.38f), sw, StrokeCap.Round)
        }

        CosIcon.REBOOT_SOFT -> {
            drawArc(tint, 20f, 140f, false, Offset(w * 0.26f, h * 0.26f), Size(w * 0.48f, h * 0.48f), style = stroke)
            drawArc(tint, 200f, 140f, false, Offset(w * 0.26f, h * 0.26f), Size(w * 0.48f, h * 0.48f), style = stroke)
            drawCircle(tint, radius = w * 0.06f, center = Offset(cx, cy))
        }

        CosIcon.REBOOT_HARD -> {
            drawArc(tint, -55f, 290f, false, Offset(w * 0.27f, h * 0.29f), Size(w * 0.46f, h * 0.46f), style = stroke)
            drawLine(tint, Offset(cx, h * 0.22f), Offset(cx, h * 0.47f), sw * 1.15f, StrokeCap.Round)
        }
    }
}

