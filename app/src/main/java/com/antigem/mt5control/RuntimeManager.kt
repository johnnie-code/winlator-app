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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(RuntimeState())
    val state: StateFlow<RuntimeState> = _state.asStateFlow()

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
            _state.update {
                it.copy(
                    runtimeReady = rfsOk && container != null,
                    runtimeRunning = XServerDisplayActivity.isRunning(),
                    containerId = container?.id,
                    installerDownloaded = installerOk,
                    brokerCredentials = creds,
                    brokerProfiles = profiles,
                )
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
        saveBrokerCredentials(context, profile.login, profile.password, profile.server)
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

    fun launchMt5Terminal(context: Context): Boolean {
        val appCtx = context.applicationContext
        ensureBackgroundProtection(appCtx)
        val rootFS = RootFS.find(appCtx)
        if (!rootFS.isValid || rootFS.version < RootFSInstaller.LATEST_VERSION) {
            return false
        }
        val workspaceDir = getWorkspaceDir(appCtx)
        provisionWorkspaceAssets(appCtx, workspaceDir)

        val manager = ContainerManager(appCtx)
        val container = findDeskContainer(manager) ?: return false

        val hasInstalledMt5 = findTerminalInContainer(container)
        val hasInstaller = getInstallerFile(appCtx).let { it.isFile && it.length() > 100_000L }
        if (!hasInstalledMt5 && !hasInstaller) {
            downloadMt5Installer(appCtx, DEFAULT_INSTALLER_URL, "MetaQuotes")
            return false
        }

        val intent = Intent(context, XServerDisplayActivity::class.java).apply {
            putExtra("container_id", container.id)
            putExtra("exec_path", getStartScriptFile(appCtx).absolutePath)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        _state.update { it.copy(runtimeRunning = true) }
        return true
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
            val expectedDrives = "D:${workspaceDir.absolutePath}"
            if (existing.drives != expectedDrives) {
                existing.drives = expectedDrives
                existing.saveData()
            }
            return existing
        }

        val data = JSONObject().apply {
            put("name", CONTAINER_NAME)
            put("screenSize", "800x600")
            put("box64Preset", Box64Preset.STABILITY)
            put("startupSelection", Container.STARTUP_SELECTION_ESSENTIAL.toInt())
            put("drives", "D:${workspaceDir.absolutePath}")
            put("wincomponents", Container.DEFAULT_WINCOMPONENTS)
        }
        return manager.createContainer(data)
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
            setlocal enabledelayedexpansion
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
            if defined MT5_DIR (
              if not exist "!MT5_DIR!\MQL5\Experts" mkdir "!MT5_DIR!\MQL5\Experts"
              if exist "D:\mt5ctl\MT5Control.mq5" copy /Y "D:\mt5ctl\MT5Control.mq5" "!MT5_DIR!\MQL5\Experts\" >nul
              if exist "D:\mt5ctl\MT5Control.ex5" copy /Y "D:\mt5ctl\MT5Control.ex5" "!MT5_DIR!\MQL5\Experts\" >nul
              if exist "!MT5_DIR!\metaeditor64.exe" (
                if not exist "!MT5_DIR!\MQL5\Experts\MT5Control.ex5" (
                  start /wait "" "!MT5_DIR!\metaeditor64.exe" /compile:"!MT5_DIR!\MQL5\Experts\MT5Control.mq5"
                )
              )
              set "MT5_DATA_DIR="
              for /d %%D in ("%APPDATA%\MetaQuotes\Terminal\*") do (
                if exist "%%~fD\MQL5\Experts" (
                  if not defined MT5_DATA_DIR set "MT5_DATA_DIR=%%~fD"
                  if exist "D:\mt5ctl\MT5Control.mq5" copy /Y "D:\mt5ctl\MT5Control.mq5" "%%~fD\MQL5\Experts\" >nul
                  if exist "!MT5_DIR!\MQL5\Experts\MT5Control.ex5" (
                    copy /Y "!MT5_DIR!\MQL5\Experts\MT5Control.ex5" "%%~fD\MQL5\Experts\" >nul
                  ) else if exist "D:\mt5ctl\MT5Control.ex5" (
                    copy /Y "D:\mt5ctl\MT5Control.ex5" "%%~fD\MQL5\Experts\" >nul
                  )
                )
              )
              if not defined MT5_DATA_DIR set "MT5_DATA_DIR=!MT5_DIR!"
              > "D:\mt5ctl\config.bat" (
                echo(@echo off
                echo(set "MT5_DATA=!MT5_DATA_DIR!"
                echo(set "TERMINAL=!MT5_DIR!\terminal64.exe"
                echo(set "METAEDITOR=!MT5_DIR!\metaeditor64.exe"
                echo(set "RESTART_TERMINAL=1"
              )
              if exist "D:\mt5ctl\watch.bat" (
                start "" /min "D:\mt5ctl\watch.bat"
              )
              if exist "D:\mt5ctl\startup.ini" (
                start /wait "" "!MT5_DIR!\terminal64.exe" /config:"D:\mt5ctl\startup.ini"
              ) else (
                start /wait "" "!MT5_DIR!\terminal64.exe"
              )
            ) else (
              echo MetaTrader 5 is not installed yet. Download the installer in Setup first, or run it from D:\.
              start /wait "" "C:\windows\wfm.exe"
            )
            goto :eof

            :find_mt5
            set "MT5_DIR="
            if exist "C:\MT5\terminal64.exe" set "MT5_DIR=C:\MT5"
            if not defined MT5_DIR if exist "%ProgramFiles%\MetaTrader 5\terminal64.exe" set "MT5_DIR=%ProgramFiles%\MetaTrader 5"
            if not defined MT5_DIR (
              for /d %%P in ("%ProgramFiles%\*") do (
                if not defined MT5_DIR if exist "%%~fP\terminal64.exe" set "MT5_DIR=%%~fP"
              )
            )
            if not defined MT5_DIR if defined ProgramFiles(x86) (
              for /d %%P in ("%ProgramFiles(x86)%\*") do (
                if not defined MT5_DIR if exist "%%~fP\terminal64.exe" set "MT5_DIR=%%~fP"
              )
            )
            goto :eof
            """.trimIndent() + "\r\n",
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
