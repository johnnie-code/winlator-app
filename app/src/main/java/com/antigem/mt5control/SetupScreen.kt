package com.antigem.mt5control

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
    val runtime by RuntimeManager.state.collectAsState()

    LaunchedEffect(Unit) {
        RuntimeManager.refreshStatus(context)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Text(
                    text = "KURENAI · SETUP",
                    style = MtType.labelEyebrow,
                    color = CrimsonPalette.Crimson,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Blank phone to EA Online",
                    style = MtType.headlineMd,
                    color = CrimsonPalette.TextPrimary,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Wine + Box64 run embedded inside Kurenai and push state over 127.0.0.1:8765. Demo account only.",
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                )
            }
        }

        if (!runtime.errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = CrimsonPalette.LossContainer,
                    border = BorderStroke(1.dp, CrimsonPalette.LossRed.copy(alpha = 0.35f)),
                ) {
                    Text(
                        text = runtime.errorMessage ?: "",
                        style = MtType.bodySm,
                        color = MaterialTheme.mtColors.onLossContainer,
                        modifier = Modifier.padding(10.dp),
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
                badgeAccent = when {
                    runtime.initializing -> CrimsonPalette.Amber
                    ready -> CrimsonPalette.Emerald
                    else -> null
                },
            ) {
                Text(
                    text = if (ready) {
                        "Embedded rootfs is unpacked and \"MT5 Desk\" container (#${runtime.containerId ?: "—"}) is provisioned with D:\\mt5ctl."
                    } else {
                        "Unpack the bundled Wine + Box64 rootfs, create the \"MT5 Desk\" container (800×600, Stability preset), and copy EA/watcher scripts."
                    },
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                )
                if (runtime.initializing) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { runtime.initProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = CrimsonPalette.Crimson,
                        trackColor = CrimsonPalette.Ink3,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${runtime.statusMessage ?: "Initializing…"} (${(runtime.initProgress * 100).toInt()}%)",
                        style = MtType.caption,
                        color = CrimsonPalette.TextMuted,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PrimaryButton(
                        text = when {
                            runtime.initializing -> "Initializing…"
                            ready -> "Re-verify Runtime"
                            else -> "Initialize Runtime"
                        },
                        onClick = { RuntimeManager.initializeRuntime(context) },
                        enabled = !runtime.initializing,
                        modifier = Modifier.weight(1f),
                        height = 38.dp,
                        haptic = true,
                    )
                    OutlineButton(
                        text = "Console",
                        onClick = { RuntimeManager.openWinlatorConsole(context) },
                        height = 38.dp,
                    )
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
                badgeAccent = when {
                    runtime.downloadingInstaller -> CrimsonPalette.Amber
                    downloaded -> CrimsonPalette.Emerald
                    else -> null
                },
            ) {
                Text(
                    text = if (downloaded) {
                        "mt5setup.exe is ready in D:\\mt5setup.exe. Launching the terminal will auto-install to C:\\MT5 on first run."
                    } else {
                        "Pick a broker to download mt5setup.exe directly into the container workspace (D:\\mt5setup.exe):"
                    },
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                )
                if (runtime.downloadingInstaller) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { runtime.downloadProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = CrimsonPalette.Crimson,
                        trackColor = CrimsonPalette.Ink3,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${runtime.statusMessage ?: "Downloading…"} (${(runtime.downloadProgress * 100).toInt()}%)",
                        style = MtType.caption,
                        color = CrimsonPalette.TextMuted,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                    cornerRadius = 12.dp,
                    accentGlow = apiStatus.running,
                    contentPadding = PaddingValues(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AGENT API",
                                style = MtType.labelEyebrow,
                                color = CrimsonPalette.Crimson,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Connect any AI or agent",
                                style = MtType.titleMd,
                                color = CrimsonPalette.TextPrimary,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (apiStatus.running) {
                                    "Gateway live on ${apiStatus.localUrl.removePrefix("http://")}"
                                } else {
                                    "Token-protected endpoint for building, backtesting and running bots"
                                },
                                style = MtType.bodySm,
                                color = CrimsonPalette.TextSecondary,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        PrimaryButton(
                            text = "Open",
                            onClick = onOpenAgent,
                            height = 34.dp,
                            haptic = true,
                        )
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
                badgeAccent = if (pcRunning || ui.online) CrimsonPalette.Emerald else null,
            ) {
                PrimaryButton(
                    text = if (pcRunning) "Continue PC" else "Launch MT5 Terminal",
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
                    modifier = Modifier.fillMaxWidth(),
                    height = 38.dp,
                    haptic = true,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "In MT5: Tools → Options → Expert Advisors → tick Allow WebRequest for listed URL and add:",
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF0B0B0D),
                    border = BorderStroke(1.dp, CrimsonPalette.Hairline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = BRIDGE_URL,
                            style = MtType.numericSm,
                            color = CrimsonPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CopyButton(
                            text = BRIDGE_URL,
                            label = "Copy",
                            onCopied = { onShowMessage("Copied $BRIDGE_URL") },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Then open MetaEditor (F4) → compile D:\\mt5ctl\\MT5Control.mq5 (F7), attach to a chart, tick Allow Algo Trading, and ensure toolbar Algo Trading is green.",
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextMuted,
                )
                Spacer(modifier = Modifier.height(4.dp))
                var webRequestFixMsg by remember { mutableStateOf<String?>(null) }
                OutlineButton(
                    text = "Auto-Fix MT5 WebRequest Permission",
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
                    modifier = Modifier.fillMaxWidth(),
                    height = 34.dp,
                    accent = CrimsonPalette.Emerald,
                )
                webRequestFixMsg?.let { msg ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = msg,
                        style = MtType.bodySm,
                        color = CrimsonPalette.TextSecondary,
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
                badgeAccent = if (connected) CrimsonPalette.Emerald else null,
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = if (connected) CrimsonPalette.EmeraldContainer else CrimsonPalette.Ink3,
                    border = BorderStroke(
                        1.dp,
                        if (connected) Color(0x402FBF71) else CrimsonPalette.Hairline,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (connected) CrimsonPalette.Emerald else CrimsonPalette.TextMuted),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (connected) {
                                    "EA Online — bridge receiving heartbeats"
                                } else {
                                    "Waiting for EA on 127.0.0.1:8765…"
                                },
                                style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                                color = CrimsonPalette.TextPrimary,
                            )
                            Spacer(modifier = Modifier.height(1.dp))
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
                                color = CrimsonPalette.TextSecondary,
                            )
                        }
                    }
                }
            }
        }

        item {
            val updaterState by AppUpdater.state.collectAsState()
            OutlineButton(
                text = if (updaterState.checking) "Checking for Updates…" else "Check for App Updates",
                onClick = {
                    AppUpdater.checkForUpdate(manual = true) { upToDate ->
                        if (upToDate) {
                            onShowMessage("Kurenai is up to date (v${com.winlator.BuildConfig.VERSION_NAME})")
                        }
                    }
                },
                enabled = !updaterState.checking,
                modifier = Modifier.fillMaxWidth(),
                height = 38.dp,
            )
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

@Composable
private fun StatusChip(
    text: String,
    accent: Color?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(6.dp)
    val fg = accent ?: CrimsonPalette.TextSecondary
    val bg = accent?.copy(alpha = 0.12f) ?: CrimsonPalette.Ink3
    val borderColor = accent?.copy(alpha = 0.45f) ?: CrimsonPalette.Hairline
    Box(
        modifier = modifier
            .height(20.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MtType.labelChip,
            color = fg,
            maxLines = 1,
        )
    }
}

/** Compact 30dp text action wrapped in a 44dp touch target. */
@Composable
private fun CompactTextAction(
    text: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    container: Color = Color.Transparent,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier.height(44.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(30.dp)
                .clip(shape)
                .background(container)
                .then(if (borderColor != null) Modifier.border(1.dp, borderColor, shape) else Modifier)
                .pressScale(haptic = true, onClick = onClick)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MtType.buttonMd.copy(fontSize = 11.sp),
                color = color,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BrokerAccountsCard(
    saved: BrokerCredentials,
    profiles: List<BrokerProfile>,
    onActivate: (BrokerProfile) -> Unit,
    onSave: (BrokerProfile?, String, String, String, String) -> Unit,
    onDelete: (BrokerProfile) -> Unit,
    onClear: () -> Unit,
) {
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

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = CrimsonPalette.TextPrimary,
        unfocusedTextColor = CrimsonPalette.TextPrimary,
        focusedContainerColor = CrimsonPalette.Ink3,
        unfocusedContainerColor = CrimsonPalette.Ink3,
        disabledContainerColor = CrimsonPalette.Ink3,
        cursorColor = CrimsonPalette.Crimson,
        focusedBorderColor = CrimsonPalette.Crimson,
        unfocusedBorderColor = CrimsonPalette.Hairline,
        focusedLabelColor = CrimsonPalette.Crimson,
        unfocusedLabelColor = CrimsonPalette.TextSecondary,
    )

    GlassCard(
        cornerRadius = 12.dp,
        accentGlow = configured || profiles.isNotEmpty(),
        contentPadding = PaddingValues(12.dp),
    ) {
        SectionHeader(
            title = "MT5 Accounts",
            eyebrow = "Broker accounts",
            action = {
                StatusChip(
                    text = when {
                        configured -> "ACTIVE"
                        profiles.isNotEmpty() -> "${profiles.size} SAVED"
                        else -> "NONE"
                    },
                    accent = if (configured) CrimsonPalette.Emerald else null,
                )
            },
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Save each MT5 login as a named account and switch with one tap. The active account is written to D:\\mt5ctl\\startup.ini so MT5 logs in automatically with Expert Advisors & WebRequest enabled. Demo accounts only.",
            style = MtType.bodySm,
            color = CrimsonPalette.TextSecondary,
        )
        Spacer(modifier = Modifier.height(8.dp))

        // Active account summary
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = if (configured) CrimsonPalette.EmeraldContainer else CrimsonPalette.Ink3,
            border = BorderStroke(
                1.dp,
                if (configured) Color(0x402FBF71) else CrimsonPalette.Hairline,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (configured) {
                    CheckIcon(color = CrimsonPalette.Emerald, size = 14.dp)
                } else {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(CrimsonPalette.TextMuted),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (configured) "ACTIVE ACCOUNT" else "NO ACTIVE ACCOUNT",
                        style = MtType.labelEyebrow,
                        color = if (configured) CrimsonPalette.Emerald else CrimsonPalette.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = if (configured) activeLabel else "Select or add an MT5 account below",
                        style = MtType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                        color = CrimsonPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (configured) {
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = "Login ${saved.login.trim()} · ${saved.server.trim()}",
                            style = MtType.caption,
                            color = CrimsonPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (configured) {
                    CompactTextAction(
                        text = "Clear",
                        color = CrimsonPalette.TextSecondary,
                        onClick = {
                            resetForm()
                            onClear()
                        },
                    )
                }
            }
        }

        // Saved accounts list
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "SAVED ACCOUNTS (${profiles.size})",
                style = MtType.labelEyebrow,
                color = CrimsonPalette.Crimson,
                modifier = Modifier.weight(1f),
            )
            if (editingId != null) {
                CompactTextAction(
                    text = "Cancel edit",
                    color = CrimsonPalette.TextSecondary,
                    onClick = { resetForm() },
                )
            }
        }
        if (orderedProfiles.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = CrimsonPalette.Ink3,
                border = BorderStroke(1.dp, CrimsonPalette.Hairline),
            ) {
                Text(
                    text = "No accounts saved yet. Fill in the form below to save your first MT5 account.",
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                    modifier = Modifier.padding(10.dp),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = if (editingProfile != null) "EDIT ACCOUNT" else "ADD ACCOUNT",
            style = MtType.labelEyebrow,
            color = CrimsonPalette.Crimson,
        )
        if (editingProfile != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Editing: ${
                    editingProfile.name.ifBlank { "${editingProfile.login} @ ${editingProfile.server}" }
                }",
                style = MtType.caption,
                color = CrimsonPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Account name (optional)", style = MtType.caption) },
            placeholder = { Text("e.g. Deriv Demo #1", style = MtType.bodySm) },
            singleLine = true,
            textStyle = MtType.bodyMd.copy(color = CrimsonPalette.TextPrimary),
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
        )
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = login,
            onValueChange = { login = it },
            label = { Text("Login", style = MtType.caption) },
            singleLine = true,
            textStyle = MtType.bodyMd.copy(color = CrimsonPalette.TextPrimary),
            colors = fieldColors,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
        )
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password", style = MtType.caption) },
            singleLine = true,
            textStyle = MtType.bodyMd.copy(color = CrimsonPalette.TextPrimary),
            colors = fieldColors,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
        )
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = server,
            onValueChange = { server = it },
            label = { Text("Server", style = MtType.caption) },
            singleLine = true,
            textStyle = MtType.bodyMd.copy(color = CrimsonPalette.TextPrimary),
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        FilterChipRow(
            options = QUICK_SERVERS.map { ChipOption(it, it) },
            selected = QUICK_SERVERS.filter { it.equals(server, ignoreCase = true) }.toSet(),
            onToggle = { server = it },
        )
        if (formError != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = formError ?: "",
                style = MtType.caption,
                color = CrimsonPalette.LossRed,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        PrimaryButton(
            text = if (editingProfile != null) "Save Changes & Switch to Account" else "Save Account & Switch",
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
            modifier = Modifier.fillMaxWidth(),
            height = 38.dp,
            haptic = true,
        )
    }

    pendingDelete?.let { target ->
        val targetActive = isSameBrokerAccount(saved.login, saved.server, target.login, target.server)
        val targetLabel = target.name.ifBlank { "${target.login} @ ${target.server}" }
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Color(0xFF15151A),
            titleContentColor = CrimsonPalette.TextPrimary,
            textContentColor = CrimsonPalette.TextSecondary,
            shape = RoundedCornerShape(14.dp),
            title = {
                Text(
                    text = "Delete saved account?",
                    style = MtType.titleLg.copy(fontSize = 15.sp, lineHeight = 19.sp),
                    color = CrimsonPalette.TextPrimary,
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
                    style = MtType.bodyMd,
                    color = CrimsonPalette.TextSecondary,
                )
            },
            confirmButton = {
                PrimaryButton(
                    text = "Delete",
                    onClick = {
                        pendingDelete = null
                        if (editingId == target.id) resetForm()
                        onDelete(target)
                    },
                    height = 38.dp,
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(
                        text = "Cancel",
                        style = MtType.buttonMd,
                        color = CrimsonPalette.TextSecondary,
                    )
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
    val shape = RoundedCornerShape(10.dp)
    val displayName = profile.name.ifBlank { "${profile.login} @ ${profile.server}" }
    val borderColor = when {
        active -> Color(0x662FBF71)
        editing -> Color(0x88E5484D)
        else -> CrimsonPalette.Hairline
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(enabled = !active, onClick = onSwitch),
        shape = shape,
        color = if (active) CrimsonPalette.EmeraldContainer else CrimsonPalette.Ink3,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = displayName,
                        style = MtType.titleMd.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
                        color = CrimsonPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (active) {
                        Spacer(modifier = Modifier.width(6.dp))
                        StatusChip(text = "ACTIVE", accent = CrimsonPalette.Emerald)
                    }
                }
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = "Login ${profile.login} · ${profile.server}" +
                        if (profile.password.isNotBlank()) " · Password saved" else "",
                    style = MtType.caption,
                    color = CrimsonPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        active -> "Auto-login active"
                        editing -> "Editing…"
                        else -> "Tap to switch"
                    },
                    style = MtType.caption,
                    color = when {
                        active -> CrimsonPalette.Emerald
                        editing -> CrimsonPalette.Crimson
                        else -> CrimsonPalette.TextMuted
                    },
                    maxLines = 1,
                )
            }
            CompactTextAction(
                text = "Edit",
                color = CrimsonPalette.Crimson,
                onClick = onEdit,
            )
            IconAction(
                contentDescription = "Delete $displayName",
                onClick = onDelete,
                size = 28.dp,
                tint = CrimsonPalette.TextSecondary,
            ) { tint -> TrashIcon(color = tint, size = 15.dp) }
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
    badgeAccent: Color?,
    content: @Composable () -> Unit,
) {
    GlassCard(
        cornerRadius = 12.dp,
        accentGlow = done,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val squareShape = RoundedCornerShape(6.dp)
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(squareShape)
                    .background(if (done) CrimsonPalette.CrimsonSoft else Color.Transparent)
                    .border(1.dp, CrimsonPalette.Crimson, squareShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stepNumber.toString(),
                    style = MtType.labelBadge.copy(fontSize = 10.sp, lineHeight = 12.sp),
                    color = CrimsonPalette.Crimson,
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MtType.titleMd,
                color = CrimsonPalette.TextPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(6.dp))
            StatusChip(text = badgeText, accent = badgeAccent)
        }
        Spacer(modifier = Modifier.height(8.dp))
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
    OutlineButton(
        text = label,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        height = 38.dp,
        haptic = true,
    )
}
