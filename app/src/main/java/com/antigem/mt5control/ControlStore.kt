package com.antigem.mt5control

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private const val MAX_EVENTS = 200
    const val SCHEMA = 1
    const val OFFLINE_AFTER_MS = 15_000L

    private val lock = Any()
    private var prefs: SharedPreferences? = null

    private val _flags = MutableStateFlow(ControlFlags())
    val flags: StateFlow<ControlFlags> = _flags.asStateFlow()

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    // Invoked (outside the lock) when the kill switch transitions to true.
    @Volatile
    var onKillSwitchEngaged: (() -> Unit)? = null

    private var nextEventId = 1L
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

    /** Response body for GET /api/commands. */
    fun commandsJson(): String {
        val f = _flags.value
        val o = JSONObject()
        o.put("schema", SCHEMA)
        o.put("server_ts", System.currentTimeMillis())
        o.put("pause_entries", f.pauseEntries)
        o.put("kill_switch", f.killSwitch)
        o.put("close_all_seq", f.closeAllSeq)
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
        synchronized(lock) {
            snapshot = parsed.snapshot
            val sig = parsed.lastSignal
            if (sig != null) {
                val prev = lastSignal
                if (prev == null || sig.ts >= prev.ts) lastSignal = sig
            }
            if (parsed.events.isNotEmpty()) {
                for (e in parsed.events) {
                    events.add(EventItem(nextEventId++, e.ts, e.level, e.msg))
                }
                if (events.size > MAX_EVENTS) {
                    events = events.subList(events.size - MAX_EVENTS, events.size).toMutableList()
                }
            }
            lastStateAt = now
            publishLocked(now)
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
