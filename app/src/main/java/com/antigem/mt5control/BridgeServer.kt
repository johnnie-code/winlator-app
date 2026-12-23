package com.antigem.mt5control

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Minimal loopback HTTP/1.1 bridge on 127.0.0.1:8765, implemented with plain
 * ServerSocket + threads. Endpoints follow PROTOCOL.md exactly:
 *   GET  /api/health    -> 200 {"ok":true,"service":"mt5control"}
 *   POST /api/state     -> 200 {"ok":true}  (body limit 256 KB -> 413)
 *   GET  /api/commands  -> 200 {schema, server_ts, pause_entries, kill_switch, close_all_seq}
 *   GET  /api/history   -> 200 [{t,o,h,l,c,v},...]  (broker OHLCV bars cached from EA state)
 */
class BridgeServer(private val port: Int = DEFAULT_PORT) {

    companion object {
        const val DEFAULT_PORT = 8765
        private const val TAG = "BridgeServer"
        private const val MAX_BODY_BYTES = 256 * 1024
        private const val MAX_HEADER_LINE = 8192
        private const val MAX_HISTORY_SYMBOLS = 16
    }

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null

    /** In-memory cache of OHLCV bars pushed by the EA via POST /api/state.
     *  Keyed by "SYMBOL|TIMEFRAME" (uppercase). Best-effort: never blocks state ingestion. */
    private val historyCache = ConcurrentHashMap<String, HistoryEntry>()

    private data class HistoryEntry(
        val symbol: String,
        val timeframe: String,
        val bars: List<OhlcBar>,
    )

    val isRunning: Boolean get() = running.get()

    fun start(): Boolean {
        if (running.get()) return true
        return try {
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 50)
            serverSocket = ss
            running.set(true)
            acceptThread = Thread({ acceptLoop(ss) }, "mt5-bridge-accept").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "Listening on 127.0.0.1:$port")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Unable to bind 127.0.0.1:$port: ${e.message}")
            try {
                serverSocket?.close()
            } catch (_: Exception) {
            }
            serverSocket = null
            false
        }
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (running.get()) {
            val socket = try {
                ss.accept()
            } catch (e: Exception) {
                if (running.get()) Log.w(TAG, "accept failed: ${e.message}")
                break
            }
            Thread({ handleConnection(socket) }, "mt5-bridge-conn").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun handleConnection(socket: Socket) {
        try {
            socket.use { s ->
                s.soTimeout = 15_000
                val input = BufferedInputStream(s.getInputStream())
                val output = s.getOutputStream()

                val requestLine = readLine(input)
                if (requestLine.isNullOrEmpty()) return
                val parts = requestLine.trim().split(Regex("\\s+"))
                if (parts.size < 2) {
                    respond(output, 400, "Bad Request", errorJson("bad_request"))
                    return
                }
                val method = parts[0].uppercase(Locale.US)
                val path = parts[1].substringBefore('?')

                var contentLength = -1L
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val name = line.substring(0, idx).trim().lowercase(Locale.US)
                        val value = line.substring(idx + 1).trim()
                        if (name == "content-length") {
                            contentLength = value.toLongOrNull() ?: -1L
                        }
                    }
                }

                when (path) {
                    "/api/health" ->
                        if (method == "GET") {
                            respond(output, 200, "OK", healthJson())
                        } else {
                            methodNotAllowed(output, "GET")
                        }

                    "/api/state" ->
                        if (method == "POST") {
                            handleState(input, output, contentLength)
                        } else {
                            methodNotAllowed(output, "POST")
                        }

                    "/api/commands" ->
                        if (method == "GET") {
                            respond(output, 200, "OK", ControlStore.commandsJson())
                        } else {
                            methodNotAllowed(output, "GET")
                        }

                    "/heartbeat", "/api/heartbeat" ->
                        if (method == "GET" || method == "POST") {
                            ControlStore.recordHeartbeat()
                            respond(output, 200, "OK", "{\"ok\":true}")
                        } else {
                            methodNotAllowed(output, "GET, POST")
                        }

                    "/api/history", "/mt5/api/history" ->
                        if (method == "GET") {
                            handleHistory(output, parts[1])
                        } else {
                            methodNotAllowed(output, "GET")
                        }

                    else -> respond(output, 404, "Not Found", errorJson("not_found"))
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "connection error: ${e.message}")
        }
    }

    private fun handleState(input: InputStream, output: OutputStream, contentLength: Long) {
        if (contentLength > MAX_BODY_BYTES) {
            respond(output, 413, "Payload Too Large", errorJson("payload_too_large"))
            return
        }
        val len = if (contentLength > 0) contentLength.toInt() else 0
        val buf = ByteArray(len)
        var readTotal = 0
        while (readTotal < len) {
            val r = input.read(buf, readTotal, len - readTotal)
            if (r < 0) break
            readTotal += r
        }
        if (len == 0 || readTotal == 0) {
            respond(output, 400, "Bad Request", errorJson("empty_body"))
            return
        }
        val body = String(buf, 0, readTotal, Charsets.UTF_8)
        if (ControlStore.handleStateBody(body)) {
            // best-effort: cache OHLCV bars pushed by the EA so GET /api/history can serve them
            cacheHistoryFromState(body)
            respond(output, 200, "OK", "{\"ok\":true}")
        } else {
            respond(output, 400, "Bad Request", errorJson("invalid_json"))
        }
    }

    /** GET /api/history -> JSON array of OHLCV bars [{t,o,h,l,c,v},...].
     *  Query params: symbol, timeframe (required for a cache hit), count (optional trim). */
    private fun handleHistory(output: OutputStream, requestTarget: String) {
        val query = requestTarget.substringAfter('?', "")
        val params = parseQuery(query)
        val sym = params["symbol"]?.trim()?.uppercase(Locale.US) ?: ""
        val tf = params["timeframe"]?.trim()?.uppercase(Locale.US) ?: ""
        val count = params["count"]?.toIntOrNull() ?: 0

        val bars = if (sym.isNotEmpty() && tf.isNotEmpty()) {
            historyCache["$sym|$tf"]?.bars ?: emptyList()
        } else {
            // no filters: return the most recently cached symbol/timeframe
            historyCache.values.lastOrNull()?.bars ?: emptyList()
        }

        val trimmed = if (count > 0 && bars.size > count) bars.takeLast(count) else bars
        respond(output, 200, "OK", barsToJson(trimmed))
    }

    /** Parse the latest EA state body and cache its broker bars under the chart symbol|timeframe.
     *  Supports both the dedicated "ohlcv_history" metadata + "ohlcv_bars" array format and
     *  the legacy chart metadata + "bars" / "ohlcv_history" array format.
     *  Never throws: a bad body just leaves the cache unchanged. */
    private fun cacheHistoryFromState(body: String) {
        try {
            val root = JSONObject(body)
            val chart = root.optJSONObject("chart")
            val dedicatedMeta = root.optJSONObject("ohlcv_history")
            val dedicatedBars = root.optJSONArray("ohlcv_bars")
            val useDedicated = dedicatedMeta != null && dedicatedBars != null && dedicatedBars.length() > 0
            val meta = if (useDedicated) dedicatedMeta else chart ?: return
            val sym = meta.optString("symbol", "").trim().uppercase(Locale.US)
            val tf = meta.optString("timeframe", "").trim().uppercase(Locale.US)
            if (sym.isEmpty() || tf.isEmpty()) return

            val bArr = when {
                useDedicated -> dedicatedBars
                else -> root.optJSONArray("ohlcv_history") ?: root.optJSONArray("bars")
            } ?: return

            val bars = mutableListOf<OhlcBar>()
            for (i in 0 until bArr.length()) {
                val o = bArr.optJSONObject(i) ?: continue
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
            if (bars.isNotEmpty()) {
                // cap the number of cached symbol/timeframe entries
                if (historyCache.size >= MAX_HISTORY_SYMBOLS && !historyCache.containsKey("$sym|$tf")) {
                    historyCache.remove(historyCache.keys.first())
                }
                historyCache["$sym|$tf"] = HistoryEntry(sym, tf, bars)
            }
        } catch (_: Exception) {
            // best-effort cache; state ingestion already succeeded
        }
    }

    private fun barsToJson(bars: List<OhlcBar>): String {
        val sb = StringBuilder("[")
        for (i in bars.indices) {
            if (i > 0) sb.append(',')
            sb.append("{")
            sb.append("\"t\":").append(bars[i].t)
            sb.append(",\"o\":").append(bars[i].o)
            sb.append(",\"h\":").append(bars[i].h)
            sb.append(",\"l\":").append(bars[i].l)
            sb.append(",\"c\":").append(bars[i].c)
            sb.append(",\"v\":").append(bars[i].v)
            sb.append("}")
        }
        sb.append("]")
        return sb.toString()
    }

    private fun parseQuery(query: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        if (query.isEmpty()) return result
        for (pair in query.split('&')) {
            val kv = pair.split('=', limit = 2)
            if (kv.size == 2) {
                result[kv[0]] = kv[1]
            } else if (kv.size == 1) {
                result[kv[0]] = ""
            }
        }
        return result
    }

    private fun methodNotAllowed(output: OutputStream, allow: String) {
        respond(
            output,
            405,
            "Method Not Allowed",
            errorJson("method_not_allowed"),
            extraHeaders = mapOf("Allow" to allow),
        )
    }

    private fun respond(
        output: OutputStream,
        code: Int,
        reason: String,
        body: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = StringBuilder()
        head.append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
        head.append("Content-Type: application/json; charset=utf-8\r\n")
        head.append("Content-Length: ").append(bytes.size).append("\r\n")
        head.append("Connection: close\r\n")
        for ((k, v) in extraHeaders) {
            head.append(k).append(": ").append(v).append("\r\n")
        }
        head.append("\r\n")
        output.write(head.toString().toByteArray(Charsets.US_ASCII))
        if (bytes.isNotEmpty()) output.write(bytes)
        output.flush()
    }

    private fun healthJson(): String = "{\"ok\":true,\"service\":\"mt5control\"}"

    private fun errorJson(code: String): String = "{\"ok\":false,\"error\":\"$code\"}"

    /** Reads a CRLF/LF terminated header or request line byte-by-byte (bounded). */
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
}
