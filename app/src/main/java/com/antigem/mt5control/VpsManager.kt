package com.antigem.mt5control

import android.content.ActivityNotFoundException
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class VpsStatus(
    val enabled: Boolean = true,
    val autoRestore: Boolean = true,
    val serviceRunning: Boolean = true,
    val wakeLockHeld: Boolean = false,
    val batteryExempt: Boolean = false,
    val startedAt: Long = 0L,
    val uptimeMs: Long = 0L,
    val restarts: Int = 0,
    val lastHeartbeatAt: Long = 0L,
    val eaOnline: Boolean = false,
    val runtimeRunning: Boolean = false,
    val runtimeExpected: Boolean = false,
    val lastWarning: String? = null,
)

/**
 * "24/7 VPS mode": keeps the phone acting as an always-on trading host via a
 * partial wake lock, state persistence and a throttled auto-restore of the
 * MT5 runtime. Auto-restore never fights an intentional user stop: the
 * expected flag is only set while the runtime is observed running and is
 * cleared by [onRuntimeUserStop].
 */
object VpsManager {
    private const val TAG = "VpsManager"
    private const val PREFS = "crimson_vps"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_AUTO_RESTORE = "auto_restore"
    private const val KEY_EXPECTED = "expected"
    private const val KEY_RESTARTS = "restarts"
    private const val KEY_SERVICE_RUNNING = "service_running"
    private const val WAKE_LOCK_TAG = "CrimsonDesk:Vps"
    private const val RESTORE_THROTTLE_MS = 60_000L
    private const val BOOT_RESTORE_DELAY_MS = 1500L
    private const val REQ_KEEP_ALIVE = 4201

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefs: SharedPreferences? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastRestoreAttemptAt = 0L

    private val _status = MutableStateFlow(VpsStatus())
    val status: StateFlow<VpsStatus> = _status.asStateFlow()

    fun init(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (prefs != null) return
            val p = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs = p
            _status.value = _status.value.copy(
                enabled = p.getBoolean(KEY_ENABLED, true),
                autoRestore = p.getBoolean(KEY_AUTO_RESTORE, true),
                serviceRunning = p.getBoolean(KEY_SERVICE_RUNNING, true),
                batteryExempt = isBatteryExempt(appCtx),
                restarts = p.getInt(KEY_RESTARTS, 0),
                runtimeExpected = p.getBoolean(KEY_EXPECTED, false),
            )
        }
    }

    fun startKeepAlive(context: Context) {
        val appCtx = context.applicationContext
        init(appCtx)
        val exempt = isBatteryExempt(appCtx)
        synchronized(lock) {
            val wl = wakeLock ?: try {
                val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)?.apply {
                    setReferenceCounted(false)
                }
            } catch (e: Exception) {
                Log.w(TAG, "wake lock create failed: ${e.message}")
                null
            }
            wakeLock = wl
            if (wl != null) {
                try {
                    if (!wl.isHeld) wl.acquire()
                } catch (e: Exception) {
                    Log.w(TAG, "wake lock acquire failed: ${e.message}")
                }
            }
            val now = System.currentTimeMillis()
            val cur = _status.value
            val startedAt = if (cur.startedAt == 0L) now else cur.startedAt
            prefs?.edit()?.putBoolean(KEY_SERVICE_RUNNING, true)?.apply()
            _status.value = cur.copy(
                serviceRunning = true,
                wakeLockHeld = wl?.isHeld == true,
                batteryExempt = exempt,
                startedAt = startedAt,
                uptimeMs = now - startedAt,
            )
        }
    }

    fun stopKeepAlive(context: Context) {
        val appCtx = context.applicationContext
        init(appCtx)
        synchronized(lock) {
            val wl = wakeLock
            if (wl != null) {
                try {
                    if (wl.isHeld) wl.release()
                } catch (e: Exception) {
                    Log.w(TAG, "wake lock release failed: ${e.message}")
                }
            }
            prefs?.edit()?.putBoolean(KEY_SERVICE_RUNNING, false)?.apply()
            val cur = _status.value
            val now = System.currentTimeMillis()
            _status.value = cur.copy(
                serviceRunning = false,
                wakeLockHeld = false,
                uptimeMs = if (cur.startedAt > 0L) now - cur.startedAt else cur.uptimeMs,
            )
        }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        init(appCtx)
        synchronized(lock) {
            prefs?.edit()?.putBoolean(KEY_ENABLED, enabled)?.apply()
            _status.value = _status.value.copy(enabled = enabled)
        }
    }

    fun setAutoRestore(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        init(appCtx)
        synchronized(lock) {
            prefs?.edit()?.putBoolean(KEY_AUTO_RESTORE, enabled)?.apply()
            _status.value = _status.value.copy(autoRestore = enabled)
        }
    }

    fun requestBatteryExemption(context: Context) {
        val appCtx = context.applicationContext
        val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${appCtx.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            appCtx.startActivity(request)
            return
        } catch (_: ActivityNotFoundException) {
            // Fall through to the general battery optimization list.
        } catch (_: SecurityException) {
            // Fall through to the general battery optimization list.
        } catch (_: Exception) {
            // Fall through to the general battery optimization list.
        }
        try {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appCtx.startActivity(fallback)
        } catch (e: Exception) {
            Log.w(TAG, "battery settings intent failed: ${e.message}")
        }
    }

    fun isBatteryExempt(context: Context): Boolean {
        return try {
            val appCtx = context.applicationContext
            val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
            pm.isIgnoringBatteryOptimizations(appCtx.packageName)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Called every ~500ms by BridgeService's ticker. Kept lightweight: only
     * hits SharedPreferences on runtime state transitions.
     */
    fun onServiceTick(context: Context, eaOnline: Boolean, runtimeRunning: Boolean) {
        val appCtx = context.applicationContext
        init(appCtx)
        val now = System.currentTimeMillis()
        val exempt = isBatteryExempt(appCtx)
        synchronized(lock) {
            val cur = _status.value
            var expected = cur.runtimeExpected
            if (runtimeRunning && !expected) {
                expected = true
                prefs?.edit()?.putBoolean(KEY_EXPECTED, true)?.apply()
            }
            val startedAt = if (cur.startedAt == 0L) now else cur.startedAt
            _status.value = cur.copy(
                startedAt = startedAt,
                uptimeMs = now - startedAt,
                lastHeartbeatAt = now,
                eaOnline = eaOnline,
                runtimeRunning = runtimeRunning,
                runtimeExpected = expected,
                batteryExempt = exempt,
            )
        }
        if (!runtimeRunning && _status.value.runtimeExpected) {
            attemptAutoRestore(appCtx)
        }
    }

    /** Manual runtime stop: forget the auto-restore expectation. */
    fun onRuntimeUserStop(context: Context) {
        val appCtx = context.applicationContext
        init(appCtx)
        synchronized(lock) {
            prefs?.edit()?.putBoolean(KEY_EXPECTED, false)?.apply()
            _status.value = _status.value.copy(
                runtimeExpected = false,
                runtimeRunning = false,
                lastWarning = null,
            )
        }
    }

    fun onTaskRemoved(context: Context) {
        val appCtx = context.applicationContext
        init(appCtx)
        if (!_status.value.enabled) return
        try {
            val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(appCtx, VpsReceiver::class.java).apply {
                action = VpsReceiver.ACTION_KEEP_ALIVE
            }
            val pi = PendingIntent.getBroadcast(
                appCtx,
                REQ_KEEP_ALIVE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            am.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 1000L, pi)
        } catch (e: Exception) {
            Log.w(TAG, "onTaskRemoved keep-alive failed: ${e.message}")
        }
    }

    fun onBoot(context: Context) {
        val appCtx = context.applicationContext
        init(appCtx)
        try {
            ContextCompat.startForegroundService(appCtx, Intent(appCtx, BridgeService::class.java))
        } catch (e: Exception) {
            Log.w(TAG, "Boot service start failed: ${e.message}")
        }
        startKeepAlive(appCtx)
        val cur = _status.value
        if (cur.enabled && cur.autoRestore && cur.runtimeExpected) {
            scope.launch {
                try {
                    delay(BOOT_RESTORE_DELAY_MS)
                    attemptAutoRestore(appCtx)
                } catch (e: Exception) {
                    Log.w(TAG, "Boot restore failed: ${e.message}")
                }
            }
        }
    }

    private fun attemptAutoRestore(appCtx: Context) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val cur = _status.value
            if (!cur.enabled || !cur.autoRestore || !cur.runtimeExpected || cur.runtimeRunning) return
            if (lastRestoreAttemptAt > 0L && now - lastRestoreAttemptAt < RESTORE_THROTTLE_MS) return
            val rt = RuntimeManager.state.value
            if (!rt.runtimeReady && rt.containerId == null) return
            lastRestoreAttemptAt = now
        }
        val launched = try {
            RuntimeManager.launchMt5Terminal(appCtx)
        } catch (e: Exception) {
            Log.w(TAG, "auto-restore launch failed: ${e.message}")
            false
        }
        synchronized(lock) {
            val cur = _status.value
            if (launched) {
                val restarts = cur.restarts + 1
                prefs?.edit()?.putInt(KEY_RESTARTS, restarts)?.apply()
                _status.value = cur.copy(
                    restarts = restarts,
                    runtimeRunning = true,
                    runtimeExpected = true,
                    lastWarning = null,
                )
            } else {
                _status.value = cur.copy(lastWarning = "Auto-restore attempt failed")
            }
        }
    }
}
