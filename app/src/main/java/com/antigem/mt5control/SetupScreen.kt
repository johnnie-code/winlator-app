package com.antigem.mt5control

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val BRIDGE_URL = "http://127.0.0.1:8765"

private val QUICK_SERVERS = listOf(
    "Deriv-Demo",
    "XMGlobal-MT5",
    "JustMarkets-Demo2",
)

private data class BrokerInstallerOption(
    val label: String,
    val url: String,
)

private val BROKER_INSTALLERS = listOf(
    BrokerInstallerOption(
        label = "MetaQuotes",
        url = "https://download.mql5.com/cdn/web/metaquotes.software.corp/mt5/mt5setup.exe",
    ),
    BrokerInstallerOption(
        label = "Deriv",
        url = "https://download.mql5.com/cdn/web/deriv.holdings.guernsey/mt5/deriv5setup.exe",
    ),
    BrokerInstallerOption(
        label = "XM",
        url = "https://download.mql5.com/cdn/web/xm.global.limited/mt5/xmglobal5setup.exe",
    ),
    BrokerInstallerOption(
        label = "JustMarkets",
        url = "https://download.mql5.com/cdn/web/just.global.ltd/mt5/justmarkets5setup.exe",
    ),
)

@Composable
fun SetupScreen(
    ui: UiState,
    onShowMessage: (String) -> Unit,
    onOpenAgent: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mt = MaterialTheme.mtColors
    val runtime by RuntimeManager.state.collectAsState()

    LaunchedEffect(Unit) {
        RuntimeManager.refreshStatus(context)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    text = "EMBEDDED SETUP",
                    style = MtType.labelEyebrow,
                    color = mt.secondaryDeep,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Blank phone to EA Online",
                    style = MtType.headlineLg,
                    color = mt.ink,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Wine + Box64 run embedded inside MT5 Control and push state over 127.0.0.1:8765. Demo account only.",
                    style = MtType.bodySm,
                    color = mt.ink2,
                )
            }
        }

        if (!runtime.errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = mt.lossContainer,
                    border = BorderStroke(1.dp, mt.loss.copy(alpha = 0.35f)),
                ) {
                    Text(
                        text = runtime.errorMessage ?: "",
                        style = MtType.bodySm,
                        color = mt.onLossContainer,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }

        // Step 1: Initialize Wine/Box64 Runtime
        item {
            val ready = runtime.runtimeReady
            SetupStepCard(
                stepNumber = 1,
                title = "Initialize Wine/Box64 Runtime",
                done = ready,
                badgeText = when {
                    runtime.initializing -> "UNPACKING"
                    ready -> "READY"
                    else -> "REQUIRED"
                },
            ) {
                Text(
                    text = if (ready) {
                        "Embedded rootfs is unpacked and \"MT5 Desk\" container (#${runtime.containerId ?: "—"}) is provisioned with D:\\mt5ctl."
                    } else {
                        "Unpack the bundled Wine + Box64 rootfs, create the \"MT5 Desk\" container (800×600, Stability preset), and copy EA/watcher scripts."
                    },
                    style = MtType.bodySm,
                    color = mt.ink2,
                )
                if (runtime.initializing) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { runtime.initProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${runtime.statusMessage ?: "Initializing…"} (${(runtime.initProgress * 100).toInt()}%)",
                        style = MtType.caption,
                        color = mt.ink3,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { RuntimeManager.initializeRuntime(context) },
                        enabled = !runtime.initializing,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = when {
                                runtime.initializing -> "Initializing…"
                                ready -> "Re-verify Runtime"
                                else -> "Initialize Runtime"
                            },
                            style = MtType.buttonMd,
                        )
                    }
                    OutlinedButton(
                        onClick = { RuntimeManager.openWinlatorConsole(context) },
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.4.dp, mt.outlineStrong),
                    ) {
                        Text("Console", style = MtType.buttonMd, color = mt.ink)
                    }
                }
            }
        }

        // Step 2: Download MT5 Installer
        item {
            val downloaded = runtime.installerDownloaded
            SetupStepCard(
                stepNumber = 2,
                title = "Download MT5 Installer",
                done = downloaded,
                badgeText = when {
                    runtime.downloadingInstaller -> "DOWNLOADING"
                    downloaded -> "READY"
                    else -> "STEP 2"
                },
            ) {
                Text(
                    text = if (downloaded) {
                        "mt5setup.exe is ready in D:\\mt5setup.exe. Launching the terminal will auto-install to C:\\MT5 on first run."
                    } else {
                        "Pick a broker to download mt5setup.exe directly into the container workspace (D:\\mt5setup.exe):"
                    },
                    style = MtType.bodySm,
                    color = mt.ink2,
                )
                if (runtime.downloadingInstaller) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { runtime.downloadProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${runtime.statusMessage ?: "Downloading…"} (${(runtime.downloadProgress * 100).toInt()}%)",
                        style = MtType.caption,
                        color = mt.ink3,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BROKER_INSTALLERS.take(2).forEach { broker ->
                            BrokerDownloadButton(
                                label = broker.label,
                                enabled = !runtime.downloadingInstaller,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    RuntimeManager.downloadMt5Installer(
                                        context = context,
                                        url = broker.url,
                                        brokerLabel = broker.label,
                                    )
                                },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BROKER_INSTALLERS.drop(2).forEach { broker ->
                            BrokerDownloadButton(
                                label = broker.label,
                                enabled = !runtime.downloadingInstaller,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    RuntimeManager.downloadMt5Installer(
                                        context = context,
                                        url = broker.url,
                                        brokerLabel = broker.label,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        item {
            VpsCard(onShowMessage = onShowMessage)
        }

        if (onOpenAgent != null) {
            item {
                val apiStatus by AgentApiServer.state.collectAsState()
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp,
                    accentGlow = apiStatus.running,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AGENT API",
                                style = MtType.labelEyebrow,
                                color = mt.secondaryDeep,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Connect any AI or agent",
                                style = MtType.titleMd,
                                color = mt.ink,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (apiStatus.running) {
                                    "Gateway live on ${apiStatus.localUrl.removePrefix("http://")}"
                                } else {
                                    "Token-protected endpoint for building, backtesting and running bots"
                                },
                                style = MtType.bodySm,
                                color = mt.ink2,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onOpenAgent,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonPalette.Crimson,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text("Open", style = MtType.labelBadge, color = Color.White)
                        }
                    }
                }
            }
        }

        // Broker Account (Saved Accounts + Quick Switch)
        item {
            val currentCreds = runtime.brokerCredentials
            BrokerAccountsCard(
                saved = currentCreds,
                profiles = runtime.brokerProfiles,
                onActivate = { profile ->
                    val label = profile.name.ifBlank { "${profile.login} @ ${profile.server}" }
                    val alreadyActive = isSameBrokerAccount(
                        currentCreds.login,
                        currentCreds.server,
                        profile.login,
                        profile.server,
                    )
                    RuntimeManager.activateBrokerProfile(context, profile)
                    onShowMessage(
                        if (alreadyActive) {
                            "Refreshed active account: $label — startup.ini rewritten"
                        } else if (runtime.runtimeRunning) {
                            "Switched active account to $label — MT5 is reconnecting automatically"
                        } else {
                            "Active account set to $label — MT5 will auto-login on launch"
                        },
                    )
                },
                onSave = { editing, name, login, password, server ->
                    val cleanLogin = login.trim()
                    val cleanServer = server.trim()
                    RuntimeManager.saveBrokerProfile(context, name, cleanLogin, password, cleanServer)
                    val newId = "${cleanLogin}_${cleanServer}".lowercase()
                    // Editing login/server changes the derived profile id; drop the stale entry so it doesn't linger.
                    if (editing != null && editing.id != newId) {
                        RuntimeManager.deleteBrokerProfile(context, editing.id)
                    }
                    val savedProfile = RuntimeManager.state.value.brokerProfiles
                        .firstOrNull { it.id == newId && it.login.equals(cleanLogin, ignoreCase = true) && it.server.equals(cleanServer, ignoreCase = true) }
                        ?: BrokerProfile(
                            id = newId,
                            name = name.trim().ifBlank { "$cleanLogin @ $cleanServer" },
                            login = cleanLogin,
                            password = password,
                            server = cleanServer,
                        )
                    RuntimeManager.activateBrokerProfile(context, savedProfile)
                    val label = savedProfile.name.ifBlank { "$cleanLogin @ $cleanServer" }
                    onShowMessage(
                        if (runtime.runtimeRunning) {
                            "Saved & activated account: $label — MT5 is reconnecting automatically"
                        } else {
                            "Saved & activated account: $label — MT5 will auto-login on launch"
                        },
                    )
                },
                onDelete = { profile ->
                    val label = profile.name.ifBlank { "${profile.login} @ ${profile.server}" }
                    val wasActive = isSameBrokerAccount(
                        currentCreds.login,
                        currentCreds.server,
                        profile.login,
                        profile.server,
                    )
                    RuntimeManager.deleteBrokerProfile(context, profile.id)
                    if (wasActive) {
                        RuntimeManager.saveBrokerCredentials(context, "", "", "")
                        onShowMessage("Deleted $label and cleared auto-login")
                    } else {
                        onShowMessage("Deleted saved account $label")
                    }
                },
                onClear = {
                    RuntimeManager.saveBrokerCredentials(context, "", "", "")
                    onShowMessage("Auto-login credentials cleared")
                },
            )
        }

        // Step 3: Launch Embedded MT5 Terminal + copy bridge URL
        item {
            val pcRunning = runtime.runtimeRunning
            SetupStepCard(
                stepNumber = 3,
                title = "Launch Embedded MT5 Terminal",
                done = ui.online || pcRunning,
                badgeText = if (pcRunning || ui.online) "RUNNING" else "STEP 3",
            ) {
                Button(
                    onClick = {
                        if (pcRunning) {
                            if (!RuntimeManager.resumeMt5Terminal(context)) {
                                onShowMessage("PC session is not running")
                            }
                        } else {
                            val launched = RuntimeManager.launchMt5Terminal(context)
                            if (!launched) {
                                onShowMessage("Initialize Wine/Box64 runtime first (Step 1)")
                            }
                        }
                    },
                    enabled = (pcRunning || runtime.runtimeReady) && !runtime.initializing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (pcRunning) CrimsonPalette.Ember else MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(if (pcRunning) "Continue PC" else "Launch MT5 Terminal", style = MtType.buttonMd)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "In MT5: Tools → Options → Expert Advisors → tick Allow WebRequest for listed URL and add:",
                    style = MtType.bodySm,
                    color = mt.ink2,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(11.dp),
                    color = mt.logBackground,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = BRIDGE_URL,
                            style = MtType.numericSm,
                            color = mt.logAccent,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("MT5 Bridge URL", BRIDGE_URL))
                                onShowMessage("Copied $BRIDGE_URL")
                            },
                        ) {
                            CopyIcon(color = mt.logOk, size = 16.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy", style = MtType.buttonMd, color = mt.logOk)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Then open MetaEditor (F4) → compile D:\\mt5ctl\\MT5Control.mq5 (F7), attach to a chart, tick Allow Algo Trading, and ensure toolbar Algo Trading is green.",
                    style = MtType.bodySm,
                    color = mt.ink3,
                )
                Spacer(modifier = Modifier.height(4.dp))
                var webRequestFixMsg by remember { mutableStateOf<String?>(null) }
                TextButton(
                    onClick = {
                        val fixed = RuntimeManager.repairMt5WebRequestPermission(context)
                        val msg = when {
                            fixed <= 0 ->
                                "Open MT5 once, then run auto-fix (or add the URL manually)."
                            pcRunning ->
                                "MT5 WebRequest permission written for $fixed terminal(s) — restart MT5 (Stop then Launch) to apply."
                            else ->
                                "MT5 WebRequest permission written for $fixed terminal(s) — restart MT5 to apply."
                        }
                        webRequestFixMsg = msg
                        onShowMessage(msg)
                    },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "Auto-Fix MT5 WebRequest Permission",
                        style = MtType.buttonMd,
                        color = mt.logOk,
                    )
                }
                webRequestFixMsg?.let { msg ->
                    Text(
                        text = msg,
                        style = MtType.bodySm,
                        color = mt.ink2,
                    )
                }
            }
        }

        // Step 4: Live EA Connection indicator
        item {
            val connected = ui.online
            val snap = ui.snapshot
            SetupStepCard(
                stepNumber = 4,
                title = "Live EA connection",
                done = connected,
                badgeText = if (connected) "CONNECTED" else "WAITING",
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (connected) mt.profitContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.2.dp,
                        if (connected) mt.successContainerBorder else mt.divider,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(if (connected) mt.online else mt.ink3),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (connected) {
                                    "EA Online — bridge receiving heartbeats"
                                } else {
                                    "Waiting for EA on 127.0.0.1:8765…"
                                },
                                style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                                color = if (connected) mt.onProfitContainer else mt.ink,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val detail = if (connected && snap != null) {
                                val eaName = snap.ea.name.ifBlank { "MT5Control" }
                                val sym = snap.ea.symbol.ifBlank { "—" }
                                val tf = snap.ea.timeframe.removePrefix("PERIOD_").ifBlank { "—" }
                                "$eaName · $sym $tf · #${snap.account.login}"
                            } else {
                                "Automatically turns green when BridgeService receives /api/state or /heartbeat."
                            }
                            Text(
                                text = detail,
                                style = MtType.bodySm,
                                color = if (connected) mt.onProfitContainer else mt.ink3,
                            )
                        }
                    }
                }
            }
        }

        item {
            val updaterState by AppUpdater.state.collectAsState()
            OutlinedButton(
                onClick = {
                    AppUpdater.checkForUpdate(manual = true) { upToDate ->
                        if (upToDate) {
                            onShowMessage("MT5 Control is up to date (v${com.winlator.BuildConfig.VERSION_NAME})")
                        }
                    }
                },
                enabled = !updaterState.checking,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.2.dp, mt.outlineStrong),
            ) {
                Text(
                    text = if (updaterState.checking) "Checking for Updates…" else "Check for App Updates",
                    style = MtType.buttonMd,
                    color = mt.ink,
                )
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

private fun isSameBrokerAccount(
    loginA: String,
    serverA: String,
    loginB: String,
    serverB: String,
): Boolean = loginA.isNotBlank() && serverA.isNotBlank() &&
    loginA.trim().equals(loginB.trim(), ignoreCase = true) &&
    serverA.trim().equals(serverB.trim(), ignoreCase = true)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrokerAccountsCard(
    saved: BrokerCredentials,
    profiles: List<BrokerProfile>,
    onActivate: (BrokerProfile) -> Unit,
    onSave: (BrokerProfile?, String, String, String, String) -> Unit,
    onDelete: (BrokerProfile) -> Unit,
    onClear: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val configured = saved.login.isNotBlank() && saved.server.isNotBlank()

    var editingId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<BrokerProfile?>(null) }

    val editingProfile = editingId?.let { id -> profiles.firstOrNull { it.id == id } }
    val orderedProfiles = remember(profiles, saved.login, saved.server) {
        profiles.sortedByDescending { isSameBrokerAccount(saved.login, saved.server, it.login, it.server) }
    }
    val activeProfile = profiles.firstOrNull {
        isSameBrokerAccount(saved.login, saved.server, it.login, it.server)
    }
    val activeLabel = activeProfile?.name?.takeIf { it.isNotBlank() } ?: "${saved.login} @ ${saved.server}"

    LaunchedEffect(profiles, editingId) {
        if (editingId != null && profiles.none { it.id == editingId }) {
            editingId = null
        }
    }

    fun resetForm() {
        editingId = null
        name = ""
        login = ""
        password = ""
        server = ""
        formError = null
    }

    GlassCard(
        cornerRadius = 20.dp,
        accentGlow = configured || profiles.isNotEmpty(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "MT5 Accounts",
                style = MtType.titleMd,
                color = mt.ink,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = CircleShape,
                color = if (configured) mt.profitContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.height(22.dp),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when {
                            configured -> "ACTIVE"
                            profiles.isNotEmpty() -> "${profiles.size} SAVED"
                            else -> "NONE"
                        },
                        style = MtType.labelChip,
                        color = if (configured) mt.profit else mt.ink2,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Save each MT5 login as a named account and switch with one tap. The active account is written to D:\\mt5ctl\\startup.ini so MT5 logs in automatically with Expert Advisors & WebRequest enabled. Demo accounts only.",
            style = MtType.bodySm,
            color = mt.ink2,
        )
        Spacer(modifier = Modifier.height(12.dp))

        // Active account summary
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = if (configured) mt.profitContainer else MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(
                if (configured) 1.2.dp else 1.dp,
                if (configured) mt.successContainerBorder else mt.divider,
            ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (configured) {
                    CheckIcon(color = mt.profit, size = 16.dp)
                } else {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(mt.ink3),
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (configured) "ACTIVE ACCOUNT" else "NO ACTIVE ACCOUNT",
                        style = MtType.labelEyebrow,
                        color = if (configured) mt.profit else mt.ink2,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (configured) activeLabel else "Select or add an MT5 account below",
                        style = MtType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                        color = mt.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (configured) {
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = "Login ${saved.login.trim()} · ${saved.server.trim()}",
                            style = MtType.caption,
                            color = mt.ink2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (configured) {
                    TextButton(
                        onClick = {
                            resetForm()
                            onClear()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("Clear", style = MtType.buttonMd, color = mt.ink2)
                    }
                }
            }
        }

        // Saved accounts list
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "SAVED ACCOUNTS (${profiles.size})",
                style = MtType.labelEyebrow,
                color = mt.secondaryDeep,
                modifier = Modifier.weight(1f),
            )
            if (editingId != null) {
                TextButton(
                    onClick = { resetForm() },
                    modifier = Modifier.height(30.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text("Cancel edit", style = MtType.buttonMd, color = mt.ink2)
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        if (orderedProfiles.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, mt.divider),
            ) {
                Text(
                    text = "No accounts saved yet. Fill in the form below to save your first MT5 account.",
                    style = MtType.bodySm,
                    color = mt.ink2,
                    modifier = Modifier.padding(12.dp),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                orderedProfiles.forEach { profile ->
                    BrokerProfileRow(
                        profile = profile,
                        active = isSameBrokerAccount(saved.login, saved.server, profile.login, profile.server),
                        editing = editingId == profile.id,
                        onSwitch = { onActivate(profile) },
                        onEdit = {
                            editingId = profile.id
                            name = profile.name
                            login = profile.login
                            password = profile.password
                            server = profile.server
                            formError = null
                        },
                        onDelete = { pendingDelete = profile },
                    )
                }
            }
        }

        // Add / edit form
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = if (editingProfile != null) "EDIT ACCOUNT" else "ADD ACCOUNT",
            style = MtType.labelEyebrow,
            color = mt.secondaryDeep,
        )
        if (editingProfile != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Editing: ${
                    editingProfile.name.ifBlank { "${editingProfile.login} @ ${editingProfile.server}" }
                }",
                style = MtType.caption,
                color = mt.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Account name (optional)") },
            placeholder = { Text("e.g. Deriv Demo #1", style = MtType.bodySm) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = login,
            onValueChange = { login = it },
            label = { Text("Login") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = server,
            onValueChange = { server = it },
            label = { Text("Server") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            QUICK_SERVERS.forEach { preset ->
                FilterChip(
                    selected = server.equals(preset, ignoreCase = true),
                    onClick = { server = preset },
                    label = { Text(preset, style = MtType.caption) },
                )
            }
        }
        if (formError != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = formError ?: "",
                style = MtType.caption,
                color = mt.loss,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                val cleanLogin = login.trim()
                val cleanServer = server.trim()
                if (cleanLogin.isBlank() || cleanServer.isBlank()) {
                    formError = "Login and server are required."
                } else {
                    onSave(editingProfile, name, cleanLogin, password, cleanServer)
                    resetForm()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Text(
                text = if (editingProfile != null) "Save Changes & Switch to Account" else "Save Account & Switch",
                style = MtType.buttonMd,
            )
        }
    }

    pendingDelete?.let { target ->
        val targetActive = isSameBrokerAccount(saved.login, saved.server, target.login, target.server)
        val targetLabel = target.name.ifBlank { "${target.login} @ ${target.server}" }
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = CrimsonPalette.GlassSurfaceSolid,
            titleContentColor = CrimsonPalette.TextPrimary,
            textContentColor = CrimsonPalette.TextSecondary,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Delete saved account?",
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text(
                    text = buildString {
                        append("Remove \"$targetLabel\" (${target.login} @ ${target.server}) from saved MT5 accounts?")
                        if (targetActive) {
                            append(" This is the active account, so auto-login will be cleared too.")
                        }
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDelete = null
                        if (editingId == target.id) resetForm()
                        onDelete(target)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonPalette.LossRed,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Delete", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = CrimsonPalette.Ember)
                }
            },
        )
    }
}

@Composable
private fun BrokerProfileRow(
    profile: BrokerProfile,
    active: Boolean,
    editing: Boolean,
    onSwitch: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val shape = RoundedCornerShape(14.dp)
    val displayName = profile.name.ifBlank { "${profile.login} @ ${profile.server}" }
    val borderColor = when {
        active -> mt.profit
        editing -> mt.secondaryDeep
        else -> mt.divider
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(enabled = !active, onClick = onSwitch),
        shape = shape,
        color = if (active) mt.profitContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(if (active) 1.4.dp else 1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                        color = mt.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Login ${profile.login} · ${profile.server}",
                        style = MtType.caption,
                        color = mt.ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (profile.password.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Password saved",
                            style = MtType.caption,
                            color = mt.ink3,
                            maxLines = 1,
                        )
                    }
                }
                if (active) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = mt.profit,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CheckIcon(color = mt.onProfit, size = 11.dp)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("ACTIVE", style = MtType.labelChip, color = mt.onProfit)
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        active -> "Auto-login active"
                        editing -> "Editing…"
                        else -> "Tap card to switch"
                    },
                    style = MtType.caption,
                    color = when {
                        active -> mt.profit
                        editing -> mt.secondaryDeep
                        else -> mt.ink3
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.height(32.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text("Edit", style = MtType.buttonMd, color = mt.secondaryDeep)
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(32.dp),
                ) {
                    TrashIcon(color = mt.ink2, size = 16.dp)
                }
            }
        }
    }
}

@Composable
private fun TrashIcon(color: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.7.dp.toPx()
        // Lid and handle
        drawLine(color, Offset(w * 0.16f, h * 0.28f), Offset(w * 0.84f, h * 0.28f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.40f, h * 0.28f), Offset(w * 0.42f, h * 0.14f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.60f, h * 0.28f), Offset(w * 0.58f, h * 0.14f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.42f, h * 0.14f), Offset(w * 0.58f, h * 0.14f), strokeWidth = sw, cap = StrokeCap.Round)
        // Can body
        val body = Path().apply {
            moveTo(w * 0.24f, h * 0.28f)
            lineTo(w * 0.29f, h * 0.86f)
            lineTo(w * 0.71f, h * 0.86f)
            lineTo(w * 0.76f, h * 0.28f)
        }
        drawPath(body, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Slits
        drawLine(color, Offset(w * 0.43f, h * 0.42f), Offset(w * 0.45f, h * 0.72f), strokeWidth = sw * 0.9f, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.57f, h * 0.42f), Offset(w * 0.55f, h * 0.72f), strokeWidth = sw * 0.9f, cap = StrokeCap.Round)
    }
}

@Composable
private fun SetupStepCard(
    stepNumber: Int,
    title: String,
    done: Boolean,
    badgeText: String,
    content: @Composable () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    GlassCard(
        cornerRadius = 20.dp,
        accentGlow = done,
        contentPadding = PaddingValues(16.dp),
    ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (done) mt.profitContainer else MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) {
                        CheckIcon(color = mt.profit, size = 15.dp)
                    } else {
                        Text(
                            text = stepNumber.toString(),
                            style = MtType.labelBadge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MtType.titleMd,
                    color = mt.ink,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = CircleShape,
                    color = if (done) mt.profitContainer else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.height(22.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = badgeText,
                            style = MtType.labelChip,
                            color = if (done) mt.profit else mt.ink2,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
    }
}

@Composable
private fun BrokerDownloadButton(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.2.dp, mt.outlineStrong),
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Text(
            text = label,
            style = MtType.buttonMd.copy(fontSize = 12.5.sp),
            color = mt.ink,
            maxLines = 1,
        )
    }
}
