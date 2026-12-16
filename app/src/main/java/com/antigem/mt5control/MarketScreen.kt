package com.antigem.mt5control

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class MarketSubTab(val label: String) {
    CHART("Chart"),
    WATCHLIST("Watchlist"),
    HISTORY("History"),
}

@Composable
fun MarketScreen(
    ui: UiState,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mt = MaterialTheme.mtColors
    val snap = ui.snapshot
    val quotes = snap?.quotes ?: emptyList()
    val bars = snap?.bars ?: emptyList()
    val history = snap?.history ?: emptyList()
    val positions = snap?.positions ?: emptyList()
    val alerts by ControlStore.priceAlerts.collectAsState()

    val activeSymbol = snap?.ea?.symbol?.ifBlank { null }
        ?: quotes.firstOrNull()?.symbol
        ?: "EURUSD"

    var subTab by remember { mutableStateOf(MarketSubTab.CHART) }
    var ticketSymbol by remember { mutableStateOf<String?>(null) }
    var ticketIsBuy by remember { mutableStateOf(true) }
    var alertQuote by remember { mutableStateOf<Quote?>(null) }

    ticketSymbol?.let { sym ->
        OrderTicketDialog(
            initialSymbol = sym,
            initialIsBuy = ticketIsBuy,
            quotes = quotes,
            account = snap?.account,
            onDismiss = { ticketSymbol = null },
            onSubmitted = { msg ->
                ticketSymbol = null
                onShowMessage(msg)
            },
        )
    }

    alertQuote?.let { q ->
        PriceAlertDialog(
            quote = q,
            existing = alerts.filter { it.symbol.equals(q.symbol, ignoreCase = true) },
            onAdd = { target, above ->
                ControlStore.addPriceAlert(q.symbol, target, above)
                onShowMessage("Alert set for ${q.symbol} @ $target")
                alertQuote = null
            },
            onClear = {
                ControlStore.removePriceAlertsForSymbol(q.symbol)
                onShowMessage("Cleared alerts for ${q.symbol}")
                alertQuote = null
            },
            onDismiss = { alertQuote = null },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
    ) {
        // Sub-tab pill switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MarketSubTab.entries.forEach { tab ->
                val selected = tab == subTab
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(CircleShape)
                        .clickable { subTab = tab },
                    shape = CircleShape,
                    color = if (selected) CrimsonPalette.Crimson else CrimsonPalette.GlassSurface,
                    border = BorderStroke(
                        1.dp,
                        if (selected) CrimsonPalette.Crimson else CrimsonPalette.GlassBorder,
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = tab.label,
                            style = MtType.labelChip.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) Color.White else mt.ink2,
                        )
                    }
                }
            }
        }

        when (subTab) {
            MarketSubTab.CHART -> ChartSubTab(
                symbol = activeSymbol,
                timeframe = snap?.ea?.timeframe?.ifBlank { "M15" } ?: "M15",
                bars = bars,
                quotes = quotes,
                positions = positions.filter { it.symbol.equals(activeSymbol, ignoreCase = true) },
                onQuickBuy = {
                    ticketIsBuy = true
                    ticketSymbol = activeSymbol
                },
                onQuickSell = {
                    ticketIsBuy = false
                    ticketSymbol = activeSymbol
                },
            )
            MarketSubTab.WATCHLIST -> WatchlistSubTab(
                quotes = quotes,
                alerts = alerts,
                onTapQuote = { q ->
                    ticketIsBuy = true
                    ticketSymbol = q.symbol
                },
                onToggleAlert = { q ->
                    alertQuote = q
                },
            )
            MarketSubTab.HISTORY -> HistorySubTab(
                history = history,
                currency = snap?.account?.currency ?: "USD",
                onExportCsv = {
                    exportHistoryCsv(context, history, onShowMessage)
                },
            )
        }
    }
}

@Composable
private fun ChartSubTab(
    symbol: String,
    timeframe: String,
    bars: List<OhlcBar>,
    quotes: List<Quote>,
    positions: List<Position>,
    onQuickBuy: () -> Unit,
    onQuickSell: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val activeQuote = quotes.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }

    var showEma20 by remember { mutableStateOf(true) }
    var showEma50 by remember { mutableStateOf(true) }
    var showRsi by remember { mutableStateOf(true) }
    var visibleCount by remember { mutableIntStateOf(40) }
    var panOffset by remember { mutableFloatStateOf(0f) }
    var crosshairIdx by remember { mutableIntStateOf(-1) }

    val ema20 = remember(bars) { computeEma(bars.map { it.c }, 20) }
    val ema50 = remember(bars) { computeEma(bars.map { it.c }, 50) }
    val rsi14 = remember(bars) { computeRsi(bars.map { it.c }, 14) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            GlassCard(accentGlow = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "$symbol · $timeframe",
                            style = MtType.titleLg,
                            color = mt.ink,
                        )
                        val bidStr = activeQuote?.bid?.toString()
                            ?: bars.lastOrNull()?.c?.toString()
                            ?: "—"
                        val askStr = activeQuote?.ask?.toString() ?: "—"
                        Text(
                            text = "Bid $bidStr  ·  Ask $askStr",
                            style = MtType.numericXs,
                            color = mt.ink2,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = CrimsonPalette.GlassSurface,
                            border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
                            modifier = Modifier.clickable {
                                visibleCount = (visibleCount - 10).coerceIn(15, 60)
                            },
                        ) {
                            Text(
                                text = "+",
                                style = MtType.titleMd,
                                color = mt.ink,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = CrimsonPalette.GlassSurface,
                            border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
                            modifier = Modifier.clickable {
                                visibleCount = (visibleCount + 10).coerceIn(15, 60)
                            },
                        ) {
                            Text(
                                text = "−",
                                style = MtType.titleMd,
                                color = mt.ink,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Indicator toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = showEma20,
                        onClick = { showEma20 = !showEma20 },
                        label = { Text("EMA 20", style = MtType.labelChip) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CrimsonPalette.Ember.copy(alpha = 0.25f),
                            selectedLabelColor = CrimsonPalette.Ember,
                        ),
                    )
                    FilterChip(
                        selected = showEma50,
                        onClick = { showEma50 = !showEma50 },
                        label = { Text("EMA 50", style = MtType.labelChip) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color.White.copy(alpha = 0.15f),
                            selectedLabelColor = Color.White,
                        ),
                    )
                    FilterChip(
                        selected = showRsi,
                        onClick = { showRsi = !showRsi },
                        label = { Text("RSI 14", style = MtType.labelChip) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CrimsonPalette.Crimson.copy(alpha = 0.25f),
                            selectedLabelColor = CrimsonPalette.Crimson,
                        ),
                    )
                }

                // Crosshair OHLC readout
                val inspectIdx = if (crosshairIdx in bars.indices) crosshairIdx else bars.lastIndex
                val inspectBar = bars.getOrNull(inspectIdx)
                if (inspectBar != null) {
                    val digits = activeQuote?.digits ?: 5
                    Text(
                        text = "O ${fmtDigits(inspectBar.o, digits)}  H ${fmtDigits(inspectBar.h, digits)}  " +
                            "L ${fmtDigits(inspectBar.l, digits)}  C ${fmtDigits(inspectBar.c, digits)}",
                        style = MtType.numericXs,
                        color = mt.ink2,
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (bars.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(CrimsonPalette.Obsidian),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Waiting for M15 bars from MT5Control EA…",
                            style = MtType.bodySm,
                            color = mt.ink3,
                        )
                    }
                } else {
                    val count = min(visibleCount, bars.size)
                    val maxOffset = (bars.size - count).coerceAtLeast(0)
                    val startIdx = (bars.size - count - panOffset.roundToInt()).coerceIn(0, maxOffset)
                    val endIdx = (startIdx + count).coerceAtMost(bars.size)
                    val slice = bars.subList(startIdx, endIdx)
                    val ema20Slice = ema20.subList(startIdx, endIdx)
                    val ema50Slice = ema50.subList(startIdx, endIdx)
                    val rsiSlice = rsi14.subList(startIdx, endIdx)

                    val bidPrice = activeQuote?.bid ?: bars.last().c

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (showRsi) 280.dp else 210.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(CrimsonPalette.Obsidian)
                            .pointerInput(bars.size, visibleCount) {
                                detectDragGestures(
                                    onDragEnd = { },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        panOffset = (panOffset + dragAmount.x / 18f)
                                            .coerceIn(0f, maxOffset.toFloat())
                                        val stepW = size.width / max(1, slice.size).toFloat()
                                        val localIdx = (change.position.x / stepW).toInt()
                                            .coerceIn(0, slice.lastIndex)
                                        crosshairIdx = startIdx + localIdx
                                    },
                                )
                            }
                            .pointerInput(bars.size, visibleCount) {
                                detectTapGestures { offset ->
                                    val stepW = size.width / max(1, slice.size).toFloat()
                                    val localIdx = (offset.x / stepW).toInt()
                                        .coerceIn(0, slice.lastIndex)
                                    crosshairIdx = startIdx + localIdx
                                }
                            },
                    ) {
                        val w = size.width
                        val totalH = size.height
                        val chartH = if (showRsi) totalH * 0.72f else totalH
                        val padV = 12.dp.toPx()
                        val usableH = (chartH - padV * 2f).coerceAtLeast(10f)

                        var minP = slice.minOf { it.l }
                        var maxP = slice.maxOf { it.h }
                        if (bidPrice > 0.0) {
                            minP = min(minP, bidPrice)
                            maxP = max(maxP, bidPrice)
                        }
                        val range = (maxP - minP).coerceAtLeast(1e-9)

                        fun yForPrice(p: Double): Float =
                            padV + ((maxP - p) / range).toFloat() * usableH

                        // Subtle grid lines
                        for (g in 1..3) {
                            val gy = padV + usableH * (g / 4f)
                            drawLine(
                                color = Color(0x18FFFFFF),
                                start = Offset(0f, gy),
                                end = Offset(w, gy),
                                strokeWidth = 1f,
                            )
                        }

                        // Position Entry / SL / TP lines
                        positions.forEach { pos ->
                            if (pos.openPrice in minP..maxP) {
                                val ey = yForPrice(pos.openPrice)
                                drawLine(
                                    color = Color(0xAA38BDF8),
                                    start = Offset(0f, ey),
                                    end = Offset(w, ey),
                                    strokeWidth = 1.4.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                                )
                            }
                            if (pos.sl > 0.0 && pos.sl in minP..maxP) {
                                val sy = yForPrice(pos.sl)
                                drawLine(
                                    color = CrimsonPalette.LossRed.copy(alpha = 0.85f),
                                    start = Offset(0f, sy),
                                    end = Offset(w, sy),
                                    strokeWidth = 1.2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                                )
                            }
                            if (pos.tp > 0.0 && pos.tp in minP..maxP) {
                                val ty = yForPrice(pos.tp)
                                drawLine(
                                    color = CrimsonPalette.Emerald.copy(alpha = 0.85f),
                                    start = Offset(0f, ty),
                                    end = Offset(w, ty),
                                    strokeWidth = 1.2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                                )
                            }
                        }

                        // Candles
                        val stepW = w / max(1, slice.size).toFloat()
                        val bodyW = (stepW * 0.62f).coerceIn(2f, 22f)
                        slice.forEachIndexed { idx, bar ->
                            val cx = idx * stepW + stepW / 2f
                            val isBull = bar.c >= bar.o
                            val color = if (isBull) CrimsonPalette.Emerald else CrimsonPalette.Crimson
                            val yh = yForPrice(bar.h)
                            val yl = yForPrice(bar.l)
                            val yo = yForPrice(bar.o)
                            val yc = yForPrice(bar.c)
                            drawLine(
                                color = color,
                                start = Offset(cx, yh),
                                end = Offset(cx, yl),
                                strokeWidth = 1.4.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            val top = min(yo, yc)
                            val height = max(abs(yc - yo), 2f)
                            drawRect(
                                color = color,
                                topLeft = Offset(cx - bodyW / 2f, top),
                                size = Size(bodyW, height),
                            )
                        }

                        // EMA 20 & EMA 50 overlays
                        if (showEma20 && ema20Slice.size > 1) {
                            val p20 = Path()
                            ema20Slice.forEachIndexed { idx, v ->
                                val cx = idx * stepW + stepW / 2f
                                val cy = yForPrice(v)
                                if (idx == 0) p20.moveTo(cx, cy) else p20.lineTo(cx, cy)
                            }
                            drawPath(p20, CrimsonPalette.Ember, style = Stroke(width = 1.6.dp.toPx()))
                        }
                        if (showEma50 && ema50Slice.size > 1) {
                            val p50 = Path()
                            ema50Slice.forEachIndexed { idx, v ->
                                val cx = idx * stepW + stepW / 2f
                                val cy = yForPrice(v)
                                if (idx == 0) p50.moveTo(cx, cy) else p50.lineTo(cx, cy)
                            }
                            drawPath(p50, Color(0xFFD1D5DB), style = Stroke(width = 1.4.dp.toPx()))
                        }

                        // Dashed Bid line
                        val bidY = yForPrice(bidPrice)
                        drawLine(
                            color = CrimsonPalette.Ember.copy(alpha = 0.9f),
                            start = Offset(0f, bidY),
                            end = Offset(w, bidY),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                        )

                        // Crosshair vertical line
                        if (crosshairIdx in startIdx until endIdx) {
                            val local = crosshairIdx - startIdx
                            val cx = local * stepW + stepW / 2f
                            drawLine(
                                color = Color(0x66FFFFFF),
                                start = Offset(cx, 0f),
                                end = Offset(cx, totalH),
                                strokeWidth = 1f,
                            )
                        }

                        // RSI(14) sub-panel
                        if (showRsi && rsiSlice.size > 1) {
                            val rsiTop = chartH + 6.dp.toPx()
                            val rsiH = (totalH - rsiTop - 8.dp.toPx()).coerceAtLeast(10f)
                            drawLine(
                                color = Color(0x33FFFFFF),
                                start = Offset(0f, chartH),
                                end = Offset(w, chartH),
                                strokeWidth = 1f,
                            )
                            val y70 = rsiTop + rsiH * 0.30f
                            val y30 = rsiTop + rsiH * 0.70f
                            drawLine(
                                color = Color(0x33EF4444),
                                start = Offset(0f, y70),
                                end = Offset(w, y70),
                                strokeWidth = 1f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                            )
                            drawLine(
                                color = Color(0x3310B981),
                                start = Offset(0f, y30),
                                end = Offset(w, y30),
                                strokeWidth = 1f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                            )
                            val pRsi = Path()
                            rsiSlice.forEachIndexed { idx, r ->
                                val cx = idx * stepW + stepW / 2f
                                val cy = rsiTop + ((100.0 - r.coerceIn(0.0, 100.0)) / 100.0).toFloat() * rsiH
                                if (idx == 0) pRsi.moveTo(cx, cy) else pRsi.lineTo(cx, cy)
                            }
                            drawPath(pRsi, Color(0xFFA78BFA), style = Stroke(width = 1.5.dp.toPx()))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Quick Buy / Sell buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onQuickSell,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonPalette.Crimson,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(
                            text = "SELL ${activeQuote?.bid ?: ""}".trim(),
                            style = MtType.buttonMd,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Button(
                        onClick = onQuickBuy,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonPalette.Emerald,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(
                            text = "BUY ${activeQuote?.ask ?: ""}".trim(),
                            style = MtType.buttonMd,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun WatchlistSubTab(
    quotes: List<Quote>,
    alerts: List<PriceAlert>,
    onTapQuote: (Quote) -> Unit,
    onToggleAlert: (Quote) -> Unit,
) {
    val mt = MaterialTheme.mtColors
    var query by remember { mutableStateOf("") }
    val filtered = remember(quotes, query) {
        if (query.isBlank()) quotes
        else quotes.filter { it.symbol.contains(query.trim(), ignoreCase = true) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search symbol (e.g. EURUSD, XAUUSD)…", color = mt.ink3) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CrimsonPalette.Ember,
                    unfocusedBorderColor = CrimsonPalette.GlassBorder,
                    focusedTextColor = mt.ink,
                    unfocusedTextColor = mt.ink,
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (filtered.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        text = if (quotes.isEmpty()) {
                            "No Market Watch quotes yet. Connect MT5Control EA to stream live quotes."
                        } else {
                            "No symbols match \"$query\"."
                        },
                        style = MtType.bodySm,
                        color = mt.ink2,
                    )
                }
            }
        } else {
            items(filtered, key = { it.symbol }) { q ->
                val hasAlert = alerts.any { it.symbol.equals(q.symbol, ignoreCase = true) }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CrimsonPalette.GlassSurface,
                    border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onTapQuote(q) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = q.symbol,
                                style = MtType.titleMd,
                                color = mt.ink,
                            )
                            Text(
                                text = "Spread ${q.spread} pts",
                                style = MtType.caption,
                                color = mt.ink3,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Bid ${fmtDigits(q.bid, q.digits)}",
                                style = MtType.numericSm,
                                color = CrimsonPalette.Emerald,
                            )
                            Text(
                                text = "Ask ${fmtDigits(q.ask, q.digits)}",
                                style = MtType.numericSm,
                                color = CrimsonPalette.Crimson,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Surface(
                            shape = CircleShape,
                            color = if (hasAlert) CrimsonPalette.Ember.copy(alpha = 0.22f) else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (hasAlert) CrimsonPalette.Ember else CrimsonPalette.GlassBorder,
                            ),
                            modifier = Modifier.clickable { onToggleAlert(q) },
                        ) {
                            Text(
                                text = if (hasAlert) "Alert On" else "Alert",
                                style = MtType.labelChip,
                                color = if (hasAlert) CrimsonPalette.Ember else mt.ink2,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun HistorySubTab(
    history: List<ClosedDeal>,
    currency: String,
    onExportCsv: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val totalNet = remember(history) { history.sumOf { it.profit + it.swap + it.commission } }
    val winCount = remember(history) { history.count { (it.profit + it.swap + it.commission) > 0.0 } }
    val winRate = if (history.isNotEmpty()) (winCount * 100.0 / history.size) else 0.0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            GlassCard(accentGlow = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "TRADE LEDGER (30D)",
                            style = MtType.labelEyebrow,
                            color = CrimsonPalette.Ember,
                        )
                        Text(
                            text = "${if (totalNet >= 0) "+" else ""}${String.format(Locale.US, "%.2f", totalNet)} $currency",
                            style = MtType.titleLg,
                            color = if (totalNet >= 0) CrimsonPalette.Emerald else CrimsonPalette.LossRed,
                        )
                        Text(
                            text = "${history.size} deals · Win rate ${String.format(Locale.US, "%.1f", winRate)}%",
                            style = MtType.caption,
                            color = mt.ink2,
                        )
                    }
                    OutlinedButton(
                        onClick = onExportCsv,
                        enabled = history.isNotEmpty(),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, CrimsonPalette.Ember.copy(alpha = 0.7f)),
                    ) {
                        Text("Export CSV", style = MtType.labelChip, color = CrimsonPalette.Ember)
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        text = "No closed deals in the last 30 days.",
                        style = MtType.bodySm,
                        color = mt.ink2,
                    )
                }
            }
        } else {
            items(history, key = { it.ticket }) { deal ->
                val net = deal.profit + deal.swap + deal.commission
                val netColor = if (net >= 0) CrimsonPalette.Emerald else CrimsonPalette.LossRed
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CrimsonPalette.GlassSurface,
                    border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${deal.symbol} · ${deal.type.uppercase(Locale.US)} ${deal.volume}L",
                                style = MtType.titleMd,
                                color = mt.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "#${deal.ticket} @ ${deal.price} · ${fmtDealTime(deal.ts)}",
                                style = MtType.caption,
                                color = mt.ink3,
                            )
                        }
                        Text(
                            text = "${if (net >= 0) "+" else ""}${String.format(Locale.US, "%.2f", net)}",
                            style = MtType.numericMd,
                            color = netColor,
                        )
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun PriceAlertDialog(
    quote: Quote,
    existing: List<PriceAlert>,
    onAdd: (Double, Boolean) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    var targetText by remember { mutableStateOf(fmtDigits(quote.bid, quote.digits)) }
    var above by remember { mutableStateOf(true) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = CrimsonPalette.GlassElevated,
            border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Price Alert · ${quote.symbol}",
                    style = MtType.titleLg,
                    color = mt.ink,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Current Bid: ${fmtDigits(quote.bid, quote.digits)}",
                    style = MtType.bodySm,
                    color = mt.ink2,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = above,
                        onClick = { above = true },
                        label = { Text("Crosses Above >=") },
                    )
                    FilterChip(
                        selected = !above,
                        onClick = { above = false },
                        label = { Text("Crosses Below <=") },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it },
                    label = { Text("Target Price") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (existing.isNotEmpty()) {
                        TextButton(onClick = onClear) {
                            Text("Clear (${existing.size})", color = CrimsonPalette.LossRed)
                        }
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = mt.ink2)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = {
                            val target = targetText.toDoubleOrNull()
                            if (target != null && target > 0.0) {
                                onAdd(target, above)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonPalette.Ember),
                    ) {
                        Text("Set Alert", color = Color.White)
                    }
                }
            }
        }
    }
}

private fun exportHistoryCsv(
    context: android.content.Context,
    history: List<ClosedDeal>,
    onShowMessage: (String) -> Unit,
) {
    try {
        val file = File(context.filesDir, "mt5_trade_history.csv")
        val sb = StringBuilder()
        sb.appendLine("Ticket,Symbol,Type,Volume,Price,Profit,Swap,Commission,Net,Timestamp")
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        for (d in history) {
            val net = d.profit + d.swap + d.commission
            val tsStr = if (d.ts > 0L) fmt.format(Date(d.ts)) else ""
            sb.appendLine("${d.ticket},${d.symbol},${d.type},${d.volume},${d.price},${d.profit},${d.swap},${d.commission},$net,$tsStr")
        }
        file.writeText(sb.toString())
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Export MT5 Trade History"))
    } catch (e: Exception) {
        onShowMessage("CSV export failed: ${e.message}")
    }
}

private fun computeEma(values: List<Double>, period: Int): List<Double> {
    if (values.isEmpty()) return emptyList()
    val k = 2.0 / (period + 1)
    val out = ArrayList<Double>(values.size)
    var ema = values.first()
    out.add(ema)
    for (i in 1 until values.size) {
        ema = values[i] * k + ema * (1.0 - k)
        out.add(ema)
    }
    return out
}

private fun computeRsi(values: List<Double>, period: Int): List<Double> {
    if (values.isEmpty()) return emptyList()
    val out = MutableList(values.size) { 50.0 }
    if (values.size <= period) return out
    var gain = 0.0
    var loss = 0.0
    for (i in 1..period) {
        val diff = values[i] - values[i - 1]
        if (diff >= 0) gain += diff else loss -= diff
    }
    var avgGain = gain / period
    var avgLoss = loss / period
    out[period] = if (avgLoss == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + avgGain / avgLoss)
    for (i in (period + 1) until values.size) {
        val diff = values[i] - values[i - 1]
        val g = if (diff > 0) diff else 0.0
        val l = if (diff < 0) -diff else 0.0
        avgGain = (avgGain * (period - 1) + g) / period
        avgLoss = (avgLoss * (period - 1) + l) / period
        out[i] = if (avgLoss == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + avgGain / avgLoss)
    }
    return out
}

private fun fmtDigits(v: Double, digits: Int): String =
    String.format(Locale.US, "%.${digits.coerceIn(0, 8)}f", v)

private fun fmtDealTime(ts: Long): String {
    if (ts <= 0L) return "—"
    return SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(ts))
}
