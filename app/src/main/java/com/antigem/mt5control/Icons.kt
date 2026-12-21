package com.antigem.mt5control

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 34dp Day Red rounded square with three rising white bars + Solar Persimmon dot
 * ("signal bars at sunrise", DESIGN.md §4.5).
 */
@Composable
fun MtLogoIcon(modifier: Modifier = Modifier, size: Dp = 34.dp) {
    val red = MaterialTheme.colorScheme.primary
    val persimmon = MaterialTheme.colorScheme.secondary
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * (10f / 34f)
        drawRoundRect(
            color = red,
            cornerRadius = CornerRadius(r, r),
        )
        val barW = w * (3.6f / 34f)
        val gap = w * (2.6f / 34f)
        val startX = w * (8.5f / 34f)
        val baseY = h * (25.5f / 34f)
        val heights = listOf(h * (6f / 34f), h * (10f / 34f), h * (14f / 34f))
        heights.forEachIndexed { idx, bh ->
            val bx = startX + idx * (barW + gap)
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(bx, baseY - bh),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
        drawCircle(
            color = persimmon,
            radius = w * (2.4f / 34f),
            center = Offset(w * (24.5f / 34f), h * (8.8f / 34f)),
        )
    }
}

/** Decorative concentric rings clipped in hero card top-right corner (DESIGN.md §5). */
@Composable
fun SunPostmark(
    ringColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val cx = size.width * 0.92f
        val cy = size.height * 0.14f
        val radii = listOf(38.dp.toPx(), 60.dp.toPx(), 84.dp.toPx(), 108.dp.toPx())
        val strokeW = 1.5.dp.toPx()
        radii.forEach { radius ->
            drawCircle(
                color = ringColor,
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = strokeW),
            )
        }
    }
}

@Composable
fun DeskGridIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val pad = this.size.width * 0.14f
        val cell = (this.size.width - pad * 2f - this.size.width * 0.14f) / 2f
        val gap = this.size.width * 0.14f
        val r = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
        for (row in 0..1) {
            for (col in 0..1) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(pad + col * (cell + gap), pad + row * (cell + gap)),
                    size = Size(cell, cell),
                    cornerRadius = r,
                    style = stroke,
                )
            }
        }
    }
}

@Composable
fun SetupChecklistIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 2.dp.toPx()
        // Checkmark 1
        val check1 = Path().apply {
            moveTo(w * 0.15f, h * 0.30f)
            lineTo(w * 0.27f, h * 0.42f)
            lineTo(w * 0.44f, h * 0.22f)
        }
        drawPath(check1, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.54f, h * 0.32f), Offset(w * 0.85f, h * 0.32f), strokeWidth = sw, cap = StrokeCap.Round)
        // Checkmark 2
        val check2 = Path().apply {
            moveTo(w * 0.15f, h * 0.68f)
            lineTo(w * 0.27f, h * 0.80f)
            lineTo(w * 0.44f, h * 0.60f)
        }
        drawPath(check2, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.54f, h * 0.70f), Offset(w * 0.85f, h * 0.70f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun JobsDocIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 2.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.20f, h * 0.12f),
            size = Size(w * 0.60f, h * 0.76f),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            style = Stroke(width = sw, join = StrokeJoin.Round),
        )
        drawLine(color, Offset(w * 0.34f, h * 0.40f), Offset(w * 0.66f, h * 0.40f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.60f), Offset(w * 0.56f, h * 0.60f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun PowerIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 2.2.dp.toPx()
        drawArc(
            color = color,
            startAngle = -55f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(w * 0.18f, h * 0.20f),
            size = Size(w * 0.64f, h * 0.64f),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        drawLine(
            color = color,
            start = Offset(w * 0.50f, h * 0.12f),
            end = Offset(w * 0.50f, h * 0.46f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun CloseXIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 2.2.dp.toPx()
        drawLine(color, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun BoltIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.56f, h * 0.10f)
            lineTo(w * 0.22f, h * 0.56f)
            lineTo(w * 0.48f, h * 0.56f)
            lineTo(w * 0.42f, h * 0.90f)
            lineTo(w * 0.78f, h * 0.44f)
            lineTo(w * 0.52f, h * 0.44f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun FolderIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.9.dp.toPx()
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.24f)
            lineTo(w * 0.40f, h * 0.24f)
            lineTo(w * 0.48f, h * 0.34f)
            lineTo(w * 0.88f, h * 0.34f)
            lineTo(w * 0.88f, h * 0.78f)
            lineTo(w * 0.12f, h * 0.78f)
            close()
        }
        drawPath(path, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun CheckIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 2.2.dp.toPx()
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.52f)
            lineTo(w * 0.40f, h * 0.74f)
            lineTo(w * 0.82f, h * 0.26f)
        }
        drawPath(path, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun AlertTriangleIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.90f, h * 0.86f)
            lineTo(w * 0.10f, h * 0.86f)
            close()
        }
        drawPath(path, color = color)
        drawLine(
            color = Color.White,
            start = Offset(w * 0.50f, h * 0.38f),
            end = Offset(w * 0.50f, h * 0.60f),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = Color.White,
            radius = 1.1.dp.toPx(),
            center = Offset(w * 0.50f, h * 0.73f),
        )
    }
}

@Composable
fun LockIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 14.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.6.dp.toPx()
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.28f, h * 0.12f),
            size = Size(w * 0.44f, h * 0.40f),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.20f, h * 0.42f),
            size = Size(w * 0.60f, h * 0.46f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        )
    }
}

@Composable
fun CopyIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.8.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.32f, h * 0.28f),
            size = Size(w * 0.52f, h * 0.58f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = Stroke(width = sw, join = StrokeJoin.Round),
        )
        val back = Path().apply {
            moveTo(w * 0.66f, h * 0.24f)
            lineTo(w * 0.66f, h * 0.14f)
            lineTo(w * 0.18f, h * 0.14f)
            lineTo(w * 0.18f, h * 0.68f)
            lineTo(w * 0.28f, h * 0.68f)
        }
        drawPath(back, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun ExternalLinkIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.8.dp.toPx()
        val box = Path().apply {
            moveTo(w * 0.50f, h * 0.20f)
            lineTo(w * 0.20f, h * 0.20f)
            lineTo(w * 0.20f, h * 0.80f)
            lineTo(w * 0.80f, h * 0.80f)
            lineTo(w * 0.80f, h * 0.50f)
        }
        drawPath(box, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.48f, h * 0.52f), Offset(w * 0.84f, h * 0.16f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.60f, h * 0.16f), Offset(w * 0.84f, h * 0.16f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.84f, h * 0.16f), Offset(w * 0.84f, h * 0.40f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun MarketChartIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.9.dp.toPx()
        // Candlestick 1 (left)
        drawLine(color, Offset(w * 0.25f, h * 0.24f), Offset(w * 0.25f, h * 0.80f), strokeWidth = sw * 0.8f, cap = StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.16f, h * 0.38f),
            size = Size(w * 0.18f, h * 0.28f),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
        )
        // Candlestick 2 (middle)
        drawLine(color, Offset(w * 0.52f, h * 0.16f), Offset(w * 0.52f, h * 0.72f), strokeWidth = sw * 0.8f, cap = StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.43f, h * 0.26f),
            size = Size(w * 0.18f, h * 0.30f),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
        )
        // Candlestick 3 (right)
        drawLine(color, Offset(w * 0.79f, h * 0.30f), Offset(w * 0.79f, h * 0.86f), strokeWidth = sw * 0.8f, cap = StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.70f, h * 0.44f),
            size = Size(w * 0.18f, h * 0.26f),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
        )
    }
}

@Composable
fun ChartsCandlesIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.7.dp.toPx()
        // Candle 1 (filled, red/down)
        drawLine(color, Offset(w * 0.24f, h * 0.18f), Offset(w * 0.24f, h * 0.84f), strokeWidth = sw * 0.85f, cap = StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.14f, h * 0.36f),
            size = Size(w * 0.20f, h * 0.30f),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
        )
        // Candle 2 (outline, green/up)
        drawLine(color, Offset(w * 0.50f, h * 0.12f), Offset(w * 0.50f, h * 0.72f), strokeWidth = sw * 0.85f, cap = StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.40f, h * 0.26f),
            size = Size(w * 0.20f, h * 0.30f),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
            style = Stroke(width = sw * 0.8f),
        )
        // Candle 3 (filled)
        drawLine(color, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.76f, h * 0.88f), strokeWidth = sw * 0.85f, cap = StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.66f, h * 0.44f),
            size = Size(w * 0.20f, h * 0.26f),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
        )
    }
}

@Composable
fun PlusIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 2.dp.toPx()
        drawLine(color, Offset(w * 0.5f, h * 0.18f), Offset(w * 0.5f, h * 0.82f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.18f, h * 0.5f), Offset(w * 0.82f, h * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun ShieldIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.8.dp.toPx()
        val p = Path().apply {
            moveTo(w * 0.5f, h * 0.12f)
            lineTo(w * 0.84f, h * 0.26f)
            lineTo(w * 0.84f, h * 0.52f)
            cubicTo(w * 0.84f, h * 0.74f, w * 0.5f, h * 0.88f, w * 0.5f, h * 0.88f)
            cubicTo(w * 0.5f, h * 0.88f, w * 0.16f, h * 0.74f, w * 0.16f, h * 0.52f)
            lineTo(w * 0.16f, h * 0.26f)
            close()
        }
        drawPath(p, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun EditCodeIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.8.dp.toPx()
        // Left bracket <
        val left = Path().apply {
            moveTo(w * 0.34f, h * 0.28f)
            lineTo(w * 0.14f, h * 0.50f)
            lineTo(w * 0.34f, h * 0.72f)
        }
        drawPath(left, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Right bracket >
        val right = Path().apply {
            moveTo(w * 0.66f, h * 0.28f)
            lineTo(w * 0.86f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.72f)
        }
        drawPath(right, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Slash /
        drawLine(color, Offset(w * 0.56f, h * 0.24f), Offset(w * 0.44f, h * 0.76f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

/** Robot head glyph used by the Bots tab and bot cards. */
@Composable
fun BotIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.8.dp.toPx()
        // Antenna
        drawLine(
            color = color,
            start = Offset(w * 0.50f, h * 0.30f),
            end = Offset(w * 0.50f, h * 0.17f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
        drawCircle(color = color, radius = 1.5.dp.toPx(), center = Offset(w * 0.50f, h * 0.12f))
        // Head
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.18f, h * 0.32f),
            size = Size(w * 0.64f, h * 0.46f),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            style = Stroke(width = sw, join = StrokeJoin.Round),
        )
        // Eyes
        drawCircle(color = color, radius = 1.5.dp.toPx(), center = Offset(w * 0.37f, h * 0.53f))
        drawCircle(color = color, radius = 1.5.dp.toPx(), center = Offset(w * 0.63f, h * 0.53f))
        // Mouth
        drawLine(
            color = color,
            start = Offset(w * 0.40f, h * 0.68f),
            end = Offset(w * 0.60f, h * 0.68f),
            strokeWidth = sw * 0.9f,
            cap = StrokeCap.Round,
        )
        // Ears
        drawLine(color, Offset(w * 0.18f, h * 0.50f), Offset(w * 0.09f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.82f, h * 0.50f), Offset(w * 0.91f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

/** Bell glyph for the notification inbox action. */
@Composable
fun BellIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.8.dp.toPx()
        val bell = Path().apply {
            moveTo(w * 0.17f, h * 0.70f)
            cubicTo(w * 0.24f, h * 0.62f, w * 0.27f, h * 0.58f, w * 0.27f, h * 0.44f)
            cubicTo(w * 0.27f, h * 0.25f, w * 0.73f, h * 0.25f, w * 0.73f, h * 0.44f)
            cubicTo(w * 0.73f, h * 0.58f, w * 0.76f, h * 0.62f, w * 0.83f, h * 0.70f)
            close()
        }
        drawPath(bell, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(
            color = color,
            start = Offset(w * 0.50f, h * 0.20f),
            end = Offset(w * 0.50f, h * 0.14f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.38f, h * 0.70f),
            size = Size(w * 0.24f, h * 0.18f),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
    }
}

/** Four-point sparkle used for the Agent Access entry point. */
@Composable
fun AgentIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val spark = Path().apply {
            moveTo(w * 0.50f, h * 0.08f)
            lineTo(w * 0.60f, h * 0.40f)
            lineTo(w * 0.92f, h * 0.50f)
            lineTo(w * 0.60f, h * 0.60f)
            lineTo(w * 0.50f, h * 0.92f)
            lineTo(w * 0.40f, h * 0.60f)
            lineTo(w * 0.08f, h * 0.50f)
            lineTo(w * 0.40f, h * 0.40f)
            close()
        }
        drawPath(spark, color = color)
        drawCircle(color = color.copy(alpha = 0.85f), radius = 1.6.dp.toPx(), center = Offset(w * 0.82f, h * 0.20f))
    }
}
