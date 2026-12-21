package com.antigem.mt5control

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class BotInstance(
    val id: String,
    val templateId: String,
    val name: String,
    val expertName: String,
    val symbol: String,
    val period: String,
    val params: Map<String, String>,
    val accountId: String = "",
    val updatedAt: Long = 0L,
)

data class BotStoreState(
    val bots: List<BotInstance> = emptyList(),
    val activeBotId: String? = null,
)

enum class BotPhase {
    STOPPED,
    STARTING,
    ATTACHING,
    RUNNING,
    PAUSED,
    ERROR,
}

data class BotRun(
    val botId: String? = null,
    val phase: BotPhase = BotPhase.STOPPED,
    val jobId: String? = null,
    val message: String = "",
    val startedAt: Long = 0L,
    val updatedAt: Long = 0L,
)

data class BotControllerState(
    val run: BotRun = BotRun(),
)

private fun JSONObject.optNullableString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val value = optString(key, "")
    return if (value.isEmpty()) null else value
}

object BotStore {
    private const val PREFS = "crimson_bots"
    private const val KEY_STATE = "state"
    private const val KEY_SEEDED_V1 = "seeded_v1"
    private const val SEEDED_BOT_ID = "mt5_control"
    private const val SEEDED_BOT_NAME = "MT5 Control"

    private val lock = Any()
    @Volatile
    private var initialized = false
    private val _state = MutableStateFlow(BotStoreState())
    val state: StateFlow<BotStoreState> = _state.asStateFlow()
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val appCtx = context.applicationContext
            val p = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs = p
            val loaded = loadState(p)
            val seeded = seedIfNeeded(appCtx, p, loaded)
            _state.value = seeded
            if (seeded !== loaded) persistLocked(seeded)
            initialized = true
        }
    }

    /**
     * First-run seed: save one ready-to-start "MT5 Control" bot using the
     * built-in expert and crimson_trend defaults, and mark it active.
     * Guarded by `seeded_v1` so deleting the bot never resurrects it.
     */
    private fun seedIfNeeded(
        appCtx: Context,
        p: SharedPreferences,
        loaded: BotStoreState,
    ): BotStoreState {
        if (p.getBoolean(KEY_SEEDED_V1, false)) return loaded
        val template = BotCatalog.template("crimson_trend")
        val existing = loaded.bots.firstOrNull {
            it.id == SEEDED_BOT_ID || it.name.equals(SEEDED_BOT_NAME, ignoreCase = true)
        }
        val seed = existing ?: BotInstance(
            id = SEEDED_BOT_ID,
            templateId = "crimson_trend",
            name = SEEDED_BOT_NAME,
            expertName = BotCatalog.BUILTIN_EXPERT,
            symbol = "EURUSD",
            period = "H1",
            params = template?.defaultParams ?: emptyMap(),
            accountId = preferredAccountId(appCtx),
            updatedAt = System.currentTimeMillis(),
        )
        val bots = if (existing == null) loaded.bots + seed else loaded.bots
        p.edit().putBoolean(KEY_SEEDED_V1, true).apply()
        return loaded.copy(bots = bots, activeBotId = seed.id)
    }

    /**
     * Pick the active saved broker profile when available, otherwise the first
     * saved profile, otherwise "". Reads RuntimeManager's own prefs so it works
     * before the runtime status is refreshed and never throws.
     */
    private fun preferredAccountId(context: Context): String {
        return try {
            val runtimePrefs = context.getSharedPreferences("mt5_runtime_prefs", Context.MODE_PRIVATE)
            val raw = runtimePrefs.getString("broker_profiles_json", null)
            if (raw.isNullOrBlank()) return ""
            val arr = JSONArray(raw)
            var firstId = ""
            val login = runtimePrefs.getString("broker_login", "").orEmpty().trim()
            val server = runtimePrefs.getString("broker_server", "").orEmpty().trim()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (id.isEmpty()) continue
                if (firstId.isEmpty()) firstId = id
                if (login.isNotEmpty() && server.isNotEmpty() &&
                    obj.optString("login", "").trim() == login &&
                    obj.optString("server", "").trim() == server
                ) {
                    return id
                }
            }
            firstId
        } catch (_: Exception) {
            ""
        }
    }

    fun instanceOf(context: Context, templateId: String): BotInstance {
        init(context)
        val saved = _state.value.bots.firstOrNull { it.id == templateId }
        if (saved != null) return saved
        val template = BotCatalog.template(templateId)
        if (template != null) {
            return BotInstance(
                id = template.id,
                templateId = template.id,
                name = template.name,
                expertName = template.expertName,
                symbol = template.defaultSymbol,
                period = template.defaultPeriod,
                params = template.defaultParams,
                accountId = "",
                updatedAt = 0L,
            )
        }
        return BotInstance(
            id = templateId,
            templateId = templateId,
            name = templateId,
            expertName = templateId,
            symbol = "EURUSD",
            period = "M15",
            params = emptyMap(),
            accountId = "",
            updatedAt = 0L,
        )
    }

    fun savedBots(context: Context): List<BotInstance> {
        init(context)
        return _state.value.bots
    }

    fun save(context: Context, instance: BotInstance): BotInstance {
        init(context)
        val saved = instance.copy(updatedAt = System.currentTimeMillis())
        synchronized(lock) {
            val current = _state.value
            val nextBots = if (current.bots.any { it.id == saved.id }) {
                current.bots.map { if (it.id == saved.id) saved else it }
            } else {
                current.bots + saved
            }
            val nextState = current.copy(bots = nextBots)
            _state.value = nextState
            persistLocked(nextState)
        }
        return saved
    }

    fun delete(context: Context, botId: String) {
        init(context)
        synchronized(lock) {
            val current = _state.value
            val nextState = current.copy(
                bots = current.bots.filterNot { it.id == botId },
                activeBotId = if (current.activeBotId == botId) null else current.activeBotId,
            )
            _state.value = nextState
            persistLocked(nextState)
        }
    }

    fun setActiveBotId(context: Context, botId: String?) {
        init(context)
        synchronized(lock) {
            val current = _state.value
            if (current.activeBotId == botId) return
            val nextState = current.copy(activeBotId = botId)
            _state.value = nextState
            persistLocked(nextState)
        }
    }

    private fun persistLocked(state: BotStoreState) {
        val p = prefs ?: return
        try {
            val root = JSONObject()
            val botsArray = JSONArray()
            for (bot in state.bots) {
                val obj = JSONObject()
                obj.put("id", bot.id)
                obj.put("templateId", bot.templateId)
                obj.put("name", bot.name)
                obj.put("expertName", bot.expertName)
                obj.put("symbol", bot.symbol)
                obj.put("period", bot.period)
                val paramsObj = JSONObject()
                for ((key, value) in bot.params) {
                    paramsObj.put(key, value)
                }
                obj.put("params", paramsObj)
                obj.put("accountId", bot.accountId)
                obj.put("updatedAt", bot.updatedAt)
                botsArray.put(obj)
            }
            root.put("bots", botsArray)
            val activeBotId = state.activeBotId
            if (activeBotId == null) {
                root.put("activeBotId", JSONObject.NULL)
            } else {
                root.put("activeBotId", activeBotId)
            }
            p.edit().putString(KEY_STATE, root.toString()).apply()
        } catch (_: Exception) {
            // Keep in-memory state even if persistence fails.
        }
    }

    private fun loadState(p: SharedPreferences): BotStoreState {
        val raw = try {
            p.getString(KEY_STATE, null)
        } catch (_: Exception) {
            null
        }
        if (raw.isNullOrBlank()) return BotStoreState()
        return try {
            val root = JSONObject(raw)
            val bots = mutableListOf<BotInstance>()
            val botsArray = root.optJSONArray("bots")
            if (botsArray != null) {
                for (i in 0 until botsArray.length()) {
                    val obj = botsArray.optJSONObject(i) ?: continue
                    val id = obj.optNullableString("id").orEmpty()
                    if (id.isBlank()) continue
                    val templateId = obj.optNullableString("templateId")?.takeIf { it.isNotBlank() } ?: id
                    val params = linkedMapOf<String, String>()
                    val paramsObj = obj.optJSONObject("params")
                    if (paramsObj != null) {
                        val keys = paramsObj.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            params[key] = paramsObj.optString(key, "")
                        }
                    }
                    bots.add(
                        BotInstance(
                            id = id,
                            templateId = templateId,
                            name = obj.optNullableString("name") ?: id,
                            expertName = obj.optNullableString("expertName").orEmpty(),
                            symbol = obj.optNullableString("symbol").orEmpty(),
                            period = obj.optNullableString("period").orEmpty(),
                            params = params,
                            accountId = obj.optNullableString("accountId").orEmpty(),
                            updatedAt = obj.optLong("updatedAt", 0L),
                        ),
                    )
                }
            }
            val activeBotId = root.optNullableString("activeBotId")?.takeIf { it.isNotBlank() }
            BotStoreState(bots = bots, activeBotId = activeBotId)
        } catch (_: Exception) {
            BotStoreState()
        }
    }
}

object BotController {
    private const val PREFS = "crimson_bot_run"
    private const val KEY_RUN = "run"
    private const val KEY_AUTO_START = "auto_start"
    private const val KEY_USER_STOPPED = "user_stopped"
    private const val POLL_INTERVAL_MS = 1000L
    private const val OVERALL_TIMEOUT_MS = 300_000L
    private val PARAM_KEY_REGEX = Regex("""^[A-Za-z_][A-Za-z0-9_]*$""")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    @Volatile
    private var initialized = false
    private val _state = MutableStateFlow(BotControllerState())
    val state: StateFlow<BotControllerState> = _state.asStateFlow()
    private var prefs: SharedPreferences? = null
    private var observeJob: Job? = null

    // Auto-start coordination: at most one attempt per process, plus at most
    // one observer waiting for the runtime/terminal to become launchable.
    private val autoStartLock = Any()
    private var autoStartAttempted = false
    private var autoStartJob: Job? = null

    fun init(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val appCtx = context.applicationContext
            BotStore.init(appCtx)
            val p = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs = p
            val loaded = loadRun(p)
            val normalized = if (loaded.phase == BotPhase.STARTING || loaded.phase == BotPhase.ATTACHING) {
                loaded.copy(
                    phase = BotPhase.ERROR,
                    message = "Interrupted — start the bot again",
                    updatedAt = System.currentTimeMillis(),
                )
            } else {
                loaded
            }
            _state.value = BotControllerState(normalized)
            if (normalized != loaded) persistRunLocked(p, normalized)
            initialized = true
        }
    }

    /** Auto-start-on-launch preference (default ON). */
    fun isAutoStartEnabled(context: Context): Boolean {
        val p = prefs ?: context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getBoolean(KEY_AUTO_START, true)
    }

    fun setAutoStartEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        init(appCtx)
        synchronized(lock) {
            val p = prefs ?: appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }
            p.edit().putBoolean(KEY_AUTO_START, enabled).apply()
        }
    }

    private fun isUserStopped(context: Context): Boolean {
        val p = prefs ?: context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getBoolean(KEY_USER_STOPPED, false)
    }

    private fun setUserStopped(context: Context, stopped: Boolean) {
        val appCtx = context.applicationContext
        val p = prefs ?: appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }
        if (p.getBoolean(KEY_USER_STOPPED, false) == stopped) return
        p.edit().putBoolean(KEY_USER_STOPPED, stopped).apply()
    }

    /**
     * Start the active saved bot when the app/service comes up and the runtime
     * is ready. Respects `auto_start` (default true) and the `user_stopped`
     * flag set by [stop]; at most one attempt per process. If the runtime or
     * terminal is not ready yet, waits on [RuntimeManager.state] without
     * notifying and triggers once it becomes launchable. Safe to call from
     * both [MainActivity] and [BridgeService].
     */
    fun maybeAutoStart(context: Context) {
        val appCtx = context.applicationContext
        BotStore.init(appCtx)
        init(appCtx)
        synchronized(autoStartLock) {
            if (autoStartAttempted) return
            if (autoStartJob?.isActive == true) return
            autoStartJob = scope.launch { runAutoStart(appCtx) }
        }
    }

    private suspend fun runAutoStart(appCtx: Context) {
        if (!canAutoStartNow(appCtx)) return
        val active = activeBot(appCtx) ?: return
        if (runtimeLaunchable(appCtx)) {
            triggerAutoStart(appCtx, active)
            return
        }
        try {
            JobManager.startPolling(appCtx)
            RuntimeManager.refreshStatus(appCtx)
        } catch (_: Exception) {
            // Wait for a later runtime update instead.
        }
        if (runtimeLaunchable(appCtx)) {
            triggerAutoStart(appCtx, active)
            return
        }
        RuntimeManager.state.collectLatest {
            if (autoStartAttempted) return@collectLatest
            if (!canAutoStartNow(appCtx)) return@collectLatest
            if (!runtimeLaunchable(appCtx)) return@collectLatest
            val bot = activeBot(appCtx) ?: return@collectLatest
            if (triggerAutoStart(appCtx, bot)) {
                cancelAutoStartWait()
            }
        }
    }

    private fun canAutoStartNow(appCtx: Context): Boolean {
        if (autoStartAttempted) return false
        if (!isAutoStartEnabled(appCtx)) return false
        if (isUserStopped(appCtx)) return false
        val phase = _state.value.run.phase
        if (phase == BotPhase.STARTING || phase == BotPhase.ATTACHING || phase == BotPhase.RUNNING) {
            return false
        }
        return BotStore.state.value.activeBotId != null
    }

    private fun activeBot(appCtx: Context): BotInstance? {
        val store = BotStore.state.value
        val activeId = store.activeBotId ?: return null
        return store.bots.firstOrNull { it.id == activeId }
    }

    private fun runtimeLaunchable(appCtx: Context): Boolean {
        val rt = RuntimeManager.state.value
        if (rt.runtimeRunning) return true
        if (!rt.runtimeReady) return false
        return try {
            RuntimeManager.canLaunchMt5Terminal(appCtx)
        } catch (_: Exception) {
            false
        }
    }

    private fun triggerAutoStart(appCtx: Context, bot: BotInstance): Boolean {
        synchronized(autoStartLock) {
            if (autoStartAttempted) return false
            if (!isAutoStartEnabled(appCtx) || isUserStopped(appCtx)) return false
            autoStartAttempted = true
        }
        return try {
            start(appCtx, bot)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun cancelAutoStartWait() {
        synchronized(autoStartLock) {
            autoStartJob?.cancel()
            autoStartJob = null
        }
    }

    fun start(context: Context, bot: BotInstance): Result<BotRun> {
        val appCtx = context.applicationContext
        ControlStore.init(appCtx)
        BotStore.init(appCtx)
        init(appCtx)
        JobManager.startPolling(appCtx)
        setUserStopped(appCtx, false)
        synchronized(autoStartLock) { autoStartAttempted = true }
        cancelAutoStartWait()

        if (ControlStore.flags.value.killSwitch) {
            return Result.failure(
                IllegalStateException("Kill switch is engaged. Release it on the Desk before starting a bot."),
            )
        }

        val symbol = bot.symbol.trim()
        val period = bot.period.trim()
        if (symbol.isEmpty() || period.isEmpty()) {
            return Result.failure(IllegalArgumentException("Symbol and timeframe are required."))
        }

        val cleanParams = linkedMapOf<String, String>()
        for ((rawKey, value) in bot.params) {
            val key = rawKey.trim()
            if (PARAM_KEY_REGEX.matches(key)) {
                cleanParams[key] = value
            }
        }

        val template = BotCatalog.template(bot.templateId)
        val expertName: String
        if (template != null) {
            expertName = bot.expertName.trim().ifBlank { template.expertName }
        } else {
            val rawExpert = bot.expertName.trim()
            if (rawExpert.isEmpty()) {
                return Result.failure(IllegalArgumentException("Expert name is required for a custom bot."))
            }
            var experts = JobManager.state.value.experts
            var matched = experts.firstOrNull { it.name.equals(rawExpert, ignoreCase = true) }
            if (matched == null) {
                JobManager.refreshAll(appCtx)
                experts = JobManager.state.value.experts
                matched = experts.firstOrNull { it.name.equals(rawExpert, ignoreCase = true) }
            }
            if (matched == null) {
                return Result.failure(
                    IllegalStateException("Expert $rawExpert is not available. Import or compile it first."),
                )
            }
            expertName = matched.name
        }

        val savedBot = BotStore.save(
            appCtx,
            bot.copy(
                symbol = symbol,
                period = period,
                expertName = expertName,
                params = cleanParams,
            ),
        )

        cancelObserver()

        try {
            RuntimeManager.refreshStatus(appCtx)
        } catch (_: Exception) {
            // Keep going with the last known runtime state.
        }

        if (savedBot.accountId.isNotBlank()) {
            val profile = RuntimeManager.state.value.brokerProfiles.firstOrNull { it.id == savedBot.accountId }
            if (profile != null) {
                val creds = RuntimeManager.state.value.brokerCredentials
                if (profile.login != creds.login || profile.server != creds.server) {
                    try {
                        RuntimeManager.activateBrokerProfile(appCtx, profile)
                    } catch (_: Exception) {
                        // Activation is best effort; the terminal start below reports failures.
                    }
                }
            }
        }

        if (!RuntimeManager.state.value.runtimeRunning) {
            val launched = try {
                RuntimeManager.launchMt5Terminal(appCtx)
            } catch (_: Exception) {
                false
            }
            if (!launched) {
                return Result.failure(
                    IllegalStateException("Start the MT5 PC / complete Runtime setup first."),
                )
            }
        }

        ControlStore.setPauseEntries(false)

        val inputs = linkedMapOf<String, String>()
        if (expertName.equals(BotCatalog.BUILTIN_EXPERT, ignoreCase = true)) {
            if (template != null) inputs.putAll(template.defaultParams)
            inputs.putAll(cleanParams)
            inputs["InpSymbol"] = symbol
            inputs["InpTimeframe"] = BotCatalog.timeframeValue(period)
            inputs["InpEnableTrading"] = "true"
            inputs["InpPushSeconds"] = "1"
        } else {
            inputs.putAll(cleanParams)
        }

        // Bridge endpoint + token always come from RelayConfig (relay URL, or the
        // loopback fallback when the relay is disabled). Overrides any saved value.
        val controlUrl = if (RelayConfig.isEnabled(appCtx)) {
            RelayConfig.controlUrl(appCtx).trim()
        } else {
            Mt5WebRequestAllowlist.BRIDGE_URL
        }
        if (controlUrl.isNotEmpty()) {
            inputs["InpControlUrl"] = controlUrl
        } else {
            inputs.remove("InpControlUrl")
        }
        val bridgeToken = if (RelayConfig.isEnabled(appCtx)) {
            RelayConfig.bridgeToken(appCtx).trim()
        } else {
            ""
        }
        if (bridgeToken.isNotEmpty()) {
            inputs["InpAuthToken"] = bridgeToken
        } else {
            inputs.remove("InpAuthToken")
        }

        val compileResult = JobManager.submitCompileJob(appCtx, expertName)
        val compileJob = compileResult.getOrNull()
        if (compileJob == null) {
            val error = compileResult.exceptionOrNull()
            val message = error?.message?.takeIf { it.isNotBlank() } ?: "Compile failed"
            val now = System.currentTimeMillis()
            val run = BotRun(
                botId = savedBot.id,
                phase = BotPhase.ERROR,
                jobId = null,
                message = message,
                startedAt = now,
                updatedAt = now,
            )
            BotStore.setActiveBotId(appCtx, null)
            setRun(appCtx, run)
            notifySafely(
                appCtx,
                "Bot failed to start",
                message,
                "bot_failed_${savedBot.id}_$now",
            )
            return Result.failure(error ?: IllegalStateException(message))
        }

        val now = System.currentTimeMillis()
        val run = BotRun(
            botId = savedBot.id,
            phase = BotPhase.STARTING,
            jobId = compileJob.id,
            message = "Compiling $expertName…",
            startedAt = now,
            updatedAt = now,
        )
        BotStore.setActiveBotId(appCtx, savedBot.id)
        setRun(appCtx, run)
        notifySafely(
            appCtx,
            "Starting ${savedBot.name}",
            "Compiling $expertName for $symbol $period",
            "bot_start_${savedBot.id}",
        )
        launchObserver(appCtx, savedBot, expertName, symbol, period, inputs, compileJob.id)
        return Result.success(run)
    }

    fun stop(context: Context): Result<BotRun> {
        val appCtx = context.applicationContext
        ControlStore.init(appCtx)
        BotStore.init(appCtx)
        init(appCtx)
        setUserStopped(appCtx, true)
        cancelAutoStartWait()
        cancelObserver()
        return try {
            ControlStore.setPauseEntries(true)
            writeStopRequest(appCtx)
            BotStore.setActiveBotId(appCtx, null)
            val now = System.currentTimeMillis()
            val run = BotRun(
                phase = BotPhase.STOPPED,
                message = "Bot stopped",
                updatedAt = now,
            )
            setRun(appCtx, run)
            notifySafely(
                appCtx,
                "Bot stopped",
                "Entries paused. Resume from Desk or start another bot.",
                "bot_stop_$now",
            )
            Result.success(run)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun clearError(context: Context) {
        val appCtx = context.applicationContext
        BotStore.init(appCtx)
        init(appCtx)
        val current = _state.value.run
        if (current.phase != BotPhase.ERROR) return
        val now = System.currentTimeMillis()
        setRun(appCtx, current.copy(phase = BotPhase.STOPPED, message = "", updatedAt = now))
        BotStore.setActiveBotId(appCtx, null)
    }

    private fun launchObserver(
        appCtx: Context,
        bot: BotInstance,
        expertName: String,
        symbol: String,
        period: String,
        inputs: Map<String, String>,
        compileJobId: String,
    ) {
        val newJob = scope.launch(start = CoroutineStart.LAZY) {
            val deadline = System.currentTimeMillis() + OVERALL_TIMEOUT_MS
            var stage = 0
            var attachJobId: String? = null
            while (isActive) {
                if (System.currentTimeMillis() > deadline) {
                    failRun(appCtx, bot, "Timed out waiting for the MT5 PC", _state.value.run.jobId)
                    return@launch
                }
                val jobs = JobManager.state.value.jobs
                if (stage == 0) {
                    val compileJob = jobs.firstOrNull { it.id == compileJobId }
                    if (compileJob != null) {
                        when (compileJob.state) {
                            JobState.DONE -> {
                                val attachResult = JobManager.submitAttachJob(
                                    appCtx,
                                    expertName,
                                    symbol,
                                    period,
                                    inputs,
                                )
                                val attachJob = attachResult.getOrNull()
                                if (attachJob == null) {
                                    val message = attachResult.exceptionOrNull()?.message
                                        ?.takeIf { it.isNotBlank() }
                                        ?: "Failed to attach bot"
                                    failRun(appCtx, bot, message, compileJobId)
                                    return@launch
                                }
                                attachJobId = attachJob.id
                                val previous = _state.value.run
                                val now = System.currentTimeMillis()
                                setRun(
                                    appCtx,
                                    previous.copy(
                                        phase = BotPhase.ATTACHING,
                                        jobId = attachJob.id,
                                        message = "Attaching to $symbol $period…",
                                        updatedAt = now,
                                    ),
                                )
                                stage = 1
                            }
                            JobState.ERROR -> {
                                val message = compileJob.message.ifBlank {
                                    compileJob.compileErrors.firstOrNull().orEmpty()
                                }.ifBlank { "Compile failed" }
                                failRun(appCtx, bot, message, compileJobId)
                                return@launch
                            }
                            else -> Unit
                        }
                    }
                } else {
                    val attachJob = jobs.firstOrNull { it.id == attachJobId }
                    if (attachJob != null) {
                        when (attachJob.state) {
                            JobState.DONE -> {
                                val previous = _state.value.run
                                val now = System.currentTimeMillis()
                                val run = BotRun(
                                    botId = bot.id,
                                    phase = BotPhase.RUNNING,
                                    jobId = attachJobId,
                                    message = "Attached — waiting for EA heartbeat",
                                    startedAt = previous.startedAt,
                                    updatedAt = now,
                                )
                                setRun(appCtx, run)
                                val accountLabel = bot.accountId.ifBlank { "active account" }
                                notifySafely(
                                    appCtx,
                                    "${bot.name} started",
                                    "$symbol $period · $accountLabel",
                                    "bot_started_${bot.id}_${attachJobId.orEmpty()}",
                                )
                                return@launch
                            }
                            JobState.ERROR -> {
                                val message = attachJob.message.ifBlank {
                                    attachJob.compileErrors.firstOrNull().orEmpty()
                                }.ifBlank { "Attach failed" }
                                failRun(appCtx, bot, message, attachJobId)
                                return@launch
                            }
                            else -> Unit
                        }
                    }
                }
                delay(POLL_INTERVAL_MS)
            }
        }
        synchronized(lock) {
            observeJob?.cancel()
            observeJob = newJob
        }
        newJob.start()
    }

    private fun failRun(appCtx: Context, bot: BotInstance, message: String, jobId: String?) {
        val now = System.currentTimeMillis()
        val previous = _state.value.run
        val run = BotRun(
            botId = bot.id,
            phase = BotPhase.ERROR,
            jobId = jobId,
            message = message,
            startedAt = previous.startedAt.takeIf { it > 0L } ?: now,
            updatedAt = now,
        )
        setRun(appCtx, run)
        notifySafely(
            appCtx,
            "Bot failed to start",
            message,
            "bot_failed_${bot.id}_$now",
        )
    }

    private fun cancelObserver() {
        synchronized(lock) {
            observeJob?.cancel()
            observeJob = null
        }
    }

    private fun setRun(appCtx: Context, run: BotRun) {
        synchronized(lock) {
            _state.value = BotControllerState(run)
            val p = prefs ?: appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }
            persistRunLocked(p, run)
        }
    }

    private fun writeStopRequest(appCtx: Context) {
        try {
            val dir = File(RuntimeManager.getWorkspaceDir(appCtx), "mt5ctl").apply { mkdirs() }
            val target = File(dir, "stop_bot.req")
            val tmp = File(dir, "stop_bot.req.tmp")
            tmp.writeText("requested_at=${System.currentTimeMillis()}\r\n")
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            }
        } catch (_: Exception) {
            // Best effort: pausing entries already blocks new trades.
        }
    }

    private fun notifySafely(context: Context, title: String, body: String, key: String?) {
        try {
            NotificationCenter.notify(context, NotifCategory.BOT, title, body, key = key)
        } catch (_: Throwable) {
            // Notifications are best effort and must never break bot control.
        }
    }

    private fun persistRunLocked(p: SharedPreferences, run: BotRun) {
        try {
            val obj = JSONObject()
            val botId = run.botId
            if (botId == null) {
                obj.put("botId", JSONObject.NULL)
            } else {
                obj.put("botId", botId)
            }
            obj.put("phase", run.phase.name)
            val jobId = run.jobId
            if (jobId == null) {
                obj.put("jobId", JSONObject.NULL)
            } else {
                obj.put("jobId", jobId)
            }
            obj.put("message", run.message)
            obj.put("startedAt", run.startedAt)
            obj.put("updatedAt", run.updatedAt)
            p.edit().putString(KEY_RUN, obj.toString()).apply()
        } catch (_: Exception) {
            // Keep in-memory run state even if persistence fails.
        }
    }

    private fun loadRun(p: SharedPreferences): BotRun {
        val raw = try {
            p.getString(KEY_RUN, null)
        } catch (_: Exception) {
            null
        }
        if (raw.isNullOrBlank()) return BotRun()
        return try {
            val obj = JSONObject(raw)
            val phase = try {
                BotPhase.valueOf(obj.optString("phase", BotPhase.STOPPED.name))
            } catch (_: Exception) {
                BotPhase.STOPPED
            }
            BotRun(
                botId = obj.optNullableString("botId"),
                phase = phase,
                jobId = obj.optNullableString("jobId"),
                message = obj.optString("message", ""),
                startedAt = obj.optLong("startedAt", 0L),
                updatedAt = obj.optLong("updatedAt", 0L),
            )
        } catch (_: Exception) {
            BotRun()
        }
    }
}
