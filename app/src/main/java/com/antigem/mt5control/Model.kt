package com.antigem.mt5control

import org.json.JSONObject

data class EaInfo(
    val name: String = "",
    val version: String = "",
    val symbol: String = "",
    val timeframe: String = "",
    val magic: Long = 0L,
    val paused: Boolean = false,
    val halted: Boolean = false,
    val appliedCloseAllSeq: Long = 0L,
    val appliedActionId: Long = 0L,
)

data class Account(
    val login: Long = 0L,
    val server: String = "",
    val currency: String = "USD",
    val balance: Double = 0.0,
    val equity: Double = 0.0,
    val margin: Double = 0.0,
    val freeMargin: Double = 0.0,
    val leverage: Long = 0L,
)

data class Position(
    val ticket: Long = 0L,
    val symbol: String = "",
    val type: String = "",
    val volume: Double = 0.0,
    val openPrice: Double = 0.0,
    val sl: Double = 0.0,
    val tp: Double = 0.0,
    val profit: Double = 0.0,
    val openTime: Long = 0L,
    val comment: String = "",
)

data class LastSignal(
    val ts: Long = 0L,
    val action: String = "",
    val reason: String = "",
    val price: Double = 0.0,
)

data class EventItem(
    val id: Long,
    val ts: Long,
    val level: String, // "info" or "warn"
    val msg: String,
)

data class EaStats(
    val ticks: Long = 0L,
    val tradesToday: Long = 0L,
)

data class Quote(
    val symbol: String = "",
    val bid: Double = 0.0,
    val ask: Double = 0.0,
    val spread: Int = 0,
    val digits: Int = 5,
    val point: Double = 0.00001,
)

data class OhlcBar(
    val t: Long = 0L,
    val o: Double = 0.0,
    val h: Double = 0.0,
    val l: Double = 0.0,
    val c: Double = 0.0,
    val v: Long = 0L,
)

/** Meta echoed by the EA for the bars array ("chart":{"symbol","timeframe","count"}). */
data class ChartMeta(
    val symbol: String = "",
    val timeframe: String = "",
    val count: Int = 0,
)

/** Chart request sent to the EA in GET /api/commands ("chart" object). */
data class ChartRequest(
    val symbol: String = "",
    val timeframe: String = "M15",
    val count: Int = 160,
)

val CHART_TIMEFRAMES = listOf("M1", "M5", "M15", "M30", "H1", "H4", "D1")

/** Chart data echoed by the EA (meta + rolling merged bars). */
data class ChartState(
    val symbol: String = "",
    val timeframe: String = "",
    val count: Int = 0,
    val bars: List<OhlcBar> = emptyList(),
    val updatedAt: Long = 0L,
)

data class ClosedDeal(
    val ticket: Long = 0L,
    val symbol: String = "",
    val type: String = "",
    val volume: Double = 0.0,
    val price: Double = 0.0,
    val profit: Double = 0.0,
    val swap: Double = 0.0,
    val commission: Double = 0.0,
    val ts: Long = 0L,
)

data class TradeCommand(
    val id: Long = 0L,
    val type: String = "",
    val symbol: String = "",
    val volume: Double = 0.0,
    val price: Double = 0.0,
    val sl: Double = 0.0,
    val tp: Double = 0.0,
    val ticket: Long = 0L,
    val comment: String = "",
)

data class RiskGuards(
    val dailyLossPct: Double = 0.0,
    val maxSpreadPts: Int = 0,
    val trailingPts: Int = 0,
    val trailingStepPts: Int = 50,
)

data class PriceAlert(
    val symbol: String = "",
    val targetPrice: Double = 0.0,
    val above: Boolean = true,
)

data class Snapshot(
    val ts: Long = 0L,
    val ea: EaInfo = EaInfo(),
    val account: Account = Account(),
    val positions: List<Position> = emptyList(),
    val stats: EaStats = EaStats(),
    val quotes: List<Quote> = emptyList(),
    val bars: List<OhlcBar> = emptyList(),
    val history: List<ClosedDeal> = emptyList(),
    val chart: ChartMeta? = null,
)

data class ControlFlags(
    val pauseEntries: Boolean = false,
    val killSwitch: Boolean = false,
    val closeAllSeq: Long = 0L,
)

data class UiState(
    val snapshot: Snapshot? = null,
    val lastSignal: LastSignal? = null,
    val events: List<EventItem> = emptyList(),
    val lastStateAt: Long = 0L,
    val now: Long = 0L,
    val online: Boolean = false,
)

data class RawEvent(val ts: Long, val level: String, val msg: String)

data class ParsedState(
    val snapshot: Snapshot,
    val lastSignal: LastSignal?,
    val events: List<RawEvent>,
)

private fun JSONObject.optStr(key: String, def: String = ""): String {
    if (!has(key) || isNull(key)) return def
    return optString(key, def)
}

private fun JSONObject.optLng(key: String, def: Long = 0L): Long {
    if (!has(key) || isNull(key)) return def
    return try {
        optLong(key, def)
    } catch (_: Exception) {
        def
    }
}

private fun JSONObject.optDbl(key: String, def: Double = 0.0): Double {
    if (!has(key) || isNull(key)) return def
    val v = try {
        optDouble(key, def)
    } catch (_: Exception) {
        def
    }
    return if (v.isNaN() || v.isInfinite()) def else v
}

private fun JSONObject.optBool(key: String, def: Boolean = false): Boolean {
    if (!has(key) || isNull(key)) return def
    return try {
        optBoolean(key, def)
    } catch (_: Exception) {
        def
    }
}

/**
 * Parses a POST /api/state body per PROTOCOL.md. Tolerant: unknown fields are
 * ignored and missing fields fall back to defaults. Throws on malformed JSON.
 */
@Throws(Exception::class)
fun parseStatePayload(body: String): ParsedState {
    val root = JSONObject(body)
    val ts = root.optLng("ts", 0L)

    val eaObj = root.optJSONObject("ea")
    val ea = EaInfo(
        name = eaObj?.optStr("name") ?: "",
        version = eaObj?.optStr("version") ?: "",
        symbol = eaObj?.optStr("symbol") ?: "",
        timeframe = eaObj?.optStr("timeframe") ?: "",
        magic = eaObj?.optLng("magic", 0L) ?: 0L,
        paused = eaObj?.optBool("paused") ?: false,
        halted = eaObj?.optBool("halted") ?: false,
        appliedCloseAllSeq = eaObj?.optLng("applied_close_all_seq", 0L) ?: 0L,
        appliedActionId = eaObj?.optLng("applied_action_id", 0L) ?: 0L,
    )

    val accObj = root.optJSONObject("account")
    val account = Account(
        login = accObj?.optLng("login", 0L) ?: 0L,
        server = accObj?.optStr("server") ?: "",
        currency = accObj?.optStr("currency", "USD") ?: "USD",
        balance = accObj?.optDbl("balance") ?: 0.0,
        equity = accObj?.optDbl("equity") ?: 0.0,
        margin = accObj?.optDbl("margin") ?: 0.0,
        freeMargin = accObj?.optDbl("free_margin") ?: 0.0,
        leverage = accObj?.optLng("leverage", 0L) ?: 0L,
    )

    val positions = mutableListOf<Position>()
    val posArr = root.optJSONArray("positions")
    if (posArr != null) {
        for (i in 0 until posArr.length()) {
            val o = posArr.optJSONObject(i) ?: continue
            positions.add(
                Position(
                    ticket = o.optLng("ticket"),
                    symbol = o.optStr("symbol", ea.symbol),
                    type = o.optStr("type", ""),
                    volume = o.optDbl("volume"),
                    openPrice = o.optDbl("open_price"),
                    sl = o.optDbl("sl"),
                    tp = o.optDbl("tp"),
                    profit = o.optDbl("profit"),
                    openTime = o.optLng("open_time"),
                    comment = o.optStr("comment"),
                )
            )
        }
    }

    val lastSignal = root.optJSONObject("last_signal")?.let {
        LastSignal(
            ts = it.optLng("ts"),
            action = it.optStr("action"),
            reason = it.optStr("reason"),
            price = it.optDbl("price"),
        )
    }

    val events = mutableListOf<RawEvent>()
    val evArr = root.optJSONArray("events")
    if (evArr != null) {
        for (i in 0 until evArr.length()) {
            val o = evArr.optJSONObject(i) ?: continue
            val msg = o.optStr("msg")
            if (msg.isEmpty()) continue
            val rawLevel = o.optStr("level", "info").lowercase()
            val level = if (rawLevel == "warn" || rawLevel == "warning") "warn" else "info"
            events.add(RawEvent(o.optLng("ts"), level, msg))
        }
    }

    val statsObj = root.optJSONObject("stats")
    val stats = EaStats(
        ticks = statsObj?.optLng("ticks", 0L) ?: 0L,
        tradesToday = statsObj?.optLng("trades_today", 0L) ?: 0L,
    )

    val quotes = mutableListOf<Quote>()
    val qArr = root.optJSONArray("quotes")
    if (qArr != null) {
        for (i in 0 until qArr.length()) {
            val o = qArr.optJSONObject(i) ?: continue
            val sym = o.optStr("symbol")
            if (sym.isEmpty()) continue
            quotes.add(
                Quote(
                    symbol = sym,
                    bid = o.optDbl("bid"),
                    ask = o.optDbl("ask"),
                    spread = o.optLng("spread", 0L).toInt(),
                    digits = o.optLng("digits", 5L).toInt().coerceIn(0, 10),
                    point = o.optDbl("point", 0.00001),
                )
            )
        }
    }

    val bars = mutableListOf<OhlcBar>()
    val bArr = root.optJSONArray("bars")
    if (bArr != null) {
        for (i in 0 until bArr.length()) {
            val o = bArr.optJSONObject(i) ?: continue
            bars.add(
                OhlcBar(
                    t = o.optLng("t"),
                    o = o.optDbl("o"),
                    h = o.optDbl("h"),
                    l = o.optDbl("l"),
                    c = o.optDbl("c"),
                    v = o.optLng("v", 0L).coerceAtLeast(0L),
                )
            )
        }
    }

    val chart = root.optJSONObject("chart")?.let {
        val sym = it.optStr("symbol")
        val tf = it.optStr("timeframe").uppercase()
        if (sym.isEmpty() && tf.isEmpty()) null
        else ChartMeta(
            symbol = sym,
            timeframe = tf,
            count = it.optLng("count", 0L).toInt().coerceIn(0, 240),
        )
    }

    val history = mutableListOf<ClosedDeal>()
    val hArr = root.optJSONArray("history")
    if (hArr != null) {
        for (i in 0 until hArr.length()) {
            val o = hArr.optJSONObject(i) ?: continue
            history.add(
                ClosedDeal(
                    ticket = o.optLng("ticket"),
                    symbol = o.optStr("symbol"),
                    type = o.optStr("type"),
                    volume = o.optDbl("volume"),
                    price = o.optDbl("price"),
                    profit = o.optDbl("profit"),
                    swap = o.optDbl("swap"),
                    commission = o.optDbl("commission"),
                    ts = o.optLng("ts"),
                )
            )
        }
    }

    return ParsedState(
        snapshot = Snapshot(
            ts = ts,
            ea = ea,
            account = account,
            positions = positions,
            stats = stats,
            quotes = quotes,
            bars = bars,
            history = history,
            chart = chart,
        ),
        lastSignal = lastSignal,
        events = events,
    )
}
