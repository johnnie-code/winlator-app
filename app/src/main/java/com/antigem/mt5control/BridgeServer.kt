package com.antigem.mt5control

import android.util.Log
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Minimal loopback HTTP/1.1 bridge on 127.0.0.1:8765, implemented with plain
 * ServerSocket + threads. Endpoints follow PROTOCOL.md exactly:
 *   GET  /api/health   -> 200 {"ok":true,"service":"mt5control"}
 *   POST /api/state    -> 200 {"ok":true}  (body limit 256 KB -> 413)
 *   GET  /api/commands -> 200 {schema, server_ts, pause_entries, kill_switch, close_all_seq}
 */
class BridgeServer(private val port: Int = DEFAULT_PORT) {

    companion object {
        const val DEFAULT_PORT = 8765
        private const val TAG = "BridgeServer"
        private const val MAX_BODY_BYTES = 256 * 1024
        private const val MAX_HEADER_LINE = 8192
    }

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null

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
            respond(output, 200, "OK", "{\"ok\":true}")
        } else {
            respond(output, 400, "Bad Request", errorJson("invalid_json"))
        }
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
