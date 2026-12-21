package com.antigem.mt5control

import android.content.Context
import android.content.Intent
import androidx.preference.PreferenceManager
import com.winlator.MainActivity as WinlatorMainActivity
import com.winlator.SettingsFragment
import com.winlator.XServerDisplayActivity
import com.winlator.box64.Box64Preset
import com.winlator.container.Container
import com.winlator.container.ContainerManager
import com.winlator.core.FileUtils
import com.winlator.core.TarCompressorUtils
import com.winlator.xenvironment.RootFS
import com.winlator.xenvironment.RootFSInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

data class BrokerCredentials(
    val login: String = "",
    val password: String = "",
    val server: String = "",
)

data class BrokerProfile(
    val id: String = "",
    val name: String = "",
    val login: String = "",
    val password: String = "",
    val server: String = "",
)

data class RuntimeState(
    val runtimeReady: Boolean = false,
    val runtimeRunning: Boolean = false,
    val initializing: Boolean = false,
    val initProgress: Float = 0f,
    val containerId: Int? = null,
    val installerDownloaded: Boolean = false,
    val downloadingInstaller: Boolean = false,
    val downloadProgress: Float = 0f,
    val selectedBroker: String? = null,
    val brokerCredentials: BrokerCredentials = BrokerCredentials(),
    val brokerProfiles: List<BrokerProfile> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

object RuntimeManager {
    private const val CONTAINER_NAME = "MT5 Desk"
    private const val INSTALLER_FILENAME = "mt5setup.exe"
    private const val START_BAT_FILENAME = "start_mt5.bat"
    private const val DEFAULT_INSTALLER_URL =
        "https://download.mql5.com/cdn/web/metaquotes.software.corp/mt5/mt5setup.exe"
    private const val PREFS_NAME = "mt5_runtime_prefs"
    private const val KEY_LOGIN = "broker_login"
    private const val KEY_PASSWORD = "broker_password"
    private const val KEY_SERVER = "broker_server"
    private const val KEY_PROFILES = "broker_profiles_json"
    private const val ALLOWLIST_PROVISION_INTERVAL_MS = 10_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(RuntimeState())
    val state: StateFlow<RuntimeState> = _state.asStateFlow()
    private val allowlistLock = Any()
    private var lastAllowlistProvisionAt = 0L
    private var lastAllowlistProvisionRunning = false

    fun getWorkspaceDir(context: Context): File =
        File(context.filesDir, "mt5_workspace").apply { mkdirs() }

    fun getInstallerFile(context: Context): File =
        File(getWorkspaceDir(context), INSTALLER_FILENAME)

    fun getStartScriptFile(context: Context): File =
        File(getWorkspaceDir(context), START_BAT_FILENAME)

    fun refreshStatus(context: Context) {
        try {
            val appCtx = context.applicationContext
            ensureBackgroundProtection(appCtx)
            val rootFS = RootFS.find(appCtx)
            val rfsOk = rootFS.isValid && rootFS.version >= RootFSInstaller.LATEST_VERSION
            val container = if (rfsOk) findDeskContainer(ContainerManager(appCtx)) else null
            val installerOk = getInstallerFile(appCtx).let { it.isFile && it.length() > 100_000L }
            val creds = loadBrokerCredentials(appCtx)
            val profiles = loadBrokerProfiles(appCtx)
            val running = XServerDisplayActivity.isRunning()
            _state.update {
                it.copy(
                    runtimeReady = rfsOk && container != null,
                    runtimeRunning = running,
                    containerId = container?.id,
                    installerDownloaded = installerOk,
                    brokerCredentials = creds,
                    brokerProfiles = profiles,
                )
            }
            if (container != null) {
                maybeProvisionAllowlist(container, getWorkspaceDir(appCtx), running)
            }
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = "Runtime check failed: ${e.message}") }
        }
    }

    fun saveBrokerCredentials(
        context: Context,
        login: String,
        password: String,
        server: String,
    ) {
        val appCtx = context.applicationContext
        val cleanLogin = login.trim()
        val cleanServer = server.trim()
        val creds = BrokerCredentials(
            login = cleanLogin,
            password = password,
            server = cleanServer,
        )
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOGIN, cleanLogin)
            .putString(KEY_PASSWORD, password)
            .putString(KEY_SERVER, cleanServer)
            .apply()

        val mt5ctlDir = File(getWorkspaceDir(appCtx), "mt5ctl").apply { mkdirs() }
        val startupIni = File(mt5ctlDir, "startup.ini")
        if (cleanLogin.isBlank() || cleanServer.isBlank()) {
            if (startupIni.exists()) startupIni.delete()
        } else {
            startupIni.writeText(
                listOf(
                    "[Common]",
                    "Login=$cleanLogin",
                    "Password=$password",
                    "Server=$cleanServer",
                    "[Experts]",
                    "Enabled=1",
                    "AllowDllImport=1",
                    "WebRequest=1",
                ).joinToString("\r\n") + "\r\n",
            )
        }

        _state.update {
            it.copy(
                brokerCredentials = creds,
                statusMessage = if (cleanLogin.isBlank() || cleanServer.isBlank()) {
                    "Auto-login credentials cleared"
                } else {
                    "Saved auto-login for $cleanLogin @ $cleanServer"
                },
            )
        }
    }

    private fun loadBrokerCredentials(appCtx: Context): BrokerCredentials {
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return BrokerCredentials(
            login = prefs.getString(KEY_LOGIN, "") ?: "",
            password = prefs.getString(KEY_PASSWORD, "") ?: "",
            server = prefs.getString(KEY_SERVER, "") ?: "",
        )
    }

    private fun loadBrokerProfiles(appCtx: Context): List<BrokerProfile> {
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PROFILES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                BrokerProfile(
                    id = obj.optString("id", ""),
                    name = obj.optString("name", ""),
                    login = obj.optString("login", ""),
                    password = obj.optString("password", ""),
                    server = obj.optString("server", ""),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveBrokerProfile(
        context: Context,
        name: String,
        login: String,
        password: String,
        server: String,
    ) {
        val appCtx = context.applicationContext
        val cleanLogin = login.trim()
        val cleanServer = server.trim()
        if (cleanLogin.isBlank() || cleanServer.isBlank()) return
        val profileName = name.trim().ifBlank { "$cleanLogin @ $cleanServer" }
        val existing = loadBrokerProfiles(appCtx).toMutableList()
        val id = "${cleanLogin}_${cleanServer}".lowercase()
        val profile = BrokerProfile(
            id = id,
            name = profileName,
            login = cleanLogin,
            password = password,
            server = cleanServer,
        )
        val idx = existing.indexOfFirst { it.id == id }
        if (idx >= 0) existing[idx] = profile else existing.add(profile)
        persistBrokerProfiles(appCtx, existing)
        _state.update { it.copy(brokerProfiles = existing, statusMessage = "Saved profile $profileName") }
    }

    fun activateBrokerProfile(context: Context, profile: BrokerProfile) {
        val appCtx = context.applicationContext
        saveBrokerCredentials(appCtx, profile.login, profile.password, profile.server)
        // Ask the running watcher (inside the Wine/MT5 PC) to restart the
        // terminal with the freshly written startup.ini so the account switch
        // takes effect without the user restarting the PC manually. The request
        // file is also written when the PC is not up yet: watch.bat checks for
        // a pending request when it starts.
        val requested = requestLiveAccountSwitch(appCtx)
        val label = profile.name.ifBlank { "${profile.login} @ ${profile.server}" }
        _state.update {
            it.copy(
                statusMessage = if (requested) {
                    "Switching MT5 to $label…"
                } else {
                    "Saved auto-login for $label"
                },
            )
        }
    }

    /**
     * Drop a switch request into the shared workspace; watch.bat watches for
     * `<workspace>/mt5ctl/switch_account.req` on every loop iteration (and at
     * startup), kills terminal64.exe and relaunches it with startup.ini.
     * Written atomically (tmp + rename) so the watcher never reads a partial file.
     */
    fun requestLiveAccountSwitch(context: Context): Boolean {
        return try {
            val mt5ctlDir = File(getWorkspaceDir(context.applicationContext), "mt5ctl").apply { mkdirs() }
            val req = File(mt5ctlDir, "switch_account.req")
            val tmp = File(mt5ctlDir, "switch_account.req.tmp")
            tmp.writeText("requested_at=${System.currentTimeMillis()}\r\n")
            if (req.exists()) req.delete()
            if (!tmp.renameTo(req)) {
                tmp.copyTo(req, overwrite = true)
                tmp.delete()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun deleteBrokerProfile(context: Context, profileId: String) {
        val appCtx = context.applicationContext
        val next = loadBrokerProfiles(appCtx).filterNot { it.id == profileId }
        persistBrokerProfiles(appCtx, next)
        _state.update { it.copy(brokerProfiles = next) }
    }

    private fun persistBrokerProfiles(appCtx: Context, profiles: List<BrokerProfile>) {
        val arr = JSONArray()
        for (p in profiles) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("login", p.login)
                    put("password", p.password)
                    put("server", p.server)
                },
            )
        }
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILES, arr.toString())
            .apply()
    }

    private fun ensureBackgroundProtection(appCtx: Context) {
        PreferenceManager.getDefaultSharedPreferences(appCtx)
            .edit()
            .putBoolean("enable_background_protection", true)
            .putBoolean("enable_background_wakelock", true)
            .apply()
    }

    fun initializeRuntime(context: Context) {
        if (_state.value.initializing) return
        val appCtx = context.applicationContext
        _state.update {
            it.copy(
                initializing = true,
                initProgress = 0f,
                statusMessage = "Checking Wine / Box64 runtime…",
                errorMessage = null,
            )
        }

        scope.launch {
            try {
                ensureBackgroundProtection(appCtx)
                val rootFS = RootFS.find(appCtx)
                val rootDir = rootFS.rootDir
                val needsExtract = !rootFS.isValid || rootFS.version < RootFSInstaller.LATEST_VERSION

                if (needsExtract) {
                    _state.update { it.copy(statusMessage = "Unpacking Wine & Box64 rootfs…") }
                    clearRootDirPreservingHome(rootDir)

                    val contentLength = TarCompressorUtils.getContentLength(
                        TarCompressorUtils.Type.ZSTD,
                        appCtx,
                        RootFSInstaller.FILENAME,
                        rootDir,
                    ).coerceAtLeast(1L)
                    val extractedBytes = AtomicLong(0L)

                    val success = TarCompressorUtils.extract(
                        TarCompressorUtils.Type.ZSTD,
                        appCtx,
                        RootFSInstaller.FILENAME,
                        rootDir,
                    ) { file, size ->
                        if (size > 0) {
                            val total = extractedBytes.addAndGet(size)
                            val pct = (total.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                            _state.update { it.copy(initProgress = pct) }
                        }
                        file
                    }

                    if (!success) {
                        throw IllegalStateException("Failed to unpack ${RootFSInstaller.FILENAME}")
                    }

                    rootFS.createRFSVersionFile(RootFSInstaller.LATEST_VERSION.toInt())
                    SettingsFragment.resetPreferenceVersions(appCtx)
                }

                _state.update {
                    it.copy(
                        initProgress = 0.95f,
                        statusMessage = "Preparing MT5 Desk container…",
                    )
                }

                val workspaceDir = getWorkspaceDir(appCtx)
                provisionWorkspaceAssets(appCtx, workspaceDir)

                val manager = ContainerManager(appCtx)
                val container = ensureDeskContainer(manager, workspaceDir)
                    ?: throw IllegalStateException("Failed to create '$CONTAINER_NAME' container")
                mirrorBuiltinIntoContainerExperts(container, workspaceDir)

                val installerOk = getInstallerFile(appCtx).let { it.isFile && it.length() > 100_000L }

                _state.update {
                    it.copy(
                        runtimeReady = true,
                        initializing = false,
                        initProgress = 1f,
                        containerId = container.id,
                        installerDownloaded = installerOk,
                        statusMessage = "Runtime & MT5 Desk ready",
                        errorMessage = null,
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        initializing = false,
                        statusMessage = null,
                        errorMessage = e.message ?: "Runtime initialization failed",
                    )
                }
            }
        }
    }

    fun downloadMt5Installer(
        context: Context,
        url: String,
        brokerLabel: String,
    ) {
        if (_state.value.downloadingInstaller) return
        val appCtx = context.applicationContext
        _state.update {
            it.copy(
                downloadingInstaller = true,
                downloadProgress = 0f,
                selectedBroker = brokerLabel,
                statusMessage = "Downloading $brokerLabel MT5 installer…",
                errorMessage = null,
            )
        }

        scope.launch {
            val destFile = getInstallerFile(appCtx)
            val tempFile = File(destFile.parentFile, "$INSTALLER_FILENAME.part")
            try {
                downloadWithRedirects(url, tempFile) { read, total ->
                    val pct = if (total > 0L) (read.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    _state.update { it.copy(downloadProgress = pct) }
                }
                if (tempFile.length() < 100_000L) {
                    throw IllegalStateException("Downloaded file too small (${tempFile.length()} bytes)")
                }
                if (destFile.exists()) destFile.delete()
                if (!tempFile.renameTo(destFile)) {
                    tempFile.copyTo(destFile, overwrite = true)
                    tempFile.delete()
                }
                _state.update {
                    it.copy(
                        downloadingInstaller = false,
                        downloadProgress = 1f,
                        installerDownloaded = true,
                        statusMessage = "$brokerLabel installer ready (${destFile.length() / 1024} KB)",
                        errorMessage = null,
                    )
                }
            } catch (e: Exception) {
                tempFile.delete()
                _state.update {
                    it.copy(
                        downloadingInstaller = false,
                        downloadProgress = 0f,
                        statusMessage = null,
                        errorMessage = "Download failed: ${e.message ?: "network error"}",
                    )
                }
            }
        }
    }

    /**
     * True when the MT5 PC is already running, or its container has an
     * installed terminal or a downloaded installer ready for [launchMt5Terminal].
     * Purely checks local state; never starts or downloads anything.
     */
    fun canLaunchMt5Terminal(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (XServerDisplayActivity.isRunning()) return true
        val rootFS = RootFS.find(appCtx)
        if (!rootFS.isValid || rootFS.version < RootFSInstaller.LATEST_VERSION) return false
        val container = findDeskContainer(ContainerManager(appCtx)) ?: return false
        if (findTerminalInContainer(container)) return true
        val installer = getInstallerFile(appCtx)
        return installer.isFile && installer.length() > 100_000L
    }

    fun launchMt5Terminal(context: Context): Boolean {
        val appCtx = context.applicationContext
        ensureBackgroundProtection(appCtx)
        // If the PC session is already alive, never provision or start a second
        // one: just bring the existing XServerDisplayActivity to the foreground.
        if (XServerDisplayActivity.isRunning()) {
            return bringRunningDeskToFront(appCtx)
        }
        val rootFS = RootFS.find(appCtx)
        if (!rootFS.isValid || rootFS.version < RootFSInstaller.LATEST_VERSION) {
            return false
        }
        val workspaceDir = getWorkspaceDir(appCtx)
        provisionWorkspaceAssets(appCtx, workspaceDir)

        val manager = ContainerManager(appCtx)
        val container = findDeskContainer(manager) ?: return false

        // MT5 blocks WebRequest until the bridge URL is allowlisted in each
        // terminal's config/common.ini (Tools > Options > Expert Advisors).
        // Provision every mounted drive and refresh the restart-proof snapshot
        // while the terminal is still stopped: MT5 reads the file only at
        // startup and rewrites it on exit. Never block launch if this fails.
        provisionMt5Allowlist(container, workspaceDir, patchLive = true)

        val hasInstalledMt5 = findTerminalInContainer(container)
        val hasInstaller = getInstallerFile(appCtx).let { it.isFile && it.length() > 100_000L }
        if (!hasInstalledMt5 && !hasInstaller) {
            downloadMt5Installer(appCtx, DEFAULT_INSTALLER_URL, "MetaQuotes")
            return false
        }

        mirrorBuiltinIntoContainerExperts(container, workspaceDir)

        val intent = Intent(context, XServerDisplayActivity::class.java).apply {
            putExtra("container_id", container.id)
            putExtra("exec_path", getStartScriptFile(appCtx).absolutePath)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        _state.update { it.copy(runtimeRunning = true) }
        return true
    }

    /**
     * Resume the already-running MT5 PC session without provisioning,
     * restarting or recreating the Wine environment. Falls back to a normal
     * [launchMt5Terminal] when no session is running.
     */
    fun resumeMt5Terminal(context: Context): Boolean {
        val appCtx = context.applicationContext
        ensureBackgroundProtection(appCtx)
        if (XServerDisplayActivity.isRunning()) {
            // The live session already read its allowlist at startup; patching
            // common.ini now would be overwritten when MT5 exits. The next
            // launchMt5Terminal() re-patches it while the terminal is stopped.
            return bringRunningDeskToFront(appCtx)
        }
        return launchMt5Terminal(appCtx)
    }

    /**
     * Self-service fix for the MT5 "WebRequest failed (error 4014)" whitelist
     * error: writes both origins into every terminal's config/common.ini across
     * all mounted drives and refreshes the restart-proof snapshot. MT5 only reads
     * common.ini at startup, so the terminal must be restarted (Stop then Launch)
     * for the change to take effect. While the PC session is running the live
     * file is left alone (MT5 rewrites it on exit) and only the snapshot is
     * refreshed; watch.bat reapplies it around its next terminal restart.
     *
     * @return number of terminal config files patched/created (or covered by the
     *   snapshot while running); 0 if none.
     */
    fun repairMt5WebRequestPermission(context: Context): Int {
        val appCtx = context.applicationContext
        return try {
            val workspaceDir = getWorkspaceDir(appCtx)
            val container = findDeskContainer(ContainerManager(appCtx)) ?: return 0
            val running = XServerDisplayActivity.isRunning()
            val patched = provisionMt5Allowlist(container, workspaceDir, patchLive = !running)
            if (running) {
                if (!Mt5WebRequestAllowlist.snapshotFile(workspaceDir).isFile) {
                    0
                } else {
                    val roots = mt5AllowlistRoots(container, workspaceDir)
                    Mt5WebRequestAllowlist.findTerminalDirs(container.rootDir, roots).size
                }
            } else {
                patched
            }
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = "WebRequest repair failed: ${e.message}") }
            0
        }
    }

    /**
     * Refreshes the restart-proof allowlist snapshot from the current terminal
     * config without touching live terminal files. Called by JobManager before
     * queuing attach/compile jobs so watch.bat can re-apply it after restarting
     * MT5. Returns true when the snapshot exists afterwards.
     */
    fun refreshAllowlistSnapshot(context: Context): Boolean {
        return try {
            val appCtx = context.applicationContext
            val workspaceDir = getWorkspaceDir(appCtx)
            val container = findDeskContainer(ContainerManager(appCtx))
            provisionMt5Allowlist(container, workspaceDir, patchLive = false)
            Mt5WebRequestAllowlist.snapshotFile(workspaceDir).isFile
        } catch (e: Exception) {
            android.util.Log.w("Mt5WebReqAllow", "Allowlist snapshot refresh failed: ${e.message}")
            false
        }
    }

    /** True when some terminal's common.ini lists both the relay and bridge origins. */
    fun isMt5BridgeUrlAllowed(context: Context): Boolean {
        return try {
            val appCtx = context.applicationContext
            val workspaceDir = getWorkspaceDir(appCtx)
            val container = findDeskContainer(ContainerManager(appCtx)) ?: return false
            val roots = mt5AllowlistRoots(container, workspaceDir)
            // Green only when BOTH origins are allowlisted: the relay origin the
            // EA uses by default and the loopback fallback.
            Mt5WebRequestAllowlist.isRelayOriginAllowed(container.rootDir, roots) &&
                Mt5WebRequestAllowlist.isBridgeUrlAllowed(container.rootDir, extraRoots = roots)
        } catch (_: Exception) {
            false
        }
    }

    /** Drive roots (mapped container drives + shared D: workspace) that may hold terminals. */
    private fun mt5AllowlistRoots(container: Container, workspaceDir: File): List<File> {
        val roots = LinkedHashSet<File>()
        roots.add(workspaceDir)
        try {
            for (drive in container.drivesIterator()) {
                val dir = File(drive.path)
                if (dir.isDirectory) roots.add(dir)
            }
        } catch (_: Exception) {
        }
        return roots.toList()
    }

    /**
     * Patches terminal allowlists across all drive roots when [patchLive] is
     * true and always refreshes the restart-proof snapshot. Live files are never
     * patched while the terminal is known running.
     */
    private fun provisionMt5Allowlist(container: Container?, workspaceDir: File, patchLive: Boolean): Int {
        return try {
            val roots = if (container != null) {
                mt5AllowlistRoots(container, workspaceDir)
            } else {
                listOf(workspaceDir)
            }
            var patched = 0
            if (patchLive && container != null) {
                patched = Mt5WebRequestAllowlist.patchContainer(
                    container.rootDir,
                    Mt5WebRequestAllowlist.DEFAULT_URLS,
                    roots,
                )
            }
            Mt5WebRequestAllowlist.writeSnapshot(
                workspaceDir,
                container?.rootDir,
                roots,
            )
            patched
        } catch (e: Exception) {
            android.util.Log.w("Mt5WebReqAllow", "Allowlist provisioning failed: ${e.message}")
            0
        }
    }

    /** Throttled allowlist maintenance from refreshStatus (runs every ~3s tick). */
    private fun maybeProvisionAllowlist(container: Container, workspaceDir: File, running: Boolean) {
        val now = System.currentTimeMillis()
        val shouldRun = synchronized(allowlistLock) {
            if (running == lastAllowlistProvisionRunning &&
                now - lastAllowlistProvisionAt < ALLOWLIST_PROVISION_INTERVAL_MS
            ) {
                false
            } else {
                lastAllowlistProvisionRunning = running
                lastAllowlistProvisionAt = now
                true
            }
        }
        if (!shouldRun) return
        // While the Wine PC session is alive MT5 may rewrite common.ini on exit,
        // so only refresh the snapshot; watch.bat reapplies it around restarts.
        provisionMt5Allowlist(container, workspaceDir, patchLive = !running)
    }

    private fun bringRunningDeskToFront(appCtx: Context): Boolean {
        val container = findDeskContainer(ContainerManager(appCtx))
        val containerId = container?.id ?: _state.value.containerId
        val intent = Intent(appCtx, XServerDisplayActivity::class.java).apply {
            // XServerDisplayActivity is singleTask: REORDER_TO_FRONT + SINGLE_TOP + NEW_TASK
            // hands the intent to onNewIntent() and keeps the existing environment intact.
            addFlags(
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NEW_TASK,
            )
            if (containerId != null) putExtra("container_id", containerId)
            putExtra("exec_path", getStartScriptFile(appCtx).absolutePath)
        }
        return try {
            appCtx.startActivity(intent)
            _state.update { it.copy(runtimeRunning = true, errorMessage = null) }
            true
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = "Could not resume MT5 session: ${e.message}") }
            false
        }
    }

    private fun findTerminalInContainer(container: Container): Boolean {
        val driveC = File(container.rootDir, ".wine/drive_c")
        if (!driveC.isDirectory) return false
        val candidates = mutableListOf(
            File(driveC, "MT5/terminal64.exe"),
            File(driveC, "Program Files/MetaTrader 5/terminal64.exe"),
        )
        listOf("Program Files", "Program Files (x86)").forEach { pf ->
            File(driveC, pf).listFiles()?.forEach { sub ->
                if (sub.isDirectory) {
                    candidates.add(File(sub, "terminal64.exe"))
                }
            }
        }
        return candidates.any { it.isFile }
    }

    fun launchVisualBacktest(context: Context): Boolean = launchMt5Terminal(context)

    fun shutdownRuntime(context: Context) {
        val appCtx = context.applicationContext
        VpsManager.onRuntimeUserStop(appCtx)
        XServerDisplayActivity.shutdownFromDesk()
        _state.update {
            it.copy(
                runtimeRunning = false,
                statusMessage = "MT5 runtime stopped",
            )
        }
    }

    fun openWinlatorConsole(context: Context) {
        val intent = Intent(context, WinlatorMainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun findDeskContainer(manager: ContainerManager): Container? =
        manager.containers.firstOrNull { it.name == CONTAINER_NAME }

    private fun ensureDeskContainer(manager: ContainerManager, workspaceDir: File): Container? {
        findDeskContainer(manager)?.let { existing ->
            var changed = false
            val expectedDrives = "D:${workspaceDir.absolutePath}"
            if (existing.drives != expectedDrives) {
                existing.drives = expectedDrives
                changed = true
            }
            // Performance: older builds created the desk with the STABILITY Box64
            // preset, which makes Wine/MT5 painfully slow. Migrate existing "MT5 Desk"
            // containers to PERFORMANCE once (Graphics driver / DX wrapper stay at the
            // Winlator defaults on purpose: they are the safest launch configuration).
            if (existing.box64Preset == Box64Preset.STABILITY) {
                existing.box64Preset = Box64Preset.PERFORMANCE
                changed = true
            }
            if (changed) existing.saveData()
            return existing
        }

        val data = JSONObject().apply {
            put("name", CONTAINER_NAME)
            // 800x600 keeps the guest screen cheap to render; do not increase it.
            put("screenSize", "800x600")
            // PERFORMANCE Box64 preset gives MT5/Wine usable speed; STABILITY was too slow.
            put("box64Preset", Box64Preset.PERFORMANCE)
            put("startupSelection", Container.STARTUP_SELECTION_ESSENTIAL.toInt())
            put("drives", "D:${workspaceDir.absolutePath}")
            put("wincomponents", Container.DEFAULT_WINCOMPONENTS)
        }
        return manager.createContainer(data)
    }

    /**
     * Android-side safety net for the compile chain: copy MT5Control.mq5 (and a
     * previously compiled MT5Control.ex5 if present) straight into every
     * MetaQuotes terminal MQL5\Experts folder inside the desk container.
     * watch.bat / start_mt5.bat do the same at runtime; this makes the source
     * visible in MT5 even before the batch auto-detection runs.
     */
    private fun mirrorBuiltinIntoContainerExperts(container: Container, workspaceDir: File) {
        try {
            val mt5ctlDir = File(workspaceDir, "mt5ctl")
            val source = File(mt5ctlDir, "MT5Control.mq5")
            val ex5 = File(mt5ctlDir, "MT5Control.ex5")
            if (!source.isFile && !ex5.isFile) return
            val usersDir = File(container.rootDir, ".wine/drive_c/users")
            if (!usersDir.isDirectory) return
            usersDir.walkTopDown().maxDepth(10).forEach { dir ->
                if (dir.isDirectory && dir.name.equals("MQL5", ignoreCase = true) &&
                    dir.parentFile?.parentFile?.name.equals("Terminal", ignoreCase = true)
                ) {
                    val experts = File(dir, "Experts").apply { mkdirs() }
                    if (experts.isDirectory) {
                        if (source.isFile) source.copyTo(File(experts, source.name), overwrite = true)
                        if (ex5.isFile) ex5.copyTo(File(experts, ex5.name), overwrite = true)
                    }
                }
            }
        } catch (_: Exception) {
            // Non-fatal: start_mt5.bat / watch.bat repeat this inside Wine.
        }
    }

    private fun provisionWorkspaceAssets(context: Context, workspaceDir: File) {
        val mt5ctlDir = File(workspaceDir, "mt5ctl").apply { mkdirs() }
        File(mt5ctlDir, "jobs").mkdirs()

        val assetFiles = listOf("MT5Control.mq5", "watch.bat", "config.bat", "README.md")
        for (name in assetFiles) {
            val outFile = File(mt5ctlDir, name)
            context.assets.open("mt5/$name").use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
        }

        writeStartScript(workspaceDir)
    }

    private fun writeStartScript(workspaceDir: File) {
        val startBat = File(workspaceDir, START_BAT_FILENAME)
        startBat.writeText(
            """
            @echo off
            setlocal EnableExtensions EnableDelayedExpansion
            call :find_mt5
            if not defined MT5_DIR (
              if exist "D:\$INSTALLER_FILENAME" (
                echo Installing MetaTrader 5...
                start /wait "" "D:\$INSTALLER_FILENAME" /auto
                for /L %%I in (1,1,10) do (
                  if not defined MT5_DIR (
                    call :find_mt5
                    if not defined MT5_DIR ping -n 3 127.0.0.1 >nul
                  )
                )
                if not defined MT5_DIR (
                  echo Opening interactive MT5 installer...
                  start /wait "" "D:\$INSTALLER_FILENAME"
                  for /L %%I in (1,1,20) do (
                    if not defined MT5_DIR (
                      call :find_mt5
                      if not defined MT5_DIR ping -n 3 127.0.0.1 >nul
                    )
                  )
                )
              )
            )
            if not defined MT5_DIR (
              echo MetaTrader 5 is not installed yet. Download the installer in Setup first, or run it from D:\.
              start /wait "" "C:\windows\wfm.exe"
              goto :eof
            )

            rem Fallback MQL5\Experts inside the install folder.
            if not exist "!MT5_DIR!\MQL5\Experts" mkdir "!MT5_DIR!\MQL5\Experts" >nul 2>&1
            if exist "D:\mt5ctl\MT5Control.mq5" copy /Y "D:\mt5ctl\MT5Control.mq5" "!MT5_DIR!\MQL5\Experts\" >nul 2>&1

            call :find_metaeditor
            rem Find every real terminal data folder:
            rem   %APPDATA%\MetaQuotes\Terminal\<hash>  and
            rem   C:\users\*\AppData\Roaming\MetaQuotes\Terminal\<hash>
            call :detect_data
            if not defined MT5_DATA if exist "!MT5_DIR!\MQL5\Experts" set "MT5_DATA=!MT5_DIR!"

            rem Auto-compile MT5Control.mq5: wait for MetaEditor to really finish,
            rem search for the produced .ex5 and copy it to every Experts folder.
            if defined METAEDITOR if exist "!METAEDITOR!" call :auto_compile_builtin

            if exist "D:\mt5ctl\MT5Control.mq5" call :mirror_file "D:\mt5ctl\MT5Control.mq5" "MT5Control.mq5"
            if exist "D:\mt5ctl\MT5Control.ex5" call :mirror_file "D:\mt5ctl\MT5Control.ex5" "MT5Control.ex5"

            rem Write watcher config with the detected real data folder (may be
            rem empty on first install; watch.bat re-detects when MT5 creates it).
            rem One redirect per line avoids parentheses-in-block pitfalls.
            > "D:\mt5ctl\config.bat" echo @echo off
            >> "D:\mt5ctl\config.bat" echo set "MT5_DATA=!MT5_DATA!"
            >> "D:\mt5ctl\config.bat" echo set "TERMINAL=!MT5_DIR!\terminal64.exe"
            >> "D:\mt5ctl\config.bat" echo set "METAEDITOR=!METAEDITOR!"
            >> "D:\mt5ctl\config.bat" echo set "MT5_DIR=!MT5_DIR!"
            >> "D:\mt5ctl\config.bat" echo set "RESTART_TERMINAL=1"

            rem Lifecycle: the watcher must be the foreground guest process so the
            rem PC session stays alive when watch.bat kills/restarts terminal64.exe
            rem (account switch, backtest, attach). Launch terminal in the
            rem background first, then run the watcher in the foreground.
            if not exist "D:\mt5ctl\watch.bat" goto :run_terminal_foreground
            if exist "D:\mt5ctl\startup.ini" (
              start "" "!MT5_DIR!\terminal64.exe" /config:"D:\mt5ctl\startup.ini"
            ) else (
              start "" "!MT5_DIR!\terminal64.exe"
            )
            call "D:\mt5ctl\watch.bat"
            goto :eof

            :run_terminal_foreground
            if exist "D:\mt5ctl\startup.ini" (
              start /wait "" "!MT5_DIR!\terminal64.exe" /config:"D:\mt5ctl\startup.ini"
            ) else (
              start /wait "" "!MT5_DIR!\terminal64.exe"
            )
            goto :eof

            :find_mt5
            set "MT5_DIR="
            if exist "C:\MT5\terminal64.exe" set "MT5_DIR=C:\MT5"
            if not defined MT5_DIR if exist "%ProgramFiles%\MetaTrader 5\terminal64.exe" set "MT5_DIR=%ProgramFiles%\MetaTrader 5"
            if not defined MT5_DIR if exist "C:\Program Files\MetaTrader 5\terminal64.exe" set "MT5_DIR=C:\Program Files\MetaTrader 5"
            if not defined MT5_DIR if exist "C:\Program Files (x86)\MetaTrader 5\terminal64.exe" set "MT5_DIR=C:\Program Files (x86)\MetaTrader 5"
            if not defined MT5_DIR (
              for /d %%P in ("%ProgramFiles%\*") do (
                if not defined MT5_DIR if exist "%%~fP\terminal64.exe" set "MT5_DIR=%%~fP"
              )
            )
            if not defined MT5_DIR (
              for /d %%P in ("C:\Program Files\*") do (
                if not defined MT5_DIR if exist "%%~fP\terminal64.exe" set "MT5_DIR=%%~fP"
              )
            )
            if not defined MT5_DIR (
              for /d %%P in ("C:\Program Files (x86)\*") do (
                if not defined MT5_DIR if exist "%%~fP\terminal64.exe" set "MT5_DIR=%%~fP"
              )
            )
            goto :eof

            :find_metaeditor
            set "METAEDITOR="
            if exist "!MT5_DIR!\metaeditor64.exe" set "METAEDITOR=!MT5_DIR!\metaeditor64.exe"
            if defined METAEDITOR goto :eof
            if exist "C:\MT5\metaeditor64.exe" set "METAEDITOR=C:\MT5\metaeditor64.exe"
            if not defined METAEDITOR if exist "%ProgramFiles%\MetaTrader 5\metaeditor64.exe" set "METAEDITOR=%ProgramFiles%\MetaTrader 5\metaeditor64.exe"
            if not defined METAEDITOR if exist "C:\Program Files\MetaTrader 5\metaeditor64.exe" set "METAEDITOR=C:\Program Files\MetaTrader 5\metaeditor64.exe"
            if not defined METAEDITOR if exist "C:\Program Files (x86)\MetaTrader 5\metaeditor64.exe" set "METAEDITOR=C:\Program Files (x86)\MetaTrader 5\metaeditor64.exe"
            if defined METAEDITOR goto :eof
            for /d %%P in ("%ProgramFiles%\*") do if not defined METAEDITOR if exist "%%~fP\metaeditor64.exe" set "METAEDITOR=%%~fP\metaeditor64.exe"
            for /d %%P in ("C:\Program Files\*") do if not defined METAEDITOR if exist "%%~fP\metaeditor64.exe" set "METAEDITOR=%%~fP\metaeditor64.exe"
            for /d %%P in ("C:\Program Files (x86)\*") do if not defined METAEDITOR if exist "%%~fP\metaeditor64.exe" set "METAEDITOR=%%~fP\metaeditor64.exe"
            goto :eof

            :detect_data
            set "MT5_DATA="
            set "MT5_HAS_ORIGIN=0"
            if defined APPDATA (
              for /d %%T in ("!APPDATA!\MetaQuotes\Terminal\*") do call :consider_data "%%~fT"
            )
            for /d %%U in ("C:\users\*") do (
              if exist "%%~fU\AppData\Roaming\MetaQuotes\Terminal" (
                for /d %%T in ("%%~fU\AppData\Roaming\MetaQuotes\Terminal\*") do call :consider_data "%%~fT"
              )
            )
            if not defined MT5_DATA if exist "!MT5_DIR!\MQL5\Experts" set "MT5_DATA=!MT5_DIR!"
            goto :eof

            :consider_data
            if not exist "%~1\MQL5" goto :eof
            if not exist "%~1\MQL5\Experts" mkdir "%~1\MQL5\Experts" >nul 2>&1
            if not exist "%~1\MQL5\Experts" goto :eof
            if not exist "%~1\origin.txt" (
              if not defined MT5_DATA set "MT5_DATA=%~1"
              goto :eof
            )
            if "!MT5_HAS_ORIGIN!"=="1" goto :eof
            set "MT5_DATA=%~1"
            set "MT5_HAS_ORIGIN=1"
            goto :eof

            :mirror_file
            rem %1 = source, %2 = destination file name
            set "MF_SRC=%~1"
            set "MF_NAME=%~2"
            if not exist "%MF_SRC%" exit /b 0
            call :mirror_one "!MT5_DATA!" "!MF_SRC!" "!MF_NAME!"
            call :mirror_one "!MT5_DIR!" "!MF_SRC!" "!MF_NAME!"
            if defined APPDATA (
              for /d %%T in ("!APPDATA!\MetaQuotes\Terminal\*") do call :mirror_one "%%~fT" "!MF_SRC!" "!MF_NAME!"
            )
            for /d %%U in ("C:\users\*") do (
              if exist "%%~fU\AppData\Roaming\MetaQuotes\Terminal" (
                for /d %%T in ("%%~fU\AppData\Roaming\MetaQuotes\Terminal\*") do call :mirror_one "%%~fT" "!MF_SRC!" "!MF_NAME!"
              )
            )
            goto :eof

            :mirror_one
            rem %1 = root, %2 = source, %3 = destination file name
            if "%~1"=="" exit /b 0
            if not exist "%~1\MQL5" exit /b 0
            if not exist "%~1\MQL5\Experts" mkdir "%~1\MQL5\Experts" >nul 2>&1
            if not exist "%~1\MQL5\Experts" exit /b 0
            if /i "%~1\MQL5\Experts\%~3"=="%~2" exit /b 0
            copy /Y "%~2" "%~1\MQL5\Experts\%~3" >nul 2>&1
            exit /b 0

            :remove_ex5_all
            set "RX_NAME=%~1"
            del /f /q "D:\mt5ctl\%RX_NAME%" >nul 2>&1
            if defined MT5_DATA del /f /q "!MT5_DATA!\MQL5\Experts\%RX_NAME%" >nul 2>&1
            if defined MT5_DIR del /f /q "!MT5_DIR!\MQL5\Experts\%RX_NAME%" >nul 2>&1
            if defined MT5_DIR del /f /q "!MT5_DIR!\%RX_NAME%" >nul 2>&1
            if defined APPDATA (
              for /d %%T in ("!APPDATA!\MetaQuotes\Terminal\*") do del /f /q "%%~fT\MQL5\Experts\%RX_NAME%" >nul 2>&1
            )
            for /d %%U in ("C:\users\*") do (
              if exist "%%~fU\AppData\Roaming\MetaQuotes\Terminal" (
                for /d %%T in ("%%~fU\AppData\Roaming\MetaQuotes\Terminal\*") do del /f /q "%%~fT\MQL5\Experts\%RX_NAME%" >nul 2>&1
              )
            )
            goto :eof

            :auto_compile_builtin
            set "AC_SRC="
            set "AC_EX5="
            if defined MT5_DATA if exist "!MT5_DATA!\MQL5\Experts" (
              set "AC_SRC=!MT5_DATA!\MQL5\Experts\MT5Control.mq5"
              set "AC_EX5=!MT5_DATA!\MQL5\Experts\MT5Control.ex5"
            )
            if not defined AC_SRC if exist "!MT5_DIR!\MQL5\Experts" (
              set "AC_SRC=!MT5_DIR!\MQL5\Experts\MT5Control.mq5"
              set "AC_EX5=!MT5_DIR!\MQL5\Experts\MT5Control.ex5"
            )
            if not defined AC_SRC goto :eof
            if exist "D:\mt5ctl\MT5Control.mq5" copy /Y "D:\mt5ctl\MT5Control.mq5" "!AC_SRC!" >nul 2>&1
            if not exist "!AC_SRC!" goto :eof
            if exist "!AC_EX5!" copy /Y "!AC_EX5!" "D:\mt5ctl\MT5Control.prev.ex5" >nul 2>&1
            if not exist "D:\mt5ctl\MT5Control.prev.ex5" if exist "D:\mt5ctl\MT5Control.ex5" copy /Y "D:\mt5ctl\MT5Control.ex5" "D:\mt5ctl\MT5Control.prev.ex5" >nul 2>&1
            call :remove_ex5_all "MT5Control.ex5"
            del /f /q "D:\mt5ctl\compile_mt5control.log" >nul 2>&1
            echo [mt5ctl] compiling MT5Control.mq5 with !METAEDITOR! ...
            start "" /wait "!METAEDITOR!" /compile:"!AC_SRC!" /log:"D:\mt5ctl\compile_mt5control.log"
            set "AC_EC=!ERRORLEVEL!"
            call :wait_for_ex5 "!AC_EX5!" "D:\mt5ctl\compile_mt5control.log"
            ping -n 2 127.0.0.1 >nul
            set "AC_FOUND="
            if exist "!AC_EX5!" set "AC_FOUND=!AC_EX5!"
            if not defined AC_FOUND call :find_ex5_builtin "MT5Control.ex5"
            if not defined AC_FOUND goto :ac_failed
            copy /Y "!AC_FOUND!" "D:\mt5ctl\MT5Control.ex5" >nul 2>&1
            call :mirror_file "!AC_FOUND!" "MT5Control.ex5"
            echo [mt5ctl] MT5Control.ex5 ready: !AC_FOUND!
            goto :eof

            :ac_failed
            if exist "D:\mt5ctl\MT5Control.prev.ex5" (
              call :mirror_file "D:\mt5ctl\MT5Control.prev.ex5" "MT5Control.ex5"
              copy /Y "D:\mt5ctl\MT5Control.prev.ex5" "D:\mt5ctl\MT5Control.ex5" >nul 2>&1
              echo [mt5ctl] WARN MT5Control compile failed exit=!AC_EC! - previous ex5 kept
            ) else (
              echo [mt5ctl] WARN MT5Control compile failed exit=!AC_EC!
            )
            goto :eof

            :find_ex5_builtin
            set "AC_FOUND="
            if exist "D:\mt5ctl\%~1" set "AC_FOUND=D:\mt5ctl\%~1"
            if not defined AC_FOUND if exist "!MT5_DIR!\%~1" set "AC_FOUND=!MT5_DIR!\%~1"
            if not defined AC_FOUND if exist "!MT5_DIR!\MQL5\Experts\%~1" set "AC_FOUND=!MT5_DIR!\MQL5\Experts\%~1"
            if not defined AC_FOUND if defined MT5_DATA if exist "!MT5_DATA!\MQL5\Experts\%~1" set "AC_FOUND=!MT5_DATA!\MQL5\Experts\%~1"
            if not defined AC_FOUND if defined MT5_DATA (
              for /f "delims=" %%F in ('dir /b /s /a-d "!MT5_DATA!\%~1" 2^>nul') do if not defined AC_FOUND set "AC_FOUND=%%~fF"
            )
            if not defined AC_FOUND if defined MT5_DIR (
              for /f "delims=" %%F in ('dir /b /s /a-d "!MT5_DIR!\%~1" 2^>nul') do if not defined AC_FOUND set "AC_FOUND=%%~fF"
            )
            if not defined AC_FOUND if defined APPDATA (
              for /f "delims=" %%F in ('dir /b /s /a-d "!APPDATA!\MetaQuotes\Terminal\%~1" 2^>nul') do if not defined AC_FOUND set "AC_FOUND=%%~fF"
            )
            if not defined AC_FOUND for /d %%U in ("C:\users\*") do (
              if not defined AC_FOUND if exist "%%~fU\AppData\Roaming\MetaQuotes\Terminal" (
                for /f "delims=" %%F in ('dir /b /s /a-d "%%~fU\AppData\Roaming\MetaQuotes\Terminal\%~1" 2^>nul') do if not defined AC_FOUND set "AC_FOUND=%%~fF"
              )
            )
            goto :eof

            :wait_for_ex5
            rem %1 = expected ex5, %2 = compile log
            set "WF_N=0"
            :wait_for_ex5_loop
            if exist "%~1" goto :eof
            set /a WF_N+=1
            if !WF_N! GEQ 30 goto :eof
            set "WF_RUN=0"
            tasklist /FI "IMAGENAME eq metaeditor64.exe" 2>nul | find /I "metaeditor64.exe" >nul && set "WF_RUN=1"
            if "!WF_RUN!"=="0" if exist "%~2" goto :eof
            ping -n 2 127.0.0.1 >nul
            goto :wait_for_ex5_loop
            """.trimIndent().lines().joinToString("\r\n", postfix = "\r\n"),
        )
    }

    private fun clearRootDirPreservingHome(rootDir: File) {
        if (rootDir.isDirectory) {
            rootDir.listFiles()?.forEach { file ->
                if (file.isDirectory) {
                    when (file.name) {
                        "home" -> return@forEach
                        "opt" -> {
                            file.listFiles()?.forEach { optChild ->
                                if (optChild.name != "installed-wine") {
                                    FileUtils.delete(optChild)
                                }
                            }
                            return@forEach
                        }
                    }
                }
                FileUtils.delete(file)
            }
        } else {
            rootDir.mkdirs()
        }
    }

    private fun downloadWithRedirects(
        initialUrl: String,
        destFile: File,
        onProgress: (Long, Long) -> Unit,
    ) {
        var currentUrl = initialUrl
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect ($code) without Location")
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code from $currentUrl")
                }
                val total = conn.contentLengthLong
                var downloaded = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            onProgress(downloaded, total)
                        }
                    }
                }
                return
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("Too many redirects")
    }
}
