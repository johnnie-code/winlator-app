package com.antigem.mt5control

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.ArrayList
import java.util.Date
import java.util.Locale
import kotlin.math.*

/**
 * Standalone Kronos forecasting tab.
 *
 * Reads `KronosStore.state` / `.predLen` / `.autoOnBarClose` / `.accuracy` and
 * drives `KronosStore.requestForecast()` / `setAutoOnBarClose()`. Symbol,
 * timeframe and bars are taken from `ControlStore.chartRequest` /
 * `ControlStore.chart` so the tab works alongside (and independently of)
 * `ChartsScreen`.
 *
 * Public signature: `KronosScreen(onShowMessage: (String) -> Unit, modifier: Modifier)`.
 */
@Composable
fun KronosScreen(
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val chartReq by ControlStore.chartRequest.collectAsState()
    val chart by ControlStore.chart.collectAsState()
    val ui by ControlStore.ui.collectAsState()
    val kronos by KronosStore.state.collectAsState()
    val kronosPredLen by KronosStore.predLen.collectAsState()
    val kronosAuto by KronosStore.autoOnBarClose.collectAsState()
    val kronosAccuracy by KronosStore.accuracy.collectAsState()

    LaunchedEffect(Unit) {
        KronosStore.init(context.applicationContext)
    }
    DisposableEffect(Unit) {
        onDispose {
            KronosStore.cancelUiRequest()
        }
    }

    // ------------------------------------------------------------------
    // Symbol / timeframe / bars (shared with ChartsScreen via ControlStore)
    // ------------------------------------------------------------------
    val symbols = remember(chartReq.symbol, chart.symbol, kronos.forSymbol) {
        val out = ArrayList<String>()
        fun add(s: String) {
            val t = s.trim()
            if (t.isNotEmpty() && out.none { it.equals(t, ignoreCase = true) }) out.add(t)
        }
        add(chartReq.symbol)
        add(chart.symbol)
        add(kronos.forSymbol)
        out
    }
    val activeSymbol = listOf(chartReq.symbol, chart.symbol, kronos.forSymbol)
        .firstOrNull { it.isNotBlank() }
        ?: ""
    val activeTf = chartReq.timeframe
    val bars = if (chart.symbol.equals(activeSymbol, ignoreCase = true) &&
        chart.timeframe.equals(activeTf, ignoreCase = true)
    ) chart.bars else emptyList()

    // ------------------------------------------------------------------
    // Derived forecast state
    // ------------------------------------------------------------------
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
    val biasLabel = when (kronos.bias.lowercase(Locale.US)) {
        "bullish" -> "Bullish"
        "bearish" -> "Bearish"
        else -> "Neutral"
    }
    val confPct = (kronos.confidence.coerceIn(0.0, 1.0) * 100.0).roundToInt()
    val expPct = String.format(Locale.US, "%+.2f%%", kronos.expectedChangePct)
    val dim = if (kronosStale) 0.45f else 1f

    val accuracyKey = activeSymbol.trim().uppercase(Locale.US) + "|" + activeTf.trim().uppercase(Locale.US)
    val accuracyStats = kronosAccuracy[accuracyKey]
    val accEvaluated = accuracyStats?.evaluated ?: 0
    val accValue = if (accEvaluated > 0) {
        String.format(Locale.US, "%.0f%%", accuracyStats?.directionHitRate ?: 0.0)
    } else {
        "—"
    }
    val accSub = if (accEvaluated > 0) {
        "${String.format(Locale.US, "%.2f%%", accuracyStats?.maePct ?: 0.0)} MAE · $accEvaluated evaluated"
    } else {
        "collecting… (forecasts are scored as bars close)"
    }
    val accColor = if (accEvaluated > 0) CrimsonPalette.TextPrimary else CrimsonPalette.TextMuted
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

    // ------------------------------------------------------------------
    // Auto-on-bar-close refresh (mirrors ChartsScreen behaviour)
    // ------------------------------------------------------------------
    val lastBarOpenT = bars.lastOrNull()?.t ?: 0L
    LaunchedEffect(activeSymbol, activeTf, lastBarOpenT, kronosAuto, ui.online) {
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

    // ------------------------------------------------------------------
    // Forecast history (this session): generated_at, bias, confidence,
    // evaluated status. Persistent per (symbol, timeframe) stats live in
    // the accuracy tracker section below.
    // ------------------------------------------------------------------
    data class KronosHistoryEntry(
        val symbol: String,
        val timeframe: String,
        val generatedAt: Long,
        val bias: String,
        val confidence: Double,
        val predLen: Int,
    )
    val history = remember { mutableStateListOf<KronosHistoryEntry>() }
    val lastHistoryAtState = remember { mutableStateOf(0L) }
    LaunchedEffect(kronos) {
        if (kronos.updatedAt != lastHistoryAtState.value && kronos.updatedAt > 0L && kronos.forecast.isNotEmpty()) {
            lastHistoryAtState.value = kronos.updatedAt
            history.add(
                KronosHistoryEntry(
                    symbol = kronos.forSymbol,
                    timeframe = kronos.forTimeframe,
                    generatedAt = kronos.updatedAt,
                    bias = kronos.bias,
                    confidence = kronos.confidence,
                    predLen = kronos.predLen,
                )
            )
            if (history.size > 60) {
                val keep = history.takeLast(30)
                history.clear()
                history.addAll(keep)
            }
        }
    }

    // ------------------------------------------------------------------
    // EA bias filter (UI state, off by default). Represents the EA's
    // InpKronosBias / InpKronosMinConfidence inputs.
    // ------------------------------------------------------------------
    var kronosBiasEnabled by remember { mutableStateOf(false) }
    var minConfidence by remember { mutableStateOf("55") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // ==================================================================
        // Header: Kronos eyebrow + title + accuracy badge
        // ==================================================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "KRONOS",
                    style = MtType.labelEyebrow,
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Forecast",
                        style = MtType.titleLg,
                        color = CrimsonPalette.TextPrimary,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "· ${confPct}%",
                        style = MtType.labelChip,
                        color = kronosBiasColor,
                        maxLines = 1,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CrimsonPalette.Ink2)
                    .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(8.dp))
                    .pressScale(haptic = false, onClick = { onShowMessage(accuracyText) })
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "ACC $accValue",
                    style = MtType.numericXs.copy(fontSize = 9.5.sp),
                    color = accColor,
                    maxLines = 1,
                )
            }
        }

        // Hairline separator
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(CrimsonPalette.Hairline),
        )

        // ==================================================================
        // Forecast controls: symbol, timeframe, horizon, Forecast, Auto
        // ==================================================================
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CrimsonPalette.Ink2)
                .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Symbol selector
                FilterChipRow(
                    options = symbols.map { ChipOption(it, it) },
                    selected = setOf(activeSymbol),
                    onToggle = { sym ->
                        ControlStore.setChartRequest(symbol = sym)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                )
                // Timeframe chips (M1…D1) + horizon chips (12/24/48)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(modifier = Modifier.width(176.dp)) {
                        SegmentedControl(
                            options = CHART_TIMEFRAMES,
                            selected = activeTf,
                            onSelect = { tf ->
                                ControlStore.setChartRequest(timeframe = tf)
                            },
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FilterChipRow(
                        options = listOf(
                            ChipOption(12, "12"),
                            ChipOption(24, "24"),
                            ChipOption(48, "48"),
                        ),
                        selected = setOf(kronosPredLen),
                        onToggle = { KronosStore.setPredLen(it) },
                        modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                    )
                }
                // Forecast button + Auto-on-bar-close toggle + Clear
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ForecastButton(
                        enabled = bars.isNotEmpty(),
                        loading = kronos.loading,
                        active = kronosHasForecast,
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
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .width(52.dp)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (kronosAuto) CrimsonPalette.CrimsonSoft else CrimsonPalette.Ink2)
                            .border(
                                1.dp,
                                if (kronosAuto) CrimsonPalette.Crimson else CrimsonPalette.Hairline,
                                RoundedCornerShape(10.dp),
                            )
                            .pressScale(haptic = true, onClick = { KronosStore.setAutoOnBarClose(!kronosAuto) })
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "AUTO",
                            style = MtType.labelChip.copy(
                                fontSize = 9.5.sp,
                                fontWeight = if (kronosAuto) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (kronosAuto) CrimsonPalette.Crimson else CrimsonPalette.TextSecondary,
                            maxLines = 1,
                        )
                    }
                    if (kronosHasForecast) {
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlineButton(
                            text = "Clear",
                            onClick = { KronosStore.clearForecast() },
                            height = 40.dp,
                        )
                    }
                }
            }
        }

        // ==================================================================
        // Forecast display: bias badge, confidence, expected change,
        // ghost forecast candles preview, confidence cone
        // ==================================================================
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CrimsonPalette.Ink2)
                .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (kronos.error?.isNotBlank() == true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val errText = kronos.error ?: ""
                        Text(
                            text = errText,
                            style = MtType.bodySm,
                            color = CrimsonPalette.LossRed,
                            maxLines = 2,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlineButton(
                            text = "Retry",
                            onClick = {
                                KronosStore.requestForecast(
                                    context = context.applicationContext,
                                    symbol = activeSymbol,
                                    timeframe = activeTf,
                                    bars = bars,
                                    predLen = kronosPredLen,
                                )
                            },
                            enabled = bars.isNotEmpty(),
                            accent = CrimsonPalette.Crimson,
                            height = 36.dp,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
                if (kronosHasForecast || kronos.loading) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(kronosBiasColor.copy(alpha = dim)),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = biasLabel,
                                style = MtType.labelChip.copy(fontWeight = FontWeight.Bold),
                                color = kronosBiasColor.copy(alpha = dim),
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "CONF $confPct%",
                                style = MtType.labelChip,
                                color = CrimsonPalette.TextSecondary,
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "EXP $expPct",
                                style = MtType.numericMd,
                                color = kronosBiasColor.copy(alpha = dim),
                                maxLines = 1,
                            )
                        }
                        if (kronos.loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = CrimsonPalette.Crimson,
                                strokeWidth = 1.4.dp,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Model: ${kronos.model.ifBlank { "Kronos" }} · not financial advice" +
                            if (kronosStale) " · different chart" else "",
                        style = MtType.numericXs.copy(fontSize = 8.5.sp),
                        color = CrimsonPalette.TextMuted.copy(alpha = dim),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    KronosForecastPreview(
                        ghostBars = ghostBars,
                        band = kronosBand,
                        lastClose = kronos.lastClose,
                        biasColor = kronosBiasColor,
                        dim = dim,
                        digits = kronosSymbolDigits(activeSymbol),
                    )
                } else {
                    EmptyState(
                        title = "No forecast yet",
                        subtitle = "Tap Forecast to generate a Kronos projection for $activeSymbol · $activeTf.",
                    )
                }
            }
        }

        // ==================================================================
        // EA bias filter: InpKronosBias toggle (off by default) + min confidence
        // ==================================================================
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CrimsonPalette.Ink2)
                .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = "EA bias filter", eyebrow = null)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "InpKronosBias",
                            style = MtType.bodyMd,
                            color = CrimsonPalette.TextPrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = "Block entries against the forecast bias",
                            style = MtType.caption,
                            color = CrimsonPalette.TextSecondary,
                            maxLines = 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(26.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (kronosBiasEnabled) CrimsonPalette.Crimson else CrimsonPalette.Ink2)
                            .border(
                                1.dp,
                                if (kronosBiasEnabled) CrimsonPalette.Crimson else CrimsonPalette.Hairline,
                                RoundedCornerShape(14.dp),
                            )
                            .pressScale(haptic = true, onClick = {
                                kronosBiasEnabled = !kronosBiasEnabled
                                onShowMessage("EA bias filter ${if (kronosBiasEnabled) "on" else "off"}")
                            })
                            .padding(horizontal = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (kronosBiasEnabled) {
                            CheckIcon(color = Color.White, size = 14.dp)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Min confidence",
                        style = MtType.labelEyebrow,
                        color = CrimsonPalette.TextMuted,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .widthIn(max = 80.dp)
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CrimsonPalette.Ink3)
                            .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = minConfidence,
                            onValueChange = { minConfidence = it.filter { it.isDigit() }.take(3) },
                            singleLine = true,
                            textStyle = MtType.bodyMd.copy(color = CrimsonPalette.TextPrimary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Text(
                        text = "%",
                        style = MtType.caption,
                        color = CrimsonPalette.TextSecondary,
                    )
                }
            }
        }

        // ==================================================================
        // Accuracy tracker: historical accuracy stats per (symbol, timeframe)
        // ==================================================================
        SectionHeader(title = "Accuracy tracker", eyebrow = null)
        MetricTile(
            label = "Kronos accuracy · $activeSymbol $activeTf",
            value = accValue,
            sub = accSub,
            valueColor = accColor,
        )

        // ==================================================================
        // Forecast history: recent forecasts with generated_at, bias,
        // confidence, evaluated status
        // ==================================================================
        SectionHeader(title = "Forecast history", eyebrow = null)
        if (history.isEmpty()) {
            EmptyState(
                title = "No forecasts yet",
                subtitle = "Generated forecasts appear here once you run Forecast.",
            )
        } else {
            val reversed = history.reversed()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                reversed.forEachIndexed { idx, forecast ->
                    val stats = kronosAccuracy[forecast.symbol.trim().uppercase(Locale.US) + "|" +
                        forecast.timeframe.trim().uppercase(Locale.US)]
                    val evaluated = stats?.evaluated ?: 0
                    val entryBiasColor = when (forecast.bias.lowercase(Locale.US)) {
                        "bullish" -> CrimsonPalette.SuccessGreen
                        "bearish" -> CrimsonPalette.LossRed
                        else -> CrimsonPalette.Amber
                    }
                    val entryConf = (forecast.confidence.coerceIn(0.0, 1.0) * 100.0).roundToInt()
                    DenseRow(
                        title = "${forecast.symbol} · ${forecast.timeframe}",
                        subtitle = historyFmt(forecast.generatedAt),
                        trailing = {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "CONF ${entryConf}%",
                                    style = MtType.labelChip,
                                    color = entryBiasColor,
                                    maxLines = 1,
                                )
                                Text(
                                    text = if (evaluated > 0) "evaluated ($evaluated)" else "pending",
                                    style = MtType.caption,
                                    color = if (evaluated > 0) CrimsonPalette.TextPrimary else CrimsonPalette.TextMuted,
                                    maxLines = 1,
                                )
                            }
                        },
                    )
                    if (idx < reversed.size - 1) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 38.dp)
                                .height(1.dp)
                                .background(CrimsonPalette.Hairline),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Forecast button (compact pill used in the controls card)
// ---------------------------------------------------------------------------
@Composable
private fun ForecastButton(
    enabled: Boolean,
    loading: Boolean,
    active: Boolean,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> CrimsonPalette.Ink2.copy(alpha = 0.5f)
        active -> CrimsonPalette.CrimsonSoft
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
            .width(70.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .pressScale(haptic = true, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = CrimsonPalette.Crimson,
                    strokeWidth = 1.4.dp,
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = "Forecast",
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

// ---------------------------------------------------------------------------
// Compact forecast preview: confidence cone + ghost forecast candles
// ---------------------------------------------------------------------------
@Composable
private fun KronosForecastPreview(
    ghostBars: List<OhlcBar>,
    band: List<KronosBandPoint>,
    lastClose: Double,
    biasColor: Color,
    dim: Float,
    digits: Int,
) {
    val h = 130.dp
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(h),
    ) {
        val w = size.width
        val hh = size.height
        val plotLeft = 8f
        val plotRight = w - 8f
        val plotTop = 6f
        val plotBottom = hh - 8f
        val plotW = (plotRight - plotLeft).coerceAtLeast(1f)
        val plotH = (plotBottom - plotTop).coerceAtLeast(1f)
        if (ghostBars.isEmpty()) {
            return@Canvas
        }
        // Price scale over last close + forecast bars + band
        var minP = if (lastClose.isFinite() && lastClose > 0) lastClose else 0.01
        var maxP = minP
        if (!minP.isFinite() || minP <= 0) minP = 0.01
        if (!maxP.isFinite() || maxP <= 0) maxP = minP * 1.01
        for (b in ghostBars) {
            if (b.l.isFinite() && b.l > 0) minP = minOf(minP, b.l)
            if (b.h.isFinite() && b.h > 0) maxP = maxOf(maxP, b.h)
        }
        for (p in band) {
            if (p.lo.isFinite() && p.lo > 0) minP = minOf(minP, p.lo)
            if (p.hi.isFinite() && p.hi > 0) maxP = maxOf(maxP, p.hi)
        }
        if (!minP.isFinite() || !maxP.isFinite() || maxP <= minP) {
            minP *= 0.999
            maxP *= 1.001
        }
        val range = (maxP - minP).coerceAtLeast(1e-9)
        val pad = range * 0.08
        val lo = minP - pad
        val hi = maxP + pad
        val span = (hi - lo).coerceAtLeast(1e-9)
        fun yOf(price: Double): Float =
            (plotBottom - ((price - lo) / span).toFloat() * plotH)

        val slot = plotW / ghostBars.size
        val bodyW = (slot * 0.6f).coerceIn(1f, 10f)
        val ghostAlpha = 0.6f * dim
        val ghostDash = PathEffect.dashPathEffect(floatArrayOf(3f, 3f), 0f)

        // Confidence cone (p10..p90 close band)
        val bandIndexByT = HashMap<Long, Int>(ghostBars.size)
        for ((gi, b) in ghostBars.withIndex()) bandIndexByT[b.t] = gi
        val bandPts = ArrayList<Triple<Float, Float, Float>>()
        for ((bi, p) in band.withIndex()) {
            if (!p.lo.isFinite() || !p.hi.isFinite() || p.lo <= 0.0 || p.hi <= 0.0) continue
            val gi = bandIndexByT[p.t] ?: bi.takeIf { it in ghostBars.indices } ?: continue
            val x = plotLeft + (gi + 0.5f) * slot
            bandPts.add(Triple(x, yOf(p.hi), yOf(p.lo)))
        }
        if (bandPts.size >= 2) {
            val cone = Path()
            cone.moveTo(bandPts[0].first, bandPts[0].second)
            for (k in 1 until bandPts.size) cone.lineTo(bandPts[k].first, bandPts[k].second)
            for (k in bandPts.indices.reversed()) cone.lineTo(bandPts[k].first, bandPts[k].third)
            cone.close()
            drawPath(
                path = cone,
                color = CrimsonPalette.Amber.copy(alpha = 0.10f * dim),
            )
            val hiLine = Path()
            hiLine.moveTo(bandPts[0].first, bandPts[0].second)
            for (k in 1 until bandPts.size) hiLine.lineTo(bandPts[k].first, bandPts[k].second)
            drawPath(
                path = hiLine,
                color = CrimsonPalette.Amber.copy(alpha = 0.35f * dim),
                style = Stroke(width = 1f),
            )
            val loLine = Path()
            loLine.moveTo(bandPts[0].first, bandPts[0].third)
            for (k in 1 until bandPts.size) loLine.lineTo(bandPts[k].first, bandPts[k].third)
            drawPath(
                path = loLine,
                color = CrimsonPalette.Amber.copy(alpha = 0.35f * dim),
                style = Stroke(width = 1f),
            )
        }
        // Anchor / "now" divider
        drawLine(
            color = Color(0x33FFFFFF),
            start = Offset(plotLeft, plotTop),
            end = Offset(plotLeft, plotBottom),
            strokeWidth = 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 4f), 0f),
        )
        // Last close reference line
        val lastCloseClamped = if (lastClose.isFinite() && lastClose > 0) lastClose else 0.01
        val lastY = yOf(lastCloseClamped)
        drawLine(
            color = biasColor.copy(alpha = 0.5f * dim),
            start = Offset(plotLeft, lastY),
            end = Offset(plotRight, lastY),
            strokeWidth = 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 4f), 0f),
        )
        // Ghost forecast candles
        for (j in ghostBars.indices) {
            val b = ghostBars[j]
            if (!b.o.isFinite() || !b.h.isFinite() || !b.l.isFinite() || !b.c.isFinite()) continue
            val cx = plotLeft + (j + 0.5f) * slot
            val up = b.c >= b.o
            val base = if (up) CrimsonPalette.Amber else CrimsonPalette.Crimson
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
        // Last close tag
        val tagH = 13f
        val tagW = 44f
        val tagY = (lastY - tagH / 2f).coerceIn(0f, hh - tagH)
        drawRoundRect(
            color = biasColor.copy(alpha = 0.9f * dim),
            topLeft = Offset(plotRight - tagW, tagY),
            size = Size(tagW, tagH),
            cornerRadius = CornerRadius(2f, 2f),
        )
    }
}

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------
private fun kronosFmt(v: Double, digits: Int): String =
    String.format(Locale.US, "%.${digits.coerceIn(0, 8)}f", v)

private fun historyFmt(ts: Long): String {
    if (ts <= 0L) return "--:--:--"
    return SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(ts))
}

private fun kronosSymbolDigits(symbol: String): Int {
    val s = symbol.uppercase(Locale.US)
    return when {
        s.contains("JPY") -> 3
        s.startsWith("XAU") || s.startsWith("XAG") -> 3
        s.contains("BTC") || s.contains("ETH") -> 2
        s.contains("VOLATILITY") || s.contains("BOOM") || s.contains("CRASH") || s.contains("STEP") -> 2
        else -> 5
    }
}
