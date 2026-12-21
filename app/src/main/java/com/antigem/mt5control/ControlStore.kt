package com.antigem.mt5control

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared, process-wide store. The foreground service owns the HTTP server and
 * feeds snapshots/ticks in here; the Compose UI observes the StateFlows.
 * Control flags are persisted in SharedPreferences.
 */
object ControlStore {
    private const val PREFS = "mt5_control"
    private const val KEY_PAUSE = "pause_entries"
    private const val KEY_KILL = "kill_switch"
    private const val KEY_SEQ = "close_all_seq"
    private const val KEY_NEXT_ACTION_ID = "next_action_id"
    private const val KEY_GUARD_DAILY_LOSS = "guard_daily_loss_pct"
    private const val KEY_GUARD_MAX_SPREAD = "guard_max_spread_pts"
    private const val KEY_GUARD_TRAILING_PTS = "guard_trailing_pts"
    private const val KEY_GUARD_TRAILING_STEP = "guard_trailing_step_pts"
    private const val KEY_PRICE_ALERTS = "price_alerts_json"
    private const val KEY_CHART_SYMBOL = "chart_symbol"
    private const val KEY_CHART_TF = "chart_timeframe"
    private const val KEY_CHART_COUNT = "chart_count"
    private const val MAX_EVENTS = 200
    private const val MAX_ACTIONS = 50
    const val SCHEMA = 1
    const val OFFLINE_AFTER_MS = 15_000L
    const val DEFAULT_CHART_COUNT = 160
    const val MAX_CHART_BARS = 240

    private val lock = Any()
    private var prefs: SharedPreferences? = null
    @Volatile
    private var appContext: Context? = null

    // Optional provider for the EA /api/commands "kronos" object. When null the
    // cached KronosStore summary is used (reads only local state, never the network).
    @Volatile
    var kronosForecastProvider: ((symbol: String, timeframe: String) -> JSONObject?)? = null

    private val _flags = MutableStateFlow(ControlFlags())
    val flags: StateFlow<ControlFlags> = _flags.asStateFlow()

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _guards = MutableStateFlow(RiskGuards())
    val guards: StateFlow<RiskGuards> = _guards.asStateFlow()

    private val _priceAlerts = MutableStateFlow<List<PriceAlert>>(emptyList())
    val priceAlerts: StateFlow<List<PriceAlert>> = _priceAlerts.asStateFlow()

    private val _chartRequest = MutableStateFlow(ChartRequest(count = DEFAULT_CHART_COUNT))
    val chartRequest: StateFlow<ChartRequest> = _chartRequest.asStateFlow()

    private val _chart = MutableStateFlow(ChartState())
    val chart: StateFlow<ChartState> = _chart.asStateFlow()
    private var chartKey = ""

    // Invoked (outside the lock) when the kill switch transitions to true.
    @Volatile
    var onKillSwitchEngaged: (() -> Unit)? = null

    // Invoked (outside the lock) when a price alert is triggered.
    @Volatile
    var onPriceAlertTriggered: ((PriceAlert, Double) -> Unit)? = null

    private var nextEventId = 1L
    private var nextActionId = 1L
    private val pendingActions = mutableListOf<TradeCommand>()
    private var events = mutableListOf<EventItem>()
    private var lastSignal: LastSignal? = null
    private var snapshot: Snapshot? = null
    private var lastStateAt = 0L

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs != null) return
            appContext = context.applicationContext
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs = p
            _flags.value = ControlFlags(
                pauseEntries = p.getBoolean(KEY_PAUSE, false),
                killSwitch = p.getBoolean(KEY_KILL, false),
                closeAllSeq = p.getLong(KEY_SEQ, 0L),
            )
            nextActionId = p.getLong(KEY_NEXT_ACTION_ID, 1L).coerceAtLeast(1L)
            _guards.value = RiskGuards(
                dailyLossPct = p.getFloat(KEY_GUARD_DAILY_LOSS, 0f).toDouble(),
                maxSpreadPts = p.getInt(KEY_GUARD_MAX_SPREAD, 0),
                trailingPts = p.getInt(KEY_GUARD_TRAILING_PTS, 0),
                trailingStepPts = p.getInt(KEY_GUARD_TRAILING_STEP, 50),
            )
            _priceAlerts.value = loadPriceAlertsLocked(p)
            val chartTf = normalizeChartTimeframe(p.getString(KEY_CHART_TF, "M15") ?: "M15") ?: "M15"
            _chartRequest.value = ChartRequest(
                symbol = (p.getString(KEY_CHART_SYMBOL, "") ?: "").trim(),
                timeframe = chartTf,
                count = p.getInt(KEY_CHART_COUNT, DEFAULT_CHART_COUNT).coerceIn(1, MAX_CHART_BARS),
            )
        }
    }

    fun normalizeChartTimeframe(tf: String): String? {
        val t = tf.trim().uppercase()
        return if (t in CHART_TIMEFRAMES) t else null
    }

    private fun persistLocked(f: ControlFlags) {
        prefs?.edit()
            ?.putBoolean(KEY_PAUSE, f.pauseEntries)
            ?.putBoolean(KEY_KILL, f.killSwitch)
            ?.putLong(KEY_SEQ, f.closeAllSeq)
            ?.apply()
    }

    fun setPauseEntries(paused: Boolean) {
        synchronized(lock) {
            val cur = _flags.value
            if (cur.pauseEntries == paused) return
            val next = cur.copy(pauseEntries = paused)
            _flags.value = next
            persistLocked(next)
        }
    }

    fun setKillSwitch(enabled: Boolean) {
        var engaged = false
        synchronized(lock) {
            val cur = _flags.value
            if (cur.killSwitch == enabled) return
            val next = cur.copy(killSwitch = enabled)
            _flags.value = next
            persistLocked(next)
            engaged = enabled
        }
        if (engaged) {
            onKillSwitchEngaged?.invoke()
        }
    }

    fun incrementCloseAll() {
        synchronized(lock) {
            val cur = _flags.value
            val next = cur.copy(closeAllSeq = cur.closeAllSeq + 1)
            _flags.value = next
            persistLocked(next)
        }
    }

    fun enqueueCommand(
        type: String,
        symbol: String = "",
        volume: Double = 0.0,
        price: Double = 0.0,
        sl: Double = 0.0,
        tp: Double = 0.0,
        ticket: Long = 0L,
        comment: String = "",
    ): Long {
        synchronized(lock) {
            val id = nextActionId++
            prefs?.edit()?.putLong(KEY_NEXT_ACTION_ID, nextActionId)?.apply()
            pendingActions.add(
                TradeCommand(
                    id = id,
                    type = type,
                    symbol = symbol,
                    volume = volume,
                    price = price,
                    sl = sl,
                    tp = tp,
                    ticket = ticket,
                    comment = comment,
                )
            )
            while (pendingActions.size > MAX_ACTIONS) {
                pendingActions.removeAt(0)
            }
            val desc = buildString {
                append("Queued $type")
                if (symbol.isNotBlank()) append(" $symbol")
                if (volume > 0.0) append(" ${volume}L")
                if (ticket > 0L) append(" #$ticket")
            }
            events.add(EventItem(nextEventId++, System.currentTimeMillis(), "info", desc))
            if (events.size > MAX_EVENTS) {
                events = events.subList(events.size - MAX_EVENTS, events.size).toMutableList()
            }
            publishLocked(System.currentTimeMillis())
            return id
        }
    }

    fun updateGuards(guards: RiskGuards) {
        synchronized(lock) {
            _guards.value = guards
            prefs?.edit()
                ?.putFloat(KEY_GUARD_DAILY_LOSS, guards.dailyLossPct.toFloat())
                ?.putInt(KEY_GUARD_MAX_SPREAD, guards.maxSpreadPts)
                ?.putInt(KEY_GUARD_TRAILING_PTS, guards.trailingPts)
                ?.putInt(KEY_GUARD_TRAILING_STEP, guards.trailingStepPts)
                ?.apply()
        }
    }

    fun addPriceAlert(symbol: String, targetPrice: Double, above: Boolean) {
        synchronized(lock) {
            val list = _priceAlerts.value.filterNot {
                it.symbol.equals(symbol, ignoreCase = true) && it.above == above && it.targetPrice == targetPrice
            } + PriceAlert(symbol = symbol, targetPrice = targetPrice, above = above)
            _priceAlerts.value = list
            persistPriceAlertsLocked(list)
        }
    }

    fun removePriceAlert(alert: PriceAlert) {
        synchronized(lock) {
            val list = _priceAlerts.value.filterNot { it == alert }
            _priceAlerts.value = list
            persistPriceAlertsLocked(list)
        }
    }

    fun removePriceAlertsForSymbol(symbol: String) {
        synchronized(lock) {
            val list = _priceAlerts.value.filterNot { it.symbol.equals(symbol, ignoreCase = true) }
            _priceAlerts.value = list
            persistPriceAlertsLocked(list)
        }
    }

    private fun loadPriceAlertsLocked(p: SharedPreferences): List<PriceAlert> {
        val raw = p.getString(KEY_PRICE_ALERTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<PriceAlert>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val sym = o.optString("symbol")
                if (sym.isNotEmpty()) {
                    list.add(
                        PriceAlert(
                            symbol = sym,
                            targetPrice = o.optDouble("target_price", 0.0),
                            above = o.optBoolean("above", true),
                        )
                    )
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistPriceAlertsLocked(list: List<PriceAlert>) {
        val arr = JSONArray()
        for (a in list) {
            val o = JSONObject()
            o.put("symbol", a.symbol)
            o.put("target_price", a.targetPrice)
            o.put("above", a.above)
            arr.put(o)
        }
        prefs?.edit()?.putString(KEY_PRICE_ALERTS, arr.toString())?.apply()
    }

    /** Update the chart request sent to the EA. Pass only the fields that change. */
    fun setChartRequest(
        symbol: String? = null,
        timeframe: String? = null,
        count: Int? = null,
    ): ChartRequest {
        synchronized(lock) {
            val cur = _chartRequest.value
            val nextSym = if (symbol != null) symbol.trim() else cur.symbol
            val nextTf = if (timeframe != null) {
                normalizeChartTimeframe(timeframe) ?: cur.timeframe
            } else cur.timeframe
            val nextCount = if (count != null) count.coerceIn(1, MAX_CHART_BARS) else cur.count
            val next = ChartRequest(symbol = nextSym, timeframe = nextTf, count = nextCount)
            if (next != cur) {
                _chartRequest.value = next
                persistChartRequestLocked(next)
            }
            return next
        }
    }

    private fun persistChartRequestLocked(req: ChartRequest) {
        prefs?.edit()
            ?.putString(KEY_CHART_SYMBOL, req.symbol)
            ?.putString(KEY_CHART_TF, req.timeframe)
            ?.putInt(KEY_CHART_COUNT, req.count)
            ?.apply()
    }

    private fun updateChartLocked(snapshot: Snapshot, now: Long) {
        val meta = snapshot.chart
        val fallbackEa = snapshot.ea
        val sym = meta?.symbol?.takeIf { it.isNotBlank() }
            ?: fallbackEa.symbol.takeIf { it.isNotBlank() && snapshot.bars.isNotEmpty() }
            ?: return
        val tf = meta?.timeframe?.takeIf { it.isNotBlank() }
            ?: fallbackEa.timeframe.uppercase().removePrefix("PERIOD_").takeIf { it.isNotBlank() && snapshot.bars.isNotEmpty() }
            ?: _chartRequest.value.timeframe

        // Auto-select the EA symbol when the user has not chosen one yet.
        if (_chartRequest.value.symbol.isBlank()) {
            val next = _chartRequest.value.copy(symbol = sym)
            _chartRequest.value = next
            persistChartRequestLocked(next)
        }

        val key = sym.lowercase() + "|" + tf.uppercase()
        val incoming = snapshot.bars
        val merged = if (key == chartKey && _chart.value.bars.isNotEmpty() && incoming.isNotEmpty()) {
            mergeBars(_chart.value.bars, incoming)
        } else {
            incoming
        }
        val cap = _chartRequest.value.count.coerceIn(1, MAX_CHART_BARS)
        val trimmed = if (merged.size > cap) merged.takeLast(cap) else merged
        chartKey = key
        _chart.value = ChartState(
            symbol = sym,
            timeframe = tf.uppercase(),
            count = meta?.count ?: trimmed.size,
            bars = trimmed,
            updatedAt = now,
        )
    }

    private fun mergeBars(existing: List<OhlcBar>, incoming: List<OhlcBar>): List<OhlcBar> {
        val byTime = LinkedHashMap<Long, OhlcBar>(existing.size + incoming.size)
        for (b in existing) byTime[b.t] = b
        for (b in incoming) byTime[b.t] = b
        return byTime.values.sortedBy { it.t }
    }

    /** Response body for GET /api/commands. */
    fun commandsJson(): String {
        val f: ControlFlags
        val g: RiskGuards
        val actions: List<TradeCommand>
        val chartReq: ChartRequest
        synchronized(lock) {
            f = _flags.value
            g = _guards.value
            actions = pendingActions.toList()
            chartReq = _chartRequest.value
        }
        val o = JSONObject()
        o.put("schema", SCHEMA)
        o.put("server_ts", System.currentTimeMillis())
        o.put("pause_entries", f.pauseEntries)
        o.put("kill_switch", f.killSwitch)
        o.put("close_all_seq", f.closeAllSeq)

        val guardsObj = JSONObject()
        guardsObj.put("daily_loss_pct", g.dailyLossPct)
        guardsObj.put("max_spread_pts", g.maxSpreadPts)
        guardsObj.put("trailing_pts", g.trailingPts)
        guardsObj.put("trailing_step", g.trailingStepPts)
        o.put("guards", guardsObj)

        val actionsArr = JSONArray()
        for (cmd in actions) {
            val ao = JSONObject()
            ao.put("id", cmd.id)
            ao.put("type", cmd.type)
            ao.put("symbol", cmd.symbol)
            ao.put("volume", cmd.volume)
            ao.put("price", cmd.price)
            ao.put("sl", cmd.sl)
            ao.put("tp", cmd.tp)
            ao.put("ticket", cmd.ticket)
            ao.put("comment", cmd.comment)
            actionsArr.put(ao)
        }
        o.put("actions", actionsArr)

        val chartObj = JSONObject()
        chartObj.put("symbol", chartReq.symbol)
        chartObj.put("timeframe", chartReq.timeframe)
        chartObj.put("count", chartReq.count)
        o.put("chart", chartObj)

        // Optional Kronos forecast summary for the active bot (or current chart
        // selection when no bot is active). Only fresh cached forecasts are sent;
        // the EA keeps its last forecast when this object is absent.
        val kronosObj = kronosSummaryForCommand(chartReq)
        if (kronosObj != null) o.put("kronos", kronosObj)
        return o.toString()
    }

    private fun kronosSummaryForCommand(chartReq: ChartRequest): JSONObject? {
        val (sym, tf) = try {
            val bs = BotStore.state.value
            val active = bs.activeBotId?.let { id -> bs.bots.firstOrNull { it.id == id } }
            if (active != null && active.symbol.isNotBlank()) {
                val period = normalizeChartTimeframe(active.period)
                    ?: active.period.trim().uppercase()
                active.symbol.trim() to period
            } else {
                chartReq.symbol.trim() to chartReq.timeframe
            }
        } catch (_: Exception) {
            chartReq.symbol.trim() to chartReq.timeframe
        }
        if (sym.isBlank() || tf.isBlank()) return null
        val provider = kronosForecastProvider
        if (provider != null) {
            return try {
                provider.invoke(sym, tf)
            } catch (_: Exception) {
                null
            }
        }
        val ctx = appContext ?: return null
        return try {
            KronosStore.commandsObject(ctx, sym, tf)
        } catch (_: Exception) {
            null
        }
    }

    /** Handles POST /api/state. Returns false if the body is not valid JSON. */
    fun handleStateBody(body: String): Boolean {
        val parsed = try {
            parseStatePayload(body)
        } catch (_: Exception) {
            return false
        }
        val now = System.currentTimeMillis()
        val triggeredAlerts = mutableListOf<Pair<PriceAlert, Double>>()
        var chartForObserver: ChartState? = null
        synchronized(lock) {
            snapshot = parsed.snapshot
            updateChartLocked(parsed.snapshot, now)
            chartForObserver = _chart.value
            val appliedId = parsed.snapshot.ea.appliedActionId
            if (appliedId > 0L) {
                pendingActions.removeAll { it.id <= appliedId }
            }
            val sig = parsed.lastSignal
            if (sig != null) {
                val prev = lastSignal
                if (prev == null || sig.ts >= prev.ts) lastSignal = sig
            }
            if (parsed.events.isNotEmpty()) {
                for (e in parsed.events) {
                    events.add(EventItem(nextEventId++, e.ts, e.level, e.msg))
                }
            }
            // Check price alerts against incoming quotes
            if (parsed.snapshot.quotes.isNotEmpty() && _priceAlerts.value.isNotEmpty()) {
                val remaining = mutableListOf<PriceAlert>()
                for (alert in _priceAlerts.value) {
                    val q = parsed.snapshot.quotes.firstOrNull {
                        it.symbol.equals(alert.symbol, ignoreCase = true)
                    }
                    val hit = if (q != null && q.bid > 0.0) {
                        if (alert.above) q.bid >= alert.targetPrice else q.bid <= alert.targetPrice
                    } else {
                        false
                    }
                    if (hit && q != null) {
                        triggeredAlerts.add(alert to q.bid)
                        val dir = if (alert.above) ">=" else "<="
                        events.add(
                            EventItem(
                                nextEventId++,
                                now,
                                "warn",
                                "Price alert: ${alert.symbol} hit ${q.bid} ($dir ${alert.targetPrice})",
                            )
                        )
                    } else {
                        remaining.add(alert)
                    }
                }
                if (triggeredAlerts.isNotEmpty()) {
                    _priceAlerts.value = remaining
                    persistPriceAlertsLocked(remaining)
                }
            }
            if (events.size > MAX_EVENTS) {
                events = events.subList(events.size - MAX_EVENTS, events.size).toMutableList()
            }
            lastStateAt = now
            publishLocked(now)
        }
        val cb = onPriceAlertTriggered
        if (cb != null) {
            for ((alert, price) in triggeredAlerts) {
                cb.invoke(alert, price)
            }
        }
        val ctx = appContext
        if (ctx != null) {
            try {
                KronosStore.handleObservedState(ctx, parsed.snapshot, chartForObserver)
            } catch (_: Exception) {
                // Kronos observer must never break state ingestion.
            }
        }
        return true
    }

    /** Records a lightweight /heartbeat ping from the EA or test harness. */
    fun recordHeartbeat() {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            lastStateAt = now
            publishLocked(now)
        }
    }

    /** Called periodically by the foreground service to refresh online state. */
    fun tick(now: Long) {
        synchronized(lock) {
            val prev = _ui.value
            val online = lastStateAt > 0L && now - lastStateAt <= OFFLINE_AFTER_MS
            if (prev.online != online || now - prev.now >= 1000L) {
                publishLocked(now)
            }
        }
    }

    private fun publishLocked(now: Long) {
        val online = lastStateAt > 0L && now - lastStateAt <= OFFLINE_AFTER_MS
        _ui.value = UiState(
            snapshot = snapshot,
            lastSignal = lastSignal,
            events = events.toList(),
            lastStateAt = lastStateAt,
            now = now,
            online = online,
        )
    }
}
