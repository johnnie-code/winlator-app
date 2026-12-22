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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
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
    val context = LocalContext.current
    val chartReq by ControlStore.chartRequest.collectAsState()
    val chart by ControlStore.chart.collectAsState()
    val kronos by KronosStore.state.collectAsState()
    val kronosPredLen by KronosStore.predLen.collectAsState()
    val kronosAuto by KronosStore.autoOnBarClose.collectAsState()
    val kronosAccuracy by KronosStore.accuracy.collectAsState()
    val snap = ui.snapshot

    LaunchedEffect(Unit) {
        KronosStore.init(context.applicationContext)
    }
    DisposableEffect(Unit) {
        onDispose {
            KronosStore.cancelUiRequest()
        }
    }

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

    val kronosHasForecast = kronos.forecast.isNotEmpty()
    val kronosStale = kronosHasForecast && activeSymbol.isNotBlank() &&
        (!kronos.forSymbol.equals(activeSymbol, ignoreCase = true) ||
            !kronos.forTimeframe.equals(activeTf, ignoreCase = true))
    val ghostBars = if (kronosHasForecast && !kronosStale) kronos.forecast else emptyList()
    val kronosBand = if (ghostBars.isNotEmpty()) kronos.band else emptyList()
    val kronosBiasColor = when (kronos.bias.lowercase(Locale.US)) {
        "bullish" -> CrimsonPalette.SuccessGreen
        "bearish" -> CrimsonPalette.LossRed
        else -> CrimsonPalette.Amber
    }
    val accuracyKey = activeSymbol.trim().uppercase(Locale.US) + "|" + activeTf.trim().uppercase(Locale.US)
    val accuracyStats = kronosAccuracy[accuracyKey]

    var crosshairIdx by remember { mutableIntStateOf(-1) }
    LaunchedEffect(activeSymbol, activeTf) { crosshairIdx = -1 }

    // Auto-refresh at most once per newly closed bar, after a ~5s debounce.
    // The effect is cancelled when the chart key changes or the screen leaves
    // composition, and KronosStore dedupes overlapping / same-bar attempts.
    val lastBarOpenT = bars.lastOrNull()?.t ?: 0L
    LaunchedEffect(
        activeSymbol,
        activeTf,
        lastBarOpenT,
        kronosAuto,
        ui.online,
    ) {
        if (!kronosAuto) return@LaunchedEffect
        if (!ui.online || activeSymbol.isBlank() || activeTf.isBlank() || bars.size < 32 || lastBarOpenT <= 0L) {
            return@LaunchedEffect
        }
        delay(5000L)
        val latest = ControlStore.chart.value
        val freshBars = if (latest.symbol.equals(activeSymbol, ignoreCase = true) &&
            latest.timeframe.equals(activeTf, ignoreCase = true)
        ) latest.bars else bars
        if (freshBars.size < 32) return@LaunchedEffect
        KronosStore.ensureForecast(
            context = context.applicationContext,
            symbol = activeSymbol,
            timeframe = activeTf,
            bars = freshBars,
            silent = false,
            predLen = kronosPredLen,
        )
    }
    val inspectIdx = if (bars.isEmpty()) -1 else crosshairIdx.coerceIn(-1, bars.lastIndex)
    val inspectBar = when {
        inspectIdx in bars.indices -> bars[inspectIdx]
        bars.isNotEmpty() -> bars.last()
        else -> null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    style = MtType.titleMd.copy(
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = CrimsonPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = buildString {
                    append(activeTf)
                    if (bars.isNotEmpty()) append(" · ${bars.size} bars")
                    if (inspectIdx >= 0) append(" · crosshair")
                }
                Text(
                    text = sub,
                    style = MtType.numericXs.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                )
            }
            if (quote != null) {
                Column(horizontalAlignment = Alignment.End) {
                    val spread = quote.ask - quote.bid
                    Text(
                        text = "B ${chartFmt(quote.bid, digits)}  A ${chartFmt(quote.ask, digits)}",
                        style = MtType.numericXs.copy(
                            fontSize = 10.5.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = CrimsonPalette.TextPrimary,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .height(17.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(CrimsonPalette.Ink2)
                            .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "SPREAD ${chartFmt(if (spread < 0) 0.0 else spread, digits)}",
                            style = MtType.numericXs.copy(fontSize = 9.sp, lineHeight = 11.sp),
                            color = CrimsonPalette.TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Control row 1: symbol selector + timeframe chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (symbols.isNotEmpty()) {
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
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .width(1.dp)
                        .height(16.dp)
                        .background(CrimsonPalette.Hairline),
                )
            }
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

        // Control row 2: Kronos AI forecast + horizon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = "KRONOS",
                style = MtType.labelEyebrow.copy(fontSize = 8.5.sp, lineHeight = 10.sp),
                color = if (kronosStale) CrimsonPalette.TextMuted else CrimsonPalette.TextSecondary,
                maxLines = 1,
            )
            KronosActionButton(
                label = "Forecast",
                enabled = bars.isNotEmpty(),
                loading = kronos.loading,
                active = false,
                onClick = {
                    KronosStore.requestForecast(
                        context = context.applicationContext,
                        symbol = activeSymbol,
                        timeframe = activeTf,
                        bars = bars,
                        predLen = kronosPredLen,
                    )
                },
            )
            KronosActionButton(
                label = if (kronosAuto) "Auto ON" else "Auto OFF",
                enabled = true,
                loading = false,
                active = kronosAuto,
                onClick = { KronosStore.setAutoOnBarClose(!kronosAuto) },
            )
            KronosActionButton(
                label = "Clear",
                enabled = kronosHasForecast || kronos.error != null || kronos.loading,
                loading = false,
                active = false,
                onClick = { KronosStore.clearForecast() },
            )
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .width(1.dp)
                    .height(16.dp)
                    .background(CrimsonPalette.Hairline),
            )
            Text(
                text = "HORIZON",
                style = MtType.labelEyebrow.copy(fontSize = 8.5.sp, lineHeight = 10.sp),
                color = CrimsonPalette.TextMuted,
                maxLines = 1,
            )
            listOf(12, 24, 48).forEach { len ->
                ChartPill(
                    text = len.toString(),
                    selected = len == kronosPredLen,
                    onClick = { KronosStore.setPredLen(len) },
                )
            }
            Text(
                text = "bars",
                style = MtType.numericXs.copy(fontSize = 9.sp),
                color = CrimsonPalette.TextMuted,
                maxLines = 1,
            )
        }

        // Kronos badge / model / errors
        if (kronosHasForecast || !kronos.error.isNullOrBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (kronosHasForecast) {
                    val biasLabel = when (kronos.bias.lowercase(Locale.US)) {
                        "bullish" -> "Bullish"
                        "bearish" -> "Bearish"
                        else -> "Neutral"
                    }
                    val pct = String.format(Locale.US, "%+.2f%%", kronos.expectedChangePct)
                    val conf = (kronos.confidence.coerceIn(0.0, 1.0) * 100.0).roundToInt()
                    val dim = if (kronosStale) 0.45f else 1f
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(CrimsonPalette.Ink2)
                            .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(9.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(kronosBiasColor.copy(alpha = dim)),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Kronos: $biasLabel · $pct · $conf% conf",
                            style = MtType.numericXs.copy(
                                fontSize = 10.5.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = kronosBiasColor.copy(alpha = dim),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (kronosStale) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "STALE",
                                style = MtType.labelChip.copy(fontSize = 8.sp, lineHeight = 10.sp),
                                color = CrimsonPalette.TextMuted,
                                maxLines = 1,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "CONF",
                                style = MtType.labelChip.copy(fontSize = 7.5.sp, lineHeight = 9.sp),
                                color = CrimsonPalette.TextMuted,
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .width(54.dp)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(CrimsonPalette.Ink3),
                            ) {
                                val frac = (kronos.confidence.coerceIn(0.0, 1.0)).toFloat()
                                if (frac > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac)
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(kronosBiasColor.copy(alpha = dim)),
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = "Model: ${kronos.model.ifBlank { "Kronos" }} · not financial advice" +
                            if (kronosStale) " · different chart" else "",
                        style = MtType.numericXs.copy(fontSize = 8.5.sp, lineHeight = 11.sp),
                        color = CrimsonPalette.TextMuted.copy(alpha = dim),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val kErr = kronos.error
                if (!kErr.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Kronos: $kErr",
                            style = MtType.bodySm.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                            color = CrimsonPalette.LossRed,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Retry",
                            style = MtType.labelChip.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (bars.isNotEmpty()) CrimsonPalette.Crimson else CrimsonPalette.TextMuted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = bars.isNotEmpty()) {
                                    KronosStore.requestForecast(
                                        context = context.applicationContext,
                                        symbol = activeSymbol,
                                        timeframe = activeTf,
                                        bars = bars,
                                        predLen = kronosPredLen,
                                    )
                                }
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }

        // Accuracy strip
        val accuracyText = if (accuracyStats != null && accuracyStats.evaluated > 0) {
            String.format(
                Locale.US,
                "Kronos accuracy · %s %s: %.0f%% hit · %.2f%% MAE · %d evaluated",
                accuracyStats.symbol.ifBlank { activeSymbol },
                accuracyStats.timeframe.ifBlank { activeTf },
                accuracyStats.directionHitRate,
                accuracyStats.maePct,
                accuracyStats.evaluated,
            )
        } else {
            "Accuracy: collecting… (forecasts are scored as bars close)"
        }
        Text(
            text = accuracyText,
            style = MtType.numericXs.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
            color = CrimsonPalette.TextMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )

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
                style = MtType.numericXs.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
                color = CrimsonPalette.TextSecondary,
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
        val gridColor = Color(0x12FFFFFF)
        val axisStyle = remember {
            TextStyle(
                color = CrimsonPalette.TextMuted,
                fontSize = 8.5.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
        val lastTagStyle = remember {
            TextStyle(
                color = CrimsonPalette.TextPrimary,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
        }
        val upColor = CrimsonPalette.Emerald
        val downColor = CrimsonPalette.Crimson
        val ghostUpColor = CrimsonPalette.Amber
        val ghostDownColor = CrimsonPalette.Crimson

        fun indexAt(x: Float): Int {
            if (bars.isEmpty() || canvasSize.width <= 0) return -1
            val plotW = canvasSize.width - leftPad - rightPad
            if (plotW <= 0f) return -1
            val totalSlots = bars.size + ghostBars.size
            val rel = ((x - leftPad) / plotW).coerceIn(0f, 0.9999f)
            val idx = (rel * totalSlots).toInt()
            return if (idx in bars.indices) idx else -1
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF101013))
                .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(12.dp)),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(bars.size, ghostBars.size, canvasSize) {
                        detectTapGestures { pos -> crosshairIdx = indexAt(pos.x) }
                    }
                    .pointerInput(bars.size, ghostBars.size, canvasSize) {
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
                if (ghostBars.isNotEmpty()) {
                    for (b in ghostBars) {
                        if (b.l.isFinite() && b.l > 0.0 && b.l < minP) minP = b.l
                        if (b.h.isFinite() && b.h > 0.0 && b.h > maxP) maxP = b.h
                    }
                    for (p in kronosBand) {
                        if (p.lo.isFinite() && p.lo > 0.0 && p.lo < minP) minP = p.lo
                        if (p.hi.isFinite() && p.hi > 0.0 && p.hi > maxP) maxP = p.hi
                    }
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
                // vertical grid + time labels (historical bars + forecast slots)
                val totalSlots = bars.size + ghostBars.size
                val step = if (totalSlots > 4) totalSlots / 4 else 1
                for (i in 0 until totalSlots step step) {
                    val x = plotLeft + (i + 0.5f) / totalSlots * plotW
                    drawLine(gridColor, Offset(x, plotTop), Offset(x, plotBottom), strokeWidth = 1f)
                    val ts = when {
                        i < bars.size -> bars[i].t
                        i - bars.size < ghostBars.size -> ghostBars[i - bars.size].t
                        else -> 0L
                    }
                    val label = chartFmtTime(ts)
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
                // volume separator
                drawLine(gridColor, Offset(plotLeft, priceBottom + 4f), Offset(plotRight, priceBottom + 4f), strokeWidth = 1f)

                val slot = plotW / totalSlots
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

                // Kronos forecast overlay: confidence cone + ghost candles
                if (ghostBars.isNotEmpty()) {
                    val dim = if (kronosStale) 0.3f else 1f
                    val ghostAlpha = 0.62f * dim
                    // divider between realized bars and forecast region
                    val divX = plotLeft + bars.size * slot
                    drawLine(
                        color = Color(0x33FFFFFF),
                        start = Offset(divX, plotTop),
                        end = Offset(divX, plotBottom),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 4f), 0f),
                    )
                    // confidence cone (p10..p90 close band) — amber, 12% alpha
                    val bandIndexByT = HashMap<Long, Int>(ghostBars.size * 2)
                    for (gi in ghostBars.indices) bandIndexByT[ghostBars[gi].t] = gi
                    val bandPts = ArrayList<Triple<Float, Float, Float>>(kronosBand.size)
                    for ((bi, p) in kronosBand.withIndex()) {
                        if (!p.lo.isFinite() || !p.hi.isFinite() || p.lo <= 0.0 || p.hi <= 0.0) continue
                        val gi = bandIndexByT[p.t] ?: bi.takeIf { it in ghostBars.indices } ?: continue
                        val x = plotLeft + (bars.size + gi + 0.5f) * slot
                        bandPts.add(Triple(x, yOf(p.hi), yOf(p.lo)))
                    }
                    if (bandPts.size >= 2) {
                        val cone = Path()
                        cone.moveTo(bandPts.first().first, bandPts.first().second)
                        for (k in 1 until bandPts.size) cone.lineTo(bandPts[k].first, bandPts[k].second)
                        for (k in bandPts.indices.reversed()) cone.lineTo(bandPts[k].first, bandPts[k].third)
                        cone.close()
                        drawPath(
                            path = cone,
                            color = CrimsonPalette.Amber.copy(alpha = 0.12f * dim),
                        )
                        val hiLine = Path()
                        hiLine.moveTo(bandPts.first().first, bandPts.first().second)
                        for (k in 1 until bandPts.size) hiLine.lineTo(bandPts[k].first, bandPts[k].second)
                        drawPath(
                            path = hiLine,
                            color = CrimsonPalette.Amber.copy(alpha = 0.40f * dim),
                            style = Stroke(width = 1f),
                        )
                        val loLine = Path()
                        loLine.moveTo(bandPts.first().first, bandPts.first().third)
                        for (k in 1 until bandPts.size) loLine.lineTo(bandPts[k].first, bandPts[k].third)
                        drawPath(
                            path = loLine,
                            color = CrimsonPalette.Amber.copy(alpha = 0.40f * dim),
                            style = Stroke(width = 1f),
                        )
                    }
                    // ghost forecast candles — amber (up) / vermilion (down), dashed
                    val ghostDash = PathEffect.dashPathEffect(floatArrayOf(3f, 3f), 0f)
                    for (j in ghostBars.indices) {
                        val b = ghostBars[j]
                        if (!b.o.isFinite() || !b.h.isFinite() || !b.l.isFinite() || !b.c.isFinite()) continue
                        val cx = plotLeft + (bars.size + j + 0.5f) * slot
                        val up = b.c >= b.o
                        val base = if (up) ghostUpColor else ghostDownColor
                        if (slot >= 2f) {
                            drawLine(
                                color = base.copy(alpha = ghostAlpha * 0.85f),
                                start = Offset(cx, yOf(b.h)),
                                end = Offset(cx, yOf(b.l)),
                                strokeWidth = (slot * 0.12f).coerceIn(1f, 1.6f),
                                pathEffect = ghostDash,
                                cap = StrokeCap.Round,
                            )
                        }
                        val top = minOf(yOf(b.o), yOf(b.c))
                        val bot = maxOf(yOf(b.o), yOf(b.c))
                        val bodyH = (bot - top).coerceAtLeast(1f)
                        drawRect(
                            color = base.copy(alpha = ghostAlpha * 0.28f),
                            topLeft = Offset(cx - bodyW * 0.5f, top),
                            size = Size(bodyW, bodyH),
                        )
                        drawRect(
                            color = base.copy(alpha = ghostAlpha),
                            topLeft = Offset(cx - bodyW * 0.5f, top),
                            size = Size(bodyW, bodyH),
                            style = Stroke(width = 1f, pathEffect = ghostDash),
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
                val tagH = 15f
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
                    topLeft = Offset(plotRight + 5f, tagY + 1.5f),
                    style = lastTagStyle,
                )
                // forecast terminal price tag
                if (ghostBars.isNotEmpty()) {
                    val fLast = ghostBars.last()
                    val fY = yOf(fLast.c)
                    drawLine(
                        color = kronosBiasColor.copy(alpha = 0.55f),
                        start = Offset(plotLeft, fY),
                        end = Offset(plotRight, fY),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 4f), 0f),
                    )
                    val fTagH = 15f
                    var fTagY = (fY - fTagH / 2f).coerceIn(0f, h - fTagH)
                    if (abs(fTagY - tagY) < tagH + 1f) {
                        fTagY = if (tagY < h * 0.5f) (tagY + tagH + 2f).coerceAtMost(h - fTagH)
                        else (tagY - fTagH - 2f).coerceAtLeast(0f)
                    }
                    drawRoundRect(
                        color = kronosBiasColor.copy(alpha = 0.9f),
                        topLeft = Offset(plotRight + 2f, fTagY),
                        size = Size(w - plotRight - 4f, fTagH),
                        cornerRadius = CornerRadius(3f, 3f),
                    )
                    drawText(
                        textMeasurer = measurer,
                        text = chartFmt(fLast.c, digits),
                        topLeft = Offset(plotRight + 5f, fTagY + 1.5f),
                        style = lastTagStyle,
                    )
                }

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
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Waiting for EA data…",
                        style = MtType.bodyMd.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = CrimsonPalette.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = if (activeSymbol.isBlank()) "Select a broker symbol" else "${activeSymbol} · ${activeTf} · ${chartReq.count} bars",
                        style = MtType.numericXs.copy(fontSize = 9.5.sp),
                        color = CrimsonPalette.TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun KronosActionButton(
    label: String,
    enabled: Boolean,
    loading: Boolean,
    active: Boolean,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> CrimsonPalette.Ink2.copy(alpha = 0.5f)
        active -> CrimsonPalette.Crimson.copy(alpha = 0.16f)
        else -> CrimsonPalette.Ink2
    }
    val border = when {
        !enabled -> CrimsonPalette.Hairline
        active -> CrimsonPalette.Crimson.copy(alpha = 0.6f)
        else -> CrimsonPalette.Hairline
    }
    val fg = when {
        !enabled -> CrimsonPalette.TextMuted
        active -> CrimsonPalette.Crimson
        else -> CrimsonPalette.TextSecondary
    }
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(7.dp))
            .pressScale(haptic = false, onClick = onClick)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    color = CrimsonPalette.Ember,
                    strokeWidth = 1.4.dp,
                )
                Text(
                    text = label,
                    style = MtType.labelChip.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Medium),
                    color = fg,
                    maxLines = 1,
                )
            }
        } else {
            Text(
                text = label,
                style = MtType.labelChip.copy(
                    fontSize = 9.5.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                ),
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ChartPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) CrimsonPalette.Ink3 else CrimsonPalette.Ink2
    val border = if (selected) CrimsonPalette.Crimson.copy(alpha = 0.55f) else CrimsonPalette.Hairline
    val fg = if (selected) CrimsonPalette.Crimson else CrimsonPalette.TextSecondary
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(7.dp))
            .pressScale(haptic = false, onClick = onClick)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MtType.numericXs.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp,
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
