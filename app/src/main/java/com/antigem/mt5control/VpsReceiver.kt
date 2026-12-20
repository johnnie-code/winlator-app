package com.antigem.mt5control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Receives boot / package-replaced / keep-alive broadcasts and brings the
 * bridge service + VPS keep-alive back up.
 */
class VpsReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "VpsReceiver"
        const val ACTION_KEEP_ALIVE = "com.antigem.mt5control.KEEP_ALIVE"
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val appCtx = context.applicationContext
        try {
            VpsManager.init(appCtx)
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                ACTION_QUICKBOOT_POWERON,
                -> VpsManager.onBoot(appCtx)

                ACTION_KEEP_ALIVE -> {
                    try {
                        ContextCompat.startForegroundService(
                            appCtx,
                            Intent(appCtx, BridgeService::class.java),
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "keep-alive service start failed: ${e.message}")
                    }
                    VpsManager.startKeepAlive(appCtx)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "onReceive failed: ${e.message}")
        }
    }
}
