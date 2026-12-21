package com.antigem.mt5control

import android.content.Context
import android.content.SharedPreferences
import com.winlator.BuildConfig
import java.util.Locale

/**
 * Persistent configuration for the Kronos forecast service (Render).
 *
 * Resolution order for every value is SharedPreferences override ->
 * BuildConfig default (populated from CI secrets) -> hardcoded safe default.
 * Tokens default to empty: never commit or hardcode secrets.
 */
object KronosConfig {
    const val DEFAULT_KRONOS_URL = "https://crimsondesk-kronos.onrender.com"

    private const val PREFS = "crimson_kronos_config"
    private const val KEY_KRONOS_URL = "kronos_url"
    private const val KEY_KRONOS_TOKEN = "kronos_token"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Trim, strip trailing slashes and force https unless the host is local
     * (localhost / 127.0.0.1 / ::1), where plain http is allowed for testing.
     * Returns "" when nothing usable remains.
     */
    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase(Locale.US)
        val explicitHttps = lower.startsWith("https://")
        val rest = when {
            lower.startsWith("https://") -> trimmed.substring(8)
            lower.startsWith("http://") -> trimmed.substring(7)
            else -> trimmed
        }.trim().trimEnd('/')
        if (rest.isEmpty()) return ""
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty()) return ""
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']').removePrefix("[").lowercase(Locale.US)
        } else {
            authority.substringBefore(':').lowercase(Locale.US)
        }
        val isLocal = host == "localhost" || host == "127.0.0.1" || host == "::1"
        val scheme = if (isLocal && !explicitHttps) "http" else "https"
        return "$scheme://$rest"
    }

    fun kronosUrl(context: Context): String {
        val override = prefs(context).getString(KEY_KRONOS_URL, null).orEmpty().trim()
        if (override.isNotEmpty()) {
            val normalized = normalizeUrl(override)
            if (normalized.isNotEmpty()) return normalized
        }
        val fromBuild = BuildConfig.KRONOS_URL.trim()
        if (fromBuild.isNotEmpty()) {
            val normalized = normalizeUrl(fromBuild)
            if (normalized.isNotEmpty()) return normalized
        }
        return DEFAULT_KRONOS_URL
    }

    fun kronosToken(context: Context): String {
        val override = prefs(context).getString(KEY_KRONOS_TOKEN, null).orEmpty().trim()
        if (override.isNotEmpty()) return override
        return BuildConfig.KRONOS_TOKEN.trim()
    }

    fun forecastUrl(context: Context): String = kronosUrl(context).trimEnd('/') + "/forecast"

    fun healthUrl(context: Context): String = kronosUrl(context).trimEnd('/') + "/health"

    fun isConfigured(context: Context): Boolean = kronosToken(context).isNotEmpty()

    fun setKronosUrl(context: Context, url: String) {
        val normalized = normalizeUrl(url)
        val editor = prefs(context).edit()
        if (normalized.isEmpty()) editor.remove(KEY_KRONOS_URL) else editor.putString(KEY_KRONOS_URL, normalized)
        editor.apply()
    }

    fun setKronosToken(context: Context, token: String) {
        val value = token.trim()
        val editor = prefs(context).edit()
        if (value.isEmpty()) editor.remove(KEY_KRONOS_TOKEN) else editor.putString(KEY_KRONOS_TOKEN, value)
        editor.apply()
    }
}
