package com.antigem.mt5control

import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class MarketSubTab(val label: String) {
    CHART("Chart"),
    WATCHLIST("Watchlist"),
    HISTORY("History"),
}

private enum class MarketCategory(val label: String) {
    FOREX("Forex"),
    METALS("Metals"),
    CRYPTO("Crypto"),
    INDICES("Indices"),
    ENERGIES("Energies"),
    OTHER("Other"),
}

private fun categoryOf(symbol: String): MarketCategory {
    val s = symbol.uppercase(Locale.US)
    return when {
        s.startsWith("XAU") || s.startsWith("XAG") ||
            s.contains("GOLD") || s.contains("SILVER") -> MarketCategory.METALS
        s.contains("BTC") || s.contains("ETH") || s.contains("XRP") ||
            s.contains("SOL") || s.contains("DOGE") || s.contains("LTC") ||
            s.contains("ADA") -> MarketCategory.CRYPTO
        s.contains("US30") || s.contains("US100") || s.contains("NAS") ||
            s.contains("SPX") || s.contains("GER") || s.contains("UK100") ||
            s.contains("JP225") || s.contains("DOW") || s.contains("US500") -> MarketCategory.INDICES
        s.contains("OIL") || s.contains("WTI") || s.contains("BRENT") ||
            s.contains("NGAS") || s.contains("XNG") -> MarketCategory.ENERGIES
        s.length == 6 && s.all { it in 'A'..'Z' } -> MarketCategory.FOREX
        else -> MarketCategory.OTHER
    }
}

@Composable
fun MarketScreen(
    ui: UiState,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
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
        SegmentedControl(
            options = MarketSubTab.entries,
            selected = subTab,
            onSelect = { subTab = it },
            label = { it.label },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            height = 32.dp,
        )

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

    val indicatorSelection = buildSet {
        if (showEma20) add("ema20")
        if (showEma50) add("ema50")
        if (showRsi) add("rsi")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            GlassCard(
                cornerRadius = 12.dp,
                accentGlow = false,
                contentPadding = PaddingValues(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "$symbol · $timeframe",
                            style = MtType.titleMd.copy(
                                fontSize = 14.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = CrimsonPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val bidStr = activeQuote?.bid?.toString()
                            ?: bars.lastOrNull()?.c?.toString()
                            ?: "—"
                        val askStr = activeQuote?.ask?.toString() ?: "—"
                        Text(
                            text = "Bid $bidStr · Ask $askStr",
                            style = MtType.numericXs.copy(fontSize = 9.5.sp),
                            color = CrimsonPalette.TextSecondary,
                            maxLines = 1,
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        ChartZoomButton(
                            label = "+",
                            onClick = { visibleCount = (visibleCount - 10).coerceIn(15, 60) },
                        )
                        ChartZoomButton(
                            label = "−",
                            onClick = { visibleCount = (visibleCount + 10).coerceIn(15, 60) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Indicator toggles
                FilterChipRow(
                    options = listOf(
                        ChipOption("ema20", "EMA 20"),
                        ChipOption("ema50", "EMA 50"),
                        ChipOption("rsi", "RSI 14"),
                    ),
                    selected = indicatorSelection,
                    onToggle = { key ->
                        when (key) {
                            "ema20" -> showEma20 = !showEma20
                            "ema50" -> showEma50 = !showEma50
                            "rsi" -> showRsi = !showRsi
                        }
                    },
                )

                // Crosshair OHLC readout
                val inspectIdx = if (crosshairIdx in bars.indices) crosshairIdx else bars.lastIndex
                val inspectBar = bars.getOrNull(inspectIdx)
                if (inspectBar != null) {
                    val digits = activeQuote?.digits ?: 5
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "O ${fmtDigits(inspectBar.o, digits)}  H ${fmtDigits(inspectBar.h, digits)}  " +
                            "L ${fmtDigits(inspectBar.l, digits)}  C ${fmtDigits(inspectBar.c, digits)}",
                        style = MtType.numericXs.copy(fontSize = 9.5.sp),
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (bars.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF101013))
                            .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Waiting for M15 bars from MT5Control EA…",
                            style = MtType.bodySm.copy(fontSize = 11.sp),
                            color = CrimsonPalette.TextMuted,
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
                    val chartShape = RoundedCornerShape(12.dp)

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (showRsi) 260.dp else 190.dp)
                            .clip(chartShape)
                            .background(Color(0xFF101013))
                            .border(1.dp, CrimsonPalette.Hairline, chartShape)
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
                                color = Color(0x14FFFFFF),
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

                Spacer(modifier = Modifier.height(8.dp))

                // Quick Sell / Buy buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MarketTradeButton(
                        text = "SELL ${activeQuote?.bid ?: ""}".trim(),
                        container = CrimsonPalette.Crimson,
                        onClick = onQuickSell,
                        modifier = Modifier.weight(1f),
                    )
                    MarketTradeButton(
                        text = "BUY ${activeQuote?.ask ?: ""}".trim(),
                        container = CrimsonPalette.Emerald,
                        onClick = onQuickBuy,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        item { Spacer(modifier = Modifier.height(6.dp)) }
    }
}

@Composable
private fun ChartZoomButton(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier = Modifier
            .size(width = 32.dp, height = 30.dp)
            .clip(shape)
            .background(CrimsonPalette.Ink3)
            .border(1.dp, CrimsonPalette.Hairline, shape)
            .pressScale(haptic = true, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MtType.numericSm.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
            color = CrimsonPalette.TextPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun MarketTradeButton(
    text: String,
    container: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(shape)
            .background(container)
            .pressScale(haptic = true, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MtType.buttonMd.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FilterToggleButton(
    activeCount: Int,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val active = activeCount > 0
    Box(
        modifier = Modifier
            .height(44.dp)
            .width(62.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(shape)
                .background(if (active) CrimsonPalette.CrimsonSoft else CrimsonPalette.Ink2)
                .border(
                    1.dp,
                    if (active) Color(0x88E5484D) else CrimsonPalette.Hairline,
                    shape,
                )
                .pressScale(haptic = true, onClick = onClick)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = if (active) "Filter $activeCount" else "Filter",
                style = MtType.labelChip.copy(fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold),
                color = if (active) CrimsonPalette.Crimson else CrimsonPalette.TextSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RemovableFilterChip(
    label: String,
    onRemove: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .height(26.dp)
            .clip(shape)
            .background(CrimsonPalette.CrimsonSoft)
            .border(1.dp, Color(0x88E5484D), shape)
            .pressScale(haptic = false, onClick = onRemove)
            .padding(start = 8.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MtType.labelChip.copy(fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Medium),
            color = CrimsonPalette.Crimson,
            maxLines = 1,
        )
        CloseXIcon(color = CrimsonPalette.Crimson, size = 10.dp)
    }
}

@Composable
private fun QuoteSparkline(
    quote: Quote,
    modifier: Modifier = Modifier,
) {
    val points = remember(quote.symbol, quote.bid, quote.ask) {
        val seed = quote.symbol.hashCode().toLong() * 31L +
            quote.bid.hashCode().toLong() * 17L +
            quote.ask.hashCode().toLong()
        val rnd = Random(seed)
        var v = if (quote.bid > 0.0) quote.bid else 1.0
        List(16) {
            v *= 1.0 + (rnd.nextDouble() - 0.5) * 0.004
            v
        }
    }
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minV = points.minOrNull() ?: return@Canvas
        val maxV = points.maxOrNull() ?: return@Canvas
        val range = (maxV - minV).takeIf { it > 1e-9 } ?: 1.0
        val path = Path()
        points.forEachIndexed { i, v ->
            val x = size.width * i / (points.size - 1).toFloat()
            val y = size.height - ((v - minV) / range).toFloat() * (size.height - 2f) - 1f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val rising = points.last() >= points.first()
        val color = if (rising) CrimsonPalette.Emerald else CrimsonPalette.Crimson
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun WatchlistSubTab(
    quotes: List<Quote>,
    alerts: List<PriceAlert>,
    onTapQuote: (Quote) -> Unit,
    onToggleAlert: (Quote) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var selectedCats by remember { mutableStateOf(setOf<MarketCategory>()) }
    var alertsOnly by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        delay(150)
        debouncedQuery = query
    }

    val filtered = remember(quotes, debouncedQuery, selectedCats, alertsOnly, alerts) {
        val q = debouncedQuery.trim()
        quotes.filter { quote ->
            val cat = categoryOf(quote.symbol)
            val matchesQuery = q.isEmpty() ||
                quote.symbol.contains(q, ignoreCase = true) ||
                cat.label.contains(q, ignoreCase = true)
            val matchesCat = selectedCats.isEmpty() || cat in selectedCats
            val matchesAlert = !alertsOnly ||
                alerts.any { it.symbol.equals(quote.symbol, ignoreCase = true) }
            matchesQuery && matchesCat && matchesAlert
        }
    }

    val hasActiveFilters = query.isNotBlank() || selectedCats.isNotEmpty() || alertsOnly
    val activeCount = selectedCats.size + if (alertsOnly) 1 else 0

    if (showFilterSheet) {
        FilterSheet(
            title = "Filter quotes",
            onDismiss = { showFilterSheet = false },
            onClear = {
                selectedCats = emptySet()
                alertsOnly = false
                query = ""
                showFilterSheet = false
            },
            onApply = { showFilterSheet = false },
            applyLabel = "Apply",
        ) {
            FilterSection(title = "Category") {
                FilterChipRow(
                    options = MarketCategory.entries.map { ChipOption(it, it.label) },
                    selected = selectedCats,
                    onToggle = { c ->
                        selectedCats = if (c in selectedCats) selectedCats - c else selectedCats + c
                    },
                )
            }
            FilterSection(title = "Alerts") {
                FilterChipRow(
                    options = listOf(ChipOption("alerts", "Has price alert")),
                    selected = if (alertsOnly) setOf("alerts") else emptySet(),
                    onToggle = { alertsOnly = !alertsOnly },
                )
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
        ) {
            SearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search symbol or category…",
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    FilterChipRow(
                        options = MarketCategory.entries.map { ChipOption(it, it.label) },
                        selected = selectedCats,
                        onToggle = { c ->
                            selectedCats = if (c in selectedCats) selectedCats - c else selectedCats + c
                        },
                    )
                }
                FilterToggleButton(activeCount = activeCount) { showFilterSheet = true }
            }
            if (hasActiveFilters) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    selectedCats.forEach { cat ->
                        RemovableFilterChip(cat.label) {
                            selectedCats = selectedCats - cat
                        }
                    }
                    if (alertsOnly) {
                        RemovableFilterChip("Has alert") { alertsOnly = false }
                    }
                    Box(
                        modifier = Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .pressScale(haptic = false) {
                                query = ""
                                selectedCats = emptySet()
                                alertsOnly = false
                            }
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Clear all",
                            style = MtType.labelChip.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = CrimsonPalette.Ember,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${filtered.size} of ${quotes.size} symbols",
                style = MtType.numericXs.copy(fontSize = 9.5.sp),
                color = CrimsonPalette.TextMuted,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(4.dp))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (filtered.isEmpty()) {
                item {
                    EmptyState(
                        title = if (quotes.isEmpty()) "No quotes yet" else "No symbols match",
                        subtitle = if (quotes.isEmpty()) {
                            "Connect MT5Control EA to stream live Market Watch quotes."
                        } else {
                            "Try a different search or clear the active filters."
                        },
                        actionLabel = if (hasActiveFilters) "Clear all" else null,
                        onAction = if (hasActiveFilters) {
                            {
                                query = ""
                                selectedCats = emptySet()
                                alertsOnly = false
                            }
                        } else {
                            null
                        },
                    )
                }
            } else {
                items(filtered, key = { it.symbol }) { q ->
                    val hasAlert = alerts.any { it.symbol.equals(q.symbol, ignoreCase = true) }
                    val shape = RoundedCornerShape(10.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(CrimsonPalette.Ink2)
                            .border(1.dp, CrimsonPalette.Hairline, shape)
                            .clickable { onTapQuote(q) }
                            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = q.symbol,
                                style = MtType.titleMd.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = CrimsonPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = categoryOf(q.symbol).label,
                                    style = MtType.caption.copy(fontSize = 9.sp, lineHeight = 11.sp),
                                    color = CrimsonPalette.TextMuted,
                                    maxLines = 1,
                                )
                                Box(
                                    modifier = Modifier
                                        .height(16.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(CrimsonPalette.Ink3)
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "${q.spread} pts",
                                        style = MtType.numericXs.copy(fontSize = 9.sp, lineHeight = 10.sp),
                                        color = CrimsonPalette.TextSecondary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        QuoteSparkline(
                            quote = q,
                            modifier = Modifier.size(width = 40.dp, height = 16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = fmtDigits(q.bid, q.digits),
                                style = MtType.numericXs.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = CrimsonPalette.Emerald,
                                maxLines = 1,
                            )
                            Text(
                                text = fmtDigits(q.ask, q.digits),
                                style = MtType.numericXs.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = CrimsonPalette.Crimson,
                                maxLines = 1,
                            )
                        }
                        IconAction(
                            contentDescription = if (hasAlert) "Price alert on for ${q.symbol}" else "Set price alert for ${q.symbol}",
                            onClick = { onToggleAlert(q) },
                            active = hasAlert,
                            size = 30.dp,
                            tint = if (hasAlert) CrimsonPalette.Ember else CrimsonPalette.TextSecondary,
                        ) { tint -> BellIcon(color = tint, size = 15.dp) }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(6.dp)) }
        }
    }
}

@Composable
private fun HistorySubTab(
    history: List<ClosedDeal>,
    currency: String,
    onExportCsv: () -> Unit,
) {
    val totalNet = remember(history) { history.sumOf { it.profit + it.swap + it.commission } }
    val winCount = remember(history) { history.count { (it.profit + it.swap + it.commission) > 0.0 } }
    val winRate = if (history.isNotEmpty()) (winCount * 100.0 / history.size) else 0.0

    var query by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var selectedCats by remember { mutableStateOf(setOf<MarketCategory>()) }
    var showFilterSheet by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        delay(150)
        debouncedQuery = query
    }

    val filtered = remember(history, debouncedQuery, selectedCats) {
        val q = debouncedQuery.trim()
        history.filter { deal ->
            val cat = categoryOf(deal.symbol)
            val matchesQuery = q.isEmpty() ||
                deal.symbol.contains(q, ignoreCase = true) ||
                deal.type.contains(q, ignoreCase = true) ||
                deal.ticket.toString().contains(q) ||
                cat.label.contains(q, ignoreCase = true)
            val matchesCat = selectedCats.isEmpty() || cat in selectedCats
            matchesQuery && matchesCat
        }
    }

    val hasActiveFilters = query.isNotBlank() || selectedCats.isNotEmpty()

    if (showFilterSheet) {
        FilterSheet(
            title = "Filter history",
            onDismiss = { showFilterSheet = false },
            onClear = {
                selectedCats = emptySet()
                query = ""
                showFilterSheet = false
            },
            onApply = { showFilterSheet = false },
            applyLabel = "Apply",
        ) {
            FilterSection(title = "Category") {
                FilterChipRow(
                    options = MarketCategory.entries.map { ChipOption(it, it.label) },
                    selected = selectedCats,
                    onToggle = { c ->
                        selectedCats = if (c in selectedCats) selectedCats - c else selectedCats + c
                    },
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            GlassCard(
                cornerRadius = 12.dp,
                accentGlow = false,
                contentPadding = PaddingValues(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TRADE LEDGER (30D)",
                            style = MtType.labelEyebrow.copy(fontSize = 8.5.sp, lineHeight = 11.sp),
                            color = CrimsonPalette.Ember,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${if (totalNet >= 0) "+" else ""}${String.format(Locale.US, "%.2f", totalNet)} $currency",
                            style = MtType.numericMd.copy(
                                fontSize = 17.sp,
                                lineHeight = 21.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = if (totalNet >= 0) CrimsonPalette.Emerald else CrimsonPalette.LossRed,
                            maxLines = 1,
                        )
                        Text(
                            text = "${history.size} deals · Win rate ${String.format(Locale.US, "%.1f", winRate)}%",
                            style = MtType.caption.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
                            color = CrimsonPalette.TextSecondary,
                            maxLines = 1,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlineButton(
                        text = "Export CSV",
                        onClick = onExportCsv,
                        enabled = history.isNotEmpty(),
                        height = 34.dp,
                        accent = CrimsonPalette.Ember,
                    )
                }
            }
        }

        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                SearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search symbol, side or ticket…",
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        FilterChipRow(
                            options = MarketCategory.entries.map { ChipOption(it, it.label) },
                            selected = selectedCats,
                            onToggle = { c ->
                                selectedCats = if (c in selectedCats) selectedCats - c else selectedCats + c
                            },
                        )
                    }
                    FilterToggleButton(activeCount = selectedCats.size) { showFilterSheet = true }
                }
                if (hasActiveFilters) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        selectedCats.forEach { cat ->
                            RemovableFilterChip(cat.label) {
                                selectedCats = selectedCats - cat
                            }
                        }
                        Box(
                            modifier = Modifier
                                .height(26.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .pressScale(haptic = false) {
                                    query = ""
                                    selectedCats = emptySet()
                                }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Clear all",
                                style = MtType.labelChip.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                color = CrimsonPalette.Ember,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${filtered.size} of ${history.size} deals",
                    style = MtType.numericXs.copy(fontSize = 9.5.sp),
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyState(
                    title = if (history.isEmpty()) "No closed deals" else "No deals match",
                    subtitle = if (history.isEmpty()) {
                        "Closed trades from the last 30 days appear here."
                    } else {
                        "Try a different search or clear the active filters."
                    },
                    actionLabel = if (hasActiveFilters) "Clear all" else null,
                    onAction = if (hasActiveFilters) {
                        {
                            query = ""
                            selectedCats = emptySet()
                        }
                    } else {
                        null
                    },
                )
            }
        } else {
            items(filtered, key = { it.ticket }) { deal ->
                val net = deal.profit + deal.swap + deal.commission
                val netColor = if (net >= 0) CrimsonPalette.Emerald else CrimsonPalette.LossRed
                val isBuy = deal.type.equals("buy", ignoreCase = true)
                val sideBg = if (isBuy) CrimsonPalette.EmeraldContainer else CrimsonPalette.LossContainer
                val sideFg = if (isBuy) CrimsonPalette.Emerald else CrimsonPalette.LossRed
                val shape = RoundedCornerShape(10.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(CrimsonPalette.Ink2)
                        .border(1.dp, CrimsonPalette.Hairline, shape)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .height(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(sideBg)
                            .padding(horizontal = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = deal.type.uppercase(Locale.US).ifBlank { "—" },
                            style = MtType.labelChip.copy(fontSize = 8.5.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold),
                            color = sideFg,
                            maxLines = 1,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${deal.symbol} · ${deal.volume}L",
                            style = MtType.titleMd.copy(
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = CrimsonPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "#${deal.ticket} @ ${deal.price} · ${fmtDealTime(deal.ts)}",
                            style = MtType.numericXs.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
                            color = CrimsonPalette.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${if (net >= 0) "+" else ""}${String.format(Locale.US, "%.2f", net)}",
                        style = MtType.numericSm.copy(
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = netColor,
                        maxLines = 1,
                    )
                }
            }
        }
        item { Spacer(modifier = Modifier.height(6.dp)) }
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
    var targetText by remember { mutableStateOf(fmtDigits(quote.bid, quote.digits)) }
    var above by remember { mutableStateOf(true) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF15151A),
            border = BorderStroke(1.dp, CrimsonPalette.Hairline),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Price Alert · ${quote.symbol}",
                    style = MtType.titleLg.copy(
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = CrimsonPalette.TextPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Current Bid: ${fmtDigits(quote.bid, quote.digits)}",
                    style = MtType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp),
                    color = CrimsonPalette.TextSecondary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedControl(
                    options = listOf(true, false),
                    selected = above,
                    onSelect = { above = it },
                    label = { if (it) "Above >=" else "Below <=" },
                    height = 32.dp,
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it },
                    label = { Text("Target Price", style = MtType.caption.copy(fontSize = 10.sp)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = MtType.numericSm.copy(fontSize = 12.sp, color = CrimsonPalette.TextPrimary),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CrimsonPalette.Crimson,
                        unfocusedBorderColor = CrimsonPalette.Hairline,
                        focusedTextColor = CrimsonPalette.TextPrimary,
                        unfocusedTextColor = CrimsonPalette.TextPrimary,
                        focusedContainerColor = CrimsonPalette.Ink2,
                        unfocusedContainerColor = CrimsonPalette.Ink2,
                        focusedLabelColor = CrimsonPalette.Crimson,
                        unfocusedLabelColor = CrimsonPalette.TextMuted,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (existing.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        OutlineButton(
                            text = "Clear (${existing.size})",
                            onClick = onClear,
                            height = 34.dp,
                            accent = CrimsonPalette.LossRed,
                            container = CrimsonPalette.LossContainer,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlineButton(
                        text = "Cancel",
                        onClick = onDismiss,
                        height = 38.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    PrimaryButton(
                        text = "Set Alert",
                        onClick = {
                            val target = targetText.toDoubleOrNull()
                            if (target != null && target > 0.0) {
                                onAdd(target, above)
                            }
                        },
                        height = 38.dp,
                        haptic = true,
                    )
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
