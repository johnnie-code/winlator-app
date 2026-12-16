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

data class Snapshot(
    val ts: Long = 0L,
    val ea: EaInfo = EaInfo(),
    val account: Account = Account(),
    val positions: List<Position> = emptyList(),
    val stats: EaStats = EaStats(),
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

    return ParsedState(
        snapshot = Snapshot(ts = ts, ea = ea, account = account, positions = positions, stats = stats),
        lastSignal = lastSignal,
        events = events,
    )
}
