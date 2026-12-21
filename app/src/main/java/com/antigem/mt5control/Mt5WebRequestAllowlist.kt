package com.antigem.mt5control

import android.util.Log
import java.io.File

/**
 * Provisions MetaTrader 5's "Allow WebRequest for listed URL" allowlist directly
 * inside each terminal's `config/common.ini`, so the bridge URL works without the
 * user opening Tools > Options > Expert Advisors.
 *
 * MT5 stores the allowlist in the `[Experts]` section:
 * ```
 * [Experts]
 * WebRequest=1
 * WebRequestUrl=13E3...   ; obfuscated blob, multiple URLs joined by ';'
 * ```
 *
 * The blob is a 16-byte-key additive stream cipher over UTF-16LE text with the
 * 16-bit words of the whole buffer swapped, prefixed by `u16 version = 1` and a
 * `u16` checksum of the joined URL string. Verified against real terminals:
 * encode(["http://127.0.0.1:8765"]) ==
 * "13E3FF469AB5161236C6F1B5ED663A4A63333A860F2AF0EC12A2CD919D16152509D9206CA9C4514D4ADA2BEF2AA3"
 *
 * The file itself is UTF-16LE with a BOM and CRLF line endings. MT5 reads it only
 * at terminal startup, so a patch only takes effect after MT5 is restarted.
 */
object Mt5WebRequestAllowlist {

    const val BRIDGE_URL = "http://127.0.0.1:8765"

    /**
     * Relay origin (scheme://host, no path, no trailing slash — MT5 matches the
     * origin only). Public entry point for the phone's MT5 bridge.
     */
    const val RELAY_ORIGIN = "https://crimsondesk-relay.onrender.com"

    /** Every origin the EA may call: loopback bridge first, then the relay. */
    val DEFAULT_URLS: List<String> = listOf(BRIDGE_URL, RELAY_ORIGIN)

    private const val TAG = "Mt5WebReqAllow"
    private const val EXPERTS_SECTION = "Experts"
    private const val KEY_WEB_REQUEST = "WebRequest"
    private const val KEY_WEB_REQUEST_URL = "WebRequestUrl"
    private const val MAX_SCAN_DEPTH = 10
    private const val MAX_VISITED_DIRS = 20000

    // Windows system trees never hold MT5 terminal data and would make the
    // container scan needlessly slow on a real Wine prefix.
    private val SKIP_DIR_NAMES = setOf(
        "windows",
        "winsxs",
        "driverstore",
        "system volume information",
        "\$recycle.bin",
    )

    private val KEY = byteArrayOf(
        0xE2.toByte(), 0x30, 0x54.toByte(), 0xB4.toByte(),
        0xDE.toByte(), 0xE5.toByte(), 0xCC.toByte(), 0x04,
        0x9C.toByte(), 0x70, 0x8F.toByte(), 0x3C,
        0x6B, 0x87.toByte(), 0x78, 0xF0.toByte(),
    )

    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()

    // ---------------------------------------------------------------------
    // Codec
    // ---------------------------------------------------------------------

    /** Encodes a URL list into MT5's obfuscated `WebRequestUrl` hex blob. */
    fun encodeUrls(urls: List<String>): String {
        val joined = urls.joinToString(";")
        val body = joined.toByteArray(Charsets.UTF_16LE)
        val sum = checksum(joined)
        val plain = ByteArray(4 + body.size)
        plain[0] = 1 // u16 version = 1 (little endian)
        plain[1] = 0
        plain[2] = (sum and 0xFF).toByte()
        plain[3] = ((sum ushr 8) and 0xFF).toByte()
        body.copyInto(plain, 4)
        return toHex(swap16(encodeCfb(plain)))
    }

    /** Decodes a `WebRequestUrl` hex blob back into its URL list. */
    fun decodeBlob(hex: String): List<String> {
        val bytes = fromHex(hex) ?: return emptyList()
        if (bytes.size < 4) return emptyList()
        val plain = decodeCfb(swap16(bytes))
        if (plain.size < 4) return emptyList()
        val stored = (plain[2].toInt() and 0xFF) or ((plain[3].toInt() and 0xFF) shl 8)
        val body = String(plain, 4, plain.size - 4, Charsets.UTF_16LE)
        // A corrupt/foreign blob must never be silently rewritten as garbage.
        if (body.isNotEmpty() && checksum(body) != stored) {
            Log.w(TAG, "WebRequestUrl blob checksum mismatch; ignoring it")
            return emptyList()
        }
        return if (body.isEmpty()) emptyList() else body.split(";").filter { it.isNotEmpty() }
    }

    /** Sum of every UTF-16 code unit of [s], truncated to 16 bits. */
    private fun checksum(s: String): Int {
        val bytes = s.toByteArray(Charsets.UTF_16LE)
        var sum = 0L
        var i = 0
        while (i + 1 < bytes.size) {
            sum += (bytes[i].toInt() and 0xFF) or ((bytes[i + 1].toInt() and 0xFF) shl 8)
            i += 2
        }
        return (sum and 0xFFFFL).toInt()
    }

    private fun swap16(data: ByteArray): ByteArray {
        val out = data.copyOf()
        var i = 0
        while (i + 1 < out.size) {
            val tmp = out[i]
            out[i] = out[i + 1]
            out[i + 1] = tmp
            i += 2
        }
        return out
    }

    private fun encodeCfb(plain: ByteArray): ByteArray {
        val out = ByteArray(plain.size)
        var prev = 0
        for (i in plain.indices) {
            val c = ((prev + (KEY[i % 16].toInt() and 0xFF)) and 0xFF) xor
                (plain[i].toInt() and 0xFF)
            out[i] = c.toByte()
            prev = c
        }
        return out
    }

    private fun decodeCfb(cipher: ByteArray): ByteArray {
        val out = ByteArray(cipher.size)
        var prev = 0
        for (i in cipher.indices) {
            val p = ((prev + (KEY[i % 16].toInt() and 0xFF)) and 0xFF) xor
                (cipher[i].toInt() and 0xFF)
            out[i] = p.toByte()
            prev = cipher[i].toInt() and 0xFF
        }
        return out
    }

    private fun toHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4]).append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    private fun fromHex(hex: String): ByteArray? {
        val clean = hex.trim()
        if (clean.isEmpty() || clean.length % 2 != 0) return null
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(clean[i * 2], 16)
            val lo = Character.digit(clean[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    // ---------------------------------------------------------------------
    // common.ini read / write
    // ---------------------------------------------------------------------

    /** Reads the URLs currently allowlisted in [file]'s `[Experts]` section. */
    fun readCurrentUrls(file: File): List<String> {
        return try {
            if (!file.isFile) return emptyList()
            val lines = readIniLines(file)
            val blob = sectionValue(lines, EXPERTS_SECTION, KEY_WEB_REQUEST_URL)
                ?: return emptyList()
            decodeBlob(blob)
        } catch (e: Exception) {
            Log.w(TAG, "Could not read ${file.absolutePath}: ${e.message}")
            emptyList()
        }
    }

    /**
     * Rewrites [file] so `[Experts]` contains `WebRequest=1` and
     * `WebRequestUrl=<encoded urls>`, preserving every other line/section.
     */
    fun writeCommonIni(file: File, urls: List<String>) {
        val blob = encodeUrls(urls)
        val lines = readIniLines(file).toMutableList()
        updateExperts(lines, blob)
        while (lines.isNotEmpty() && lines.last().isBlank()) {
            lines.removeAt(lines.size - 1)
        }
        writeIniLines(file, lines)
    }

    /**
     * Adds each of [urls] to [file]'s allowlist (creating the file if needed) and
     * forces `WebRequest=1`. Entries already present are kept and not duplicated.
     * Returns true when the file was written.
     */
    fun patchCommonIni(file: File, urls: List<String> = DEFAULT_URLS): Boolean {
        return try {
            val merged = mergeUrls(readCurrentUrls(file), urls)
            writeCommonIni(file, merged)
            Log.i(TAG, "Patched ${file.absolutePath} (${merged.joinToString(";")})")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to patch ${file.absolutePath}: ${e.message}")
            false
        }
    }

    /** Single-URL convenience overload. */
    fun patchCommonIni(file: File, url: String): Boolean = patchCommonIni(file, listOf(url))

    private fun mergeUrls(existing: List<String>, urls: List<String>): List<String> {
        val merged = existing.toMutableList()
        for (raw in urls) {
            val url = raw.trim().trimEnd('/')
            if (url.isEmpty()) continue
            if (merged.none { it.equals(url, ignoreCase = true) }) merged.add(url)
        }
        return merged
    }

    // ---------------------------------------------------------------------
    // Restart-proof snapshot (read by watch.bat as D:\mt5ctl\allowlist\common.ini)
    // ---------------------------------------------------------------------

    /** Snapshot path: `<workspace>/mt5ctl/allowlist/common.ini` == `D:\mt5ctl\allowlist\common.ini`. */
    fun snapshotFile(workspaceDir: File): File =
        File(workspaceDir, "mt5ctl/allowlist/common.ini")

    /**
     * Writes the allowlist snapshot atomically (tmp + rename). Uses an existing
     * real `config/common.ini` as the template so its other settings survive,
     * merging [urls] in; falls back to the previous snapshot or a minimal
     * `[Experts]` section when no real file exists yet.
     */
    @Synchronized
    fun writeSnapshot(
        workspaceDir: File,
        containerRootDir: File? = null,
        extraRoots: List<File> = emptyList(),
        urls: List<String> = DEFAULT_URLS,
    ): File? {
        return try {
            val snapshot = snapshotFile(workspaceDir)
            val realFiles = findCommonIniFiles(containerRootDir, createMissing = false, extraRoots = extraRoots)
            val source = realFiles.firstOrNull { readCurrentUrls(it).isNotEmpty() }
                ?: realFiles.firstOrNull()
                ?: snapshot.takeIf { it.isFile }
            val existing = if (source != null) readCurrentUrls(source) else emptyList()
            val merged = mergeUrls(existing, urls)
            val blob = encodeUrls(merged)
            val lines = if (source != null && source.isFile) {
                readIniLines(source).toMutableList()
            } else {
                mutableListOf<String>()
            }
            updateExperts(lines, blob)
            while (lines.isNotEmpty() && lines.last().isBlank()) {
                lines.removeAt(lines.size - 1)
            }
            writeIniLines(snapshot, lines)
            Log.i(TAG, "Allowlist snapshot ${snapshot.absolutePath} (${merged.joinToString(";")})")
            snapshot
        } catch (e: Exception) {
            Log.w(TAG, "Failed to write allowlist snapshot: ${e.message}")
            null
        }
    }

    // ---------------------------------------------------------------------
    // Drive scan roots + container scan
    // ---------------------------------------------------------------------

    /**
     * Drive roots that can hold a terminal: Wine `drive_c`, every other mounted
     * drive in `.wine/dosdevices` (skipping `z:` which maps to the Android root),
     * plus caller-supplied roots such as the container's mapped drives and the
     * shared workspace (`D:`).
     */
    fun discoverDriveRoots(containerRootDir: File?, extraRoots: List<File> = emptyList()): List<File> {
        val roots = ArrayList<File>()
        val seen = HashSet<String>()
        fun add(candidate: File?) {
            if (candidate == null) return
            try {
                if (!candidate.isDirectory) return
                val canonical = candidate.canonicalFile
                if (canonical.path == "/") return
                if (seen.add(canonical.path)) roots.add(canonical)
            } catch (_: Exception) {
            }
        }
        if (containerRootDir != null) {
            add(File(containerRootDir, ".wine/drive_c"))
            val dosDevices = File(containerRootDir, ".wine/dosdevices")
            val entries = try {
                dosDevices.listFiles()
            } catch (_: Exception) {
                null
            }
            entries?.forEach { entry ->
                val name = entry.name.lowercase()
                if (name.length == 2 && name.endsWith(":") && name[0] in 'a'..'y') add(entry)
            }
        }
        extraRoots.forEach { add(it) }
        return roots
    }

    /**
     * Finds every directory that looks like a MetaTrader terminal data dir
     * (contains `MQL5`, or a `config` sibling of `MQL5`) across all drive roots.
     */
    fun findTerminalDirs(containerRootDir: File?, extraRoots: List<File> = emptyList()): List<File> {
        val roots = discoverDriveRoots(containerRootDir, extraRoots)
        if (roots.isEmpty()) return emptyList()

        val terminalDirs = LinkedHashSet<File>()

        // 1) Any directory that already looks like a terminal data dir. Each
        //    root gets its own budget so one large drive cannot starve another.
        for (root in roots) {
            val budget = ScanBudget()
            walkDirs(root, MAX_SCAN_DEPTH, budget) { dir, _ ->
                if (hasChildDir(dir, "MQL5")) {
                    terminalDirs.add(dir)
                } else if (dir.name.equals("config", ignoreCase = true)) {
                    val parent = dir.parentFile
                    if (parent != null && hasChildDir(parent, "MQL5")) terminalDirs.add(parent)
                }
            }
        }

        // 2) Explicit MetaQuotes path, which also covers terminals created but
        //    not started yet (no MQL5 folder yet).
        for (root in roots) {
            val usersDir = childDir(root, "users") ?: continue
            val userDirs = try {
                usersDir.listFiles()?.filter { it.isDirectory } ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
            for (userDir in userDirs) {
                val terminalRoot = resolveDir(userDir, "AppData", "Roaming", "MetaQuotes", "Terminal")
                    ?: continue
                val children = try {
                    terminalRoot.listFiles()?.filter { it.isDirectory } ?: emptyList()
                } catch (_: Exception) {
                    emptyList()
                }
                terminalDirs.addAll(children)
            }
        }
        return terminalDirs.toList()
    }

    /**
     * Finds (and, where a terminal data dir exists without one, creates) the
     * `config/common.ini` files of every MetaTrader terminal across the
     * container's drive roots plus [extraRoots].
     */
    fun findCommonIniFiles(
        containerRootDir: File?,
        createMissing: Boolean = true,
        extraRoots: List<File> = emptyList(),
    ): List<File> {
        val targets = LinkedHashSet<File>()
        for (terminalDir in findTerminalDirs(containerRootDir, extraRoots)) {
            val configDir = childDir(terminalDir, "config") ?: File(terminalDir, "config")
            val ini = File(configDir, "common.ini")
            if (!ini.isFile) {
                if (!createMissing) continue
                // Provision it now so MT5 finds the allowlist on its first start.
                try {
                    writeCommonIni(ini, DEFAULT_URLS)
                    Log.i(TAG, "Created ${ini.absolutePath}")
                } catch (e: Exception) {
                    Log.w(TAG, "Could not create ${ini.absolutePath}: ${e.message}")
                    continue
                }
            }
            targets.add(ini)
        }
        return targets.toList()
    }

    /** Patches every terminal's common.ini across all drive roots; returns the count. */
    fun patchContainer(
        containerRootDir: File,
        urls: List<String> = DEFAULT_URLS,
        extraRoots: List<File> = emptyList(),
    ): Int {
        var patched = 0
        for (ini in findCommonIniFiles(containerRootDir, createMissing = true, extraRoots = extraRoots)) {
            if (patchCommonIni(ini, urls)) patched++
        }
        Log.i(TAG, "patchContainer(${containerRootDir.name}) -> $patched terminal(s)")
        return patched
    }

    /** Single-URL convenience overload. */
    fun patchContainer(containerRootDir: File, url: String): Int =
        patchContainer(containerRootDir, listOf(url))

    /** True when at least one terminal's common.ini already allowlists [url]. */
    fun isBridgeUrlAllowed(
        containerRootDir: File,
        url: String = BRIDGE_URL,
        extraRoots: List<File> = emptyList(),
    ): Boolean =
        findCommonIniFiles(containerRootDir, createMissing = false, extraRoots = extraRoots).any { ini ->
            readCurrentUrls(ini).any { it.equals(url, ignoreCase = true) }
        }

    /** True when some terminal allowlists the relay origin (the default EA URL). */
    fun isRelayOriginAllowed(containerRootDir: File, extraRoots: List<File> = emptyList()): Boolean =
        isBridgeUrlAllowed(containerRootDir, RELAY_ORIGIN, extraRoots)

    // ---------------------------------------------------------------------
    // Internals
    // ---------------------------------------------------------------------

    private fun readIniLines(file: File): List<String> {
        if (!file.isFile) return emptyList()
        val bytes = file.readBytes()
        if (bytes.isEmpty()) return emptyList()
        val charset = when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                Charsets.UTF_16LE
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                Charsets.UTF_16BE
            // MT5 always writes UTF-16LE; assume it for BOM-less files too.
            else -> Charsets.UTF_16LE
        }
        val text = String(bytes, charset)
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        return if (text.isEmpty()) emptyList() else text.split('\n')
    }

    @Synchronized
    private fun writeIniLines(file: File, lines: List<String>) {
        val parent = file.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val body = if (lines.isEmpty()) "" else lines.joinToString("\r\n") + "\r\n"
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            body.toByteArray(Charsets.UTF_16LE)
        val tmp = File(parent ?: file.absoluteFile.parentFile, file.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    /** Replaces/inserts the allowlist keys inside the `[Experts]` section. */
    private fun updateExperts(lines: MutableList<String>, blob: String) {
        val webRequestLine = "$KEY_WEB_REQUEST=1"
        val webRequestUrlLine = "$KEY_WEB_REQUEST_URL=$blob"

        var start = -1
        var end = lines.size
        for (i in lines.indices) {
            val name = sectionName(lines[i])
            if (start < 0) {
                if (name != null && name.equals(EXPERTS_SECTION, ignoreCase = true)) start = i
            } else if (name != null) {
                end = i
                break
            }
        }

        if (start < 0) {
            if (lines.isNotEmpty() && lines.last().isNotBlank()) lines.add("")
            lines.add("[$EXPERTS_SECTION]")
            lines.add(webRequestLine)
            lines.add(webRequestUrlLine)
            return
        }

        var seenWebRequest = false
        var seenUrl = false
        var i = start + 1
        while (i < end) {
            val key = lineKey(lines[i])
            if (key != null && key.equals(KEY_WEB_REQUEST, ignoreCase = true)) {
                if (seenWebRequest) {
                    lines.removeAt(i)
                    end--
                    continue
                }
                lines[i] = webRequestLine
                seenWebRequest = true
            } else if (key != null && key.equals(KEY_WEB_REQUEST_URL, ignoreCase = true)) {
                if (seenUrl) {
                    lines.removeAt(i)
                    end--
                    continue
                }
                lines[i] = webRequestUrlLine
                seenUrl = true
            }
            i++
        }

        var insertAt = end
        while (insertAt > start + 1 && lines[insertAt - 1].isBlank()) insertAt--
        if (!seenWebRequest) {
            lines.add(insertAt, webRequestLine)
            insertAt++
        }
        if (!seenUrl) lines.add(insertAt, webRequestUrlLine)
    }

    private fun sectionName(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.length < 2 || !trimmed.startsWith("[") || !trimmed.endsWith("]")) {
            return null
        }
        return trimmed.substring(1, trimmed.length - 1).trim()
    }

    private fun lineKey(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith(";") || trimmed.startsWith("#")) {
            return null
        }
        val eq = trimmed.indexOf('=')
        if (eq <= 0) return null
        val key = trimmed.substring(0, eq).trim()
        return key.ifEmpty { null }
    }

    /** Value of [key] inside the last `[section]` block, or null. */
    private fun sectionValue(lines: List<String>, section: String, key: String): String? {
        var inside = false
        var value: String? = null
        for (line in lines) {
            val name = sectionName(line)
            if (name != null) {
                inside = name.equals(section, ignoreCase = true)
                continue
            }
            if (!inside) continue
            val parsedKey = lineKey(line) ?: continue
            if (!parsedKey.equals(key, ignoreCase = true)) continue
            val eq = line.indexOf('=')
            if (eq < 0) continue
            value = line.substring(eq + 1).trim()
        }
        return value?.takeIf { it.isNotEmpty() }
    }

    private class ScanBudget {
        var visited = 0
    }

    private fun walkDirs(root: File, maxDepth: Int, budget: ScanBudget, visit: (File, Int) -> Unit) {
        var level = listOf(root)
        var depth = 0
        while (level.isNotEmpty() && depth <= maxDepth && budget.visited < MAX_VISITED_DIRS) {
            val next = ArrayList<File>()
            for (dir in level) {
                budget.visited++
                if (budget.visited > MAX_VISITED_DIRS) break
                visit(dir, depth)
                if (depth >= maxDepth) continue
                val children = try {
                    dir.listFiles()
                } catch (_: Exception) {
                    null
                } ?: continue
                for (child in children) {
                    if (!child.isDirectory) continue
                    if (SKIP_DIR_NAMES.contains(child.name.lowercase())) continue
                    next.add(child)
                }
            }
            level = next
            depth++
        }
    }

    private fun childDir(parent: File, name: String): File? {
        val children = try {
            parent.listFiles()
        } catch (_: Exception) {
            null
        } ?: return null
        return children.firstOrNull { it.isDirectory && it.name.equals(name, ignoreCase = true) }
    }

    private fun hasChildDir(parent: File, name: String): Boolean = childDir(parent, name) != null

    private fun resolveDir(base: File, vararg names: String): File? {
        var current: File = base
        for (name in names) {
            current = childDir(current, name) ?: return null
        }
        return current
    }
}
