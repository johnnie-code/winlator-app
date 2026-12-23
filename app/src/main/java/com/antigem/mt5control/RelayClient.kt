package com.antigem.mt5control

import android.content.Context
import android.util.Log
import com.winlator.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.withContext

/** Public status of the Render relay tunnel, exposed through [RelayClient.status]. */
data class RelayStatus(
    val configured: Boolean = false,
    val enabled: Boolean = false,
    val connected: Boolean = false,
    val publicUrl: String = "",
    val lastError: String? = null,
    val lastSeenAt: Long = 0L,
)

/**
 * Outbound WebSocket tunnel to the Render relay (`wss://<host>/tunnel`).
 *
 * The relay turns public HTTPS requests into `req` frames. Each request is
 * dispatched to the loopback servers on this device (`127.0.0.1:8765` for the
 * MT5 bridge, `127.0.0.1:8766` for the Agent API) and answered with a `res`
 * frame on the same socket.
 */
object RelayClient {
    private const val TAG = "RelayClient"
    private const val BRIDGE_PORT = 8765
    private const val AGENT_API_PORT = 8766
    private const val DISPATCH_TIMEOUT_MS = 10_000
    private const val STOPPED_REASON = "stopped"
    private const val JSON_CONTENT_TYPE = "application/json; charset=utf-8"
    private val BACKOFF_MS = longArrayOf(2_000L, 5_000L, 10_000L, 20_000L, 40_000L, 60_000L)

    private val lock = Any()

    @Volatile
    private var running = false

    private var scope: CoroutineScope? = null
    private var loopJob: Job? = null
    private var socket: WebSocket? = null
    private var httpClient: OkHttpClient? = null
    private var dispatchClient: OkHttpClient? = null

    private val _status = MutableStateFlow(RelayStatus())
    val status: StateFlow<RelayStatus> = _status.asStateFlow()

    private data class ConnConfig(
        val url: String,
        val token: String,
        val enabled: Boolean,
        val configured: Boolean,
    )

    private data class LocalResponse(
        val status: Int,
        val contentType: String,
        val body: String,
    )

    /** Idempotent: starts the tunnel if enabled and configured. */
    fun start(context: Context) {
        val app = context.applicationContext
        val cfg = readConfig(app)
        synchronized(lock) {
            if (running) return
            _status.update {
                it.copy(
                    enabled = cfg.enabled,
                    configured = cfg.configured,
                    publicUrl = cfg.url,
                    connected = false,
                    lastError = null,
                )
            }
            if (!cfg.enabled || !cfg.configured) {
                Log.i(TAG, "Relay not started: enabled=${cfg.enabled} configured=${cfg.configured}")
                return
            }
            running = true
            val wsClient = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
            val dispClient = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()
            httpClient = wsClient
            dispatchClient = dispClient
            val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope = newScope
            loopJob = newScope.launch { runLoop(wsClient, dispClient, cfg, newScope) }
        }
    }

    /** Stops the tunnel, cancels the scope and releases OkHttp resources. */
    fun stop() {
        var ws: WebSocket? = null
        var client: OkHttpClient? = null
        var disp: OkHttpClient? = null
        synchronized(lock) {
            running = false
            loopJob?.cancel()
            loopJob = null
            ws = socket
            socket = null
            client = httpClient
            httpClient = null
            disp = dispatchClient
            dispatchClient = null
            val sc = scope
            scope = null
            sc?.cancel()
            _status.update { it.copy(connected = false, lastError = null) }
        }
        try {
            ws?.close(1000, "service stopped")
        } catch (_: Exception) {
        }
        try {
            ws?.cancel()
        } catch (_: Exception) {
        }
        shutdownClient(client)
        shutdownClient(disp)
    }

    fun restart(context: Context) {
        val app = context.applicationContext
        stop()
        start(app)
    }

    private fun shutdownClient(client: OkHttpClient?) {
        if (client == null) return
        try {
            client.dispatcher.executorService.shutdown()
        } catch (_: Exception) {
        }
        try {
            client.connectionPool.evictAll()
        } catch (_: Exception) {
        }
    }

    private fun readConfig(context: Context): ConnConfig = ConnConfig(
        url = RelayConfig.relayUrl(context),
        token = RelayConfig.relayToken(context),
        enabled = RelayConfig.isEnabled(context),
        configured = RelayConfig.isConfigured(context),
    )

    private suspend fun runLoop(
        wsClient: OkHttpClient,
        dispClient: OkHttpClient,
        cfg: ConnConfig,
        dispatchScope: CoroutineScope,
    ) {
        val attempt = AtomicInteger(0)
        while (currentCoroutineContext().isActive) {
            var error: String? = null
            try {
                error = connectOnce(wsClient, dispClient, cfg, dispatchScope) {
                    attempt.set(0)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
            if (!currentCoroutineContext().isActive) break
            val reason = error?.takeIf { it.isNotBlank() } ?: "disconnected"
            if (reason == STOPPED_REASON) break
            _status.update {
                it.copy(
                    enabled = cfg.enabled,
                    configured = cfg.configured,
                    publicUrl = cfg.url,
                    connected = false,
                    lastError = reason,
                )
            }
            val waitMs = backoffDelayMs(attempt.get())
            attempt.incrementAndGet()
            delay(waitMs)
        }
    }

    private suspend fun connectOnce(
        wsClient: OkHttpClient,
        dispClient: OkHttpClient,
        cfg: ConnConfig,
        dispatchScope: CoroutineScope,
        onOpened: () -> Unit,
    ): String {
        val closed = CompletableDeferred<String>()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                var stillRunning: Boolean
                synchronized(lock) {
                    stillRunning = running && scope === dispatchScope
                    if (stillRunning) socket = webSocket
                }
                if (!stillRunning) {
                    try {
                        webSocket.close(1000, "stopped")
                    } catch (_: Exception) {
                    }
                    closed.complete(STOPPED_REASON)
                    return
                }
                onOpened()
                _status.update {
                    it.copy(
                        enabled = cfg.enabled,
                        configured = cfg.configured,
                        publicUrl = cfg.url,
                        connected = true,
                        lastError = null,
                        lastSeenAt = System.currentTimeMillis(),
                    )
                }
                val hello = JSONObject().apply {
                    put("type", "hello")
                    put("device", "crimsondesk")
                    put("version", BuildConfig.VERSION_NAME)
                }.toString()
                sendFrame(webSocket, hello)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleText(webSocket, text, dispClient, dispatchScope)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleText(webSocket, bytes.utf8(), dispClient, dispatchScope)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                try {
                    webSocket.close(1000, null)
                } catch (_: Exception) {
                }
                closed.complete("closed ($code)")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.complete("closed ($code)")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = if (response != null) {
                    "HTTP ${response.code} ${t.message ?: t.javaClass.simpleName}"
                } else {
                    "${t.javaClass.simpleName}: ${t.message ?: "connection failed"}"
                }
                closed.complete(msg)
            }
        }
        val request = Request.Builder()
            .url(tunnelUrl(cfg.url))
            .header("Authorization", "Bearer ${cfg.token}")
            .build()
        val ws = wsClient.newWebSocket(request, listener)
        var earlyStop = false
        synchronized(lock) {
            if (!running || scope !== dispatchScope) earlyStop = true else socket = ws
        }
        if (earlyStop) {
            try {
                ws.cancel()
            } catch (_: Exception) {
            }
            return STOPPED_REASON
        }
        return try {
            closed.await()
        } finally {
            synchronized(lock) {
                if (socket === ws) socket = null
            }
            try {
                ws.cancel()
            } catch (_: Exception) {
            }
        }
    }

    private fun handleText(
        ws: WebSocket,
        text: String,
        dispClient: OkHttpClient,
        dispatchScope: CoroutineScope,
    ) {
        val obj = try {
            JSONObject(text)
        } catch (_: Exception) {
            return
        }
        when (obj.optString("type")) {
            "ping" -> {
                touch()
                sendFrame(ws, "{\"type\":\"pong\"}")
            }

            "req" -> {
                touch()
                val id = obj.optString("id")
                val method = obj.optString("method", "GET").trim().uppercase(Locale.US).ifEmpty { "GET" }
                val rawPath = obj.optString("path", "/")
                val path = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
                val body = obj.optString("body", "")
                val headers = HashMap<String, String>()
                obj.optJSONObject("headers")?.let { h ->
                    val keys = h.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = h.opt(k)
                        if (v != null && v != JSONObject.NULL) {
                            headers[k.lowercase(Locale.US)] = v.toString()
                        }
                    }
                }
                dispatchScope.launch(Dispatchers.IO) {
                    val res = dispatchLocal(dispClient, method, path, headers, body)
                    val frame = JSONObject().apply {
                        put("type", "res")
                        put("id", id)
                        put("status", res.status)
                        put("headers", JSONObject().put("content-type", res.contentType))
                        put("body", res.body)
                    }
                    sendFrame(ws, frame.toString())
                }
            }

            else -> touch()
        }
    }

    private fun sendFrame(ws: WebSocket, text: String) {
        try {
            ws.send(text)
        } catch (e: Exception) {
            Log.w(TAG, "send failed: ${e.javaClass.simpleName}")
        }
    }

    private fun touch() {
        _status.update { it.copy(lastSeenAt = System.currentTimeMillis()) }
    }

    private fun dispatchLocal(
        dispClient: OkHttpClient,
        method: String,
        path: String,
        headers: Map<String, String>,
        body: String,
    ): LocalResponse {
        val pathOnly = path.substringBefore('?')
        val port = if (pathOnly.startsWith("/api/") || pathOnly == "/heartbeat") BRIDGE_PORT else AGENT_API_PORT
        val target = "http://127.0.0.1:$port$path"
        // HttpURLConnection on Android rejects PATCH; use OkHttp for that one method.
        if (method == "PATCH") {
            return try {
                dispatchWithOkHttp(dispClient, target, method, headers, body)
            } catch (e: Exception) {
                Log.w(TAG, "local dispatch failed: ${e.javaClass.simpleName}")
                failureResponse()
            }
        }
        var conn: HttpURLConnection? = null
        try {
            val url = URL(target)
            val c = url.openConnection() as HttpURLConnection
            conn = c
            c.connectTimeout = DISPATCH_TIMEOUT_MS
            c.readTimeout = DISPATCH_TIMEOUT_MS
            c.useCaches = false
            c.instanceFollowRedirects = false
            c.requestMethod = method
            val contentType = headers["content-type"]?.takeIf { it.isNotBlank() }
            if (contentType != null) c.setRequestProperty("Content-Type", contentType)
            val authorization = headers["authorization"]?.takeIf { it.isNotBlank() }
            if (authorization != null) c.setRequestProperty("Authorization", authorization)
            val apiKey = headers["x-api-key"]?.takeIf { it.isNotBlank() }
            if (apiKey != null) c.setRequestProperty("X-API-Key", apiKey)
            if (method != "GET" && method != "HEAD") {
                c.doOutput = true
                if (body.isNotEmpty()) {
                    c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                } else {
                    c.outputStream.close()
                }
            }
            val status = c.responseCode
            val respContentType = c.getHeaderField("Content-Type")?.takeIf { it.isNotBlank() }
                ?: JSON_CONTENT_TYPE
            val stream = if (status in 200..399) c.inputStream else c.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            return LocalResponse(status, respContentType, text)
        } catch (e: Exception) {
            Log.w(TAG, "local dispatch failed: ${e.javaClass.simpleName}")
            return failureResponse()
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    private fun dispatchWithOkHttp(
        client: OkHttpClient,
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String,
    ): LocalResponse {
        val contentType = headers["content-type"]?.takeIf { it.isNotBlank() }
        val mediaType = contentType?.let {
            try {
                it.toMediaTypeOrNull()
            } catch (_: Exception) {
                null
            }
        }
        val requestBody = if (method == "GET" || method == "HEAD") null else body.toRequestBody(mediaType)
        val builder = Request.Builder().url(url).method(method, requestBody)
        headers["authorization"]?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", it) }
        headers["x-api-key"]?.takeIf { it.isNotBlank() }?.let { builder.header("X-API-Key", it) }
        return client.newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val ct = resp.header("Content-Type")?.takeIf { it.isNotBlank() } ?: JSON_CONTENT_TYPE
            LocalResponse(resp.code, ct, text)
        }
    }

    private fun failureResponse(): LocalResponse =
        LocalResponse(502, JSON_CONTENT_TYPE, "{\"ok\":false,\"error\":\"local_dispatch_failed\"}")

    /**
     * Fetch OHLCV history bars from the MT5 bridge.
     *
     * GET <baseUrl>/api/history?symbol=...&timeframe=...&count=...
     * with `X-API-Key: <apiKey>` when a token is provided (relay path).
     * Loopback (http://127.0.0.1:8765) needs no token.
     *
     * Returns an empty list on any transport or parse failure; the caller decides the fallback.
     */
    suspend fun fetchHistoryBars(
        baseUrl: String,
        symbol: String,
        timeframe: String,
        count: Int,
        apiKey: String? = null,
    ): List<OhlcBar> = withContext(Dispatchers.IO) {
        val encodedSym = URLEncoder.encode(symbol, "UTF-8")
        val encodedTf = URLEncoder.encode(timeframe, "UTF-8")
        val url = "$baseUrl/api/history?symbol=$encodedSym&timeframe=$encodedTf&count=$count"
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
        try {
            val builder = Request.Builder().url(url)
                .header("Accept", "application/json")
                .header("Connection", "close")
            apiKey?.takeIf { it.isNotBlank() }?.let { builder.header("X-API-Key", it) }
            client.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "fetchHistoryBars HTTP ${resp.code}")
                    emptyList()
                } else {
                    parseHistoryBars(resp.body?.string().orEmpty())
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "fetchHistoryBars failed: ${e.javaClass.simpleName}")
            emptyList()
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    private fun parseHistoryBars(body: String): List<OhlcBar> {
        val bars = mutableListOf<OhlcBar>()
        try {
            val arr = JSONArray(body)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                bars.add(
                    OhlcBar(
                        t = o.optLong("t", 0L),
                        o = o.optDouble("o", 0.0),
                        h = o.optDouble("h", 0.0),
                        l = o.optDouble("l", 0.0),
                        c = o.optDouble("c", 0.0),
                        v = o.optLong("v", 0L).coerceAtLeast(0L),
                    )
                )
            }
        } catch (_: Exception) {
            // ignore malformed history payload
        }
        return bars
    }

    private fun tunnelUrl(base: String): String {
        val trimmed = base.trim().trimEnd('/')
        val wsBase = when {
            trimmed.startsWith("https://", ignoreCase = true) -> "wss://" + trimmed.substring(8)
            trimmed.startsWith("http://", ignoreCase = true) -> "ws://" + trimmed.substring(7)
            trimmed.startsWith("wss://", ignoreCase = true) -> trimmed
            trimmed.startsWith("ws://", ignoreCase = true) -> trimmed
            else -> "wss://$trimmed"
        }
        return wsBase + "/tunnel"
    }

    private fun backoffDelayMs(attempt: Int): Long {
        val base = BACKOFF_MS[attempt.coerceIn(0, BACKOFF_MS.size - 1)]
        val jitter = 0.8 + Random.nextDouble() * 0.4
        return (base * jitter).toLong().coerceAtLeast(500L)
    }
}
