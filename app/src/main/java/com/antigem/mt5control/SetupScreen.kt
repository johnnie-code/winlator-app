package com.antigem.mt5control

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
            .background(MaterialTheme.colorScheme.background),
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

        // Broker Account (Optional Auto-Login)
        item {
            BrokerCredentialsCard(
                saved = runtime.brokerCredentials,
                onSave = { login, password, server ->
                    RuntimeManager.saveBrokerCredentials(context, login, password, server)
                    onShowMessage(
                        if (login.isBlank() || server.isBlank()) {
                            "Auto-login credentials cleared"
                        } else {
                            "Saved auto-login for ${login.trim()} @ ${server.trim()}"
                        },
                    )
                },
            )
        }

        // Step 3: Launch Embedded MT5 Terminal + copy bridge URL
        item {
            SetupStepCard(
                stepNumber = 3,
                title = "Launch Embedded MT5 Terminal",
                done = ui.online,
                badgeText = if (ui.online) "RUNNING" else "STEP 3",
            ) {
                Button(
                    onClick = {
                        val launched = RuntimeManager.launchMt5Terminal(context)
                        if (!launched) {
                            onShowMessage("Initialize Wine/Box64 runtime first (Step 1)")
                        }
                    },
                    enabled = runtime.runtimeReady && !runtime.initializing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text("Launch MT5 Terminal", style = MtType.buttonMd)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrokerCredentialsCard(
    saved: BrokerCredentials,
    onSave: (String, String, String) -> Unit,
) {
    val mt = MaterialTheme.mtColors
    var login by remember(saved.login) { mutableStateOf(saved.login) }
    var password by remember(saved.password) { mutableStateOf(saved.password) }
    var server by remember(saved.server) { mutableStateOf(saved.server) }
    val configured = saved.login.isNotBlank() && saved.server.isNotBlank()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (configured) mt.successContainerBorder else mt.divider),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Broker Account (Optional Auto-Login)",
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
                            text = if (configured) "SAVED" else "OPTIONAL",
                            style = MtType.labelChip,
                            color = if (configured) mt.profit else mt.ink2,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Writes D:\\mt5ctl\\startup.ini so MT5 logs in automatically with Expert Advisors & WebRequest enabled.",
                style = MtType.bodySm,
                color = mt.ink2,
            )
            Spacer(modifier = Modifier.height(10.dp))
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
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = { onSave(login, password, server) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text("Save Credentials", style = MtType.buttonMd)
            }
        }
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (done) mt.successContainerBorder else mt.divider),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
