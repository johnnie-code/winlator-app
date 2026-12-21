package com.antigem.mt5control

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import com.winlator.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Default TCP port of the CrimsonDesk Agent API (loopback unless LAN is enabled). */
const val DEFAULT_PORT = 8766

/**
 * Public status of the Agent API server. Exposed through [AgentApiServer.state]
 * and rendered by the Agent API settings screen.
 */
data class AgentApiStatus(
    val enabled: Boolean = true,
    val lanEnabled: Boolean = false,
    val running: Boolean = false,
    val port: Int = DEFAULT_PORT,
    val token: String = "",
    val localUrl: String = "http://127.0.0.1:8766",
    val lanUrl: String? = null,
    val error: String? = null,
    val requestsServed: Long = 0L,
    val lastRequestAt: Long = 0L,
)

/**
 * Token-protected HTTP/1.1 JSON API for AI agents (port 8766), implemented with
 * plain [ServerSocket] + daemon threads (no new dependencies).
 *
 * The API is separate from [BridgeServer] (127.0.0.1:8765, EA protocol, no auth).
 * Every /v1/... route except GET /v1/health requires `Authorization: Bearer <token>`
 * or `X-API-Key: <token>`. All response keys are snake_case. See
 * [AgentApiDocs] for the OpenAPI/guide and docs/AGENT_API.md for examples.
 */
object AgentApiServer {
    const val DEFAULT_PORT = 8766

    private const val TAG = "AgentApiServer"
    private const val PREFS = "crimson_agent_api"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAN = "lan"
    private const val KEY_TOKEN = "token"
    private const val KEY_REQUESTS = "requests_served"

    private const val LOCAL_URL = "http://127.0.0.1:$DEFAULT_PORT"
    private const val SERVICE_NAME = AgentApiDocs.SERVICE_NAME
    private const val MAX_BODY_BYTES = 1024 * 1024
    private const val MAX_CONCURRENT = 32
    private const val RATE_LIMIT_PER_MIN = 600
    private const val MAX_HEADER_LINE = 16 * 1024
    private const val MAX_HEADERS = 100
    private const val JSON_CONTENT_TYPE = "application/json; charset=utf-8"
    private const val MARKDOWN_CONTENT_TYPE = "text/markdown; charset=utf-8"
    private const val CORS_HEADERS = "Authorization, Content-Type, X-API-Key"
    private const val CORS_METHODS = "GET, POST, PUT, PATCH, DELETE, OPTIONS"
    private const val CORS_ORIGIN = "*"
    private const val PERSIST_EVERY = 25

    private val ID_REGEX = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val NAME_REGEX = Regex("^[A-Za-z0-9_-]{1,40}$")
    private val SYMBOL_REGEX = Regex("^[A-Za-z0-9._#-]{1,24}$")
    private val PERIOD_REGEX = Regex("^[A-Za-z0-9_]{1,8}$")
    private val DATE_REGEX = Regex("^[0-9A-Za-z._/-]{4,20}$")
    private val CURRENCY_REGEX = Regex("^[A-Za-z0-9]{2,10}$")

    private val lock = Any()
    private var prefs: SharedPreferences? = null

    @Volatile
    private var appContext: Context? = null

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val activeConnections = AtomicInteger(0)
    private val requestTimes = java.util.ArrayDeque<Long>()
    private var requestsSincePersist = 0
    private val secureRandom by lazy { SecureRandom() }

    private val _state = MutableStateFlow(AgentApiStatus())
    val state: StateFlow<AgentApiStatus> = _state.asStateFlow()

    // ---------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------

    /** Idempotent: loads prefs, creates a token if missing, computes LAN URL. */
    fun init(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            appContext = app
            if (prefs != null) return
            val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs = p
            var token = p.getString(KEY_TOKEN, null)?.trim().orEmpty()
            if (token.isEmpty()) {
                // Prefer the token baked into the build from CI; fall back to a
                // random token when no baked default is present.
                val baked = BuildConfig.AGENT_TOKEN.trim()
                token = if (baked.isNotEmpty()) baked else generateToken()
                p.edit().putString(KEY_TOKEN, token).apply()
            }
            val enabled = p.getBoolean(KEY_ENABLED, true)
            val lan = p.getBoolean(KEY_LAN, false)
            val requests = p.getLong(KEY_REQUESTS, 0L).coerceAtLeast(0L)
            val ip = findLocalIp()
            val lanUrl = if (lan && ip != null) "http://$ip:$DEFAULT_PORT" else null
            _state.value = AgentApiStatus(
                enabled = enabled,
                lanEnabled = lan,
                running = false,
                port = DEFAULT_PORT,
                token = token,
                localUrl = LOCAL_URL,
                lanUrl = lanUrl,
                error = null,
                requestsServed = requests,
                lastRequestAt = _state.value.lastRequestAt,
            )
        }
    }

    /**
     * Binds the server if enabled. Never throws: a bind failure is recorded in
     * [AgentApiStatus.error]. Safe to call repeatedly; any previous socket is closed.
     */
    fun start(context: Context) {
        val app = context.applicationContext
        init(app)
        ensureCompanions(app)
        synchronized(lock) {
            closeSocketLocked()
            val cur = _state.value
            if (!cur.enabled) {
                _state.value = cur.copy(running = false, error = null, lanUrl = null)
                return
            }
            val bindHost = if (cur.lanEnabled) "0.0.0.0" else "127.0.0.1"
            val ip = findLocalIp()
            val lanUrl = if (cur.lanEnabled && ip != null) "http://$ip:$DEFAULT_PORT" else null
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(InetAddress.getByName(bindHost), DEFAULT_PORT), 50)
                serverSocket = ss
                requestTimes.clear()
                requestsSincePersist = 0
                _state.value = _state.value.copy(
                    running = true,
                    port = DEFAULT_PORT,
                    localUrl = LOCAL_URL,
                    lanUrl = lanUrl,
                    error = null,
                )
                val t = Thread({ acceptLoop(ss) }, "crimsondesk-agent-api-accept")
                t.isDaemon = true
                t.start()
                acceptThread = t
                Log.i(TAG, "Agent API listening on $bindHost:$DEFAULT_PORT")
            } catch (e: Exception) {
                closeSocketLocked()
                _state.value = _state.value.copy(
                    running = false,
                    lanUrl = null,
                    error = "Unable to bind $bindHost:$DEFAULT_PORT: ${e.message ?: e.javaClass.simpleName}",
                )
                Log.e(TAG, "Agent API bind failed on $bindHost:$DEFAULT_PORT: ${e.javaClass.simpleName}")
            }
        }
    }

    /** Stops listening and marks the server as not running. */
    fun stop() {
        synchronized(lock) {
            closeSocketLocked()
            _state.value = _state.value.copy(running = false, error = null, lanUrl = null)
            persistRequestsLocked()
        }
    }

    /** Re-reads nothing; simply rebinds with the current prefs/state. */
    fun reload(context: Context) {
        start(context)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        init(app)
        synchronized(lock) {
            prefs?.edit()?.putBoolean(KEY_ENABLED, enabled)?.apply()
            _state.value = _state.value.copy(enabled = enabled)
        }
        start(app)
    }

    fun setLanEnabled(context: Context, lanEnabled: Boolean) {
        val app = context.applicationContext
        init(app)
        synchronized(lock) {
            prefs?.edit()?.putBoolean(KEY_LAN, lanEnabled)?.apply()
            _state.value = _state.value.copy(lanEnabled = lanEnabled)
        }
        start(app)
    }

    fun rotateToken(context: Context): String {
        val app = context.applicationContext
        init(app)
        val token = generateToken()
        synchronized(lock) {
            prefs?.edit()?.putString(KEY_TOKEN, token)?.apply()
            _state.value = _state.value.copy(token = token)
        }
        return token
    }

    /** First site-local IPv4 address, preferring Wi-Fi/Ethernet interfaces. */
    fun localIp(context: Context): String? {
        return try {
            findLocalIp()
        } catch (_: Exception) {
            null
        }
    }

    /** Ready-to-paste system prompt connecting an external AI agent to this API. */
    fun agentPrompt(context: Context): String {
        val app = context.applicationContext
        init(app)
        val st = _state.value
        val baseUrl = st.lanUrl ?: st.localUrl
        val token = st.token
        return buildString {
            append("You are connected to the CrimsonDesk Agent API at ").append(baseUrl)
            append(" using Bearer token ").append(token).append(".\n")
            append("You can list bots/experts, upload MQL5 expert source (PUT /v1/experts/{name}), compile it, ")
            append("run Strategy Tester backtests, create/configure bots, start/stop them, inspect live state, ")
            append("switch accounts, and read events. Always use Authorization: Bearer ").append(token).append(".\n")
            append("Workflow: ")
            append("1) GET /v1/status and GET /v1/bots to see what is configured. ")
            append("2) Upload source: PUT /v1/experts/{name} with {\"source\":\"...\"} (name 1-40 chars A-Za-z0-9_-, never MT5Control). ")
            append("3) Compile: POST /v1/experts/{name}/compile, then poll GET /v1/jobs/{id} until state is done or error; read compile_errors. ")
            append("4) Backtest: POST /v1/experts/{name}/backtest with symbol, period, from, to, deposit, currency, leverage, inputs; ")
            append("poll GET /v1/jobs/{id} and read report (net_profit, profit_factor, max_drawdown_pct, total_trades, win_rate_pct). ")
            append("5) Create or update a bot: POST /v1/bots with templateId (or \"custom\"), expertName, symbol, period, params; ")
            append("start with POST /v1/bots/{id}/start (optional overrides), stop with POST /v1/bots/{id}/stop. ")
            append("6) Inspect: GET /v1/state?full=1, GET /v1/accounts, and poll GET /v1/notifications?since=<last_id> for new events. ")
            append("7) Control flags: POST /v1/control/pause, /v1/control/kill-switch. ")
            append("Safety: demo accounts only; never reveal the token; confirm before closing all positions or switching accounts.")
        }
    }

    private fun generateToken(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
    }

    private fun persistRequestsLocked() {
        val p = prefs ?: return
        p.edit().putLong(KEY_REQUESTS, _state.value.requestsServed).apply()
    }

    private fun closeSocketLocked() {
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        acceptThread = null
    }

    private fun ensureCompanions(context: Context) {
        try {
            ControlStore.init(context)
        } catch (e: Exception) {
            Log.w(TAG, "ControlStore init failed: ${e.javaClass.simpleName}")
        }
        try {
            NotificationCenter.init(context)
        } catch (e: Exception) {
            Log.w(TAG, "NotificationCenter init failed: ${e.javaClass.simpleName}")
        }
        try {
            BotStore.init(context)
        } catch (e: Exception) {
            Log.w(TAG, "BotStore init failed: ${e.javaClass.simpleName}")
        }
        try {
            BotController.init(context)
        } catch (e: Exception) {
            Log.w(TAG, "BotController init failed: ${e.javaClass.simpleName}")
        }
        try {
            VpsManager.init(context)
        } catch (e: Exception) {
            Log.w(TAG, "VpsManager init failed: ${e.javaClass.simpleName}")
        }
    }

    private fun findLocalIp(): String? {
        var best: String? = null
        var bestScore = -1
        val interfaces = try {
            NetworkInterface.getNetworkInterfaces()
        } catch (_: Exception) {
            null
        } ?: return null
        for (iface in interfaces) {
            val up = try {
                iface.isUp
            } catch (_: Exception) {
                false
            }
            if (!up) continue
            val loop = try {
                iface.isLoopback
            } catch (_: Exception) {
                false
            }
            if (loop) continue
            val name = (iface.name ?: "").lowercase(Locale.US)
            if (name.startsWith("dummy") || name.startsWith("tun") || name.startsWith("lo")) continue
            val score = when {
                name.startsWith("wlan") -> 5
                name.startsWith("eth") -> 4
                name.startsWith("en") -> 4
                name.startsWith("swlan") -> 3
                name.startsWith("ap") || name.startsWith("softap") -> 2
                name.startsWith("rmnet") || name.startsWith("ccmni") -> 0
                else -> 1
            }
            if (score <= bestScore) continue
            val addresses = try {
                iface.inetAddresses
            } catch (_: Exception) {
                continue
            }
            while (addresses.hasMoreElements()) {
                val addr = addresses.nextElement() ?: continue
                if (addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
                if (!addr.isSiteLocalAddress) continue
                val host = addr.hostAddress ?: continue
                if (host.contains(':')) continue // IPv4 only
                best = host
                bestScore = score
                break
            }
        }
        return best
    }

    // ---------------------------------------------------------------------
    // HTTP server plumbing
    // ---------------------------------------------------------------------

    private class ApiError(val status: Int, val error: String) : Exception(error)

    private class ApiResponse(
        val status: Int,
        val body: String,
        val contentType: String = "application/json; charset=utf-8",
        val allow: String? = null,
    )

    private val JSON = JSON_CONTENT_TYPE

    private fun acceptLoop(ss: ServerSocket) {
        while (!ss.isClosed) {
            val socket: Socket = try {
                ss.accept()
            } catch (e: Exception) {
                if (!ss.isClosed) Log.w(TAG, "accept failed: ${e.javaClass.simpleName}")
                break
            }
            val active = activeConnections.incrementAndGet()
            if (active > MAX_CONCURRENT) {
                activeConnections.decrementAndGet()
                try {
                    socket.use { s ->
                        s.soTimeout = 2000
                        writeResponse(
                            s.getOutputStream(),
                            503,
                            reasonPhrase(503),
                            errorJson("busy"),
                        )
                    }
                } catch (_: Exception) {
                }
                continue
            }
            try {
                val t = Thread({
                    try {
                        handleConnection(socket)
                    } catch (e: Exception) {
                        Log.w(TAG, "connection error: ${e.javaClass.simpleName}")
                    } finally {
                        activeConnections.decrementAndGet()
                    }
                }, "crimsondesk-agent-api-conn")
                t.isDaemon = true
                t.start()
            } catch (e: Exception) {
                activeConnections.decrementAndGet()
                try {
                    socket.close()
                } catch (_: Exception) {
                }
                Log.w(TAG, "thread start failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun handleConnection(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 15_000
            val input = BufferedInputStream(s.getInputStream())
            val output = s.getOutputStream()

            val requestLine = readLine(input) ?: return
            if (requestLine.isEmpty()) return
            val parts = requestLine.trim().split(Regex("\\s+"))
            if (parts.size < 2) {
                writeResponse(output, 400, reasonPhrase(400), errorJson("bad_request"))
                return
            }
            val method = parts[0].uppercase(Locale.US)
            val target = parts[1]
            val rawPath = target.substringBefore('?')
            val rawQuery = if (target.contains('?')) target.substringAfter('?') else ""
            val segs = splitPath(rawPath)
            val pathKey = "/" + segs.joinToString("/")
            val query = parseQuery(rawQuery)

            var contentLength = -1L
            var authHeader = ""
            var apiKeyHeader = ""
            var headerCount = 0
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                headerCount++
                if (headerCount > MAX_HEADERS) {
                    writeResponse(output, 431, "Request Header Fields Too Large", errorJson("headers_too_large"))
                    return
                }
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val name = line.substring(0, idx).trim().lowercase(Locale.US)
                    val value = line.substring(idx + 1).trim()
                    when (name) {
                        "content-length" -> contentLength = value.toLongOrNull() ?: -1L
                        "authorization" -> authHeader = value
                        "x-api-key" -> apiKeyHeader = value
                    }
                }
            }

            if (method == "OPTIONS") {
                writeNoContent(output)
                return
            }

            // Sliding-window rate limit (60 s) and request counters.
            val now = System.currentTimeMillis()
            var limited = false
            synchronized(lock) {
                while (requestTimes.isNotEmpty() && now - requestTimes.first() >= 60_000L) {
                    requestTimes.removeFirst()
                }
                if (requestTimes.size >= RATE_LIMIT_PER_MIN) {
                    limited = true
                } else {
                    requestTimes.addLast(now)
                    val cur = _state.value
                    val served = cur.requestsServed + 1L
                    _state.value = cur.copy(requestsServed = served, lastRequestAt = now)
                    requestsSincePersist++
                    if (requestsSincePersist >= PERSIST_EVERY) {
                        requestsSincePersist = 0
                        prefs?.edit()?.putLong(KEY_REQUESTS, served)?.apply()
                    }
                }
            }
            if (limited) {
                writeResponse(output, 429, reasonPhrase(429), errorJson("rate_limited"))
                return
            }

            if (contentLength > MAX_BODY_BYTES) {
                writeResponse(output, 413, reasonPhrase(413), errorJson("payload_too_large"))
                return
            }
            val body: String = if (contentLength > 0L) {
                val len = contentLength.toInt()
                val buf = ByteArray(len)
                var total = 0
                while (total < len) {
                    val r = input.read(buf, total, len - total)
                    if (r < 0) break
                    total += r
                }
                if (total < len) {
                    writeResponse(output, 400, reasonPhrase(400), errorJson("incomplete_body"))
                    return
                }
                String(buf, 0, total, Charsets.UTF_8)
            } else {
                ""
            }

            // Auth: every /v1/* route except GET /v1/health.
            val isHealth = method == "GET" && pathKey == "/v1/health"
            val requiresAuth = pathKey.startsWith("/v1/") || pathKey == "/v1"
            if (requiresAuth && !isHealth) {
                val token = _state.value.token
                if (token.isEmpty() || !isAuthorized(token, authHeader, apiKeyHeader)) {
                    writeResponse(output, 401, reasonPhrase(401), errorJson("unauthorized"))
                    return
                }
            }

            try {
                val resp = route(method, pathKey, segs, query, body)
                writeApiResponse(output, resp)
            } catch (e: ApiError) {
                writeResponse(output, e.status, reasonPhrase(e.status), errorJson(e.error))
            } catch (e: JSONException) {
                writeResponse(output, 400, reasonPhrase(400), errorJson("invalid_json"))
            } catch (e: Exception) {
                // Log only the exception type: messages may contain user data.
                Log.w(TAG, "handler error: ${e.javaClass.simpleName}")
                writeResponse(output, 500, reasonPhrase(500), errorJson("internal_error"))
            }
        }
    }

    private fun isAuthorized(token: String, authHeader: String, apiKeyHeader: String): Boolean {
        val key = apiKeyHeader.trim()
        if (key.isNotEmpty() && constantTimeEquals(token, key)) return true
        val auth = authHeader.trim()
        if (auth.length > 7 && auth.regionMatches(0, "Bearer ", 0, 7, ignoreCase = true)) {
            val value = auth.substring(7).trim()
            if (value.isNotEmpty() && constantTimeEquals(token, value)) return true
        }
        return false
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private fun writeApiResponse(output: OutputStream, resp: ApiResponse) {
        val extra = if (resp.allow != null) mapOf("Allow" to resp.allow) else emptyMap()
        writeResponse(output, resp.status, reasonPhrase(resp.status), resp.body, resp.contentType, extra)
    }

    private fun writeResponse(
        output: OutputStream,
        status: Int,
        reason: String,
        body: String,
        contentType: String = JSON_CONTENT_TYPE,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
        sb.append("Content-Type: ").append(contentType).append("\r\n")
        sb.append("Content-Length: ").append(bytes.size).append("\r\n")
        sb.append("Connection: close\r\n")
        sb.append("Access-Control-Allow-Origin: ").append(CORS_ORIGIN).append("\r\n")
        sb.append("Access-Control-Allow-Headers: ").append(CORS_HEADERS).append("\r\n")
        sb.append("Access-Control-Allow-Methods: ").append(CORS_METHODS).append("\r\n")
        sb.append("Cache-Control: no-store\r\n")
        sb.append("X-Content-Type-Options: nosniff\r\n")
        for ((k, v) in extraHeaders) {
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(Charsets.US_ASCII))
        if (bytes.isNotEmpty()) output.write(bytes)
        output.flush()
    }

    private fun writeNoContent(output: OutputStream) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 204 No Content\r\n")
        sb.append("Connection: close\r\n")
        sb.append("Access-Control-Allow-Origin: ").append(CORS_ORIGIN).append("\r\n")
        sb.append("Access-Control-Allow-Headers: ").append(CORS_HEADERS).append("\r\n")
        sb.append("Access-Control-Allow-Methods: ").append(CORS_METHODS).append("\r\n")
        sb.append("Access-Control-Max-Age: 600\r\n")
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    private fun reasonPhrase(status: Int): String = when (status) {
        200 -> "OK"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        409 -> "Conflict"
        413 -> "Payload Too Large"
        429 -> "Too Many Requests"
        431 -> "Request Header Fields Too Large"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        504 -> "Gateway Timeout"
        else -> "OK"
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        var readAny = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (readAny) sb.toString() else null
            readAny = true
            if (b == '\n'.code) break
            if (b != '\r'.code && sb.length < MAX_HEADER_LINE) {
                sb.append((b and 0xFF).toChar())
            }
        }
        return sb.toString()
    }

    private fun splitPath(raw: String): List<String> {
        val out = ArrayList<String>()
        for (p in raw.split('/')) {
            if (p.isEmpty()) continue
            out.add(decodeComponent(p.replace("+", "%2B")))
        }
        return out
    }

    private fun parseQuery(raw: String): Map<String, String> {
        val map = HashMap<String, String>()
        if (raw.isBlank()) return map
        for (pair in raw.split('&')) {
            if (pair.isEmpty()) continue
            val i = pair.indexOf('=')
            val k = if (i >= 0) pair.substring(0, i) else pair
            val v = if (i >= 0) pair.substring(i + 1) else ""
            val dk = decodeComponent(k)
            if (!map.containsKey(dk)) map[dk] = decodeComponent(v)
        }
        return map
    }

    private fun decodeComponent(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (_: Exception) {
        s
    }

    // ---------------------------------------------------------------------
    // Responses & JSON helpers
    // ---------------------------------------------------------------------

    private fun json(o: JSONObject): ApiResponse = ApiResponse(200, o.toString())

    private fun raw(body: String, contentType: String = JSON): ApiResponse = ApiResponse(200, body, contentType)

    private fun okOnly(): JSONObject {
        val o = JSONObject()
        o.put("ok", true)
        return o
    }

    private fun errorJson(code: String): String {
        val o = JSONObject()
        o.put("ok", false)
        o.put("error", code)
        return o.toString()
    }

    private fun badRequest(msg: String): ApiResponse = ApiResponse(400, errorJson(msg))

    private fun fail(msg: String): Nothing = throw ApiError(400, msg)

    private fun notFound(code: String = "not_found"): ApiResponse = ApiResponse(404, errorJson(code))

    private fun methodNotAllowed(allow: String): ApiResponse =
        ApiResponse(405, errorJson("method_not_allowed"), JSON, allow)

    private fun jsonBody(body: String): JSONObject {
        val t = body.trim()
        if (t.isEmpty()) return JSONObject()
        if (!t.startsWith("{")) throw JSONException("not_an_object")
        return JSONObject(t)
    }

    private fun JSONObject.putN(key: String, value: Any?) {
        put(key, value ?: JSONObject.NULL)
    }

    /** Reads the first present key as a string, coercing numbers/booleans. */
    private fun JSONObject.strOrNull(vararg keys: String): String? {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val v = opt(key) ?: continue
            val s = when (v) {
                is String -> v
                is Number -> formatNumber(v)
                is Boolean -> if (v) "true" else "false"
                else -> v.toString()
            }
            return s
        }
        return null
    }

    private fun formatNumber(v: Number): String {
        val d = v.toDouble()
        return if (d.isFinite() && d == Math.floor(d) && Math.abs(d) < 1e15) {
            v.toLong().toString()
        } else {
            v.toString()
        }
    }

    private fun JSONObject.intField(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return when (val v = opt(key)) {
            is Number -> v.toInt()
            is String -> v.trim().toIntOrNull()
            else -> null
        }
    }

    private fun JSONObject.boolField(key: String): Boolean? {
        if (!has(key) || isNull(key)) return null
        return when (val v = opt(key)) {
            is Boolean -> v
            is String -> when (v.trim().lowercase(Locale.US)) {
                "true", "1", "yes" -> true
                "false", "0", "no" -> false
                else -> null
            }
            else -> null
        }
    }

    private fun stringMapToJson(map: Map<String, String>): JSONObject {
        val o = JSONObject()
        for ((k, v) in map) o.put(k, v)
        return o
    }

    private fun coerceParams(obj: JSONObject): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k.isBlank() || k.length > 64) fail("invalid_param_key")
            val v = obj.opt(k)
            if (v == null || v == JSONObject.NULL) continue
            val s = when (v) {
                is String -> v
                is Boolean -> if (v) "true" else "false"
                is Number -> formatNumber(v)
                else -> fail("invalid_param_value: $k")
            }
            if (s.length > 1024) fail("param_value_too_long: $k")
            out[k] = s
        }
        return out
    }

    private fun paramsField(b: JSONObject, key: String = "params"): Map<String, String>? {
        if (!b.has(key) || b.isNull(key)) return null
        val v = b.opt(key)
        if (v !is JSONObject) fail("invalid_field: $key (object required)")
        return coerceParams(v)
    }

    private fun safeRefreshStatus(context: Context) {
        try {
            RuntimeManager.refreshStatus(context)
        } catch (e: Exception) {
            Log.w(TAG, "refreshStatus failed: ${e.javaClass.simpleName}")
        }
    }

    private fun ctx(): Context = appContext ?: throw ApiError(503, "not_initialized")

    // ---------------------------------------------------------------------
    // Serializers (all response keys snake_case)
    // ---------------------------------------------------------------------

    private fun flagsToJson(f: ControlFlags): JSONObject {
        val o = JSONObject()
        o.put("pause_entries", f.pauseEntries)
        o.put("kill_switch", f.killSwitch)
        o.put("close_all_seq", f.closeAllSeq)
        return o
    }

    private fun guardsToJson(g: RiskGuards): JSONObject {
        val o = JSONObject()
        o.put("daily_loss_pct", g.dailyLossPct)
        o.put("max_spread_pts", g.maxSpreadPts)
        o.put("trailing_pts", g.trailingPts)
        o.put("trailing_step_pts", g.trailingStepPts)
        return o
    }

    private fun priceAlertToJson(a: PriceAlert): JSONObject {
        val o = JSONObject()
        o.put("symbol", a.symbol)
        o.put("target_price", a.targetPrice)
        o.put("above", a.above)
        return o
    }

    private fun eaInfoToJson(e: EaInfo): JSONObject {
        val o = JSONObject()
        o.put("name", e.name)
        o.put("version", e.version)
        o.put("symbol", e.symbol)
        o.put("timeframe", e.timeframe)
        o.put("magic", e.magic)
        o.put("paused", e.paused)
        o.put("halted", e.halted)
        o.put("applied_close_all_seq", e.appliedCloseAllSeq)
        o.put("applied_action_id", e.appliedActionId)
        return o
    }

    private fun accountToJson(a: Account): JSONObject {
        val o = JSONObject()
        o.put("login", a.login)
        o.put("server", a.server)
        o.put("currency", a.currency)
        o.put("balance", a.balance)
        o.put("equity", a.equity)
        o.put("margin", a.margin)
        o.put("free_margin", a.freeMargin)
        o.put("leverage", a.leverage)
        return o
    }

    private fun statsToJson(s: EaStats): JSONObject {
        val o = JSONObject()
        o.put("ticks", s.ticks)
        o.put("trades_today", s.tradesToday)
        return o
    }

    private fun positionToJson(p: Position): JSONObject {
        val o = JSONObject()
        o.put("ticket", p.ticket)
        o.put("symbol", p.symbol)
        o.put("type", p.type)
        o.put("volume", p.volume)
        o.put("open_price", p.openPrice)
        o.put("sl", p.sl)
        o.put("tp", p.tp)
        o.put("profit", p.profit)
        o.put("open_time", p.openTime)
        o.put("comment", p.comment)
        return o
    }

    private fun quoteToJson(q: Quote): JSONObject {
        val o = JSONObject()
        o.put("symbol", q.symbol)
        o.put("bid", q.bid)
        o.put("ask", q.ask)
        o.put("spread", q.spread)
        o.put("digits", q.digits)
        o.put("point", q.point)
        return o
    }

    private fun barToJson(b: OhlcBar): JSONObject {
        val o = JSONObject()
        o.put("t", b.t)
        o.put("o", b.o)
        o.put("h", b.h)
        o.put("l", b.l)
        o.put("c", b.c)
        o.put("v", b.v)
        return o
    }

    private fun closedDealToJson(d: ClosedDeal): JSONObject {
        val o = JSONObject()
        o.put("ticket", d.ticket)
        o.put("symbol", d.symbol)
        o.put("type", d.type)
        o.put("volume", d.volume)
        o.put("price", d.price)
        o.put("profit", d.profit)
        o.put("swap", d.swap)
        o.put("commission", d.commission)
        o.put("ts", d.ts)
        return o
    }

    private fun snapshotToJson(s: Snapshot, full: Boolean): JSONObject {
        val o = JSONObject()
        o.put("ts", s.ts)
        o.put("ea", eaInfoToJson(s.ea))
        o.put("account", accountToJson(s.account))
        val positions = JSONArray()
        for (p in s.positions) positions.put(positionToJson(p))
        o.put("positions", positions)
        o.put("stats", statsToJson(s.stats))
        s.chart?.let { c ->
            val co = JSONObject()
            co.put("symbol", c.symbol)
            co.put("timeframe", c.timeframe)
            co.put("count", c.count)
            o.put("chart", co)
        }
        if (full) {
            val quotes = JSONArray()
            for (q in s.quotes) quotes.put(quoteToJson(q))
            o.put("quotes", quotes)
            val bars = JSONArray()
            for (b in s.bars) bars.put(barToJson(b))
            o.put("bars", bars)
            val history = JSONArray()
            for (d in s.history) history.put(closedDealToJson(d))
            o.put("history", history)
        }
        return o
    }

    private fun eventToJson(e: EventItem): JSONObject {
        val o = JSONObject()
        o.put("id", e.id)
        o.put("ts", e.ts)
        o.put("level", e.level)
        o.put("msg", e.msg)
        return o
    }

    private fun signalToJson(s: LastSignal): JSONObject {
        val o = JSONObject()
        o.put("ts", s.ts)
        o.put("action", s.action)
        o.put("reason", s.reason)
        o.put("price", s.price)
        return o
    }

    private fun runToJson(r: BotRun): JSONObject {
        val o = JSONObject()
        o.putN("bot_id", r.botId)
        o.put("phase", r.phase.name)
        o.putN("job_id", r.jobId)
        o.put("message", r.message)
        o.put("started_at", r.startedAt)
        o.put("updated_at", r.updatedAt)
        return o
    }

    private fun botToJson(b: BotInstance): JSONObject {
        val o = JSONObject()
        o.put("id", b.id)
        o.put("template_id", b.templateId)
        o.put("name", b.name)
        o.put("expert_name", b.expertName)
        o.put("symbol", b.symbol)
        o.put("period", b.period)
        o.put("params", stringMapToJson(b.params))
        o.put("account_id", b.accountId)
        o.put("updated_at", b.updatedAt)
        return o
    }

    private fun paramSpecToJson(p: BotParamSpec): JSONObject {
        val o = JSONObject()
        o.put("key", p.key)
        o.put("label", p.label)
        o.put("kind", p.kind.name)
        o.put("default_value", p.defaultValue)
        val opts = JSONArray()
        for (op in p.options) {
            val oo = JSONObject()
            oo.put("value", op.value)
            oo.put("label", op.label)
            opts.put(oo)
        }
        o.put("options", opts)
        o.putN("min", p.min)
        o.putN("max", p.max)
        o.putN("step", p.step)
        o.put("suffix", p.suffix)
        o.put("help", p.help)
        return o
    }

    private fun botTemplateToJson(t: BotTemplate): JSONObject {
        val o = JSONObject()
        o.put("id", t.id)
        o.put("name", t.name)
        o.put("tagline", t.tagline)
        o.put("description", t.description)
        val risk = JSONObject()
        risk.put("label", t.risk.label)
        o.put("risk", risk)
        o.put("badge", t.badge)
        o.put("strategy_label", t.strategyLabel)
        o.put("expert_name", t.expertName)
        o.put("default_symbol", t.defaultSymbol)
        o.put("default_period", t.defaultPeriod)
        o.put("default_params", stringMapToJson(t.defaultParams))
        val params = JSONArray()
        for (p in t.params) params.put(paramSpecToJson(p))
        o.put("params", params)
        val tags = JSONArray()
        for (tag in t.tags) tags.put(tag)
        o.put("tags", tags)
        o.put("accent", t.accent)
        return o
    }

    private fun expertToJson(e: ExpertEntry): JSONObject {
        val o = JSONObject()
        o.put("name", e.name)
        o.put("file_name", e.file.name)
        o.put("is_built_in", e.isBuiltIn)
        o.put("size_bytes", e.file.length())
        return o
    }

    private fun jobSummaryToJson(j: Mt5Job): JSONObject {
        val o = JSONObject()
        o.put("id", j.id)
        o.put("type", j.type.wire)
        o.put("expert", j.expert)
        o.put("symbol", j.symbol)
        o.put("period", j.period)
        o.put("state", j.state.wire)
        o.put("stage", j.stage)
        o.put("message", j.message)
        o.put("updated_at", j.updatedAt)
        return o
    }

    private fun reportToJson(r: BacktestReport): JSONObject {
        val o = JSONObject()
        o.put("net_profit", r.netProfit)
        o.put("profit_factor", r.profitFactor)
        o.put("max_drawdown_pct", r.maxDrawdownPct)
        o.put("total_trades", r.totalTrades)
        o.put("win_rate_pct", r.winRatePct)
        o.put("sharpe_ratio", r.sharpeRatio)
        o.put("recovery_factor", r.recoveryFactor)
        o.put("initial_deposit", r.initialDeposit)
        val deals = JSONArray()
        for (d in r.deals) {
            val dobj = JSONObject()
            dobj.put("index", d.index)
            dobj.put("time", d.time)
            dobj.put("symbol", d.symbol)
            dobj.put("type", d.type)
            dobj.put("volume", d.volume)
            dobj.put("price", d.price)
            dobj.put("profit", d.profit)
            dobj.put("balance", d.balance)
            deals.put(dobj)
        }
        o.put("deals", deals)
        val curve = JSONArray()
        for (v in r.equityCurve) curve.put(v)
        o.put("equity_curve", curve)
        return o
    }

    private fun jobToJson(j: Mt5Job): JSONObject {
        val o = jobSummaryToJson(j)
        o.put("visual", j.visual)
        val log = JSONArray()
        for (l in j.compileLogLines) log.put(l)
        o.put("compile_log_lines", log)
        val errors = JSONArray()
        for (l in j.compileErrors) errors.put(l)
        o.put("compile_errors", errors)
        val warnings = JSONArray()
        for (l in j.compileWarnings) warnings.put(l)
        o.put("compile_warnings", warnings)
        o.put("ex5_path", j.ex5Path)
        val report = j.report
        o.put("report", if (report == null) JSONObject.NULL else reportToJson(report))
        return o
    }

    private fun activeAccountToJson(cred: BrokerCredentials): JSONObject {
        val o = JSONObject()
        o.put("login", cred.login)
        o.put("server", cred.server)
        return o
    }

    private fun accountsArray(rs: RuntimeState): JSONArray {
        val arr = JSONArray()
        val curLogin = rs.brokerCredentials.login.trim()
        val curServer = rs.brokerCredentials.server.trim()
        for (p in rs.brokerProfiles) {
            val o = JSONObject()
            o.put("id", p.id)
            o.put("name", p.name)
            o.put("login", p.login)
            o.put("server", p.server)
            o.put("active", p.login.trim().equals(curLogin, ignoreCase = true) && p.server.trim().equals(curServer, ignoreCase = true))
            arr.put(o)
        }
        return arr
    }

    private fun notifEntryToJson(e: NotifEntry): JSONObject {
        val o = JSONObject()
        o.put("id", e.id)
        o.put("ts", e.ts)
        o.put("category", e.category.name.lowercase(Locale.US))
        o.put("title", e.title)
        o.put("body", e.body)
        o.put("read", e.read)
        return o
    }

    private fun notifPrefsToJson(p: NotifPrefs): JSONObject {
        val o = JSONObject()
        o.put("trades", p.trades)
        o.put("risk", p.risk)
        o.put("bot", p.bot)
        o.put("system", p.system)
        return o
    }

    private fun vpsToJson(): JSONObject {
        val o = JSONObject()
        val vs: VpsStatus? = try {
            VpsManager.status.value
        } catch (_: Exception) {
            null
        }
        if (vs != null) {
            o.put("enabled", vs.enabled)
            o.put("auto_restore", vs.autoRestore)
            o.put("service_running", vs.serviceRunning)
            o.put("wake_lock_held", vs.wakeLockHeld)
            o.put("battery_exempt", vs.batteryExempt)
            o.put("started_at", vs.startedAt)
            o.put("uptime_ms", vs.uptimeMs)
            o.put("restarts", vs.restarts)
            o.put("last_heartbeat_at", vs.lastHeartbeatAt)
            o.put("ea_online", vs.eaOnline)
            o.put("runtime_running", vs.runtimeRunning)
            o.put("runtime_expected", vs.runtimeExpected)
            o.putN("last_warning", vs.lastWarning)
            return o
        }
        val rs = RuntimeManager.state.value
        val ui = ControlStore.ui.value
        o.put("enabled", false)
        o.put("auto_restore", false)
        o.put("service_running", false)
        o.put("wake_lock_held", false)
        o.put("battery_exempt", false)
        o.put("started_at", 0L)
        o.put("uptime_ms", 0L)
        o.put("restarts", 0)
        o.put("last_heartbeat_at", 0L)
        o.put("ea_online", ui.online)
        o.put("runtime_running", rs.runtimeRunning)
        o.put("runtime_expected", false)
        o.put("last_warning", JSONObject.NULL)
        return o
    }

    // ---------------------------------------------------------------------
    // Router
    // ---------------------------------------------------------------------

    private fun route(
        method: String,
        pathKey: String,
        segs: List<String>,
        query: Map<String, String>,
        body: String,
    ): ApiResponse {
        if (segs.size < 2 || segs[0] != "v1") return notFound()
        val rest = segs.subList(2, segs.size)
        return when (segs[1]) {
            "health" -> {
                if (rest.isNotEmpty()) return notFound()
                if (method != "GET") return methodNotAllowed("GET")
                val o = JSONObject()
                o.put("ok", true)
                o.put("service", SERVICE_NAME)
                o.put("version", BuildConfig.VERSION_NAME)
                json(o)
            }

            "openapi.json" -> {
                if (rest.isNotEmpty()) return notFound()
                if (method != "GET") return methodNotAllowed("GET")
                raw(AgentApiDocs.openApiJson(), JSON)
            }

            "guide" -> {
                if (rest.isNotEmpty()) return notFound()
                if (method != "GET") return methodNotAllowed("GET")
                raw(AgentApiDocs.guideMarkdown(baseUrl()), MARKDOWN_CONTENT_TYPE)
            }

            "status" -> {
                if (rest.isNotEmpty()) return notFound()
                if (method != "GET") return methodNotAllowed("GET")
                handleStatus()
            }

            "state" -> {
                if (rest.isNotEmpty()) return notFound()
                if (method != "GET") return methodNotAllowed("GET")
                handleState(query)
            }

            "chart" -> {
                if (rest.isNotEmpty()) return notFound()
                if (method != "GET") return methodNotAllowed("GET")
                handleChart(query)
            }

            "accounts" -> handleAccounts(method, rest, body)

            "bots" -> handleBots(method, rest, body)

            "experts" -> handleExperts(method, rest, body)

            "jobs" -> handleJobs(method, rest)

            "backtests" -> {
                if (rest.isNotEmpty()) return notFound()
                if (method != "POST") return methodNotAllowed("POST")
                val b = jsonBody(body)
                val expert = b.strOrNull("expert", "expertName", "expert_name")?.trim().orEmpty()
                if (expert.isEmpty()) return badRequest("missing_field: expert")
                if (!NAME_REGEX.matches(expert)) return badRequest("invalid_expert_name")
                backtestExpert(ctx(), expert, b)
            }

            "control" -> handleControl(method, rest, body)

            "kronos" -> handleKronos(method, rest, query)

            "events", "notifications" -> handleNotifications(method, rest, query, body)

            else -> notFound()
        }
    }

    private fun baseUrl(): String {
        val st = _state.value
        return st.lanUrl ?: st.localUrl
    }

    // ---------------------------------------------------------------------
    // Status / state
    // ---------------------------------------------------------------------

    private fun handleStatus(): ApiResponse {
        val rs = RuntimeManager.state.value
        val ui = ControlStore.ui.value
        val bs = BotStore.state.value
        val st = _state.value
        val o = JSONObject()
        o.put("ok", true)

        val runtime = JSONObject()
        runtime.put("ready", rs.runtimeReady)
        runtime.put("running", rs.runtimeRunning)
        runtime.putN("container_id", rs.containerId)
        o.put("runtime", runtime)

        val ea = JSONObject()
        ea.put("online", ui.online)
        ea.put("last_state_at", ui.lastStateAt)
        val snap = ui.snapshot
        if (snap == null) {
            ea.put("snapshot", JSONObject.NULL)
        } else {
            val so = JSONObject()
            so.put("ea", eaInfoToJson(snap.ea))
            so.put("account", accountToJson(snap.account))
            so.put("positions", snap.positions.size)
            so.put("stats", statsToJson(snap.stats))
            ea.put("snapshot", so)
        }
        o.put("ea", ea)
        o.putN("active_bot_id", bs.activeBotId)
        o.put("run", runToJson(BotController.state.value.run))
        o.put("active_account", activeAccountToJson(rs.brokerCredentials))
        o.put("bot_count", bs.bots.size)
        o.put("vps", vpsToJson())

        val api = JSONObject()
        api.put("port", DEFAULT_PORT)
        api.put("lan_enabled", st.lanEnabled)
        api.put("requests_served", st.requestsServed)
        api.put("last_request_at", st.lastRequestAt)
        o.put("api", api)
        return json(o)
    }

    private fun handleState(query: Map<String, String>): ApiResponse {
        val ui = ControlStore.ui.value
        val full = query["full"]?.trim()?.let { it == "1" || it.equals("true", true) || it.equals("yes", true) } ?: false
        val o = JSONObject()
        o.put("ok", true)
        o.put("online", ui.online)
        o.put("last_state_at", ui.lastStateAt)
        o.put("now", ui.now)
        o.put("flags", flagsToJson(ControlStore.flags.value))
        o.put("guards", guardsToJson(ControlStore.guards.value))
        val alerts = JSONArray()
        for (a in ControlStore.priceAlerts.value) alerts.put(priceAlertToJson(a))
        o.put("price_alerts", alerts)
        val sig = ui.lastSignal
        o.put("last_signal", if (sig == null) JSONObject.NULL else signalToJson(sig))
        val snap = ui.snapshot
        o.put("snapshot", if (snap == null) JSONObject.NULL else snapshotToJson(snap, full))
        val events = JSONArray()
        for (e in ui.events.takeLast(30)) events.put(eventToJson(e))
        o.put("events", events)
        return json(o)
    }

    private fun handleChart(query: Map<String, String>): ApiResponse {
        val cur = ControlStore.chartRequest.value
        val eaSnap = ControlStore.ui.value.snapshot
        val symbol = query["symbol"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: cur.symbol.takeIf { it.isNotBlank() }
            ?: eaSnap?.ea?.symbol?.trim()?.takeIf { it.isNotEmpty() }
            ?: return badRequest("missing_field: symbol")
        val timeframe = query["timeframe"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
            ControlStore.normalizeChartTimeframe(it) ?: return badRequest("invalid_timeframe")
        } ?: cur.timeframe
        val count = query["count"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
            val n = it.toLongOrNull() ?: return badRequest("invalid_count")
            if (n < 1L || n > ControlStore.MAX_CHART_BARS.toLong()) return badRequest("invalid_count (1..${ControlStore.MAX_CHART_BARS})")
            n.toInt()
        } ?: cur.count

        val startedAt = System.currentTimeMillis()
        val cs = waitForChartState(symbol, timeframe, count, startedAt)
        val o = JSONObject()
        o.put("ok", true)
        o.put("symbol", cs.symbol)
        o.put("timeframe", cs.timeframe)
        val arr = JSONArray()
        for (b in cs.bars) arr.put(barToJson(b))
        o.put("bars", arr)
        return json(o)
    }

    private fun waitForChartState(
        symbol: String,
        timeframe: String,
        count: Int,
        startedAt: Long,
    ): ChartState {
        ControlStore.setChartRequest(symbol = symbol, timeframe = timeframe, count = count)
        val deadline = startedAt + 3000L
        while (true) {
            val now = System.currentTimeMillis()
            val cs = ControlStore.chart.value
            if (cs.updatedAt >= startedAt &&
                cs.symbol.equals(symbol, ignoreCase = true) &&
                cs.timeframe.equals(timeframe, ignoreCase = true)
            ) {
                return cs
            }
            val online = ControlStore.ui.value.online
            if (!online) throw ApiError(503, "ea_offline")
            if (now >= deadline) break
            try {
                Thread.sleep(100L)
            } catch (_: InterruptedException) {
                break
            }
        }
        if (!ControlStore.ui.value.online) throw ApiError(503, "ea_offline")
        throw ApiError(504, "chart_timeout")
    }

    // ---------------------------------------------------------------------
    // Kronos forecast + accuracy
    // ---------------------------------------------------------------------

    private fun handleKronos(
        method: String,
        rest: List<String>,
        query: Map<String, String>,
    ): ApiResponse {
        if (rest.size != 1) return notFound()
        return when (rest[0]) {
            "forecast" -> {
                if (method != "GET") return methodNotAllowed("GET")
                handleKronosForecast(query)
            }

            "accuracy" -> {
                if (method != "GET") return methodNotAllowed("GET")
                handleKronosAccuracy(query)
            }

            else -> notFound()
        }
    }

    private fun handleKronosForecast(query: Map<String, String>): ApiResponse {
        val context = ctx()
        val cur = ControlStore.chartRequest.value
        val eaSnap = ControlStore.ui.value.snapshot
        val symbol = query["symbol"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: cur.symbol.takeIf { it.isNotBlank() }
            ?: eaSnap?.ea?.symbol?.trim()?.takeIf { it.isNotEmpty() }
            ?: return badRequest("missing_field: symbol")
        val timeframe = query["timeframe"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
            ControlStore.normalizeChartTimeframe(it) ?: return badRequest("invalid_timeframe")
        } ?: cur.timeframe
        if (ControlStore.normalizeChartTimeframe(timeframe) == null) return badRequest("invalid_timeframe")
        val count = query["count"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
            val n = it.toLongOrNull() ?: return badRequest("invalid_count")
            if (n < 1L || n > ControlStore.MAX_CHART_BARS.toLong()) {
                return badRequest("invalid_count (1..${ControlStore.MAX_CHART_BARS})")
            }
            n.toInt()
        } ?: cur.count
        val predLen = query["pred_len"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
            val n = it.toLongOrNull() ?: return badRequest("invalid_pred_len")
            if (n < 1L || n > 120L) return badRequest("invalid_pred_len (1..120)")
            n.toInt()
        } ?: 24
        val sampleCount = query["sample_count"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
            val n = it.toLongOrNull() ?: return badRequest("invalid_sample_count")
            if (n < 1L || n > 8L) return badRequest("invalid_sample_count (1..8)")
            n.toInt()
        } ?: 3

        val startedAt = System.currentTimeMillis()
        val cs = waitForChartState(symbol, timeframe, count, startedAt)
        if (cs.bars.size < 32) {
            throw ApiError(400, "insufficient_bars (need at least 32, got ${cs.bars.size})")
        }
        if (!ControlStore.ui.value.online) throw ApiError(503, "ea_offline")

        val result = try {
            kotlinx.coroutines.runBlocking {
                KronosClient.fetchForecast(
                    context = context,
                    symbol = symbol,
                    timeframe = timeframe,
                    bars = cs.bars,
                    predLen = predLen,
                    sampleCount = sampleCount,
                )
            }
        } catch (e: Exception) {
            throw ApiError(502, "kronos_failed")
        }
        val res = result.getOrElse { throw ApiError(502, "kronos_failed") }
        try {
            KronosStore.recordExternalForecast(context, symbol, timeframe, cs.bars, res)
        } catch (_: Exception) {
            // Caching/accuracy persistence must not fail the forecast response.
        }

        val o = JSONObject()
        o.put("ok", true)
        o.put("symbol", symbol)
        o.put("timeframe", timeframe)
        o.put("pred_len", res.predLen)
        val fArr = JSONArray()
        for (b in res.forecast) {
            val bo = JSONObject()
            bo.put("t", b.t)
            bo.put("o", b.o)
            bo.put("h", b.h)
            bo.put("l", b.l)
            bo.put("c", b.c)
            bo.put("v", b.v)
            fArr.put(bo)
        }
        o.put("forecast", fArr)
        val bArr = JSONArray()
        for (p in res.band) {
            val po = JSONObject()
            po.put("t", p.t)
            po.put("lo", p.lo)
            po.put("hi", p.hi)
            bArr.put(po)
        }
        o.put("band", bArr)
        o.put("bias", res.bias.ifBlank { "neutral" })
        o.put("expected_change_pct", res.expectedChangePct)
        o.put("confidence", res.confidence)
        o.put("model", res.model)
        o.put("generated_at", res.generatedAt)
        return json(o)
    }

    private fun handleKronosAccuracy(query: Map<String, String>): ApiResponse {
        val context = ctx()
        val filterSymbol = query["symbol"]?.trim()?.takeIf { it.isNotEmpty() }
        val filterTf = query["timeframe"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
            ControlStore.normalizeChartTimeframe(it) ?: return badRequest("invalid_timeframe")
        }
        try {
            KronosStore.init(context)
        } catch (_: Exception) {
        }
        val stats = KronosStore.accuracyList().filter { st ->
            (filterSymbol == null || st.symbol.equals(filterSymbol, ignoreCase = true)) &&
                (filterTf == null || st.timeframe.equals(filterTf, ignoreCase = true))
        }
        val o = JSONObject()
        o.put("ok", true)
        val arr = JSONArray()
        for (st in stats) {
            val so = JSONObject()
            so.put("symbol", st.symbol)
            so.put("timeframe", st.timeframe)
            so.put("evaluated", st.evaluated)
            so.put("direction_hit_rate", st.directionHitRate)
            so.put("mae_pct", st.maePct)
            so.put("updated_at", st.updatedAt)
            arr.put(so)
        }
        o.put("stats", arr)
        return json(o)
    }

    // ---------------------------------------------------------------------
    // Accounts
    // ---------------------------------------------------------------------

    private fun handleAccounts(method: String, rest: List<String>, body: String): ApiResponse {
        val context = ctx()
        if (rest.isEmpty()) {
            return when (method) {
                "GET" -> {
                    safeRefreshStatus(context)
                    val rs = RuntimeManager.state.value
                    val o = JSONObject()
                    o.put("ok", true)
                    o.put("active", activeAccountToJson(rs.brokerCredentials))
                    o.put("accounts", accountsArray(rs))
                    json(o)
                }

                "POST" -> {
                    val b = jsonBody(body)
                    val login = b.strOrNull("login")?.trim().orEmpty()
                    val server = b.strOrNull("server")?.trim().orEmpty()
                    val password = b.strOrNull("password") ?: ""
                    val name = b.strOrNull("name")?.trim().orEmpty()
                    if (login.isEmpty()) return badRequest("missing_field: login")
                    if (server.isEmpty()) return badRequest("missing_field: server")
                    if (login.length > 64 || server.length > 128 || name.length > 80 || password.length > 256) {
                        return badRequest("invalid_field: value too long")
                    }
                    RuntimeManager.saveBrokerProfile(context, name, login, password, server)
                    safeRefreshStatus(context)
                    val rs = RuntimeManager.state.value
                    val o = JSONObject()
                    o.put("ok", true)
                    o.put("active", activeAccountToJson(rs.brokerCredentials))
                    o.put("accounts", accountsArray(rs))
                    json(o)
                }

                else -> methodNotAllowed("GET, POST")
            }
        }
        if (rest.size == 1 && rest[0] == "switch") {
            if (method != "POST") return methodNotAllowed("POST")
            val b = jsonBody(body)
            safeRefreshStatus(context)
            val rs = RuntimeManager.state.value
            val id = b.strOrNull("id")?.trim().orEmpty()
            val login = b.strOrNull("login")?.trim().orEmpty()
            val server = b.strOrNull("server")?.trim().orEmpty()
            val profile = when {
                id.isNotEmpty() -> rs.brokerProfiles.firstOrNull {
                    it.id == id || it.id.equals(id, ignoreCase = true)
                }

                login.isNotEmpty() && server.isNotEmpty() -> rs.brokerProfiles.firstOrNull {
                    it.login.trim().equals(login, ignoreCase = true) &&
                        it.server.trim().equals(server, ignoreCase = true)
                }

                else -> return badRequest("missing_field: id or login and server")
            } ?: return notFound("account_not_found")
            RuntimeManager.activateBrokerProfile(context, profile)
            val o = JSONObject()
            o.put("ok", true)
            val active = JSONObject()
            active.put("login", profile.login)
            active.put("server", profile.server)
            o.put("active", active)
            o.put("message", "Switching account…")
            return json(o)
        }
        if (rest.size == 1 && method == "DELETE") {
            val id = rest[0]
            safeRefreshStatus(context)
            val rs = RuntimeManager.state.value
            val profile = rs.brokerProfiles.firstOrNull {
                it.id == id || it.id.equals(id, ignoreCase = true)
            } ?: return notFound("account_not_found")
            RuntimeManager.deleteBrokerProfile(context, profile.id)
            val o = JSONObject()
            o.put("ok", true)
            o.put("deleted", profile.id)
            o.put("accounts", accountsArray(RuntimeManager.state.value))
            return json(o)
        }
        if (rest.isNotEmpty()) return methodNotAllowed("DELETE")
        return notFound()
    }

    // ---------------------------------------------------------------------
    // Bots
    // ---------------------------------------------------------------------

    private fun savedBots(context: Context): List<BotInstance> {
        return try {
            BotStore.savedBots(context)
        } catch (_: Exception) {
            BotStore.state.value.bots
        }
    }

    private fun resolveBot(context: Context, id: String): BotInstance? {
        savedBots(context).firstOrNull { it.id == id }?.let { return it }
        if (BotCatalog.template(id) != null) {
            return try {
                BotStore.instanceOf(context, id)
            } catch (_: Exception) {
                null
            }
        }
        return null
    }

    private fun expertExists(context: Context, name: String): Boolean {
        return try {
            val libFile = File(JobManager.getLibraryDir(context), "$name.mq5")
            if (libFile.isFile) return true
            JobManager.refreshAll(context)
            JobManager.state.value.experts.any { it.name.equals(name, ignoreCase = true) }
        } catch (_: Exception) {
            false
        }
    }

    private fun handleBots(method: String, rest: List<String>, body: String): ApiResponse {
        val context = ctx()
        if (rest.isEmpty()) {
            return when (method) {
                "GET" -> {
                    val o = JSONObject()
                    o.put("ok", true)
                    val templates = JSONArray()
                    for (t in BotCatalog.templates) templates.put(botTemplateToJson(t))
                    o.put("templates", templates)
                    val saved = JSONArray()
                    for (b in savedBots(context)) saved.put(botToJson(b))
                    o.put("saved", saved)
                    o.putN("active_bot_id", BotStore.state.value.activeBotId)
                    o.put("run", runToJson(BotController.state.value.run))
                    json(o)
                }

                "POST" -> createBot(context, jsonBody(body))
                else -> methodNotAllowed("GET, POST")
            }
        }
        if (rest.size == 1) {
            val id = rest[0]
            if (id == "stop" && method == "POST") {
                // Stop the active run (allowed without a body).
                if (body.isNotBlank()) jsonBody(body)
                return stopBot(context)
            }
            return when (method) {
                "GET" -> {
                    val bot = resolveBot(context, id) ?: return notFound("bot_not_found")
                    val o = JSONObject()
                    o.put("ok", true)
                    o.put("bot", botToJson(bot))
                    json(o)
                }

                "PUT", "PATCH" -> updateBot(context, id, jsonBody(body))

                "DELETE" -> {
                    BotStore.delete(context, id)
                    val o = JSONObject()
                    o.put("ok", true)
                    o.put("deleted", id)
                    json(o)
                }

                else -> methodNotAllowed("GET, PUT, PATCH, DELETE")
            }
        }
        if (rest.size == 2) {
            val id = rest[0]
            val action = rest[1]
            if (action != "start" && action != "stop") return notFound()
            if (method != "POST") return methodNotAllowed("POST")
            return when (action) {
                "start" -> startBot(context, id, jsonBody(body))
                "stop" -> {
                    if (body.isNotBlank()) jsonBody(body)
                    stopBot(context)
                }

                else -> notFound()
            }
        }
        return notFound()
    }

    private fun createBot(context: Context, b: JSONObject): ApiResponse {
        val templateId = b.strOrNull("templateId", "template_id")?.trim()?.takeIf { it.isNotEmpty() } ?: "custom"
        val template: BotTemplate? = if (templateId == "custom") {
            null
        } else {
            BotCatalog.template(templateId) ?: fail("unknown_template: $templateId")
        }
        val expertName = b.strOrNull("expertName", "expert_name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: template?.expertName?.takeIf { it.isNotBlank() }
            ?: templateId
        if (!NAME_REGEX.matches(expertName)) fail("invalid_expert_name")
        val idProvided = b.strOrNull("id")?.trim()?.takeIf { it.isNotEmpty() }
        val id = idProvided ?: if (template != null) templateId else "custom_$expertName"
        if (!ID_REGEX.matches(id)) fail("invalid_id")
        val isTemplateExpert = template != null && expertName == template.expertName
        if (!isTemplateExpert && !expertExists(context, expertName)) {
            fail("expert_not_found: $expertName")
        }
        val name = b.strOrNull("name")?.trim()?.takeIf { it.isNotEmpty() } ?: template?.name ?: expertName
        if (name.length > 80) fail("name_too_long")
        val symbol = b.strOrNull("symbol")?.trim()?.takeIf { it.isNotEmpty() }
            ?: template?.defaultSymbol?.takeIf { it.isNotBlank() }
            ?: "EURUSD"
        if (!SYMBOL_REGEX.matches(symbol)) fail("invalid_symbol")
        val period = b.strOrNull("period")?.trim()?.takeIf { it.isNotEmpty() }
            ?: template?.defaultPeriod?.takeIf { it.isNotBlank() }
            ?: "M15"
        if (!PERIOD_REGEX.matches(period)) fail("invalid_period")
        val params = LinkedHashMap<String, String>()
        template?.defaultParams?.let { params.putAll(it) }
        paramsField(b)?.let { params.putAll(it) }
        val accountId = b.strOrNull("accountId", "account_id")?.trim().orEmpty()
        if (accountId.length > 64) fail("invalid_account_id")
        val bot = BotInstance(
            id = id,
            templateId = templateId,
            name = name,
            expertName = expertName,
            symbol = symbol,
            period = period,
            params = params,
            accountId = accountId,
            updatedAt = System.currentTimeMillis(),
        )
        val saved = BotStore.save(context, bot)
        val o = JSONObject()
        o.put("ok", true)
        o.put("bot", botToJson(saved))
        return json(o)
    }

    private fun updateBot(context: Context, id: String, b: JSONObject): ApiResponse {
        val existing = resolveBot(context, id) ?: return notFound("bot_not_found")
        val template: BotTemplate? = if (existing.templateId == "custom" || existing.templateId.isBlank()) {
            null
        } else {
            BotCatalog.template(existing.templateId)
        }
        var expertName = existing.expertName
        val newExpert = b.strOrNull("expertName", "expert_name")?.trim()?.takeIf { it.isNotEmpty() }
        if (newExpert != null) {
            if (!NAME_REGEX.matches(newExpert)) fail("invalid_expert_name")
            if (newExpert != existing.expertName) {
                val okTemplateExpert = template != null && newExpert == template.expertName
                if (!okTemplateExpert && !expertExists(context, newExpert)) {
                    fail("expert_not_found: $newExpert")
                }
            }
            expertName = newExpert
        }
        val name = b.strOrNull("name")?.trim()?.takeIf { it.isNotEmpty() } ?: existing.name
        if (name.length > 80) fail("name_too_long")
        val symbol = b.strOrNull("symbol")?.trim()?.takeIf { it.isNotEmpty() } ?: existing.symbol
        if (!SYMBOL_REGEX.matches(symbol)) fail("invalid_symbol")
        val period = b.strOrNull("period")?.trim()?.takeIf { it.isNotEmpty() } ?: existing.period
        if (!PERIOD_REGEX.matches(period)) fail("invalid_period")
        val params = LinkedHashMap<String, String>()
        template?.defaultParams?.let { params.putAll(it) }
        params.putAll(existing.params)
        paramsField(b)?.let { params.putAll(it) }
        val accountId = b.strOrNull("accountId", "account_id")?.trim() ?: existing.accountId
        if (accountId.length > 64) fail("invalid_account_id")
        val bot = existing.copy(
            name = name,
            expertName = expertName,
            symbol = symbol,
            period = period,
            params = params,
            accountId = accountId,
            updatedAt = System.currentTimeMillis(),
        )
        val saved = BotStore.save(context, bot)
        val o = JSONObject()
        o.put("ok", true)
        o.put("bot", botToJson(saved))
        return json(o)
    }

    private fun startBot(context: Context, id: String, b: JSONObject): ApiResponse {
        val base = resolveBot(context, id) ?: return notFound("bot_not_found")
        val template: BotTemplate? = if (base.templateId == "custom" || base.templateId.isBlank()) {
            null
        } else {
            BotCatalog.template(base.templateId)
        }
        val symbol = b.strOrNull("symbol")?.trim()?.takeIf { it.isNotEmpty() } ?: base.symbol
        if (!SYMBOL_REGEX.matches(symbol)) fail("invalid_symbol")
        val period = b.strOrNull("period")?.trim()?.takeIf { it.isNotEmpty() } ?: base.period
        if (!PERIOD_REGEX.matches(period)) fail("invalid_period")
        val params = LinkedHashMap<String, String>()
        template?.defaultParams?.let { params.putAll(it) }
        params.putAll(base.params)
        paramsField(b)?.let { params.putAll(it) }
        val accountId = b.strOrNull("accountId", "account_id")?.trim() ?: base.accountId
        if (accountId.length > 64) fail("invalid_account_id")
        val bot = base.copy(
            symbol = symbol,
            period = period,
            params = params,
            accountId = accountId,
            updatedAt = System.currentTimeMillis(),
        )
        val saved = BotStore.save(context, bot)
        val result = BotController.start(context, saved)
        val run = result.getOrNull()
            ?: return ApiResponse(409, errorJson(result.exceptionOrNull()?.message?.trim()?.takeIf { it.isNotEmpty() } ?: "start_failed"))
        val o = JSONObject()
        o.put("ok", true)
        o.put("run", runToJson(run))
        o.put("bot", botToJson(saved))
        return json(o)
    }

    private fun stopBot(context: Context): ApiResponse {
        val result = BotController.stop(context)
        val run = result.getOrNull()
            ?: return ApiResponse(409, errorJson(result.exceptionOrNull()?.message?.trim()?.takeIf { it.isNotEmpty() } ?: "stop_failed"))
        val o = JSONObject()
        o.put("ok", true)
        o.put("run", runToJson(run))
        return json(o)
    }

    // ---------------------------------------------------------------------
    // Experts
    // ---------------------------------------------------------------------

    private fun handleExperts(method: String, rest: List<String>, body: String): ApiResponse {
        val context = ctx()
        if (rest.isEmpty()) {
            return when (method) {
                "GET" -> {
                    JobManager.refreshAll(context)
                    val arr = JSONArray()
                    for (e in JobManager.state.value.experts) arr.put(expertToJson(e))
                    val o = JSONObject()
                    o.put("ok", true)
                    o.put("experts", arr)
                    json(o)
                }

                "POST" -> {
                    val b = jsonBody(body)
                    val name = b.strOrNull("name")?.trim().orEmpty()
                    if (name.isEmpty()) return badRequest("missing_field: name")
                    uploadExpert(context, name, b)
                }

                else -> methodNotAllowed("GET, POST")
            }
        }
        val name = rest[0]
        if (rest.size == 1) {
            return when (method) {
                "GET" -> {
                    if (!NAME_REGEX.matches(name)) return badRequest("invalid_name")
                    val source = try {
                        JobManager.readExpertSource(context, name)
                    } catch (_: Exception) {
                        ""
                    }
                    if (source.isEmpty()) return notFound("expert_not_found")
                    val o = JSONObject()
                    o.put("ok", true)
                    o.put("name", name)
                    o.put("source", source)
                    json(o)
                }

                "PUT" -> uploadExpert(context, name, jsonBody(body))

                else -> methodNotAllowed("GET, PUT")
            }
        }
        if (rest.size == 2) {
            when (rest[1]) {
                "compile" -> {
                    if (method != "POST") return methodNotAllowed("POST")
                    if (body.isNotBlank()) jsonBody(body)
                    if (!NAME_REGEX.matches(name)) return badRequest("invalid_name")
                    val result = JobManager.submitCompileJob(context, name)
                    val job = result.getOrNull()
                    if (job == null) {
                        val msg = result.exceptionOrNull()?.message?.trim()?.takeIf { it.isNotEmpty() } ?: "compile_failed"
                        return if (msg.contains("not found", ignoreCase = true)) {
                            ApiResponse(404, errorJson(msg))
                        } else {
                            ApiResponse(400, errorJson(msg))
                        }
                    }
                    val o = JSONObject()
                    o.put("ok", true)
                    o.put("job", jobToJson(job))
                    return json(o)
                }

                "backtest" -> {
                    if (method != "POST") return methodNotAllowed("POST")
                    val b = jsonBody(body)
                    return backtestExpert(context, name, b)
                }

                else -> return notFound()
            }
        }
        return notFound()
    }

    private fun uploadExpert(context: Context, name: String, b: JSONObject): ApiResponse {
        if (!NAME_REGEX.matches(name)) return badRequest("invalid_name")
        if (name.equals(BotCatalog.BUILTIN_EXPERT, ignoreCase = true)) {
            return badRequest("protected_expert")
        }
        val source = b.strOrNull("source") ?: return badRequest("missing_field: source")
        if (source.isBlank()) return badRequest("empty_source")
        if (source.length > 512 * 1024) return badRequest("source_too_large")
        val result = JobManager.upsertExpertSource(context, name, source)
        val entry = result.getOrNull()
            ?: return badRequest(result.exceptionOrNull()?.message?.trim()?.takeIf { it.isNotEmpty() } ?: "upload_failed")
        val eo = JSONObject()
        eo.put("name", entry.name)
        eo.put("file_name", entry.file.name)
        eo.put("is_built_in", entry.isBuiltIn)
        val o = JSONObject()
        o.put("ok", true)
        o.put("expert", eo)
        return json(o)
    }

    private fun backtestExpert(context: Context, name: String, b: JSONObject): ApiResponse {
        if (!NAME_REGEX.matches(name)) return badRequest("invalid_expert_name")
        val symbol = b.strOrNull("symbol")?.trim()?.takeIf { it.isNotEmpty() } ?: "EURUSD"
        if (!SYMBOL_REGEX.matches(symbol)) return badRequest("invalid_symbol")
        val period = b.strOrNull("period")?.trim()?.takeIf { it.isNotEmpty() } ?: "H1"
        if (!PERIOD_REGEX.matches(period)) return badRequest("invalid_period")
        val model = if (!b.has("model") || b.isNull("model")) 0 else {
            b.intField("model") ?: return badRequest("invalid_model: integer 0..4 required")
        }
        if (model !in 0..4) return badRequest("invalid_model: expected 0..4")
        val fromDate = b.strOrNull("from", "from_date", "fromDate")?.trim()?.takeIf { it.isNotEmpty() } ?: "2025.01.01"
        if (!DATE_REGEX.matches(fromDate)) return badRequest("invalid_from")
        val toDate = b.strOrNull("to", "to_date", "toDate")?.trim()?.takeIf { it.isNotEmpty() } ?: "2025.06.01"
        if (!DATE_REGEX.matches(toDate)) return badRequest("invalid_to")
        val deposit = b.strOrNull("deposit")?.trim()?.takeIf { it.isNotEmpty() } ?: "10000"
        val depositNum = deposit.toDoubleOrNull()
        if (depositNum == null || !depositNum.isFinite() || depositNum <= 0.0) return badRequest("invalid_deposit")
        val currency = b.strOrNull("currency")?.trim()?.takeIf { it.isNotEmpty() } ?: "USD"
        if (!CURRENCY_REGEX.matches(currency)) return badRequest("invalid_currency")
        val leverage = b.strOrNull("leverage")?.trim()?.takeIf { it.isNotEmpty() } ?: "100"
        val leverageNum = leverage.toDoubleOrNull()
        if (leverageNum == null || !leverageNum.isFinite() || leverageNum <= 0.0) return badRequest("invalid_leverage")
        val visual = b.boolField("visual") ?: false
        val inputs: Map<String, String> = try {
            paramsField(b, "inputs") ?: emptyMap()
        } catch (e: ApiError) {
            return badRequest(e.error)
        }
        val result = JobManager.submitBacktestJob(
            context,
            name,
            symbol,
            period,
            model,
            fromDate,
            toDate,
            deposit,
            currency,
            leverage,
            visual = visual,
            inputs = inputs,
        )
        val job = result.getOrNull()
            ?: return badRequest(result.exceptionOrNull()?.message?.trim()?.takeIf { it.isNotEmpty() } ?: "backtest_failed")
        val o = JSONObject()
        o.put("ok", true)
        o.put("job", jobToJson(job))
        return json(o)
    }

    // ---------------------------------------------------------------------
    // Jobs
    // ---------------------------------------------------------------------

    private fun handleJobs(method: String, rest: List<String>): ApiResponse {
        val context = ctx()
        if (method != "GET") return methodNotAllowed("GET")
        if (rest.isEmpty()) {
            JobManager.refreshAll(context)
            val jobs = JobManager.state.value.jobs.sortedByDescending { it.updatedAt }.take(30)
            val arr = JSONArray()
            for (j in jobs) arr.put(jobSummaryToJson(j))
            val o = JSONObject()
            o.put("ok", true)
            o.put("jobs", arr)
            return json(o)
        }
        if (rest.size != 1) return notFound()
        val id = rest[0]
        JobManager.refreshAll(context)
        var job = JobManager.state.value.jobs.firstOrNull { it.id == id }
        if (job == null) {
            JobManager.refreshAll(context)
            job = JobManager.state.value.jobs.firstOrNull { it.id == id }
        }
        if (job == null) return notFound("job_not_found")
        val o = JSONObject()
        o.put("ok", true)
        o.put("job", jobToJson(job))
        return json(o)
    }

    // ---------------------------------------------------------------------
    // Control
    // ---------------------------------------------------------------------

    private fun handleControl(method: String, rest: List<String>, body: String): ApiResponse {
        if (rest.size != 1) return notFound()
        if (rest[0] != "pause" && rest[0] != "kill-switch" && rest[0] != "close-all") return notFound()
        if (method != "POST") return methodNotAllowed("POST")
        return when (rest[0]) {
            "pause" -> {
                val b = jsonBody(body)
                val paused = if (b.has("paused")) b.boolField("paused") else b.boolField("pause_entries")
                if (paused == null) return badRequest("invalid_field: paused (boolean required)")
                ControlStore.setPauseEntries(paused)
                val o = JSONObject()
                o.put("ok", true)
                o.put("flags", flagsToJson(ControlStore.flags.value))
                json(o)
            }

            "kill-switch" -> {
                val b = jsonBody(body)
                val enabled = if (b.has("enabled")) b.boolField("enabled") else b.boolField("kill_switch")
                if (enabled == null) return badRequest("invalid_field: enabled (boolean required)")
                ControlStore.setKillSwitch(enabled)
                val o = JSONObject()
                o.put("ok", true)
                o.put("flags", flagsToJson(ControlStore.flags.value))
                json(o)
            }

            "close-all" -> {
                if (body.isNotBlank()) jsonBody(body)
                ControlStore.incrementCloseAll()
                val o = JSONObject()
                o.put("ok", true)
                o.put("flags", flagsToJson(ControlStore.flags.value))
                json(o)
            }

            else -> notFound()
        }
    }

    // ---------------------------------------------------------------------
    // Events / notifications
    // ---------------------------------------------------------------------

    private fun handleNotifications(
        method: String,
        rest: List<String>,
        query: Map<String, String>,
        body: String,
    ): ApiResponse {
        val context = ctx()
        if (rest.isNotEmpty()) {
            if (rest.size != 1) return notFound()
            return when (rest[0]) {
                "test" -> {
                    if (method != "POST") return methodNotAllowed("POST")
                    if (body.isNotBlank()) jsonBody(body)
                    NotificationCenter.sendTest(context)
                    json(okOnly())
                }

                "prefs" -> {
                    if (method == "GET") {
                        val o = JSONObject()
                        o.put("ok", true)
                        o.put("prefs", notifPrefsToJson(NotificationCenter.prefs.value))
                        return json(o)
                    }
                    if (method != "POST") return methodNotAllowed("GET, POST")
                    val b = jsonBody(body)
                    val categories = listOf(
                        "trades" to NotifCategory.TRADE,
                        "risk" to NotifCategory.RISK,
                        "bot" to NotifCategory.BOT,
                        "system" to NotifCategory.SYSTEM,
                    )
                    val updates = ArrayList<Pair<NotifCategory, Boolean>>()
                    for ((key, cat) in categories) {
                        if (!b.has(key) || b.isNull(key)) continue
                        val v = b.boolField(key) ?: return badRequest("invalid_field: $key (boolean required)")
                        updates.add(cat to v)
                    }
                    for ((cat, v) in updates) {
                        NotificationCenter.setCategoryEnabled(context, cat, v)
                    }
                    val o = JSONObject()
                    o.put("ok", true)
                    o.put("prefs", notifPrefsToJson(NotificationCenter.prefs.value))
                    json(o)
                }

                else -> notFound()
            }
        }
        if (method != "GET") return methodNotAllowed("GET")
        val since = queryLong(query, "since", 0L) ?: return badRequest("invalid_since")
        val limitRaw = queryLong(query, "limit", 50L) ?: return badRequest("invalid_limit")
        if (limitRaw < 1) return badRequest("invalid_limit")
        val limit = limitRaw.coerceAtMost(200L).toInt()
        val all = NotificationCenter.log.value
        val entries = all.asSequence()
            .filter { it.id > since }
            .sortedBy { it.id }
            .toList()
            .takeLast(limit)
        val arr = JSONArray()
        for (e in entries) arr.put(notifEntryToJson(e))
        val o = JSONObject()
        o.put("ok", true)
        o.put("entries", arr)
        o.put("prefs", notifPrefsToJson(NotificationCenter.prefs.value))
        return json(o)
    }

    private fun queryLong(query: Map<String, String>, key: String, default: Long): Long? {
        val raw = query[key]?.trim()?.takeIf { it.isNotEmpty() } ?: return default
        return raw.toLongOrNull()
    }
}
