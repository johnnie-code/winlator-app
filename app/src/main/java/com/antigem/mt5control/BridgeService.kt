package com.antigem.mt5control

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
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

/**
 * Foreground service that owns the HTTP bridge and the online/alert state
 * machine. Uses START_STICKY so closing the activity does not stop the bridge.
 */
class BridgeService : Service() {

    companion object {
        private const val TAG = "BridgeService"
        private const val CHANNEL_STATUS = "bridge_status"
        private const val CHANNEL_ALERTS = "alerts"
        private const val NOTIF_STATUS_ID = 1001
        private const val NOTIF_OFFLINE_ID = 1002
        private const val NOTIF_KILL_ID = 1003
    }

    private var server: BridgeServer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickerJob: Job? = null

    @Volatile
    private var wasOnline = false

    @Volatile
    private var lastNotifKey: String? = null

    @Volatile
    private var bindFailed = false

    override fun onCreate() {
        super.onCreate()
        ControlStore.init(applicationContext)
        createChannels()

        ControlStore.onKillSwitchEngaged = { postKillSwitchAlert() }

        startForegroundCompat(buildStatusNotification("waiting for EA"))

        val srv = BridgeServer()
        bindFailed = !srv.start()
        server = srv

        tickerJob = serviceScope.launch { tickerLoop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        ControlStore.onKillSwitchEngaged = null
        tickerJob?.cancel()
        serviceScope.cancel()
        server?.stop()
        server = null
        super.onDestroy()
    }

    private suspend fun tickerLoop() {
        while (serviceScope.isActive) {
            try {
                val now = System.currentTimeMillis()
                ControlStore.tick(now)
                val ui = ControlStore.ui.value
                val flags = ControlStore.flags.value

                if (ui.online && !wasOnline) {
                    wasOnline = true
                } else if (!ui.online && wasOnline) {
                    wasOnline = false
                    postOfflineAlert()
                }

                updateStatusNotification(ui.online, flags.killSwitch)
            } catch (e: Exception) {
                Log.w(TAG, "ticker error: ${e.message}")
            }
            delay(500)
        }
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
        val alerts = NotificationChannel(
            CHANNEL_ALERTS,
            "Alerts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "EA offline and kill switch alerts"
        }
        nm.createNotificationChannel(status)
        nm.createNotificationChannel(alerts)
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
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIF_STATUS_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIF_STATUS_ID, notification)
        }
    }

    private fun updateStatusNotification(online: Boolean, killSwitch: Boolean) {
        val stateText = buildString {
            append(if (online) "connected" else "waiting for EA")
            if (killSwitch) append(" · KILL SWITCH ON")
        }
        val canNotify = canPostAlerts()
        val key = "$online|$killSwitch|$bindFailed|$canNotify"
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

    private fun postOfflineAlert() {
        if (!canPostAlerts()) {
            Log.i(TAG, "EA offline (notification permission not granted)")
            return
        }
        val text = "No state from the EA for over 15 seconds. Check that the EA is running and attached."
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("MT5 Control — EA offline")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(contentIntent())
            .build()
        try {
            NotificationManagerCompat.from(this).notify(NOTIF_OFFLINE_ID, notif)
        } catch (e: SecurityException) {
            Log.w(TAG, "offline alert failed: ${e.message}")
        }
    }

    private fun postKillSwitchAlert() {
        if (!canPostAlerts()) {
            Log.i(TAG, "kill switch engaged (notification permission not granted)")
            return
        }
        val text = "Kill switch is engaged: the EA will close all its positions and halt trading until you turn it off."
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("MT5 Control — Kill switch engaged")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(contentIntent())
            .build()
        try {
            NotificationManagerCompat.from(this).notify(NOTIF_KILL_ID, notif)
        } catch (e: SecurityException) {
            Log.w(TAG, "kill switch alert failed: ${e.message}")
        }
    }
}
