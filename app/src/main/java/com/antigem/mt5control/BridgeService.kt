package com.antigem.mt5control

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Foreground service that owns the HTTP bridge, the notification feed and the
 * online/alert state machine. Uses START_STICKY so closing the activity does
 * not stop the bridge.
 */
class BridgeService : Service() {

    companion object {
        private const val TAG = "BridgeService"
        private const val CHANNEL_STATUS = "bridge_status"
        private const val NOTIF_STATUS_ID = 1001
        private const val TICK_MS = 500L
        private const val RUNTIME_REFRESH_EVERY_TICKS = 6 // ~3s at 500ms tick
    }

    private var server: BridgeServer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickerJob: Job? = null

    // Event tracker state, only touched from the ticker coroutine.
    private var firstTick = true
    private var wasOnline = false
    private var prevSnapshot: Snapshot? = null
    private var prevFlags: ControlFlags = ControlFlags()
    private var prevPaused = false
    private var lastKill = false
    private var lastSeenEventId = 0L
    private val prevJobStates = mutableMapOf<String, JobState>()
    private var prevLoginServer: String = ""
    private val lastProfitByTicket = mutableMapOf<Long, Double>()
    private var runtimeTickCounter = 0

    @Volatile
    private var lastNotifKey: String? = null

    @Volatile
    private var bindFailed = false

    override fun onCreate() {
        super.onCreate()
        val appCtx = applicationContext
        ControlStore.init(appCtx)
        NotificationCenter.init(appCtx)
        VpsManager.init(appCtx)
        JobManager.startPolling(appCtx)
        createChannels()

        ControlStore.onKillSwitchEngaged = {
            NotificationCenter.notify(
                appCtx,
                NotifCategory.RISK,
                "Kill switch engaged",
                "Trading halted. The EA closes its positions and blocks new entries until you release the kill switch.",
                key = "kill_on",
            )
        }
        ControlStore.onPriceAlertTriggered = { alert, price ->
            NotificationCenter.notify(
                appCtx,
                NotifCategory.RISK,
                "Price alert: ${alert.symbol}",
                "${alert.symbol} hit $price (${if (alert.above) "≥" else "≤"} ${alert.targetPrice})",
                key = "price_${alert.symbol}_${alert.targetPrice}_${alert.above}",
            )
        }

        startForegroundCompat(buildStatusNotification("waiting for EA"))
        VpsManager.startKeepAlive(appCtx)

        try {
            AgentApiServer.init(appCtx)
            AgentApiServer.start(appCtx)
        } catch (e: Exception) {
            Log.w(TAG, "Agent API server start failed: ${e.message}")
        }

        val srv = BridgeServer()
        bindFailed = !srv.start()
        server = srv

        try {
            RelayClient.start(applicationContext)
        } catch (e: Exception) {
            Log.w(TAG, "Relay client start failed: ${e.message}")
        }

        try {
            BotController.maybeAutoStart(applicationContext)
        } catch (e: Exception) {
            Log.w(TAG, "Bot auto-start failed: ${e.message}")
        }

        tickerJob = serviceScope.launch { tickerLoop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        try {
            VpsManager.onTaskRemoved(applicationContext)
        } catch (e: Exception) {
            Log.w(TAG, "onTaskRemoved error: ${e.message}")
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        ControlStore.onKillSwitchEngaged = null
        ControlStore.onPriceAlertTriggered = null
        tickerJob?.cancel()
        serviceScope.cancel()
        try {
            RelayClient.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Relay client stop failed: ${e.message}")
        }
        try {
            AgentApiServer.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Agent API server stop failed: ${e.message}")
        }
        server?.stop()
        server = null
        try {
            VpsManager.stopKeepAlive(applicationContext)
        } catch (e: Exception) {
            Log.w(TAG, "VPS stopKeepAlive failed: ${e.message}")
        }
        super.onDestroy()
    }

    private suspend fun tickerLoop() {
        while (serviceScope.isActive) {
            try {
                val appCtx = applicationContext
                val now = System.currentTimeMillis()
                ControlStore.tick(now)
                val ui = ControlStore.ui.value
                val flags = ControlStore.flags.value
                val snapshot = ui.snapshot

                if (firstTick) {
                    seedTracker(ui, flags)
                } else {
                    trackChanges(appCtx, ui, flags, snapshot)
                }

                runtimeTickCounter++
                if (runtimeTickCounter == 1 || runtimeTickCounter % RUNTIME_REFRESH_EVERY_TICKS == 0) {
                    try {
                        RuntimeManager.refreshStatus(appCtx)
                    } catch (e: Exception) {
                        Log.w(TAG, "runtime refresh failed: ${e.message}")
                    }
                }
                val runtimeRunning = RuntimeManager.state.value.runtimeRunning
                VpsManager.onServiceTick(appCtx, ui.online, runtimeRunning)

                updateStatusNotification(ui.online, flags.killSwitch)
            } catch (e: Exception) {
                Log.w(TAG, "ticker error: ${e.message}")
            }
            delay(TICK_MS)
        }
    }

    private fun seedTracker(ui: UiState, flags: ControlFlags) {
        firstTick = false
        wasOnline = ui.online
        prevFlags = flags
        prevPaused = flags.pauseEntries
        lastKill = flags.killSwitch
        prevSnapshot = ui.snapshot
        prevLoginServer = ui.snapshot?.let { accountKey(it.account) } ?: ""
        lastSeenEventId = ui.events.maxOfOrNull { it.id } ?: 0L
        prevJobStates.clear()
        JobManager.state.value.jobs.forEach { prevJobStates[it.id] = it.state }
        lastProfitByTicket.clear()
        ui.snapshot?.positions?.forEach { pos ->
            if (pos.ticket > 0L) lastProfitByTicket[pos.ticket] = pos.profit
        }
    }

    private fun trackChanges(
        appCtx: Context,
        ui: UiState,
        flags: ControlFlags,
        snapshot: Snapshot?,
    ) {
        // Bridge online / offline transitions.
        if (ui.online != wasOnline) {
            if (ui.online) {
                NotificationCenter.notify(
                    appCtx,
                    NotifCategory.SYSTEM,
                    "EA back online",
                    "MT5 bridge is receiving state again.",
                    key = "online",
                )
            } else {
                NotificationCenter.notify(
                    appCtx,
                    NotifCategory.SYSTEM,
                    "EA offline",
                    "No state from the EA for over 15 seconds. Check that the MT5 PC and EA are running.",
                    key = "offline",
                )
            }
            wasOnline = ui.online
        }

        // Kill switch release (engagement is notified by the ControlStore callback).
        if (lastKill && !flags.killSwitch) {
            NotificationCenter.notify(
                appCtx,
                NotifCategory.RISK,
                "Kill switch released",
                "Trading is enabled again. The EA can open new positions.",
                key = "kill_off",
            )
        }
        lastKill = flags.killSwitch

        // Entries paused / resumed.
        if (prevPaused != flags.pauseEntries) {
            if (flags.pauseEntries) {
                NotificationCenter.notify(
                    appCtx,
                    NotifCategory.BOT,
                    "Entries paused",
                    "The EA will not open new positions until you resume entries.",
                    key = "entries_paused",
                )
            } else {
                NotificationCenter.notify(
                    appCtx,
                    NotifCategory.BOT,
                    "Entries resumed",
                    "The EA can open new positions again.",
                    key = "entries_resumed",
                )
            }
            prevPaused = flags.pauseEntries
        }

        // Account switch detection.
        if (snapshot != null) {
            val curLoginServer = accountKey(snapshot.account)
            if (prevLoginServer.isNotEmpty() && curLoginServer != prevLoginServer) {
                val login = snapshot.account.login
                val server = snapshot.account.server
                NotificationCenter.notify(
                    appCtx,
                    NotifCategory.SYSTEM,
                    "Account switched",
                    "Now on $login @ $server",
                    key = "acct_$login",
                )
            }
            prevLoginServer = curLoginServer
        }

        // Position open/close diff (only while online and after a seeded snapshot).
        val previous = prevSnapshot
        if (ui.online && snapshot != null && previous != null) {
            diffPositions(appCtx, previous, snapshot)
        }
        if (snapshot != null) {
            prevSnapshot = snapshot
        }

        // New EA warn events (seeded on first tick so history is ignored).
        if (ui.events.isNotEmpty()) {
            var maxSeenId = lastSeenEventId
            for (ev in ui.events) {
                if (ev.id > lastSeenEventId) {
                    if (ev.level == "warn" && !ev.msg.startsWith("Price alert:")) {
                        NotificationCenter.notify(
                            appCtx,
                            NotifCategory.RISK,
                            "EA alert",
                            ev.msg,
                            key = "ea_ev_${ev.id}",
                        )
                    }
                    if (ev.id > maxSeenId) maxSeenId = ev.id
                }
            }
            if (maxSeenId > lastSeenEventId) lastSeenEventId = maxSeenId
        }

        // Job completion / failure transitions.
        val jobs = JobManager.state.value.jobs
        for (job in jobs) {
            val prevState = prevJobStates[job.id]
            if (prevState != null && prevState != job.state) {
                when (job.state) {
                    JobState.DONE -> {
                        val body = buildJobDoneBody(job)
                        NotificationCenter.notify(
                            appCtx,
                            NotifCategory.BOT,
                            "${job.type.label} complete",
                            body,
                            key = "job_${job.id}_done",
                        )
                    }
                    JobState.ERROR -> {
                        val body = job.message.ifBlank {
                            job.compileErrors.firstOrNull() ?: "Job failed"
                        }
                        NotificationCenter.notify(
                            appCtx,
                            NotifCategory.BOT,
                            "${job.type.label} failed",
                            body,
                            key = "job_${job.id}_error",
                        )
                    }
                    else -> {}
                }
            }
        }
        prevJobStates.clear()
        jobs.forEach { prevJobStates[it.id] = it.state }

        prevFlags = flags
    }

    private fun diffPositions(appCtx: Context, prev: Snapshot, cur: Snapshot) {
        val prevByTicket = prev.positions.filter { it.ticket > 0L }.associateBy { it.ticket }
        val curByTicket = cur.positions.filter { it.ticket > 0L }.associateBy { it.ticket }

        for (pos in cur.positions) {
            if (pos.ticket <= 0L) continue
            if (prevByTicket.containsKey(pos.ticket)) continue
            val side = pos.type.uppercase(Locale.US)
            val title = buildString {
                append("Position opened: ${pos.symbol}")
                if (side.isNotBlank()) append(" $side")
                if (pos.volume > 0.0) append(" ${formatVolume(pos.volume)}")
            }
            val body = "@ ${formatPrice(pos.openPrice)} · #${pos.ticket}"
            NotificationCenter.notify(
                appCtx,
                NotifCategory.TRADE,
                title,
                body,
                key = "pos_open_${pos.ticket}",
            )
        }

        val currency = cur.account.currency.ifBlank { prev.account.currency }
        for (closed in prev.positions) {
            if (closed.ticket <= 0L) continue
            if (curByTicket.containsKey(closed.ticket)) continue
            val deal = cur.history.lastOrNull { it.ticket == closed.ticket }
                ?: prev.history.lastOrNull { it.ticket == closed.ticket }
            val profit = deal?.profit ?: lastProfitByTicket[closed.ticket] ?: closed.profit
            val side = closed.type.uppercase(Locale.US)
            val title = buildString {
                append("Position closed: ${closed.symbol}")
                if (side.isNotBlank()) append(" $side")
                if (closed.volume > 0.0) append(" ${formatVolume(closed.volume)}")
            }
            val body = "P/L ${formatSignedMoney(profit, currency)} · #${closed.ticket}"
            NotificationCenter.notify(
                appCtx,
                NotifCategory.TRADE,
                title,
                body,
                key = "pos_closed_${closed.ticket}",
            )
        }

        lastProfitByTicket.clear()
        cur.positions.forEach { pos ->
            if (pos.ticket > 0L) lastProfitByTicket[pos.ticket] = pos.profit
        }
    }

    private fun buildJobDoneBody(job: Mt5Job): String {
        val report = job.report
        if (job.type == JobType.BACKTEST && report != null) {
            return "Net profit ${formatNumber(report.netProfit)} · ${report.totalTrades} trades · " +
                "PF ${formatNumber(report.profitFactor)} · DD ${formatNumber(report.maxDrawdownPct)}%"
        }
        if (job.type == JobType.ATTACH) {
            val sym = job.symbol.ifBlank { "chart" }
            val period = job.period.trim()
            return if (period.isNotBlank()) {
                "${job.expert} on $sym $period"
            } else {
                "${job.expert} on $sym"
            }
        }
        return job.message.ifBlank { "${job.expert} finished" }
    }

    private fun accountKey(account: Account): String {
        if (account.login <= 0L && account.server.isBlank()) return ""
        return "${account.login}@${account.server}"
    }

    private fun formatVolume(volume: Double): String {
        return if (volume == volume.toLong().toDouble()) {
            volume.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", volume)
        }
    }

    private fun formatPrice(price: Double): String {
        if (price == 0.0) return "0"
        return String.format(Locale.US, "%.5f", price).trimEnd('0').trimEnd('.')
    }

    private fun formatNumber(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun formatSignedMoney(value: Double, currency: String): String {
        val sign = if (value >= 0.0) "+" else "-"
        val amount = String.format(Locale.US, "%.2f", kotlin.math.abs(value))
        val symbol = when (currency.uppercase(Locale.US)) {
            "", "USD" -> "$"
            "EUR" -> "€"
            "GBP" -> "£"
            "JPY" -> "¥"
            else -> "$currency "
        }
        return "$sign$symbol$amount"
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val status = NotificationChannel(
            CHANNEL_STATUS,
            "Bridge status",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Persistent notification while the MT5 Control bridge is running"
            setShowBadge(false)
        }
        nm.createNotificationChannel(status)
    }

    private fun contentIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildStatusNotification(stateText: String): Notification {
        val text = if (bindFailed) {
            "Bridge on 127.0.0.1:8765 — port unavailable"
        } else {
            "Bridge on 127.0.0.1:8765 — $stateText"
        }
        return NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("MT5 Control")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentIntent())
            .build()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIF_STATUS_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIF_STATUS_ID, notification)
        }
    }

    private fun updateStatusNotification(online: Boolean, killSwitch: Boolean) {
        val vpsActive = VpsManager.status.value.enabled
        val stateText = buildString {
            append(if (online) "connected" else "waiting for EA")
            if (vpsActive) append(" · VPS active")
            if (killSwitch) append(" · KILL SWITCH ON")
        }
        val canNotify = canPostAlerts()
        val key = "$online|$killSwitch|$vpsActive|$bindFailed|$canNotify"
        if (key == lastNotifKey) return
        lastNotifKey = key
        if (!canNotify) return
        try {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIF_STATUS_ID, buildStatusNotification(stateText))
        } catch (e: Exception) {
            Log.w(TAG, "status notify failed: ${e.message}")
        }
    }

    private fun canPostAlerts(): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(this).areNotificationsEnabled()
    }
}
