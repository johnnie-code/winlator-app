package com.antigem.mt5control

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.winlator.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionName: String,
    val summary: String,
    val bullets: List<String>,
    val downloadUrl: String,
)

data class UpdaterState(
    val checking: Boolean = false,
    val updateInfo: UpdateInfo? = null,
    val downloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val errorMessage: String? = null,
    val dismissed: Boolean = false,
)

object AppUpdater {
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/johnnie-code/winlator-app/releases/latest"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(UpdaterState())
    val state: StateFlow<UpdaterState> = _state.asStateFlow()

    @Volatile
    private var checkedOnLaunch = false

    fun checkForUpdate(
        manual: Boolean = false,
        onUpToDate: ((Boolean) -> Unit)? = null,
    ) {
        if (!manual && checkedOnLaunch) return
        if (_state.value.checking) return
        checkedOnLaunch = true

        _state.update { it.copy(checking = true, errorMessage = null) }

        scope.launch {
            try {
                val jsonText = fetchText(LATEST_RELEASE_URL)
                val json = JSONObject(jsonText)
                val tag = json.optString("tag_name", "").trim()
                val remoteVersion = tag.removePrefix("v").removePrefix("V").trim()
                val localVersion = BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V").trim()

                val assets = json.optJSONArray("assets")
                var apkUrl = ""
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", "")
                            if (apkUrl.isNotBlank()) break
                        }
                    }
                }

                if (remoteVersion.isNotBlank() && apkUrl.isNotBlank() && isNewerVersion(remoteVersion, localVersion)) {
                    val body = json.optString("body", "")
                    val (summary, bullets) = parseReleaseBody(body, remoteVersion)
                    _state.update {
                        it.copy(
                            checking = false,
                            updateInfo = UpdateInfo(
                                versionName = remoteVersion,
                                summary = summary,
                                bullets = bullets,
                                downloadUrl = apkUrl,
                            ),
                            dismissed = false,
                            errorMessage = null,
                        )
                    }
                    if (onUpToDate != null) {
                        withContext(Dispatchers.Main) { onUpToDate(false) }
                    }
                } else {
                    _state.update { it.copy(checking = false, errorMessage = null) }
                    if (onUpToDate != null) {
                        withContext(Dispatchers.Main) { onUpToDate(true) }
                    }
                }
            } catch (_: Exception) {
                // Silent on network failure
                _state.update { it.copy(checking = false) }
            }
        }
    }

    fun dismiss() {
        _state.update { it.copy(dismissed = true, errorMessage = null) }
    }

    fun downloadAndInstall(context: Context) {
        val info = _state.value.updateInfo ?: return
        if (_state.value.downloading) return
        val appCtx = context.applicationContext

        _state.update {
            it.copy(
                downloading = true,
                downloadProgress = 0f,
                errorMessage = null,
            )
        }

        scope.launch {
            val updatesDir = File(appCtx.filesDir, "updates").apply { mkdirs() }
            val outFile = File(updatesDir, "mt5-control-update.apk")
            val partFile = File(updatesDir, "mt5-control-update.apk.part")
            try {
                downloadWithRedirects(info.downloadUrl, partFile) { read, total ->
                    val pct = if (total > 0L) (read.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    _state.update { it.copy(downloadProgress = pct) }
                }
                if (partFile.length() < 100_000L) {
                    throw IllegalStateException("Downloaded APK is incomplete")
                }
                if (outFile.exists()) outFile.delete()
                if (!partFile.renameTo(outFile)) {
                    partFile.copyTo(outFile, overwrite = true)
                    partFile.delete()
                }

                _state.update { it.copy(downloading = false, downloadProgress = 1f) }

                val uri = FileProvider.getUriForFile(appCtx, "com.winlator.FileProvider", outFile)
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                withContext(Dispatchers.Main) {
                    appCtx.startActivity(installIntent)
                }
            } catch (e: Exception) {
                partFile.delete()
                _state.update {
                    it.copy(
                        downloading = false,
                        downloadProgress = 0f,
                        errorMessage = e.message ?: "Download failed",
                    )
                }
            }
        }
    }

    internal fun isNewerVersion(remote: String, local: String): Boolean {
        val rParts = remote.split(".").map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val lParts = local.split(".").map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }

    private fun parseReleaseBody(body: String, version: String): Pair<String, List<String>> {
        val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val bullets = mutableListOf<String>()
        val prose = mutableListOf<String>()
        for (line in lines) {
            when {
                line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ") -> {
                    val cleaned = line.drop(2).trim()
                        .removePrefix("[")
                        .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
                    if (cleaned.isNotBlank() && bullets.size < 5) {
                        bullets.add(cleaned)
                    }
                }
                !line.startsWith("#") && !line.startsWith("<!--") -> {
                    if (prose.isEmpty()) prose.add(line)
                }
            }
        }
        val summary = prose.firstOrNull()
            ?: "A new build of MT5 Control (v$version) is ready with the latest fixes and improvements."
        val finalBullets = if (bullets.isNotEmpty()) {
            bullets
        } else {
            listOf(
                "Updated MT5Control Expert Advisor & Wine runtime",
                "Stability and background execution improvements",
                "Latest bug fixes from main branch",
            )
        }
        return summary to finalBullets
    }

    private fun fetchText(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "MT5-Control-Updater")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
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
                connectTimeout = 15_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "MT5-Control-Updater")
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
                    throw IllegalStateException("HTTP $code")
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
