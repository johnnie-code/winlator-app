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
    private const val MAX_EVENTS = 200
    private const val MAX_ACTIONS = 50
    const val SCHEMA = 1
    const val OFFLINE_AFTER_MS = 15_000L

    private val lock = Any()
    private var prefs: SharedPreferences? = null

    private val _flags = MutableStateFlow(ControlFlags())
    val flags: StateFlow<ControlFlags> = _flags.asStateFlow()

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _guards = MutableStateFlow(RiskGuards())
    val guards: StateFlow<RiskGuards> = _guards.asStateFlow()

    private val _priceAlerts = MutableStateFlow<List<PriceAlert>>(emptyList())
    val priceAlerts: StateFlow<List<PriceAlert>> = _priceAlerts.asStateFlow()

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
        }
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

    /** Response body for GET /api/commands. */
    fun commandsJson(): String {
        val f: ControlFlags
        val g: RiskGuards
        val actions: List<TradeCommand>
        synchronized(lock) {
            f = _flags.value
            g = _guards.value
            actions = pendingActions.toList()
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
        return o.toString()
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
        synchronized(lock) {
            snapshot = parsed.snapshot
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
