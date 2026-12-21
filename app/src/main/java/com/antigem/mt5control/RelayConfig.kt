package com.antigem.mt5control

import android.content.Context
import android.content.SharedPreferences
import com.winlator.BuildConfig
import java.util.Locale

/**
 * Persistent configuration for the CrimsonDesk public relay (Render).
 *
 * Resolution order for every value is SharedPreferences override -> BuildConfig
 * default (populated from CI secrets) -> hardcoded safe default. Tokens default
 * to empty: never commit or hardcode secrets.
 */
object RelayConfig {
    const val DEFAULT_RELAY_URL = "https://crimsondesk-relay.onrender.com"

    private const val PREFS = "crimson_relay_config"
    private const val KEY_ENABLED = "relay_enabled"
    private const val KEY_RELAY_URL = "relay_url"
    private const val KEY_RELAY_TOKEN = "relay_token"
    private const val KEY_BRIDGE_TOKEN = "bridge_token"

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
        val explicitHttps = lower.startsWith("https://") || lower.startsWith("wss://")
        val rest = when {
            lower.startsWith("https://") -> trimmed.substring(8)
            lower.startsWith("http://") -> trimmed.substring(7)
            lower.startsWith("wss://") -> trimmed.substring(6)
            lower.startsWith("ws://") -> trimmed.substring(5)
            else -> trimmed
        }.trim().trimEnd('/')
        if (rest.isEmpty()) return ""
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']').removePrefix("[").lowercase(Locale.US)
        } else {
            authority.substringBefore(':').lowercase(Locale.US)
        }
        val isLocal = host == "localhost" || host == "127.0.0.1" || host == "::1"
        val scheme = if (isLocal && !explicitHttps) "http" else "https"
        return "$scheme://$rest"
    }

    fun relayUrl(context: Context): String {
        val override = prefs(context).getString(KEY_RELAY_URL, null).orEmpty().trim()
        if (override.isNotEmpty()) {
            val normalized = normalizeUrl(override)
            if (normalized.isNotEmpty()) return normalized
        }
        val fromBuild = BuildConfig.RELAY_URL.trim()
        if (fromBuild.isNotEmpty()) {
            val normalized = normalizeUrl(fromBuild)
            if (normalized.isNotEmpty()) return normalized
        }
        return DEFAULT_RELAY_URL
    }

    fun relayToken(context: Context): String {
        val override = prefs(context).getString(KEY_RELAY_TOKEN, null).orEmpty().trim()
        if (override.isNotEmpty()) return override
        return BuildConfig.RELAY_TOKEN.trim()
    }

    fun bridgeToken(context: Context): String {
        val override = prefs(context).getString(KEY_BRIDGE_TOKEN, null).orEmpty().trim()
        if (override.isNotEmpty()) return override
        return BuildConfig.BRIDGE_TOKEN.trim()
    }

    fun controlUrl(context: Context): String = relayUrl(context).trimEnd('/') + "/mt5"

    fun agentPublicBase(context: Context): String = relayUrl(context).trimEnd('/') + "/v1"

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setRelayUrl(context: Context, url: String) {
        val normalized = normalizeUrl(url)
        val editor = prefs(context).edit()
        if (normalized.isEmpty()) editor.remove(KEY_RELAY_URL) else editor.putString(KEY_RELAY_URL, normalized)
        editor.apply()
    }

    fun setRelayToken(context: Context, token: String) {
        val value = token.trim()
        val editor = prefs(context).edit()
        if (value.isEmpty()) editor.remove(KEY_RELAY_TOKEN) else editor.putString(KEY_RELAY_TOKEN, value)
        editor.apply()
    }

    fun setBridgeToken(context: Context, token: String) {
        val value = token.trim()
        val editor = prefs(context).edit()
        if (value.isEmpty()) editor.remove(KEY_BRIDGE_TOKEN) else editor.putString(KEY_BRIDGE_TOKEN, value)
        editor.apply()
    }

    fun isConfigured(context: Context): Boolean = relayToken(context).isNotEmpty()
}
