package com.antigem.mt5control

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ChartsScreen(
    ui: UiState,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val mt = MaterialTheme.mtColors
    val chartReq by ControlStore.chartRequest.collectAsState()
    val chart by ControlStore.chart.collectAsState()
    val snap = ui.snapshot

    val symbols = remember(snap, chartReq.symbol, chart.symbol) {
        val out = ArrayList<String>()
        fun add(sym: String) {
            val s = sym.trim()
            if (s.isNotEmpty() && out.none { it.equals(s, ignoreCase = true) }) out.add(s)
        }
        snap?.ea?.symbol?.let(::add)
        add(chartReq.symbol)
        add(chart.symbol)
        snap?.quotes?.forEach { add(it.symbol) }
        snap?.positions?.forEach { add(it.symbol) }
        out
    }

    val activeSymbol = chartReq.symbol.ifBlank {
        chart.symbol.ifBlank { snap?.ea?.symbol ?: "" }
    }
    val activeTf = chartReq.timeframe
    val bars = if (chart.symbol.equals(activeSymbol, ignoreCase = true) &&
        chart.timeframe.equals(activeTf, ignoreCase = true)
    ) chart.bars else emptyList()
    val quote = snap?.quotes?.firstOrNull { it.symbol.equals(activeSymbol, ignoreCase = true) }
    val digits = quote?.digits ?: chartSymbolDigits(activeSymbol)

    var crosshairIdx by remember { mutableIntStateOf(-1) }
    LaunchedEffect(activeSymbol, activeTf) { crosshairIdx = -1 }
    val inspectIdx = if (bars.isEmpty()) -1 else crosshairIdx.coerceIn(-1, bars.lastIndex)
    val inspectBar = when {
        inspectIdx in bars.indices -> bars[inspectIdx]
        bars.isNotEmpty() -> bars.last()
        else -> null
    }
    val timeLabels = remember(bars) { bars.map { chartFmtTime(it.t) } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header: symbol + live quote / spread
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeSymbol.ifBlank { "CHARTS" },
                    style = MtType.titleMd,
                    color = mt.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = buildString {
                    append(activeTf)
                    if (bars.isNotEmpty()) append("  ·  ${bars.size} bars")
                    if (inspectIdx >= 0) append("  ·  crosshair")
                }
                Text(
                    text = sub,
                    style = MtType.caption,
                    color = mt.ink3,
                    maxLines = 1,
                )
            }
            if (quote != null) {
                Column(horizontalAlignment = Alignment.End) {
                    val spread = quote.ask - quote.bid
                    Text(
                        text = "B ${chartFmt(quote.bid, digits)}   A ${chartFmt(quote.ask, digits)}",
                        style = MtType.numericXs.copy(fontSize = 11.sp),
                        color = mt.ink2,
                        maxLines = 1,
                    )
                    Text(
                        text = "SPREAD ${chartFmt(if (spread < 0) 0.0 else spread, digits)}",
                        style = MtType.numericXs.copy(fontSize = 10.sp),
                        color = mt.ink3,
                        maxLines = 1,
                    )
                }
            }
        }

        // Symbol selector
        if (symbols.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                symbols.forEach { sym ->
                    val selected = sym.equals(activeSymbol, ignoreCase = true)
                    ChartPill(
                        text = sym,
                        selected = selected,
                        onClick = {
                            ControlStore.setChartRequest(symbol = sym)
                            crosshairIdx = -1
                        },
                    )
                }
            }
        }

        // Timeframe chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CHART_TIMEFRAMES.forEach { tf ->
                ChartPill(
                    text = tf,
                    selected = tf == activeTf,
                    onClick = {
                        ControlStore.setChartRequest(timeframe = tf)
                        crosshairIdx = -1
                    },
                )
            }
        }

        // OHLCV readout
        val readout = if (inspectBar != null) {
            val d = chartFmtDigits(inspectBar.c, digits)
            val ts = if (inspectBar.t > 0L) chartFmtTime(inspectBar.t) else "--"
            "O ${chartFmt(inspectBar.o, d)}  H ${chartFmt(inspectBar.h, d)}  " +
                "L ${chartFmt(inspectBar.l, d)}  C ${chartFmt(inspectBar.c, d)}  " +
                "V ${inspectBar.v}  $ts"
        } else ""
        if (readout.isNotEmpty()) {
            Text(
                text = readout,
                style = MtType.numericXs.copy(fontSize = 10.sp),
                color = mt.ink2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Chart canvas
        val density = LocalDensity.current
        val leftPad = with(density) { 8.dp.toPx() }
        val rightPad = with(density) { 62.dp.toPx() }
        val topPad = with(density) { 10.dp.toPx() }
        val bottomPad = with(density) { 24.dp.toPx() }
        val measurer = rememberTextMeasurer()
        var canvasSize by remember { mutableStateOf(IntSize.Zero) }
        val gridColor = Color(0x14FFFFFF)
        val axisStyle = remember(mt.ink3) {
            TextStyle(color = mt.ink3, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
        }
        val lastTagStyle = remember {
            TextStyle(color = Color.White, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
        val upColor = mt.profit
        val downColor = mt.loss

        fun indexAt(x: Float): Int {
            if (bars.isEmpty() || canvasSize.width <= 0) return -1
            val plotW = canvasSize.width - leftPad - rightPad
            if (plotW <= 0f) return -1
            val rel = ((x - leftPad) / plotW).coerceIn(0f, 0.9999f)
            return (rel * bars.size).toInt().coerceIn(0, bars.lastIndex)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0B0B10))
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(18.dp)),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(bars.size, canvasSize) {
                        detectTapGestures { pos -> crosshairIdx = indexAt(pos.x) }
                    }
                    .pointerInput(bars.size, canvasSize) {
                        detectDragGestures(
                            onDragStart = { pos -> crosshairIdx = indexAt(pos.x) },
                            onDrag = { change, _ ->
                                change.consume()
                                crosshairIdx = indexAt(change.position.x)
                            },
                        )
                    },
            ) {
                val w = size.width
                val h = size.height
                val plotLeft = leftPad
                val plotRight = w - rightPad
                val plotTop = topPad
                val plotBottom = h - bottomPad
                val plotW = (plotRight - plotLeft).coerceAtLeast(1f)
                val totalH = (plotBottom - plotTop).coerceAtLeast(1f)
                val volH = totalH * 0.16f
                val priceBottom = plotBottom - volH - 6f
                val priceH = (priceBottom - plotTop).coerceAtLeast(1f)

                // grid + placeholder axis
                if (bars.isEmpty()) {
                    for (i in 0..4) {
                        val y = plotTop + totalH * i / 4f
                        drawLine(gridColor, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = 1f)
                    }
                    for (i in 0..3) {
                        val x = plotLeft + plotW * i / 3f
                        drawLine(gridColor, Offset(x, plotTop), Offset(x, plotBottom), strokeWidth = 1f)
                    }
                    return@Canvas
                }

                var minP = Double.MAX_VALUE
                var maxP = -Double.MAX_VALUE
                var maxV = 0L
                for (b in bars) {
                    if (b.l < minP) minP = b.l
                    if (b.h > maxP) maxP = b.h
                    if (b.v > maxV) maxV = b.v
                }
                if (!minP.isFinite() || !maxP.isFinite() || maxP <= minP) {
                    minP *= 0.999
                    maxP *= 1.001
                }
                val range = (maxP - minP).coerceAtLeast(1e-9)
                val pad = range * 0.06
                val lo = minP - pad
                val hi = maxP + pad
                val span = (hi - lo).coerceAtLeast(1e-9)
                fun yOf(price: Double): Float =
                    (priceBottom - ((price - lo) / span).toFloat() * priceH)

                // horizontal grid + price labels
                for (i in 0..4) {
                    val y = plotTop + priceH * i / 4f
                    drawLine(gridColor, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = 1f)
                    val price = hi - span * i / 4.0
                    drawText(
                        textMeasurer = measurer,
                        text = chartFmt(price, digits),
                        topLeft = Offset(plotRight + 5f, (y - 6f).coerceIn(0f, h - 12f)),
                        style = axisStyle,
                    )
                }
                // vertical grid + time labels
                val step = if (bars.size > 4) bars.size / 4 else 1
                var labelIdx = 0
                for (i in bars.indices step step) {
                    val x = plotLeft + (i + 0.5f) / bars.size * plotW
                    drawLine(gridColor, Offset(x, plotTop), Offset(x, plotBottom), strokeWidth = 1f)
                    if (labelIdx++ % 1 == 0) {
                        val label = timeLabels[i]
                        drawText(
                            textMeasurer = measurer,
                            text = label,
                            topLeft = Offset(
                                (x - 18f).coerceIn(plotLeft, (plotRight - 44f).coerceAtLeast(plotLeft)),
                                plotBottom + 5f,
                            ),
                            style = axisStyle,
                        )
                    }
                }
                // volume separator
                drawLine(gridColor, Offset(plotLeft, priceBottom + 4f), Offset(plotRight, priceBottom + 4f), strokeWidth = 1f)

                val slot = plotW / bars.size
                val bodyW = (slot * 0.62f).coerceIn(1f, 14f)
                val volTop = priceBottom + 6f
                val volDrawH = (plotBottom - volTop).coerceAtLeast(1f)

                for (i in bars.indices) {
                    val b = bars[i]
                    val cx = plotLeft + (i + 0.5f) * slot
                    val color = if (b.c >= b.o) upColor else downColor
                    // wick
                    if (slot >= 2f) {
                        drawLine(
                            color = color,
                            start = Offset(cx, yOf(b.h)),
                            end = Offset(cx, yOf(b.l)),
                            strokeWidth = (slot * 0.14f).coerceIn(1f, 2f),
                            cap = StrokeCap.Round,
                        )
                    }
                    // body
                    val yO = yOf(b.o)
                    val yC = yOf(b.c)
                    val top = minOf(yO, yC)
                    val bot = maxOf(yO, yC)
                    val bodyH = (bot - top).coerceAtLeast(1f)
                    drawRect(
                        color = color,
                        topLeft = Offset(cx - bodyW * 0.5f, top),
                        size = Size(bodyW, bodyH),
                    )
                    // volume
                    if (maxV > 0L && b.v > 0L) {
                        val vh = (b.v.toFloat() / maxV.toFloat()) * volDrawH
                        drawRect(
                            color = color.copy(alpha = 0.35f),
                            topLeft = Offset(cx - bodyW * 0.5f, plotBottom - vh),
                            size = Size(bodyW, vh),
                        )
                    }
                }

                // last price line + tag
                val last = bars.last()
                val lastY = yOf(last.c)
                val lastColor = if (last.c >= last.o) upColor else downColor
                drawLine(
                    color = lastColor.copy(alpha = 0.65f),
                    start = Offset(plotLeft, lastY),
                    end = Offset(plotRight, lastY),
                    strokeWidth = 1f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f),
                )
                val tagH = 16f
                val tagY = (lastY - tagH / 2f).coerceIn(0f, h - tagH)
                drawRoundRect(
                    color = lastColor,
                    topLeft = Offset(plotRight + 2f, tagY),
                    size = Size(w - plotRight - 4f, tagH),
                    cornerRadius = CornerRadius(3f, 3f),
                )
                drawText(
                    textMeasurer = measurer,
                    text = chartFmt(last.c, digits),
                    topLeft = Offset(plotRight + 5f, tagY + 2f),
                    style = lastTagStyle,
                )

                // crosshair
                if (inspectIdx in bars.indices) {
                    val b = bars[inspectIdx]
                    val cx = plotLeft + (inspectIdx + 0.5f) * slot
                    val cy = yOf(b.c)
                    val cross = Color(0xAAFFFFFF)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(3f, 3f), 0f)
                    drawLine(cross, Offset(cx, plotTop), Offset(cx, plotBottom), strokeWidth = 1f, pathEffect = dash)
                    drawLine(cross, Offset(plotLeft, cy), Offset(plotRight, cy), strokeWidth = 1f, pathEffect = dash)
                    drawCircle(cross, radius = 3.5f, center = Offset(cx, cy), style = Stroke(width = 1.5f))
                }
            }

            if (bars.isEmpty()) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Waiting for EA data…",
                        style = MtType.bodyMd.copy(fontWeight = FontWeight.Medium),
                        color = mt.ink2,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (activeSymbol.isBlank()) "Select a broker symbol" else "${activeSymbol} · ${activeTf} · ${chartReq.count} bars",
                        style = MtType.caption,
                        color = mt.ink3,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val bg = if (selected) CrimsonPalette.Crimson else Color(0x14FFFFFF)
    val border = if (selected) CrimsonPalette.Ember.copy(alpha = 0.8f) else Color(0x22FFFFFF)
    val fg = if (selected) Color.White else mt.ink2
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MtType.bodySm.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

private fun chartFmt(v: Double, digits: Int): String =
    String.format(Locale.US, "%.${digits.coerceIn(0, 8)}f", v)

private fun chartFmtDigits(v: Double, fallback: Int): Int {
    if (fallback in 0..8) return fallback
    val abs = abs(v)
    return when {
        abs >= 1000.0 -> 2
        abs >= 10.0 -> 3
        abs >= 1.0 -> 5
        else -> 5
    }
}

private fun chartFmtTime(ts: Long): String {
    if (ts <= 0L) return ""
    return SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(ts))
}

private fun chartSymbolDigits(symbol: String): Int {
    val s = symbol.uppercase(Locale.US)
    return when {
        s.contains("JPY") -> 3
        s.startsWith("XAU") || s.startsWith("XAG") -> 3
        s.contains("BTC") || s.contains("ETH") -> 2
        s.contains("VOLATILITY") || s.contains("BOOM") || s.contains("CRASH") || s.contains("STEP") -> 2
        else -> 5
    }
}
