package com.antigem.mt5control

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import java.util.Locale

enum class JobType(val wire: String, val label: String) {
    COMPILE("compile", "Compile"),
    BACKTEST("backtest", "Backtest"),
    ATTACH("attach", "Attach EA"),
}

enum class JobState(val wire: String) {
    QUEUED("queued"),
    RUNNING("running"),
    DONE("done"),
    ERROR("error"),
}

data class BacktestDeal(
    val index: Int,
    val time: String,
    val symbol: String,
    val type: String,
    val volume: String,
    val price: String,
    val profit: Double,
    val balance: Double,
)

data class BacktestReport(
    val netProfit: Double = 0.0,
    val profitFactor: Double = 0.0,
    val maxDrawdownPct: Double = 0.0,
    val totalTrades: Int = 0,
    val winRatePct: Double = 0.0,
    val sharpeRatio: Double = 0.0,
    val recoveryFactor: Double = 0.0,
    val initialDeposit: Double = 10000.0,
    val deals: List<BacktestDeal> = emptyList(),
    val equityCurve: List<Double> = emptyList(),
)

data class Mt5Job(
    val id: String,
    val type: JobType,
    val expert: String,
    val symbol: String = "",
    val period: String = "",
    val visual: Boolean = false,
    val state: JobState = JobState.QUEUED,
    val stage: String = "queued",
    val message: String = "Waiting for watcher…",
    val updatedAt: Long = 0L,
    val compileLogLines: List<String> = emptyList(),
    val compileErrors: List<String> = emptyList(),
    val compileWarnings: List<String> = emptyList(),
    val ex5Path: String = "",
    val report: BacktestReport? = null,
)

data class ExpertEntry(
    val name: String,
    val file: File,
    val isBuiltIn: Boolean = false,
)

data class JobsUiState(
    val experts: List<ExpertEntry> = emptyList(),
    val jobs: List<Mt5Job> = emptyList(),
    val selectedJobId: String? = null,
    val lastError: String? = null,
)

object JobManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(JobsUiState())
    val state: StateFlow<JobsUiState> = _state.asStateFlow()

    private val pollLock = Any()
    private var pollJob: Job? = null

    private const val TAG = "Mt5JobManager"
    private const val MAX_INPUT_VALUE_LEN = 256
    private const val INPUTS_DROPPED_FILE = "inputs_dropped.txt"

    private val inputKeyRegex = Regex("""^[A-Za-z_][A-Za-z0-9_]*$""")
    // URLs and base64-ish tokens need '/' and '='. Still rejected: CR/LF and the
    // cmd.exe metacharacters & | < > ^ % ! plus backslash, quotes and anything
    // else outside this set, so a value can never break watch.bat's
    // set "K=V" / for /f parsing.
    private val inputValueRegex = Regex("""^[A-Za-z0-9_.:+/= -]+$""")

    fun getMt5CtlDir(context: Context): File =
        File(RuntimeManager.getWorkspaceDir(context), "mt5ctl").apply { mkdirs() }

    fun getJobsDir(context: Context): File =
        File(getMt5CtlDir(context), "jobs").apply { mkdirs() }

    fun getLibraryDir(context: Context): File =
        File(getMt5CtlDir(context), "library").apply { mkdirs() }

    private const val COMPILE_HASH_PREFS = "mt5_compile_hashes"
    private const val COMPILE_HASH_KEY_PREFIX = "compile_hash_"

    /** SHA-256 hex digest of a file's contents, with a lightweight stable fallback. */
    private fun sourceFileHash(file: File): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                var read = input.read(buffer)
                while (read >= 0) {
                    digest.update(buffer, 0, read)
                    read = input.read(buffer)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        } catch (_: Exception) {
            "${file.length()}:${file.lastModified()}"
        }
    }

    /**
     * Read the persisted compile hash for an expert. Stored under
     * `compile_hash_<expertName>` in `mt5_compile_hashes` preferences (distinct
     * from ControlStore's `mt5_control` prefs).
     */
    fun readCompileHash(context: Context, expertName: String): String {
        val appCtx = context.applicationContext
        return appCtx.getSharedPreferences(COMPILE_HASH_PREFS, Context.MODE_PRIVATE)
            .getString(COMPILE_HASH_KEY_PREFIX + sanitizeExpertName(expertName), "") ?: ""
    }

    /**
     * Persist the compile hash for an expert. Stored under
     * `compile_hash_<expertName>` in `mt5_compile_hashes` preferences.
     */
    fun writeCompileHash(context: Context, expertName: String, hash: String) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(COMPILE_HASH_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(COMPILE_HASH_KEY_PREFIX + sanitizeExpertName(expertName), hash)
            .apply()
    }

    /**
     * True when the expert's source exists, a compiled .ex5 already exists next
     * to it (in the same dir findExpertFile resolves it from: mt5ctl for the
     * built-in MT5Control, library for imported experts), and the stored hash
     * matches the current source. Used to skip recompiling an unchanged expert
     * on every app reopen.
     */
    fun canSkipCompile(context: Context, expertName: String): Boolean {
        val appCtx = context.applicationContext
        val cleanName = sanitizeExpertName(expertName)
        val sourceFile = findExpertFile(appCtx, cleanName) ?: return false
        val ex5File = File(sourceFile.parentFile, "${sourceFile.nameWithoutExtension}.ex5")
        if (!ex5File.isFile) return false
        val stored = readCompileHash(appCtx, cleanName)
        if (stored.isBlank()) return false
        return stored == sourceFileHash(sourceFile)
    }

    fun startPolling(context: Context) {
        val appCtx = context.applicationContext
        refreshAll(appCtx)
        synchronized(pollLock) {
            if (pollJob?.isActive == true) return
            pollJob = scope.launch {
                while (isActive) {
                    refreshAll(appCtx)
                    delay(1500L)
                }
            }
        }
    }

    fun stopPolling() {
        // Polling is app-lifetime: the background service and BotController rely on
        // job updates even after JobsScreen leaves composition. The single loop
        // started by startPolling keeps running.
    }

    fun selectJob(jobId: String?) {
        _state.update { it.copy(selectedJobId = jobId) }
    }

    fun refreshAll(context: Context) {
        try {
            val appCtx = context.applicationContext
            val experts = loadExperts(appCtx)
            val jobs = loadJobs(appCtx)
            _state.update { prev ->
                val activeSel = prev.selectedJobId?.takeIf { id -> jobs.any { it.id == id } }
                    ?: jobs.firstOrNull()?.id
                prev.copy(
                    experts = experts,
                    jobs = jobs,
                    selectedJobId = activeSel,
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(lastError = e.message) }
        }
    }

    fun importMq5FromUri(context: Context, uri: Uri): Result<ExpertEntry> {
        return try {
            val appCtx = context.applicationContext
            val rawName = resolveDisplayName(appCtx, uri) ?: "CustomEA.mq5"
            val baseName = sanitizeExpertName(rawName.removeSuffix(".mq5").removeSuffix(".MQ5"))
            val libFile = File(getLibraryDir(appCtx), "$baseName.mq5")

            appCtx.contentResolver.openInputStream(uri)?.use { input ->
                libFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return Result.failure(IllegalStateException("Could not open selected file"))

            // Also mirror into any existing MQL5/Experts directory in the embedded runtime
            copyToRuntimeExpertsDirs(appCtx, libFile, "$baseName.mq5")

            refreshAll(appCtx)
            Result.success(ExpertEntry(name = baseName, file = libFile, isBuiltIn = false))
        } catch (e: Exception) {
            _state.update { it.copy(lastError = "Import failed: ${e.message}") }
            Result.failure(e)
        }
    }

    fun readExpertSource(context: Context, expertName: String): String {
        val cleanName = sanitizeExpertName(expertName)
        val file = findExpertFile(context.applicationContext, cleanName) ?: return ""
        return try {
            file.readText()
        } catch (_: Exception) {
            ""
        }
    }

    fun saveExpertSource(context: Context, expertName: String, source: String): Result<Unit> {
        val appCtx = context.applicationContext
        val cleanName = sanitizeExpertName(expertName)
        val file = findExpertFile(appCtx, cleanName)
            ?: return Result.failure(IllegalStateException("Source file for $cleanName not found"))
        return try {
            file.writeText(source)
            copyToRuntimeExpertsDirs(appCtx, file, "$cleanName.mq5")
            refreshAll(appCtx)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun upsertExpertSource(context: Context, expertName: String, source: String): Result<ExpertEntry> {
        val appCtx = context.applicationContext
        val cleanName = sanitizeExpertName(expertName)
        if (cleanName.equals("MT5Control", ignoreCase = true)) {
            return Result.failure(IllegalStateException("Cannot overwrite the built-in MT5Control expert"))
        }
        if (source.isBlank()) {
            return Result.failure(IllegalArgumentException("Expert source is empty"))
        }
        if (source.toByteArray(Charsets.UTF_8).size > 512 * 1024) {
            return Result.failure(IllegalArgumentException("Expert source is too large (max 512 KB)"))
        }
        return try {
            val libFile = File(getLibraryDir(appCtx), "$cleanName.mq5")
            libFile.writeText(source)
            copyToRuntimeExpertsDirs(appCtx, libFile, "$cleanName.mq5")
            refreshAll(appCtx)
            Result.success(ExpertEntry(name = cleanName, file = libFile, isBuiltIn = false))
        } catch (e: Exception) {
            _state.update { it.copy(lastError = "Save failed: ${e.message}") }
            Result.failure(e)
        }
    }

    fun submitCompileJob(context: Context, expertName: String): Result<Mt5Job> {
        val appCtx = context.applicationContext
        refreshAllowlistSnapshot(appCtx)
        val cleanName = sanitizeExpertName(expertName)

        // Skip the recompile when the source is unchanged and a compiled .ex5
        // already exists next to the source. A cached DONE compile job is
        // returned so the attach flow proceeds without launching MetaEditor.
        if (canSkipCompile(appCtx, cleanName)) {
            val sourceFile = findExpertFile(appCtx, cleanName)
                ?: return Result.failure(IllegalStateException("Source file for $cleanName not found"))
            val ex5File = File(sourceFile.parentFile, "${sourceFile.nameWithoutExtension}.ex5")
            val ts = System.currentTimeMillis()
            val jobId = "job_$ts"
            val jobDir = File(getJobsDir(appCtx), jobId).apply { mkdirs() }
            File(jobDir, "request.txt").writeText(
                buildString {
                    appendLine("type=compile")
                    appendLine("expert=$cleanName")
                    appendLine("created_at=$ts")
                },
            )
            File(jobDir, "status.txt").writeText(
                buildString {
                    appendLine("state=done")
                    appendLine("stage=done")
                    appendLine("ex5_path=${ex5File.absolutePath}")
                    appendLine("updated_at=$ts")
                    append("message=Compile skipped — cached ${cleanName}.ex5 is up to date")
                },
            )
            refreshAll(appCtx)
            val job = _state.value.jobs.firstOrNull { it.id == jobId }
                ?: Mt5Job(
                    id = jobId,
                    type = JobType.COMPILE,
                    expert = cleanName,
                    state = JobState.DONE,
                    stage = "done",
                    message = "Compile skipped — ${cleanName}.ex5 is up to date",
                    updatedAt = ts,
                    ex5Path = ex5File.absolutePath,
                )
            selectJob(jobId)
            return Result.success(job)
        }

        val sourceFile = findExpertFile(appCtx, cleanName)
            ?: return Result.failure(IllegalStateException("Source file for $cleanName not found"))

        val ts = System.currentTimeMillis()
        val jobId = "job_$ts"
        val jobDir = File(getJobsDir(appCtx), jobId).apply { mkdirs() }
        sourceFile.copyTo(File(jobDir, "source.mq5"), overwrite = true)

        val request = buildString {
            appendLine("type=compile")
            appendLine("expert=$cleanName")
            appendLine("source=source.mq5")
            appendLine("created_at=$ts")
        }
        File(jobDir, "request.txt").writeText(request)

        // Record the hash of the source being compiled so a later reopen can
        // skip recompilation once the .ex5 has been produced.
        writeCompileHash(appCtx, cleanName, sourceFileHash(sourceFile))

        refreshAll(appCtx)
        selectJob(jobId)
        return Result.success(
            Mt5Job(
                id = jobId,
                type = JobType.COMPILE,
                expert = cleanName,
                state = JobState.QUEUED,
                stage = "queued",
                message = "Queued for MetaEditor…",
                updatedAt = ts,
            ),
        )
    }

    fun submitBacktestJob(
        context: Context,
        expertName: String,
        symbol: String,
        period: String,
        model: Int,
        fromDate: String,
        toDate: String,
        deposit: String,
        currency: String,
        leverage: String,
        visual: Boolean,
        inputs: Map<String, String> = emptyMap(),
    ): Result<Mt5Job> {
        val appCtx = context.applicationContext
        val cleanName = sanitizeExpertName(expertName)
        val ts = System.currentTimeMillis()
        val jobId = "job_$ts"
        val jobDir = File(getJobsDir(appCtx), jobId).apply { mkdirs() }

        val sourceFile = findExpertFile(appCtx, cleanName)
        val hasSource = sourceFile != null
        if (sourceFile != null) {
            sourceFile.copyTo(File(jobDir, "source.mq5"), overwrite = true)
        }

        val request = buildString {
            appendLine("type=backtest")
            appendLine("expert=$cleanName")
            if (hasSource) appendLine("source=source.mq5")
            appendLine("symbol=${symbol.trim().ifBlank { "EURUSD" }}")
            appendLine("period=${period.trim().ifBlank { "H1" }}")
            appendLine("model=$model")
            appendLine("from=${fromDate.trim().ifBlank { "2025.01.01" }}")
            appendLine("to=${toDate.trim().ifBlank { "2025.06.01" }}")
            appendLine("deposit=${deposit.trim().ifBlank { "10000" }}")
            appendLine("currency=${currency.trim().ifBlank { "USD" }}")
            appendLine("leverage=${leverage.trim().ifBlank { "100" }}")
            appendLine("visual=${if (visual) "1" else "0"}")
            appendLine("created_at=$ts")
        }
        File(jobDir, "request.txt").writeText(request)
        if (inputs.isNotEmpty()) writeInputsFile(jobDir, inputs)

        refreshAll(appCtx)
        selectJob(jobId)
        return Result.success(
            Mt5Job(
                id = jobId,
                type = JobType.BACKTEST,
                expert = cleanName,
                symbol = symbol,
                period = period,
                visual = visual,
                state = JobState.QUEUED,
                stage = "queued",
                message = "Queued for Strategy Tester…",
                updatedAt = ts,
            ),
        )
    }

    fun submitAttachJob(
        context: Context,
        expertName: String,
        symbol: String,
        period: String,
        inputs: Map<String, String> = emptyMap(),
    ): Result<Mt5Job> {
        val appCtx = context.applicationContext
        refreshAllowlistSnapshot(appCtx)
        val cleanName = sanitizeExpertName(expertName)
        val ts = System.currentTimeMillis()
        val jobId = "job_$ts"
        val jobDir = File(getJobsDir(appCtx), jobId).apply { mkdirs() }

        val request = buildString {
            appendLine("type=attach")
            appendLine("expert=$cleanName")
            appendLine("symbol=${symbol.trim().ifBlank { "EURUSD" }}")
            appendLine("period=${period.trim().ifBlank { "H1" }}")
            appendLine("created_at=$ts")
        }
        File(jobDir, "request.txt").writeText(request)
        if (inputs.isNotEmpty()) writeInputsFile(jobDir, inputs)

        refreshAll(appCtx)
        selectJob(jobId)
        return Result.success(
            Mt5Job(
                id = jobId,
                type = JobType.ATTACH,
                expert = cleanName,
                symbol = symbol,
                period = period,
                state = JobState.QUEUED,
                stage = "queued",
                message = "Queued to attach $cleanName on $symbol $period…",
                updatedAt = ts,
            ),
        )
    }

    private fun refreshAllowlistSnapshot(context: Context) {
        try {
            if (!RuntimeManager.refreshAllowlistSnapshot(context)) {
                Log.w(TAG, "Allowlist snapshot missing after refresh before job submit")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Allowlist snapshot refresh failed: ${e.message}")
        }
    }

    private fun loadExperts(context: Context): List<ExpertEntry> {
        val result = mutableListOf<ExpertEntry>()
        val builtIn = File(getMt5CtlDir(context), "MT5Control.mq5")
        if (builtIn.isFile) {
            result.add(ExpertEntry(name = "MT5Control", file = builtIn, isBuiltIn = true))
        }
        val libDir = getLibraryDir(context)
        libDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("mq5", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.forEach { f ->
                val name = f.nameWithoutExtension
                if (result.none { it.name.equals(name, ignoreCase = true) }) {
                    result.add(ExpertEntry(name = name, file = f, isBuiltIn = false))
                }
            }
        return result
    }

    private fun findExpertFile(context: Context, expertName: String): File? {
        if (expertName.equals("MT5Control", ignoreCase = true)) {
            val builtIn = File(getMt5CtlDir(context), "MT5Control.mq5")
            if (builtIn.isFile) return builtIn
        }
        val libFile = File(getLibraryDir(context), "$expertName.mq5")
        return if (libFile.isFile) libFile else null
    }

    private fun loadJobs(context: Context): List<Mt5Job> {
        val jobsDir = getJobsDir(context)
        val dirs = jobsDir.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("job_") }
            ?.sortedByDescending { it.name }
            ?: return emptyList()

        return dirs.take(30).mapNotNull { dir ->
            val reqFile = when {
                File(dir, "request.done").isFile -> File(dir, "request.done")
                File(dir, "request.txt").isFile -> File(dir, "request.txt")
                else -> return@mapNotNull null
            }
            val reqMap = parseKvFile(reqFile)
            val statusFile = File(dir, "status.txt")
            val statusMap = if (statusFile.isFile) parseKvFile(statusFile) else emptyMap()

            val type = when (reqMap["type"]?.lowercase(Locale.US)) {
                "backtest" -> JobType.BACKTEST
                "attach" -> JobType.ATTACH
                else -> JobType.COMPILE
            }
            val state = when (statusMap["state"]?.lowercase(Locale.US)) {
                "running" -> JobState.RUNNING
                "done" -> JobState.DONE
                "error" -> JobState.ERROR
                else -> JobState.QUEUED
            }
            val logFile = File(dir, "compile.log")
            val logLines = if (logFile.isFile) {
                readTextSmart(logFile)
                    .replace("\u0000", "")
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
            } else {
                emptyList()
            }
            val errors = logLines.filter {
                Regex("""\b[1-9][0-9]*\s+error""", RegexOption.IGNORE_CASE).containsMatchIn(it) ||
                    (it.contains("error", ignoreCase = true) &&
                        !Regex("""\b0\s+errors?\b""", RegexOption.IGNORE_CASE).containsMatchIn(it) &&
                        !it.contains("errorlevel", ignoreCase = true))
            }
            val warnings = logLines.filter {
                Regex("""\b[1-9][0-9]*\s+warning""", RegexOption.IGNORE_CASE).containsMatchIn(it) ||
                    (it.contains("warning", ignoreCase = true) &&
                        !Regex("""\b0\s+warnings?\b""", RegexOption.IGNORE_CASE).containsMatchIn(it))
            }
            val ex5Path = statusMap["ex5_path"].orEmpty()
            val droppedInputs = readDroppedInputs(dir)
            val baseMessage = statusMap["message"]
                ?: if (state == JobState.QUEUED) "Waiting for watcher…" else ""
            val message = if (droppedInputs.isEmpty()) {
                baseMessage
            } else {
                val note = "${droppedInputs.size} input(s) dropped: ${droppedInputs.joinToString(", ")}"
                if (baseMessage.isBlank()) note else "$baseMessage · $note"
            }

            val reportFile = File(dir, "report.html")
            val report = if (state == JobState.DONE && reportFile.isFile) {
                parseBacktestReport(readTextSmart(reportFile), reqMap["deposit"]?.toDoubleOrNull() ?: 10000.0)
            } else {
                null
            }

            Mt5Job(
                id = dir.name,
                type = type,
                expert = reqMap["expert"] ?: "Unknown",
                symbol = reqMap["symbol"] ?: "",
                period = reqMap["period"] ?: "",
                visual = reqMap["visual"] == "1",
                state = state,
                stage = statusMap["stage"] ?: if (state == JobState.QUEUED) "queued" else "",
                message = message,
                updatedAt = statusMap["updated_at"]?.toLongOrNull()
                    ?: reqMap["created_at"]?.toLongOrNull()
                    ?: dir.lastModified(),
                compileLogLines = logLines,
                compileErrors = errors,
                compileWarnings = warnings,
                ex5Path = ex5Path,
                report = report,
            )
        }
    }

    private fun parseKvFile(file: File): Map<String, String> {
        val map = mutableMapOf<String, String>()
        readTextSmart(file).lines().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                val k = line.substring(0, idx).trim().lowercase(Locale.US)
                val v = line.substring(idx + 1).trim()
                map[k] = v
            }
        }
        return map
    }

    private fun readTextSmart(file: File): String {
        val bytes = file.readBytes()
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
            // Heuristic: UTF-16LE without BOM has 0x00 in odd positions for ASCII
            val sampleLimit = minOf(bytes.size, 64)
            var nullOdd = 0
            var i = 1
            while (i < sampleLimit) {
                if (bytes[i] == 0.toByte()) nullOdd++
                i += 2
            }
            if (nullOdd >= sampleLimit / 4) {
                return String(bytes, Charsets.UTF_16LE)
            }
        }
        return String(bytes, Charsets.UTF_8)
    }

    internal fun parseBacktestReport(html: String, defaultDeposit: Double): BacktestReport {
        val clean = html.replace("\u00A0", " ").replace("&nbsp;", " ")
        val deposit = extractMetricDouble(clean, listOf("Initial Deposit")) ?: defaultDeposit
        val netProfit = extractMetricDouble(clean, listOf("Total Net Profit", "Net Profit")) ?: 0.0
        val profitFactor = extractMetricDouble(clean, listOf("Profit Factor")) ?: 0.0
        val sharpe = extractMetricDouble(clean, listOf("Sharpe Ratio")) ?: 0.0
        val recovery = extractMetricDouble(clean, listOf("Recovery Factor")) ?: 0.0
        val totalTrades = extractMetricDouble(clean, listOf("Total Trades"))?.toInt() ?: 0
        val maxDdPct = extractDrawdownPct(clean) ?: 0.0
        var winRatePct = extractPercentMetric(clean, listOf("Profit Trades")) ?: 0.0

        val deals = parseDealsFromHtml(clean, deposit)
        if (winRatePct == 0.0 && deals.isNotEmpty()) {
            val closed = deals.filter { it.profit != 0.0 }
            if (closed.isNotEmpty()) {
                val wins = closed.count { it.profit > 0.0 }
                winRatePct = (wins.toDouble() / closed.size.toDouble()) * 100.0
            }
        }

        val equityCurve = buildList {
            add(deposit)
            if (deals.isNotEmpty()) {
                var running = deposit
                deals.forEach { d ->
                    if (d.balance > 0.0) {
                        running = d.balance
                        add(d.balance)
                    } else if (d.profit != 0.0) {
                        running += d.profit
                        add(running)
                    }
                }
            } else {
                add(deposit + netProfit)
            }
        }

        return BacktestReport(
            netProfit = netProfit,
            profitFactor = profitFactor,
            maxDrawdownPct = maxDdPct,
            totalTrades = if (totalTrades > 0) totalTrades else deals.count { it.profit != 0.0 },
            winRatePct = winRatePct,
            sharpeRatio = sharpe,
            recoveryFactor = recovery,
            initialDeposit = deposit,
            deals = deals,
            equityCurve = equityCurve,
        )
    }

    private fun extractMetricDouble(html: String, labels: List<String>): Double? {
        for (label in labels) {
            val regex = Regex(
                """${Regex.escape(label)}[^<]*</t[dh]>\s*<t[dh][^>]*>\s*(?:<b>)?\s*([-+]?[0-9\s.,]+)""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            )
            val match = regex.find(html)
            if (match != null) {
                val num = parseLooseDouble(match.groupValues[1])
                if (num != null) return num
            }
        }
        return null
    }

    private fun extractDrawdownPct(html: String): Double? {
        val labels = listOf("Balance Drawdown Maximal", "Equity Drawdown Maximal", "Maximal Drawdown")
        for (label in labels) {
            val regex = Regex(
                """${Regex.escape(label)}[^<]*</t[dh]>\s*<t[dh][^>]*>[^<]*?\(([0-9.,]+)\s*%\)""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            )
            val match = regex.find(html)
            if (match != null) {
                val num = parseLooseDouble(match.groupValues[1])
                if (num != null) return num
            }
        }
        return null
    }

    private fun extractPercentMetric(html: String, labels: List<String>): Double? {
        for (label in labels) {
            val regex = Regex(
                """${Regex.escape(label)}[^<]*</t[dh]>\s*<t[dh][^>]*>[^<]*?\(([0-9.,]+)\s*%\)""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            )
            val match = regex.find(html)
            if (match != null) {
                val num = parseLooseDouble(match.groupValues[1])
                if (num != null) return num
            }
        }
        return null
    }

    private fun parseDealsFromHtml(html: String, initialDeposit: Double): List<BacktestDeal> {
        val rowRegex = Regex("""<tr[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val cellRegex = Regex("""<t[dh][^>]*>(.*?)</t[dh]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val tagStripRegex = Regex("""<[^>]+>""")

        val deals = mutableListOf<BacktestDeal>()
        var inDealsSection = html.contains("Deals", ignoreCase = true).not()
        var runningBalance = initialDeposit

        for (rowMatch in rowRegex.findAll(html)) {
            val rowHtml = rowMatch.groupValues[1]
            if (rowHtml.contains("Deals", ignoreCase = true) && !rowHtml.contains("<td", ignoreCase = true)) {
                inDealsSection = true
                continue
            }
            val cells = cellRegex.findAll(rowHtml)
                .map { tagStripRegex.replace(it.groupValues[1], "").trim() }
                .toList()
            if (cells.size >= 11 && cells[0].matches(Regex("""\d{4}\.\d{2}\.\d{2}.*"""))) {
                if (!inDealsSection && cells.size < 12) continue
                val type = cells[3].lowercase(Locale.US)
                if (type == "balance" && deals.isEmpty()) continue
                val profit = parseLooseDouble(cells.getOrNull(10) ?: "") ?: 0.0
                val balance = parseLooseDouble(cells.getOrNull(11) ?: "") ?: run {
                    runningBalance += profit
                    runningBalance
                }
                runningBalance = balance
                deals.add(
                    BacktestDeal(
                        index = deals.size + 1,
                        time = cells[0],
                        symbol = cells.getOrNull(2) ?: "",
                        type = cells[3],
                        volume = cells.getOrNull(5) ?: "",
                        price = cells.getOrNull(6) ?: "",
                        profit = profit,
                        balance = balance,
                    ),
                )
            }
        }
        return deals
    }

    private fun parseLooseDouble(raw: String): Double? {
        val cleaned = raw.replace(" ", "").replace(",", "")
        return cleaned.toDoubleOrNull()
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun writeInputsFile(jobDir: File, inputs: Map<String, String>): List<String> {
        val clean = mutableListOf<Pair<String, String>>()
        val dropped = mutableListOf<String>()
        for ((rawKey, rawValue) in inputs) {
            val key = rawKey.trim()
            if (!inputKeyRegex.matches(key)) {
                val label = key.ifEmpty { rawKey.trim() }.ifEmpty { "<blank>" }
                dropped.add(label)
                Log.w(TAG, "writeInputsFile: dropped '$label' (invalid input name)")
                continue
            }
            val value = rawValue.trim()
            if (value.isEmpty()) {
                dropped.add(key)
                Log.w(TAG, "writeInputsFile: dropped $key (empty value)")
                continue
            }
            if (value.length > MAX_INPUT_VALUE_LEN) {
                dropped.add(key)
                Log.w(TAG, "writeInputsFile: dropped $key (value longer than $MAX_INPUT_VALUE_LEN chars)")
                continue
            }
            if (!inputValueRegex.matches(value)) {
                dropped.add(key)
                Log.w(TAG, "writeInputsFile: dropped $key (value contains characters watch.bat cannot carry)")
                continue
            }
            clean.add(key to value)
        }
        // Persist the dropped keys so loadJobs() can surface them in the job
        // message; the value itself is never written or logged.
        if (dropped.isNotEmpty()) {
            try {
                File(jobDir, INPUTS_DROPPED_FILE)
                    .writeText(dropped.joinToString("\r\n") + "\r\n")
            } catch (_: Exception) {
                // Diagnostics only: never block the job.
            }
        }
        if (clean.isEmpty()) return dropped
        val content = buildString {
            for ((key, value) in clean) {
                append(key).append('=').append(value).append("\r\n")
            }
        }
        File(jobDir, "inputs.txt").writeText(content)
        return dropped
    }

    private fun readDroppedInputs(jobDir: File): List<String> {
        val file = File(jobDir, INPUTS_DROPPED_FILE)
        if (!file.isFile) return emptyList()
        return try {
            file.readText().lines().map { it.trim() }.filter { it.isNotEmpty() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun sanitizeExpertName(raw: String): String {
        val cleaned = raw.trim().replace(Regex("""[^A-Za-z0-9_-]"""), "_")
        return cleaned.ifBlank { "CustomEA" }
    }

    private fun copyToRuntimeExpertsDirs(context: Context, source: File, fileName: String) {
        try {
            // Runtime rootfs lives in filesDir/rootfs/home/<user>-<id>/.wine/drive_c/users/...
            // (legacy builds used filesDir/imagefs). Mirror into every MQL5\Experts folder.
            val homeRoots = listOf(
                File(context.filesDir, "rootfs/home"),
                File(context.filesDir, "imagefs/home"),
            )
            for (homeRoot in homeRoots) {
                if (!homeRoot.isDirectory) continue
                homeRoot.listFiles()?.forEach { home ->
                    val usersDir = File(home, ".wine/drive_c/users")
                    if (!usersDir.isDirectory) return@forEach
                    usersDir.walkTopDown().maxDepth(10).forEach { dir ->
                        if (dir.isDirectory && dir.name.equals("Experts", ignoreCase = true) &&
                            dir.parentFile?.name.equals("MQL5", ignoreCase = true)
                        ) {
                            source.copyTo(File(dir, fileName), overwrite = true)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Non-fatal: watch.bat also copies source.mq5 into MT5_DATA\MQL5\Experts\
        }
    }
}
