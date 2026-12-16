package com.antigem.mt5control

import android.content.Context
import android.content.Intent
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
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

data class RuntimeState(
    val runtimeReady: Boolean = false,
    val initializing: Boolean = false,
    val initProgress: Float = 0f,
    val containerId: Int? = null,
    val installerDownloaded: Boolean = false,
    val downloadingInstaller: Boolean = false,
    val downloadProgress: Float = 0f,
    val selectedBroker: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

object RuntimeManager {
    private const val CONTAINER_NAME = "MT5 Desk"
    private const val INSTALLER_FILENAME = "mt5setup.exe"
    private const val START_BAT_FILENAME = "start_mt5.bat"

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
            val rootFS = RootFS.find(appCtx)
            val rfsOk = rootFS.isValid && rootFS.version >= RootFSInstaller.LATEST_VERSION
            val container = if (rfsOk) findDeskContainer(ContainerManager(appCtx)) else null
            val installerOk = getInstallerFile(appCtx).let { it.isFile && it.length() > 100_000L }
            _state.update {
                it.copy(
                    runtimeReady = rfsOk && container != null,
                    containerId = container?.id,
                    installerDownloaded = installerOk,
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = "Runtime check failed: ${e.message}") }
        }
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
        val rootFS = RootFS.find(appCtx)
        if (!rootFS.isValid || rootFS.version < RootFSInstaller.LATEST_VERSION) {
            return false
        }
        val workspaceDir = getWorkspaceDir(appCtx)
        provisionWorkspaceAssets(appCtx, workspaceDir)

        val manager = ContainerManager(appCtx)
        val container = findDeskContainer(manager) ?: return false

        val intent = Intent(context, XServerDisplayActivity::class.java).apply {
            putExtra("container_id", container.id)
            putExtra("exec_path", getStartScriptFile(appCtx).absolutePath)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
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

        val startBat = File(workspaceDir, START_BAT_FILENAME)
        startBat.writeText(
            """
            @echo off
            if not exist "C:\MT5\terminal64.exe" (
              if exist "D:\$INSTALLER_FILENAME" (
                start /wait "" "D:\$INSTALLER_FILENAME" /auto /path:"C:\MT5"
              )
            )
            if exist "D:\mt5ctl\watch.bat" (
              start "MT5Control Watcher" cmd /c "D:\mt5ctl\watch.bat"
            )
            if exist "C:\MT5\terminal64.exe" (
              start "" "C:\MT5\terminal64.exe"
            )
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
