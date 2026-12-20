package com.antigem.mt5control

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class NotifCategory(val key: String) {
    TRADE("trade"),
    RISK("risk"),
    BOT("bot"),
    SYSTEM("system"),
}

data class NotifPrefs(
    val trades: Boolean = true,
    val risk: Boolean = true,
    val bot: Boolean = true,
    val system: Boolean = true,
)

data class NotifEntry(
    val id: Long,
    val ts: Long,
    val category: NotifCategory,
    val title: String,
    val body: String,
    val read: Boolean = false,
)

/**
 * Process-wide notification center: mirrors Android notifications into an
 * in-app, persisted log with per-category switches. Channels live under
 * "crimson_*" so BridgeService keeps owning "bridge_status" / id 1001.
 */
object NotificationCenter {
    private const val TAG = "NotificationCenter"
    private const val PREFS = "crimson_notifications"
    private const val KEY_LOG = "log_json"
    private const val KEY_NEXT_ID = "next_id"
    private const val KEY_TRADES = "trades"
    private const val KEY_RISK = "risk"
    private const val KEY_BOT = "bot"
    private const val KEY_SYSTEM = "system"
    private const val MAX_LOG = 200
    private const val DEDUPE_WINDOW_MS = 3000L
    private const val NOTIF_ID_BASE = 2000
    private const val NOTIF_ID_RANGE = 1000

    const val CHANNEL_TRADES = "crimson_trades"
    const val CHANNEL_RISK = "crimson_risk"
    const val CHANNEL_BOT = "crimson_bot"
    const val CHANNEL_SYSTEM = "crimson_system"

    private val lock = Any()

    @Volatile
    private var sp: SharedPreferences? = null
    private var nextId = 1L
    private val recentKeys = HashMap<String, Long>()

    private val _log = MutableStateFlow<List<NotifEntry>>(emptyList())
    val log: StateFlow<List<NotifEntry>> = _log.asStateFlow()

    private val _prefs = MutableStateFlow(NotifPrefs())
    val prefs: StateFlow<NotifPrefs> = _prefs.asStateFlow()

    /** Idempotent; loads prefs + persisted log and creates channels. */
    fun init(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (sp != null) return
            val p = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            try {
                ensureChannels(appCtx)
            } catch (e: Exception) {
                Log.w(TAG, "channel setup failed: ${e.message}")
            }
            _prefs.value = NotifPrefs(
                trades = p.getBoolean(KEY_TRADES, true),
                risk = p.getBoolean(KEY_RISK, true),
                bot = p.getBoolean(KEY_BOT, true),
                system = p.getBoolean(KEY_SYSTEM, true),
            )
            val entries = loadLogLocked(p)
            var loadedNext = p.getLong(KEY_NEXT_ID, 1L).coerceAtLeast(1L)
            val maxId = entries.maxOfOrNull { it.id } ?: 0L
            if (loadedNext <= maxId) loadedNext = maxId + 1L
            nextId = loadedNext
            _log.value = entries
            sp = p
        }
    }

    fun setCategoryEnabled(context: Context, category: NotifCategory, enabled: Boolean) {
        val appCtx = context.applicationContext
        ensureInit(appCtx)
        synchronized(lock) {
            val cur = _prefs.value
            val next = when (category) {
                NotifCategory.TRADE -> cur.copy(trades = enabled)
                NotifCategory.RISK -> cur.copy(risk = enabled)
                NotifCategory.BOT -> cur.copy(bot = enabled)
                NotifCategory.SYSTEM -> cur.copy(system = enabled)
            }
            _prefs.value = next
            sp?.edit()?.putBoolean(prefKey(category), enabled)?.apply()
        }
    }

    /** Safe from any thread. Skips both posting and logging for disabled categories. */
    fun notify(
        context: Context,
        category: NotifCategory,
        title: String,
        body: String,
        key: String? = null,
    ) {
        deliver(context.applicationContext, category, title, body, key, bypassPrefs = false)
    }

    fun markAllRead(context: Context) {
        val appCtx = context.applicationContext
        ensureInit(appCtx)
        synchronized(lock) {
            val cur = _log.value
            if (cur.none { !it.read }) return
            val next = cur.map { if (it.read) it else it.copy(read = true) }
            _log.value = next
            persistLocked(next)
        }
    }

    fun clearLog(context: Context) {
        val appCtx = context.applicationContext
        ensureInit(appCtx)
        synchronized(lock) {
            recentKeys.clear()
            _log.value = emptyList()
            persistLocked(emptyList())
        }
        try {
            val nm = appCtx.getSystemService(NotificationManager::class.java)
            if (nm != null) {
                for (notif in nm.activeNotifications) {
                    val id = notif.id
                    if (id in NOTIF_ID_BASE until NOTIF_ID_BASE + NOTIF_ID_RANGE) {
                        nm.cancel(id)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "cancel notifications failed: ${e.message}")
        }
    }

    fun sendTest(context: Context) {
        val appCtx = context.applicationContext
        ensureInit(appCtx)
        deliver(
            appCtx,
            NotifCategory.SYSTEM,
            "CrimsonDesk test alert",
            "Notifications are working. You will get alerts for trades, risk, bots and system events.",
            key = "test_${System.currentTimeMillis()}",
            bypassPrefs = true,
        )
    }

    fun unreadCount(): Int = _log.value.count { !it.read }

    private fun deliver(
        appCtx: Context,
        category: NotifCategory,
        title: String,
        body: String,
        key: String?,
        bypassPrefs: Boolean,
    ) {
        ensureInit(appCtx)
        val now = System.currentTimeMillis()
        val dedupeKey = key?.takeIf { it.isNotBlank() } ?: "${category.key}|$title|$body"
        synchronized(lock) {
            if (!bypassPrefs && !isEnabled(_prefs.value, category)) return
            val prevAt = recentKeys[dedupeKey]
            if (prevAt != null && now >= prevAt && now - prevAt < DEDUPE_WINDOW_MS) return
            if (recentKeys.size > 100) {
                val cutoff = now - DEDUPE_WINDOW_MS
                recentKeys.entries.removeAll { it.value < cutoff }
            }
            recentKeys[dedupeKey] = now
            val entry = NotifEntry(
                id = nextId++,
                ts = now,
                category = category,
                title = title,
                body = body,
                read = false,
            )
            val next = (_log.value + entry).takeLast(MAX_LOG)
            _log.value = next
            persistLocked(next)
        }
        postAndroidNotification(appCtx, category, title, body, notificationIdFor(dedupeKey))
    }

    private fun ensureInit(context: Context) {
        if (sp == null) init(context)
    }

    private fun isEnabled(p: NotifPrefs, category: NotifCategory): Boolean = when (category) {
        NotifCategory.TRADE -> p.trades
        NotifCategory.RISK -> p.risk
        NotifCategory.BOT -> p.bot
        NotifCategory.SYSTEM -> p.system
    }

    private fun prefKey(category: NotifCategory): String = when (category) {
        NotifCategory.TRADE -> KEY_TRADES
        NotifCategory.RISK -> KEY_RISK
        NotifCategory.BOT -> KEY_BOT
        NotifCategory.SYSTEM -> KEY_SYSTEM
    }

    private fun channelFor(category: NotifCategory): String = when (category) {
        NotifCategory.TRADE -> CHANNEL_TRADES
        NotifCategory.RISK -> CHANNEL_RISK
        NotifCategory.BOT -> CHANNEL_BOT
        NotifCategory.SYSTEM -> CHANNEL_SYSTEM
    }

    private fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            makeChannel(
                CHANNEL_TRADES,
                "Trade activity",
                NotificationManager.IMPORTANCE_DEFAULT,
                "Position opens and closes",
            )
        )
        nm.createNotificationChannel(
            makeChannel(
                CHANNEL_RISK,
                "Risk & alerts",
                NotificationManager.IMPORTANCE_HIGH,
                "EA alerts, price alerts and kill switch events",
            )
        )
        nm.createNotificationChannel(
            makeChannel(
                CHANNEL_BOT,
                "Bots & jobs",
                NotificationManager.IMPORTANCE_DEFAULT,
                "Bot actions and job results",
            )
        )
        nm.createNotificationChannel(
            makeChannel(
                CHANNEL_SYSTEM,
                "System & VPS",
                NotificationManager.IMPORTANCE_DEFAULT,
                "Bridge status, account switches and VPS events",
            )
        )
    }

    private fun makeChannel(id: String, name: String, importance: Int, desc: String): NotificationChannel =
        NotificationChannel(id, name, importance).apply {
            description = desc
        }

    private fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun postAndroidNotification(
        context: Context,
        category: NotifCategory,
        title: String,
        body: String,
        notificationId: Int,
    ) {
        try {
            if (!canPost(context)) {
                Log.i(TAG, "notification skipped (permission disabled): $title")
                return
            }
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val pending = PendingIntent.getActivity(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val isRisk = category == NotifCategory.RISK
            val notif = NotificationCompat.Builder(context, channelFor(category))
                .setSmallIcon(
                    if (isRisk) android.R.drawable.stat_sys_warning
                    else android.R.drawable.stat_notify_chat
                )
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pending)
                .setPriority(
                    if (isRisk) NotificationCompat.PRIORITY_HIGH
                    else NotificationCompat.PRIORITY_DEFAULT
                )
                .setCategory(
                    if (isRisk) NotificationCompat.CATEGORY_ALARM
                    else NotificationCompat.CATEGORY_STATUS
                )
                .setColor(if (isRisk) Color.rgb(0xD9, 0x26, 0x38) else Color.rgb(0xC8, 0x1E, 0x2F))
                .build()
            NotificationManagerCompat.from(context).notify(notificationId, notif)
        } catch (e: Exception) {
            Log.w(TAG, "post failed: ${e.message}")
        }
    }

    private fun loadLogLocked(sp: SharedPreferences): List<NotifEntry> {
        val raw = sp.getString(KEY_LOG, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<NotifEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val catKey = o.optString("category", "")
                val category = NotifCategory.entries.firstOrNull {
                    it.key == catKey || it.name.equals(catKey, ignoreCase = true)
                } ?: continue
                list.add(
                    NotifEntry(
                        id = o.optLong("id", 0L),
                        ts = o.optLong("ts", 0L),
                        category = category,
                        title = o.optString("title", ""),
                        body = o.optString("body", ""),
                        read = o.optBoolean("read", false),
                    )
                )
            }
            list.takeLast(MAX_LOG)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistLocked(entries: List<NotifEntry>) {
        val p = sp ?: return
        try {
            val arr = JSONArray()
            for (e in entries) {
                val o = JSONObject()
                o.put("id", e.id)
                o.put("ts", e.ts)
                o.put("category", e.category.key)
                o.put("title", e.title)
                o.put("body", e.body)
                o.put("read", e.read)
                arr.put(o)
            }
            p.edit()
                .putString(KEY_LOG, arr.toString())
                .putLong(KEY_NEXT_ID, nextId)
                .apply()
        } catch (e: Exception) {
            Log.w(TAG, "persist failed: ${e.message}")
        }
    }

    private fun stableHash(text: String): Int {
        var hash = -2128831035 // 0x811C9DC5 (FNV-1a offset basis)
        for (ch in text) {
            hash = hash xor ch.code
            hash *= 16777619
        }
        return hash
    }

    private fun notificationIdFor(key: String): Int {
        val h = stableHash(key) and 0x7FFFFFFF
        return NOTIF_ID_BASE + (h % NOTIF_ID_RANGE)
    }
}
