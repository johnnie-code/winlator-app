package com.antigem.mt5control

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class KronosAccuracyStats(
    val symbol: String = "",
    val timeframe: String = "",
    val evaluated: Int = 0,
    val directionHitRate: Double = 0.0,
    val maePct: Double = 0.0,
    val updatedAt: Long = 0L,
)

data class KronosForecastState(
    val loading: Boolean = false,
    val forecast: List<OhlcBar> = emptyList(),
    val band: List<KronosBandPoint> = emptyList(),
    val bias: String = "",
    val expectedChangePct: Double = 0.0,
    val confidence: Double = 0.0,
    val lastClose: Double = 0.0,
    val model: String = "",
    val error: String? = null,
    val updatedAt: Long = 0L,
    val forSymbol: String = "",
    val forTimeframe: String = "",
    val predLen: Int = 24,
)

private data class StoredTarget(
    val t: Long,
    val close: Double,
)

private data class StoredOutcome(
    val targetT: Long,
    val actualClose: Double,
    val predictedClose: Double,
    val directionHit: Boolean?,
    val absErrorPct: Double,
    val evaluatedAt: Long,
)

private data class StoredForecast(
    val id: String,
    val symbol: String,
    val timeframe: String,
    val anchorT: Long,
    val lastClose: Double,
    val predLen: Int,
    val bias: String,
    val expectedChangePct: Double,
    val confidence: Double,
    val generatedAt: Long,
    val targets: List<StoredTarget>,
    val outcomes: MutableList<StoredOutcome> = mutableListOf(),
)

private data class CachedForecast(
    val symbol: String,
    val timeframe: String,
    val anchorT: Long,
    val lastClose: Double,
    val predLen: Int,
    val bias: String,
    val expectedChangePct: Double,
    val confidence: Double,
    val generatedAt: Long,
)

/**
 * Kronos forecast state, persisted accuracy tracker and bot/Agent API bridge.
 *
 * Forecasts are persisted to `filesDir/kronos_forecasts.json` (atomic replace,
 * cap 300) with their target closes. As incoming OHLC bars close, targets are
 * scored for directional hit rate and mean absolute error percent.
 */
object KronosStore {
    private const val PREFS = "crimson_kronos"
    private const val KEY_PRED_LEN = "pred_len"
    private const val KEY_AUTO_ON_BAR_CLOSE = "auto_on_bar_close"
    private const val FILE_NAME = "kronos_forecasts.json"
    private const val MAX_RECORDS = 300
    private const val MIN_BARS = 32
    private const val TINY_MOVE_PCT = 0.01
    private const val DEFAULT_PRED_LEN = 24
    private const val SIX_HOURS_MS = 6 * 60 * 60 * 1000L

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null
    private var records: MutableList<StoredForecast> = mutableListOf()
    private val cache = HashMap<String, CachedForecast>()
    private val loadingKeys = HashMap<String, String>() // key -> "ui" | "bg"
    private val lastAttemptAt = HashMap<String, Long>()
    private val lastAttemptBarT = HashMap<String, Long>()
    private var uiJob: Job? = null
    private var uiSeq = 0L

    private val _state = MutableStateFlow(KronosForecastState())
    val state: StateFlow<KronosForecastState> = _state.asStateFlow()

    private val _predLen = MutableStateFlow(DEFAULT_PRED_LEN)
    val predLen: StateFlow<Int> = _predLen.asStateFlow()

    private val _autoOnBarClose = MutableStateFlow(true)
    val autoOnBarClose: StateFlow<Boolean> = _autoOnBarClose.asStateFlow()

    private val _accuracy = MutableStateFlow<Map<String, KronosAccuracyStats>>(emptyMap())
    val accuracy: StateFlow<Map<String, KronosAccuracyStats>> = _accuracy.asStateFlow()

    private fun statsKey(symbol: String, timeframe: String): String =
        symbol.trim().uppercase(Locale.US) + "|" + timeframe.trim().uppercase(Locale.US)

    private fun cacheKey(symbol: String, timeframe: String): String = statsKey(symbol, timeframe)

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs != null) return
            val ctx = context.applicationContext
            appContext = ctx
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs = p
            val storedLen = p.getInt(KEY_PRED_LEN, DEFAULT_PRED_LEN).coerceIn(1, 120)
            _predLen.value = storedLen
            _autoOnBarClose.value = p.getBoolean(KEY_AUTO_ON_BAR_CLOSE, true)
            records = loadRecordsLocked(ctx)
            recomputeAccuracyLocked()
            recomputeCacheLocked()
        }
    }

    fun setPredLen(value: Int) {
        val next = value.coerceIn(1, 120)
        if (_predLen.value == next) return
        _predLen.value = next
        prefs?.edit()?.putInt(KEY_PRED_LEN, next)?.apply()
    }

    fun setAutoOnBarClose(enabled: Boolean) {
        if (_autoOnBarClose.value == enabled) return
        _autoOnBarClose.value = enabled
        prefs?.edit()?.putBoolean(KEY_AUTO_ON_BAR_CLOSE, enabled)?.apply()
    }

    fun dismissError() {
        synchronized(lock) {
            if (_state.value.error != null) _state.value = _state.value.copy(error = null)
        }
    }

    fun clearForecast() {
        synchronized(lock) {
            uiSeq++
            uiJob?.cancel()
            uiJob = null
            loadingKeys.remove(currentUiKeyLocked())
            _state.value = KronosForecastState(predLen = _predLen.value)
        }
    }

    /** Cancels an in-flight UI forecast (e.g. when leaving the Charts tab). */
    fun cancelUiRequest() {
        synchronized(lock) {
            uiSeq++
            uiJob?.cancel()
            uiJob = null
            loadingKeys.remove(currentUiKeyLocked())
            if (_state.value.loading) _state.value = _state.value.copy(loading = false)
        }
    }

    private fun currentUiKeyLocked(): String {
        val st = _state.value
        if (st.forSymbol.isBlank() || st.forTimeframe.isBlank()) return ""
        return cacheKey(st.forSymbol, st.forTimeframe)
    }

    fun requestForecast(
        context: Context,
        symbol: String,
        timeframe: String,
        bars: List<OhlcBar>,
        predLen: Int = _predLen.value,
        sampleCount: Int = 3,
        paths: Int = 3,
    ) {
        val ctx = context.applicationContext
        init(ctx)
        val reqSymbol = symbol.trim()
        val reqTf = timeframe.trim().uppercase(Locale.US)
        val reqLen = predLen.coerceIn(1, 120)
        if (reqSymbol.isEmpty() || reqTf.isEmpty()) {
            synchronized(lock) {
                _state.value = _state.value.copy(
                    loading = false,
                    error = "Select a symbol and timeframe first",
                    forSymbol = reqSymbol,
                    forTimeframe = reqTf,
                    predLen = reqLen,
                )
            }
            return
        }
        if (bars.isEmpty()) {
            synchronized(lock) {
                _state.value = _state.value.copy(
                    loading = false,
                    error = "No chart bars available yet",
                    forSymbol = reqSymbol,
                    forTimeframe = reqTf,
                    predLen = reqLen,
                )
            }
            return
        }
        if (bars.size < MIN_BARS) {
            synchronized(lock) {
                _state.value = _state.value.copy(
                    loading = false,
                    error = "Need at least $MIN_BARS bars for a Kronos forecast (${bars.size} available)",
                    forSymbol = reqSymbol,
                    forTimeframe = reqTf,
                    predLen = reqLen,
                )
            }
            return
        }

        val key = cacheKey(reqSymbol, reqTf)
        val seq: Long
        synchronized(lock) {
            uiSeq++
            seq = uiSeq
            uiJob?.cancel()
            uiJob = null
            loadingKeys[key] = "ui"
            lastAttemptAt[key] = System.currentTimeMillis()
            lastAttemptBarT[key] = bars.lastOrNull()?.t ?: 0L
            _state.value = _state.value.copy(
                loading = true,
                error = null,
                forSymbol = reqSymbol,
                forTimeframe = reqTf,
                predLen = reqLen,
            )
        }
        val job = scope.launch {
            try {
                val result = KronosClient.fetchForecast(
                    context = ctx,
                    symbol = reqSymbol,
                    timeframe = reqTf,
                    bars = bars,
                    predLen = reqLen,
                    sampleCount = sampleCount,
                    paths = paths,
                )
                result.fold(
                    onSuccess = { res ->
                        recordForecastInternal(ctx, reqSymbol, reqTf, bars, res)
                        synchronized(lock) {
                            if (seq != uiSeq) return@fold
                            _state.value = KronosForecastState(
                                loading = false,
                                forecast = res.forecast.map {
                                    OhlcBar(
                                        t = it.t,
                                        o = it.o,
                                        h = it.h,
                                        l = it.l,
                                        c = it.c,
                                        v = it.v.roundToLong(),
                                    )
                                },
                                band = res.band,
                                bias = res.bias,
                                expectedChangePct = res.expectedChangePct,
                                confidence = res.confidence,
                                lastClose = if (res.lastClose > 0.0) res.lastClose else (bars.lastOrNull()?.c ?: 0.0),
                                model = res.model,
                                error = null,
                                updatedAt = if (res.generatedAt > 0L) res.generatedAt else System.currentTimeMillis(),
                                forSymbol = reqSymbol,
                                forTimeframe = reqTf,
                                predLen = res.predLen.coerceAtLeast(1),
                            )
                        }
                    },
                    onFailure = { err ->
                        synchronized(lock) {
                            if (seq != uiSeq) return@fold
                            _state.value = _state.value.copy(
                                loading = false,
                                error = err.message?.takeIf { it.isNotBlank() } ?: "Kronos forecast failed",
                            )
                        }
                    },
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                synchronized(lock) {
                    if (seq == uiSeq) {
                        _state.value = _state.value.copy(
                            loading = false,
                            error = e.message?.takeIf { it.isNotBlank() } ?: "Kronos forecast failed",
                        )
                    }
                }
            } finally {
                synchronized(lock) {
                    if (loadingKeys[key] == "ui") loadingKeys.remove(key)
                    if (seq == uiSeq) {
                        if (_state.value.loading) _state.value = _state.value.copy(loading = false)
                        if (uiJob === kotlin.coroutines.coroutineContext[Job]) uiJob = null
                    }
                }
            }
        }
        synchronized(lock) {
            if (seq == uiSeq) uiJob = job
        }
    }

    /**
     * Refresh a forecast for a symbol/timeframe when due (new bar or every few
     * minutes). Silent refreshes are used for the running EA bot and only
     * update the cache/accuracy store without disturbing the Charts overlay.
     */
    fun ensureForecast(
        context: Context,
        symbol: String,
        timeframe: String,
        bars: List<OhlcBar>,
        silent: Boolean = true,
        force: Boolean = false,
        predLen: Int = _predLen.value,
        sampleCount: Int = 3,
        paths: Int = 3,
    ) {
        val ctx = context.applicationContext
        init(ctx)
        val reqSymbol = symbol.trim()
        val reqTf = timeframe.trim().uppercase(Locale.US)
        if (reqSymbol.isEmpty() || reqTf.isEmpty() || bars.size < MIN_BARS) return
        if (silent && !KronosConfig.isConfigured(ctx)) return
        val key = cacheKey(reqSymbol, reqTf)
        val now = System.currentTimeMillis()
        val barT = bars.lastOrNull()?.t ?: 0L
        synchronized(lock) {
            if (loadingKeys.containsKey(key)) return
            if (!silent && _state.value.loading &&
                _state.value.forSymbol.equals(reqSymbol, true) &&
                _state.value.forTimeframe.equals(reqTf, true)
            ) return
            if (!force) {
                val lastAt = lastAttemptAt[key] ?: 0L
                val lastT = lastAttemptBarT[key] ?: 0L
                val sameBar = lastT > 0L && lastT == barT
                if (lastAt > 0L && sameBar && now - lastAt < 5 * 60_000L) return
                if (lastAt > 0L && !sameBar && now - lastAt < 15_000L) return
            }
            lastAttemptAt[key] = now
            lastAttemptBarT[key] = barT
            if (!silent) {
                // Delegate UI-triggered refresh through requestForecast below.
            } else {
                loadingKeys[key] = "bg"
            }
        }
        if (!silent) {
            requestForecast(ctx, reqSymbol, reqTf, bars, predLen, sampleCount, paths)
            return
        }
        scope.launch {
            try {
                val result = KronosClient.fetchForecast(
                    context = ctx,
                    symbol = reqSymbol,
                    timeframe = reqTf,
                    bars = bars,
                    predLen = predLen.coerceIn(1, 120),
                    sampleCount = sampleCount,
                    paths = paths,
                )
                result.onSuccess { res ->
                    recordForecastInternal(ctx, reqSymbol, reqTf, bars, res)
                }
            } catch (_: CancellationException) {
            } catch (_: Exception) {
            } finally {
                synchronized(lock) {
                    if (loadingKeys[key] == "bg") loadingKeys.remove(key)
                }
            }
        }
    }

    /**
     * Called after ControlStore receives /api/state. Scores closed targets and
     * keeps the active bot's forecast cache warm when InpKronosBias is enabled.
     */
    fun handleObservedState(context: Context, snapshot: Snapshot, chart: ChartState?) {
        val ctx = context.applicationContext
        try {
            init(ctx)
            if (chart != null && chart.symbol.isNotBlank() && chart.bars.isNotEmpty()) {
                observeBars(ctx, chart.symbol, chart.timeframe, chart.bars)
            }
            val snapChart = snapshot.chart
            if (snapChart != null && snapshot.bars.isNotEmpty() && snapChart.symbol.isNotBlank()) {
                val tf = snapChart.timeframe.trim().uppercase(Locale.US)
                if (chart == null || !chart.symbol.equals(snapChart.symbol, true) || !chart.timeframe.equals(tf, true)) {
                    observeBars(ctx, snapChart.symbol, tf, snapshot.bars)
                }
            }
            try {
                BotStore.init(ctx)
            } catch (_: Exception) {
                return
            }
            val activeId = BotStore.state.value.activeBotId ?: return
            val bot = BotStore.state.value.bots.firstOrNull { it.id == activeId } ?: return
            val enabled = bot.params["InpKronosBias"]?.trim()?.equals("true", ignoreCase = true) == true
            if (!enabled) return
            if (BotController.state.value.run.phase != BotPhase.RUNNING) return
            val botSym = bot.symbol.trim()
            val botTf = ControlStore.normalizeChartTimeframe(bot.period) ?: bot.period.trim().uppercase(Locale.US)
            if (botSym.isEmpty() || botTf.isEmpty()) return
            val bars: List<OhlcBar> = when {
                chart != null && chart.bars.isNotEmpty() &&
                    chart.symbol.equals(botSym, true) && chart.timeframe.equals(botTf, true) -> chart.bars
                snapChart != null && snapshot.bars.isNotEmpty() &&
                    snapChart.symbol.equals(botSym, true) &&
                    snapChart.timeframe.trim().equals(botTf, true) -> snapshot.bars
                else -> emptyList()
            }
            if (bars.isNotEmpty()) {
                ensureForecast(ctx, botSym, botTf, bars, silent = true)
            }
        } catch (_: Exception) {
            // Observer must never break state ingestion.
        }
    }

    /** Record an externally obtained forecast (Agent API /v1/kronos/forecast). */
    fun recordExternalForecast(
        context: Context,
        symbol: String,
        timeframe: String,
        bars: List<OhlcBar>,
        result: KronosForecastResult,
    ) {
        val ctx = context.applicationContext
        init(ctx)
        recordForecastInternal(ctx, symbol, timeframe, bars, result)
    }

    private fun recordForecastInternal(
        ctx: Context,
        symbol: String,
        timeframe: String,
        bars: List<OhlcBar>,
        res: KronosForecastResult,
    ) {
        val sym = symbol.trim()
        val tf = timeframe.trim().uppercase(Locale.US)
        val anchorT = bars.lastOrNull()?.t ?: 0L
        val lastClose = if (res.lastClose > 0.0) res.lastClose else (bars.lastOrNull()?.c ?: 0.0)
        val generatedAt = if (res.generatedAt > 0L) res.generatedAt else System.currentTimeMillis()
        val key = cacheKey(sym, tf)
        synchronized(lock) {
            val existing = cache[key]
            if (existing == null || generatedAt >= existing.generatedAt) {
                cache[key] = CachedForecast(
                    symbol = sym,
                    timeframe = tf,
                    anchorT = anchorT,
                    lastClose = lastClose,
                    predLen = res.predLen,
                    bias = res.bias,
                    expectedChangePct = res.expectedChangePct,
                    confidence = res.confidence,
                    generatedAt = generatedAt,
                )
            }
            val targets = res.forecast.mapNotNull { b ->
                if (b.t > 0L && b.c.isFinite() && b.c > 0.0) StoredTarget(b.t, b.c) else null
            }
            if (anchorT <= 0L || lastClose <= 0.0 || targets.isEmpty()) return
            val recordKey = sym.uppercase(Locale.US) + "|" + tf.uppercase(Locale.US) + "|" + anchorT + "|" + res.predLen
            records.removeAll { rec ->
                rec.symbol.equals(sym, true) && rec.timeframe.equals(tf, true) &&
                    rec.anchorT == anchorT && rec.predLen == res.predLen
            }
            records.add(
                StoredForecast(
                    id = recordKey,
                    symbol = sym,
                    timeframe = tf,
                    anchorT = anchorT,
                    lastClose = lastClose,
                    predLen = res.predLen,
                    bias = res.bias,
                    expectedChangePct = res.expectedChangePct,
                    confidence = res.confidence,
                    generatedAt = generatedAt,
                    targets = targets,
                )
            )
            while (records.size > MAX_RECORDS) {
                records.sortBy { it.generatedAt }
                records.removeAt(0)
            }
            persistLocked(ctx)
            recomputeAccuracyLocked()
        }
    }

    private fun recomputeCacheLocked() {
        cache.clear()
        for (rec in records.sortedBy { it.generatedAt }) {
            val key = cacheKey(rec.symbol, rec.timeframe)
            val prev = cache[key]
            if (prev == null || rec.generatedAt >= prev.generatedAt) {
                cache[key] = CachedForecast(
                    symbol = rec.symbol,
                    timeframe = rec.timeframe,
                    anchorT = rec.anchorT,
                    lastClose = rec.lastClose,
                    predLen = rec.predLen,
                    bias = rec.bias,
                    expectedChangePct = rec.expectedChangePct,
                    confidence = rec.confidence,
                    generatedAt = rec.generatedAt,
                )
            }
        }
    }

    fun observeBars(context: Context, symbol: String, timeframe: String, bars: List<OhlcBar>) {
        if (symbol.isBlank() || timeframe.isBlank() || bars.isEmpty()) return
        val ctx = context.applicationContext
        init(ctx)
        val sym = symbol.trim()
        val tf = timeframe.trim().uppercase(Locale.US)
        synchronized(lock) {
            if (records.isEmpty()) return
            var changed = false
            val interval = timeframeIntervalMs(tf, bars)
            val lastBarT = bars.maxOfOrNull { it.t } ?: 0L
            val byTime = HashMap<Long, OhlcBar>(bars.size)
            for (b in bars) {
                if (b.t > 0L && b.c > 0.0 && b.c.isFinite()) byTime[b.t] = b
            }
            val now = System.currentTimeMillis()
            for (rec in records) {
                if (!rec.symbol.equals(sym, true) || !rec.timeframe.equals(tf, true)) continue
                if (rec.lastClose <= 0.0) continue
                val evaluatedTimes = rec.outcomes.map { it.targetT }.toHashSet()
                for (target in rec.targets) {
                    if (target.t in evaluatedTimes) continue
                    // Target bar must have closed: a later bar open exists at target.t + interval.
                    if (target.t + interval > lastBarT) continue
                    val realized = byTime[target.t] ?: continue
                    val actualClose = realized.c
                    val base = rec.lastClose
                    val predMovePct = (target.close - base) / base * 100.0
                    val actMovePct = (actualClose - base) / base * 100.0
                    val predNeutral = abs(predMovePct) < TINY_MOVE_PCT
                    val actNeutral = abs(actMovePct) < TINY_MOVE_PCT
                    val hit: Boolean? = when {
                        predNeutral || actNeutral -> null
                        else -> (predMovePct > 0.0) == (actMovePct > 0.0)
                    }
                    val absErrorPct = abs(target.close - actualClose) / actualClose * 100.0
                    rec.outcomes.add(
                        StoredOutcome(
                            targetT = target.t,
                            actualClose = actualClose,
                            predictedClose = target.close,
                            directionHit = hit,
                            absErrorPct = if (absErrorPct.isFinite()) absErrorPct else 0.0,
                            evaluatedAt = now,
                        )
                    )
                    evaluatedTimes.add(target.t)
                    changed = true
                }
            }
            if (changed) {
                persistLocked(ctx)
                recomputeAccuracyLocked()
            }
        }
    }

    fun accuracyFor(symbol: String, timeframe: String): KronosAccuracyStats? =
        _accuracy.value[statsKey(symbol, timeframe)]

    fun accuracyList(): List<KronosAccuracyStats> =
        _accuracy.value.values.sortedWith(compareBy({ it.symbol.uppercase(Locale.US) }, { it.timeframe }))

    private fun recomputeAccuracyLocked() {
        data class Acc(val symbol: String, val timeframe: String, var evaluated: Int = 0, var hits: Int = 0, var hitEligible: Int = 0, var maeSum: Double = 0.0, var updatedAt: Long = 0L)
        val byKey = LinkedHashMap<String, Acc>()
        for (rec in records) {
            val key = statsKey(rec.symbol, rec.timeframe)
            val acc = byKey.getOrPut(key) {
                Acc(symbol = rec.symbol, timeframe = rec.timeframe.uppercase(Locale.US))
            }
            acc.evaluated += rec.outcomes.size
            for (o in rec.outcomes) {
                if (o.absErrorPct.isFinite()) acc.maeSum += o.absErrorPct
                if (o.directionHit != null) {
                    acc.hitEligible++
                    if (o.directionHit) acc.hits++
                }
                if (o.evaluatedAt > acc.updatedAt) acc.updatedAt = o.evaluatedAt
            }
            if (acc.updatedAt == 0L && rec.generatedAt > acc.updatedAt) acc.updatedAt = rec.generatedAt
        }
        val out = LinkedHashMap<String, KronosAccuracyStats>()
        for ((key, acc) in byKey) {
            val hitRate = if (acc.hitEligible > 0) acc.hits.toDouble() / acc.hitEligible * 100.0 else 0.0
            val mae = if (acc.evaluated > 0) acc.maeSum / acc.evaluated else 0.0
            out[key] = KronosAccuracyStats(
                symbol = acc.symbol,
                timeframe = acc.timeframe,
                evaluated = acc.evaluated,
                directionHitRate = hitRate,
                maePct = mae,
                updatedAt = acc.updatedAt,
            )
        }
        _accuracy.value = out
    }

    private fun timeframeIntervalMs(timeframe: String, bars: List<OhlcBar>): Long {
        val tf = timeframe.trim().uppercase(Locale.US)
        return when (tf) {
            "M1" -> 60_000L
            "M5" -> 300_000L
            "M15" -> 900_000L
            "M30" -> 1_800_000L
            "H1" -> 3_600_000L
            "H4" -> 14_400_000L
            "D1" -> 86_400_000L
            else -> {
                val sorted = bars.sortedBy { it.t }
                val delta = if (sorted.size >= 2) sorted[sorted.size - 1].t - sorted[sorted.size - 2].t else 0L
                if (delta > 0L) delta else 900_000L
            }
        }
    }

    private fun freshnessMs(timeframe: String): Long {
        val period = when (timeframe.trim().uppercase(Locale.US)) {
            "M1" -> 60_000L
            "M5" -> 300_000L
            "M15" -> 900_000L
            "M30" -> 1_800_000L
            "H1" -> 3_600_000L
            "H4" -> 14_400_000L
            "D1" -> 86_400_000L
            else -> 900_000L
        }
        return minOf(maxOf(3 * 3_600_000L, 2 * period), 24 * 3_600_000L)
    }

    /** Forecast summary object for GET /api/commands ("kronos" key) or null. */
    fun commandsObject(context: Context, symbol: String, timeframe: String): JSONObject? {
        val ctx = context.applicationContext
        try {
            init(ctx)
        } catch (_: Exception) {
        }
        val sym = symbol.trim()
        val tf = timeframe.trim().uppercase(Locale.US)
        if (sym.isEmpty() || tf.isEmpty()) return null
        val key = cacheKey(sym, tf)
        val now = System.currentTimeMillis()
        val cached: CachedForecast? = synchronized(lock) {
            cache[key] ?: records.filter {
                it.symbol.equals(sym, true) && it.timeframe.equals(tf, true)
            }.maxByOrNull { it.generatedAt }?.let {
                CachedForecast(
                    symbol = it.symbol,
                    timeframe = it.timeframe,
                    anchorT = it.anchorT,
                    lastClose = it.lastClose,
                    predLen = it.predLen,
                    bias = it.bias,
                    expectedChangePct = it.expectedChangePct,
                    confidence = it.confidence,
                    generatedAt = it.generatedAt,
                )
            }
        }
        if (cached == null) return null
        if (cached.generatedAt <= 0L) return null
        val age = now - cached.generatedAt
        if (age > freshnessMs(tf)) return null
        if (age < -SIX_HOURS_MS) return null // absurd future clock skew
        val bias = when (cached.bias.lowercase(Locale.US)) {
            "bullish", "bearish", "neutral" -> cached.bias.lowercase(Locale.US)
            else -> "neutral"
        }
        val o = JSONObject()
        o.put("symbol", cached.symbol)
        o.put("timeframe", cached.timeframe)
        o.put("bias", bias)
        o.put("confidence", cached.confidence.coerceIn(0.0, 1.0))
        o.put("expected_change_pct", cached.expectedChangePct)
        o.put("generated_at", cached.generatedAt)
        return o
    }

    // ------------------------------------------------------------------
    // Persistence
    // ------------------------------------------------------------------

    private fun forecastFile(ctx: Context): File = File(ctx.filesDir, FILE_NAME)

    private fun loadRecordsLocked(ctx: Context): MutableList<StoredForecast> {
        val out = mutableListOf<StoredForecast>()
        val file = forecastFile(ctx)
        if (!file.exists()) return out
        return try {
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("forecasts") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val sym = o.optString("symbol", "").trim()
                val tf = o.optString("timeframe", "").trim().uppercase(Locale.US)
                if (sym.isEmpty() || tf.isEmpty()) continue
                val targets = mutableListOf<StoredTarget>()
                val tArr = o.optJSONArray("targets")
                if (tArr != null) {
                    for (j in 0 until tArr.length()) {
                        val tObj = tArr.optJSONObject(j) ?: continue
                        val t = tObj.optLong("t", 0L)
                        val close = tObj.optDouble("close", Double.NaN)
                        if (t > 0L && close.isFinite() && close > 0.0) targets.add(StoredTarget(t, close))
                    }
                }
                val outcomes = mutableListOf<StoredOutcome>()
                val oArr = o.optJSONArray("outcomes")
                if (oArr != null) {
                    for (j in 0 until oArr.length()) {
                        val oo = oArr.optJSONObject(j) ?: continue
                        val targetT = oo.optLong("target_t", 0L)
                        if (targetT <= 0L) continue
                        val actual = oo.optDouble("actual_close", 0.0)
                        val predicted = oo.optDouble("predicted_close", 0.0)
                        val hit: Boolean? = if (oo.has("direction_hit") && !oo.isNull("direction_hit")) {
                            oo.optBoolean("direction_hit", false)
                        } else null
                        val err = oo.optDouble("abs_error_pct", 0.0)
                        outcomes.add(
                            StoredOutcome(
                                targetT = targetT,
                                actualClose = if (actual.isFinite()) actual else 0.0,
                                predictedClose = if (predicted.isFinite()) predicted else 0.0,
                                directionHit = hit,
                                absErrorPct = if (err.isFinite()) err else 0.0,
                                evaluatedAt = oo.optLong("evaluated_at", 0L),
                            )
                        )
                    }
                }
                val rec = StoredForecast(
                    id = o.optString("id", "${sym.uppercase(Locale.US)}|$tf|${o.optLong("anchor_t", 0L)}|${o.optInt("pred_len", 24)}"),
                    symbol = sym,
                    timeframe = tf,
                    anchorT = o.optLong("anchor_t", 0L),
                    lastClose = o.optDouble("last_close", 0.0),
                    predLen = o.optInt("pred_len", 24),
                    bias = o.optString("bias", "neutral"),
                    expectedChangePct = o.optDouble("expected_change_pct", 0.0),
                    confidence = o.optDouble("confidence", 0.0),
                    generatedAt = o.optLong("generated_at", 0L),
                    targets = targets,
                    outcomes = outcomes,
                )
                if (rec.targets.isNotEmpty()) out.add(rec)
            }
            while (out.size > MAX_RECORDS) {
                out.sortBy { it.generatedAt }
                out.removeAt(0)
            }
            out
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    private fun persistLocked(ctx: Context) {
        try {
            val arr = JSONArray()
            for (rec in records) {
                val o = JSONObject()
                o.put("id", rec.id)
                o.put("symbol", rec.symbol)
                o.put("timeframe", rec.timeframe)
                o.put("anchor_t", rec.anchorT)
                o.put("last_close", rec.lastClose)
                o.put("pred_len", rec.predLen)
                o.put("bias", rec.bias)
                o.put("expected_change_pct", rec.expectedChangePct)
                o.put("confidence", rec.confidence)
                o.put("generated_at", rec.generatedAt)
                val tArr = JSONArray()
                for (t in rec.targets) {
                    tArr.put(JSONObject().put("t", t.t).put("close", t.close))
                }
                o.put("targets", tArr)
                val oArr = JSONArray()
                for (oc in rec.outcomes) {
                    val oo = JSONObject()
                    oo.put("target_t", oc.targetT)
                    oo.put("actual_close", oc.actualClose)
                    oo.put("predicted_close", oc.predictedClose)
                    oo.put("direction_hit", if (oc.directionHit == null) JSONObject.NULL else oc.directionHit)
                    oo.put("abs_error_pct", oc.absErrorPct)
                    oo.put("evaluated_at", oc.evaluatedAt)
                    oArr.put(oo)
                }
                o.put("outcomes", oArr)
                arr.put(o)
            }
            val root = JSONObject()
            root.put("version", 1)
            root.put("saved_at", System.currentTimeMillis())
            root.put("forecasts", arr)
            val text = root.toString()
            val file = forecastFile(ctx)
            val tmp = File(ctx.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) {
                try {
                    file.writeText(text)
                } finally {
                    tmp.delete()
                }
            }
        } catch (_: Exception) {
            // Persistence failure is non-fatal.
        }
    }
}
