package com.antigem.mt5control

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private data class AgentEndpoint(
    val method: String,
    val path: String,
    val description: String,
)

private val AGENT_ENDPOINTS = listOf(
    AgentEndpoint("GET", "/v1/health", "Public health check (no token needed)"),
    AgentEndpoint("GET", "/v1/status", "Desk, bots and experts overview"),
    AgentEndpoint("GET", "/v1/state", "Live EA snapshot, positions and quotes"),
    AgentEndpoint("GET", "/v1/accounts", "Broker profiles and active account"),
    AgentEndpoint("POST", "/v1/accounts", "Save or update a broker profile"),
    AgentEndpoint("POST", "/v1/accounts/switch", "Switch the active broker profile"),
    AgentEndpoint("DELETE", "/v1/accounts/{id}", "Remove a saved broker profile"),
    AgentEndpoint("GET", "/v1/bots", "Saved bots and active run"),
    AgentEndpoint("POST", "/v1/bots", "Create a bot from a template or expert"),
    AgentEndpoint("POST", "/v1/bots/{id}/start", "Start a bot (compile + attach)"),
    AgentEndpoint("POST", "/v1/bots/{id}/stop", "Stop the active bot and pause entries"),
    AgentEndpoint("GET", "/v1/experts", "List built-in and custom experts"),
    AgentEndpoint("PUT", "/v1/experts/{name}", "Upload MQL5 expert source"),
    AgentEndpoint("POST", "/v1/experts/{name}/compile", "Queue a compile job"),
    AgentEndpoint("POST", "/v1/experts/{name}/backtest", "Queue a Strategy Tester backtest"),
    AgentEndpoint("GET", "/v1/jobs/{id}", "Poll job state, logs and report"),
    AgentEndpoint("GET", "/v1/notifications", "Poll the alert inbox since an id"),
    AgentEndpoint("POST", "/v1/control/pause", "Pause or resume new entries"),
    AgentEndpoint("POST", "/v1/control/kill-switch", "Engage or release the kill switch"),
    AgentEndpoint("GET", "/v1/guide", "Markdown agent guide"),
    AgentEndpoint("GET", "/v1/openapi.json", "OpenAPI 3.1 schema"),
)

@Composable
fun AgentAccessScreen(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mt = MaterialTheme.mtColors
    val status by AgentApiServer.state.collectAsState()
    var showToken by remember { mutableStateOf(false) }
    var showRotateConfirm by remember { mutableStateOf(false) }
    val prompt = remember(status.token, status.lanUrl, status.localUrl, status.lanEnabled) {
        AgentApiServer.agentPrompt(context)
    }

    val copyText: (String, String) -> Unit = { label, text ->
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            onShowMessage("Copied $label")
        } catch (_: Exception) {
            onShowMessage("Could not copy $label")
        }
    }

    val statusColor = when {
        !status.enabled -> CrimsonPalette.TextMuted
        status.error != null -> CrimsonPalette.LossRed
        status.running -> CrimsonPalette.SuccessGreen
        else -> CrimsonPalette.Amber
    }
    val statusLabel = when {
        !status.enabled -> "DISABLED"
        status.error != null -> "ERROR"
        status.running -> "RUNNING"
        else -> "STOPPED"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .crimsonBackdrop()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xCC16161F),
                border = BorderStroke(1.dp, mt.glassBorder),
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CloseXIcon(color = mt.ink, size = 17.dp)
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AGENT API",
                    style = MtType.labelEyebrow,
                    color = mt.secondaryDeep,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Agent Access",
                    style = MtType.headlineMd,
                    color = mt.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = CircleShape,
                color = statusColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Text(
                        text = statusLabel,
                        style = MtType.labelChip,
                        color = statusColor,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ---- Status hero ----
            item {
                GlassCard(
                    cornerRadius = 22.dp,
                    accentGlow = status.running && status.enabled,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (status.running) CrimsonPalette.Ember.copy(alpha = 0.16f)
                                    else Color(0xFF1B1B26),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            AgentIcon(
                                color = if (status.running) CrimsonPalette.Ember else mt.ink2,
                                size = 22.dp,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "CrimsonDesk Agent API",
                                style = MtType.titleMd,
                                color = mt.ink,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Token-protected JSON API for external AI agents on port ${status.port}.",
                                style = MtType.bodySm,
                                color = mt.ink2,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    AgentUrlRow(
                        label = "LOCAL URL",
                        url = status.localUrl,
                        onCopy = { copyText("local URL", status.localUrl) },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val lanUrl = status.lanUrl
                    if (status.lanEnabled && lanUrl != null) {
                        AgentUrlRow(
                            label = "LAN URL",
                            url = lanUrl,
                            accent = CrimsonPalette.Amber,
                            onCopy = { copyText("LAN URL", lanUrl) },
                        )
                    } else if (status.lanEnabled) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(11.dp),
                            color = CrimsonPalette.Amber.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, CrimsonPalette.Amber.copy(alpha = 0.35f)),
                        ) {
                            Text(
                                text = "LAN access is on, but no Wi-Fi/Ethernet address was found. Connect to a network and toggle LAN off and on.",
                                style = MtType.caption,
                                color = mt.onWarningContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(11.dp),
                            color = Color(0xFF101017),
                            border = BorderStroke(1.dp, mt.divider),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LockIcon(color = mt.ink3, size = 13.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Loopback only — external devices cannot connect.",
                                    style = MtType.caption,
                                    color = mt.ink2,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(11.dp),
                            color = Color(0xFF101017),
                            border = BorderStroke(1.dp, mt.divider),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    text = "REQUESTS SERVED",
                                    style = MtType.labelEyebrow,
                                    color = mt.ink3,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = fmtInt(status.requestsServed),
                                    style = MtType.numericSm.copy(fontWeight = FontWeight.Medium),
                                    color = mt.ink,
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(11.dp),
                            color = Color(0xFF101017),
                            border = BorderStroke(1.dp, mt.divider),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    text = "LAST REQUEST",
                                    style = MtType.labelEyebrow,
                                    color = mt.ink3,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (status.lastRequestAt > 0L) {
                                        fmtRelative((System.currentTimeMillis() - status.lastRequestAt).coerceAtLeast(0L))
                                    } else {
                                        "—"
                                    },
                                    style = MtType.numericSm.copy(fontWeight = FontWeight.Medium),
                                    color = mt.ink,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    val error = status.error
                    if (!error.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = CrimsonPalette.LossRed.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, CrimsonPalette.LossRed.copy(alpha = 0.4f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                AlertTriangleIcon(color = CrimsonPalette.LossRed, size = 15.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "SERVER ERROR",
                                        style = MtType.labelEyebrow,
                                        color = CrimsonPalette.LossRed,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = error,
                                        style = MtType.bodySm,
                                        color = mt.onLossContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ---- Public relay (Render) ----
            item {
                PublicRelayCard(
                    onShowMessage = onShowMessage,
                    copyText = copyText,
                )
            }

            // ---- Kronos AI forecast (Render) ----
            item {
                KronosConfigCard(
                    onShowMessage = onShowMessage,
                    copyText = copyText,
                )
            }

            // ---- Controls ----
            item {
                GlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Text(
                        text = "ACCESS CONTROLS",
                        style = MtType.labelEyebrow,
                        color = mt.secondaryDeep,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    AgentToggleRow(
                        title = "Enable Agent API",
                        subtitle = if (status.enabled) "Accepting authenticated requests on port ${status.port}."
                        else "Server stopped. Agents cannot connect.",
                        checked = status.enabled,
                        onCheckedChange = { enabled ->
                            AgentApiServer.setEnabled(context, enabled)
                            onShowMessage(if (enabled) "Agent API enabled" else "Agent API disabled")
                        },
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    AgentToggleRow(
                        title = "Allow LAN access",
                        subtitle = if (status.lanEnabled) "Bound to all interfaces — reachable from your network."
                        else "Bound to 127.0.0.1 only.",
                        checked = status.lanEnabled,
                        onCheckedChange = { enabled ->
                            AgentApiServer.setLanEnabled(context, enabled)
                            onShowMessage(
                                if (enabled) "LAN access enabled — only use trusted networks"
                                else "LAN access disabled",
                            )
                        },
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = CrimsonPalette.Amber.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, CrimsonPalette.Amber.copy(alpha = 0.35f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            AlertTriangleIcon(color = CrimsonPalette.Amber, size = 15.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Caution: LAN access lets any device on your Wi-Fi/LAN reach the Agent API. " +
                                    "Anyone holding the token can read live state, upload experts and start or stop bots. " +
                                    "Enable it only on a trusted network and rotate the token if it leaks.",
                                style = MtType.bodySm,
                                color = mt.onWarningContainer,
                            )
                        }
                    }
                }
            }

            // ---- Token ----
            item {
                GlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    val builtInToken = BuildConfig.AGENT_TOKEN.trim().let { baked ->
                        baked.isNotEmpty() && status.token == baked
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "BEARER TOKEN",
                            style = MtType.labelEyebrow,
                            color = mt.secondaryDeep,
                            modifier = Modifier.weight(1f),
                        )
                        if (builtInToken) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = CrimsonPalette.SuccessGreen.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, CrimsonPalette.SuccessGreen.copy(alpha = 0.4f)),
                            ) {
                                Text(
                                    text = "BUILT-IN",
                                    style = MtType.labelEyebrow,
                                    color = CrimsonPalette.SuccessGreen,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        ShieldIcon(color = mt.ink3, size = 15.dp)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = mt.logBackground,
                        border = BorderStroke(1.dp, mt.divider),
                    ) {
                        Text(
                            text = if (status.token.isEmpty()) "—" else if (showToken) status.token else maskAgentToken(status.token),
                            style = MtType.numericXs.copy(fontSize = 12.sp),
                            color = mt.logAccent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showToken = !showToken },
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, mt.outlineStrong),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(
                                text = if (showToken) "Hide" else "Show",
                                style = MtType.buttonMd,
                                color = mt.ink,
                            )
                        }
                        OutlinedButton(
                            onClick = { copyText("API token", status.token) },
                            enabled = status.token.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, mt.outlineStrong),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            CopyIcon(color = mt.logOk, size = 14.dp)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Copy", style = MtType.buttonMd, color = mt.logOk)
                        }
                        OutlinedButton(
                            onClick = { showRotateConfirm = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CrimsonPalette.LossRed.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(
                                text = "Rotate",
                                style = MtType.buttonMd,
                                color = CrimsonPalette.LossRed,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Send it as Authorization: Bearer <token> or X-API-Key: <token>. " +
                            "Every /v1 route except GET /v1/health requires the token." +
                            if (builtInToken) " This device ships with the built-in token from the build — use Copy or rotate it if it leaks." else "",
                        style = MtType.caption,
                        color = mt.ink3,
                    )
                }
            }

            // ---- Agent prompt ----
            item {
                GlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AGENT PROMPT",
                                style = MtType.labelEyebrow,
                                color = mt.secondaryDeep,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Paste into your AI agent to connect it",
                                style = MtType.titleMd,
                                color = mt.ink,
                            )
                        }
                        Button(
                            onClick = { copyText("agent prompt", prompt) },
                            modifier = Modifier.height(36.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonPalette.Crimson,
                                contentColor = Color.White,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) {
                            CopyIcon(color = Color.White, size = 14.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy prompt", style = MtType.buttonMd, color = Color.White, maxLines = 1)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 230.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = mt.logBackground,
                        border = BorderStroke(1.dp, mt.divider),
                    ) {
                        Text(
                            text = prompt,
                            style = MtType.numericXs.copy(lineHeight = 17.sp),
                            color = mt.logText,
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Includes the base URL and token for this device. Start a new agent chat with it, then ask the agent to call GET /v1/status.",
                        style = MtType.caption,
                        color = mt.ink3,
                    )
                }
            }

            // ---- Endpoint quick reference ----
            item {
                GlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Text(
                        text = "ENDPOINT QUICK REFERENCE",
                        style = MtType.labelEyebrow,
                        color = mt.secondaryDeep,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "All responses are JSON with snake_case keys.",
                        style = MtType.bodySm,
                        color = mt.ink2,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AGENT_ENDPOINTS.forEach { ep ->
                            AgentEndpointRow(ep)
                        }
                    }
                }
            }

            // ---- Docs note ----
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xAA121218),
                    border = BorderStroke(1.dp, mt.glassBorder),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "DOCUMENTATION",
                            style = MtType.labelEyebrow,
                            color = mt.secondaryDeep,
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = "The full guide and examples live in docs/AGENT_API.md in the repository. " +
                                "The live OpenAPI 3.1 schema is served at /v1/openapi.json and the markdown guide at /v1/guide.",
                            style = MtType.bodySm,
                            color = mt.ink2,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = mt.logBackground,
                                border = BorderStroke(1.dp, mt.divider),
                            ) {
                                Text(
                                    text = "docs/AGENT_API.md",
                                    style = MtType.numericXs,
                                    color = mt.logAccent,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = mt.logBackground,
                                border = BorderStroke(1.dp, mt.divider),
                            ) {
                                Text(
                                    text = "${status.localUrl}/v1/openapi.json",
                                    style = MtType.numericXs,
                                    color = mt.logOk,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showRotateConfirm) {
        AlertDialog(
            onDismissRequest = { showRotateConfirm = false },
            containerColor = CrimsonPalette.GlassSurfaceSolid,
            titleContentColor = CrimsonPalette.TextPrimary,
            textContentColor = CrimsonPalette.TextSecondary,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Rotate API token?",
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text("A new token is generated immediately. Any agent still using the old token will be rejected until you paste the new prompt.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRotateConfirm = false
                        AgentApiServer.rotateToken(context)
                        showToken = true
                        onShowMessage("Token rotated — copy the new token")
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonPalette.LossRed,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Rotate token", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRotateConfirm = false }) {
                    Text("Cancel", color = CrimsonPalette.Ember)
                }
            },
        )
    }
}

@Composable
private fun KronosConfigCard(
    onShowMessage: (String) -> Unit,
    copyText: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val mt = MaterialTheme.mtColors
    val url = KronosConfig.kronosUrl(context)
    val tokenPresent = KronosConfig.isConfigured(context)
    val token = KronosConfig.kronosToken(context)
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()

    val statusColor = if (tokenPresent) CrimsonPalette.SuccessGreen else CrimsonPalette.Amber
    val statusLabel = if (tokenPresent) "TOKEN SET" else "NO TOKEN"

    GlassCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "KRONOS AI FORECAST (RENDER)",
                    style = MtType.labelEyebrow,
                    color = mt.secondaryDeep,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Kronos forecast service",
                    style = MtType.titleMd,
                    color = mt.ink,
                )
            }
            Surface(
                shape = CircleShape,
                color = statusColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Text(
                        text = statusLabel,
                        style = MtType.labelChip,
                        color = statusColor,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Optional AI price forecast overlay on the Charts tab and Kronos bias filter for the MT5 EA.",
            style = MtType.bodySm,
            color = mt.ink2,
        )
        Spacer(modifier = Modifier.height(10.dp))
        AgentUrlRow(
            label = "KRONOS URL",
            url = url,
            onCopy = { copyText("Kronos URL", url) },
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (tokenPresent) "API token: configured (hidden)" else "API token: not configured",
            style = MtType.caption,
            color = if (tokenPresent) CrimsonPalette.SuccessGreen else CrimsonPalette.Amber,
        )

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = {
                    if (testing) return@OutlinedButton
                    testing = true
                    testResult = null
                    testOk = null
                    scope.launch {
                        val res = KronosClient.checkHealth(context)
                        testing = false
                        res.fold(
                            onSuccess = { json ->
                                val ok = json.optBoolean("ok", true)
                                val loaded = json.optBoolean("model_loaded", false)
                                val loading = json.optBoolean("model_loading", false)
                                val status = json.optString("status", "")
                                val msg = when {
                                    !ok -> "Health check failed"
                                    loaded -> "Healthy · model loaded"
                                    loading -> "Healthy · model loading (cold start)"
                                    status.isNotBlank() -> "Healthy · $status"
                                    else -> "Healthy"
                                }
                                testOk = ok
                                testResult = msg
                            },
                            onFailure = { err ->
                                testOk = false
                                testResult = err.message ?: "Health check failed"
                            },
                        )
                    }
                },
                enabled = !testing,
            ) {
                Text(
                    text = if (testing) "Checking…" else "Check health",
                    style = MtType.labelChip,
                )
            }
            Text(
                text = if (tokenPresent) "Token provided by build/render env" else "Set CRIMSON_KRONOS_TOKEN and rebuild",
                style = MtType.caption,
                color = mt.ink3,
                modifier = Modifier.weight(1f),
            )
        }
        val resultText = testResult
        if (!resultText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = resultText,
                style = MtType.bodySm,
                color = if (testOk == true) CrimsonPalette.SuccessGreen else CrimsonPalette.LossRed,
            )
        }
    }
}

@Composable
private fun PublicRelayCard(
    onShowMessage: (String) -> Unit,
    copyText: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val mt = MaterialTheme.mtColors
    val relayStatus by RelayClient.status.collectAsState()
    val relayUrl = RelayConfig.relayUrl(context)
    val enabled = RelayConfig.isEnabled(context)
    val configured = RelayConfig.isConfigured(context)
    val agentBase = RelayConfig.agentPublicBase(context)
    val eaBase = RelayConfig.controlUrl(context)

    var urlInput by remember(relayUrl) { mutableStateOf(relayUrl) }
    var relayTokenInput by remember { mutableStateOf(RelayConfig.relayToken(context)) }
    var bridgeTokenInput by remember { mutableStateOf(RelayConfig.bridgeToken(context)) }
    var revealSecrets by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val statusColor = when {
        !enabled -> CrimsonPalette.TextMuted
        !configured -> CrimsonPalette.Amber
        relayStatus.connected -> CrimsonPalette.SuccessGreen
        else -> CrimsonPalette.LossRed
    }
    val statusLabel = when {
        !enabled -> "DISABLED"
        !configured -> "NOT CONFIGURED"
        relayStatus.connected -> "CONNECTED"
        else -> "OFFLINE"
    }

    GlassCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PUBLIC RELAY (RENDER)",
                    style = MtType.labelEyebrow,
                    color = mt.secondaryDeep,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Public relay (Render)",
                    style = MtType.titleMd,
                    color = mt.ink,
                )
            }
            Surface(
                shape = CircleShape,
                color = statusColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Text(
                        text = statusLabel,
                        style = MtType.labelChip,
                        color = statusColor,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Lets cloud agents and remote MT5 terminals reach this phone through the Render relay.",
            style = MtType.bodySm,
            color = mt.ink2,
        )

        Spacer(modifier = Modifier.height(10.dp))
        AgentUrlRow(
            label = "PUBLIC URL",
            url = relayUrl,
            onCopy = { copyText("public URL", relayUrl) },
        )
        Spacer(modifier = Modifier.height(8.dp))
        AgentUrlRow(
            label = "AGENT API BASE (/v1)",
            url = agentBase,
            accent = CrimsonPalette.SuccessGreen,
            onCopy = { copyText("agent API base", agentBase) },
        )
        Spacer(modifier = Modifier.height(8.dp))
        AgentUrlRow(
            label = "MT5 EA BASE (/mt5)",
            url = eaBase,
            accent = CrimsonPalette.Amber,
            onCopy = { copyText("MT5 EA base", eaBase) },
        )

        Spacer(modifier = Modifier.height(12.dp))
        AgentToggleRow(
            title = "Enable public relay",
            subtitle = when {
                !enabled -> "Relay off. Agents must use the local URL."
                !configured -> "Set a relay token below to connect the tunnel."
                relayStatus.connected -> "Tunnel connected to the relay."
                else -> "Tunnel connecting in the background."
            },
            checked = enabled,
            onCheckedChange = { checked ->
                RelayConfig.setEnabled(context, checked)
                RelayClient.restart(context)
                onShowMessage(if (checked) "Public relay enabled" else "Public relay disabled")
            },
        )

        val relayError = relayStatus.lastError
        if (!relayError.isNullOrBlank() && enabled && configured) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = CrimsonPalette.LossRed.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, CrimsonPalette.LossRed.copy(alpha = 0.4f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    AlertTriangleIcon(color = CrimsonPalette.LossRed, size = 15.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "RELAY ERROR",
                            style = MtType.labelEyebrow,
                            color = CrimsonPalette.LossRed,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = relayError,
                            style = MtType.bodySm,
                            color = mt.onLossContainer,
                        )
                    }
                }
            }
        }

        if (relayStatus.lastSeenAt > 0L) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Last seen ${fmtRelative((System.currentTimeMillis() - relayStatus.lastSeenAt).coerceAtLeast(0L))}",
                style = MtType.caption,
                color = mt.ink3,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "RELAY SETTINGS",
                style = MtType.labelEyebrow,
                color = mt.secondaryDeep,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { revealSecrets = !revealSecrets },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (revealSecrets) "Hide" else "Show",
                    style = MtType.labelBadge,
                    color = mt.logOk,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        val visual = if (revealSecrets) VisualTransformation.None else PasswordVisualTransformation()
        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CrimsonPalette.Ember,
            unfocusedBorderColor = CrimsonPalette.GlassBorder,
            focusedTextColor = mt.ink,
            unfocusedTextColor = mt.ink,
            focusedLabelColor = CrimsonPalette.Ember,
            unfocusedLabelColor = mt.ink3,
        )
        OutlinedTextField(
            value = urlInput,
            onValueChange = { urlInput = it },
            label = { Text("Relay URL") },
            singleLine = true,
            visualTransformation = visual,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = relayTokenInput,
            onValueChange = { relayTokenInput = it },
            label = { Text("Relay token") },
            singleLine = true,
            visualTransformation = visual,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = bridgeTokenInput,
            onValueChange = { bridgeTokenInput = it },
            label = { Text("Bridge token (X-API-Key)") },
            singleLine = true,
            visualTransformation = visual,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    RelayConfig.setRelayUrl(context, urlInput)
                    RelayConfig.setRelayToken(context, relayTokenInput)
                    RelayConfig.setBridgeToken(context, bridgeTokenInput)
                    urlInput = RelayConfig.relayUrl(context)
                    relayTokenInput = RelayConfig.relayToken(context)
                    bridgeTokenInput = RelayConfig.bridgeToken(context)
                    RelayClient.restart(context)
                    onShowMessage("Relay settings saved")
                },
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CrimsonPalette.Crimson,
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Text("Save", style = MtType.buttonMd, color = Color.White)
            }
            OutlinedButton(
                onClick = {
                    if (!testing) {
                        testing = true
                        testResult = null
                        val base = RelayConfig.relayUrl(context)
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { probeRelayHealth(base) }
                            testing = false
                            testResult = result
                        }
                    }
                },
                enabled = !testing,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, mt.outlineStrong),
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Text(
                    text = if (testing) "Testing…" else "Test",
                    style = MtType.buttonMd,
                    color = mt.ink,
                )
            }
        }

        val result = testResult
        if (result != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF101017),
                border = BorderStroke(1.dp, mt.divider),
            ) {
                Text(
                    text = result,
                    style = MtType.caption,
                    color = mt.ink2,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "The bridge token is shared with the MT5 EA as X-API-Key on /mt5/*. The relay token authenticates this phone's tunnel.",
            style = MtType.caption,
            color = mt.ink3,
        )
    }
}

private fun probeRelayHealth(baseUrl: String): String {
    val url = try {
        URL(baseUrl.trimEnd('/') + "/health")
    } catch (e: Exception) {
        return "Invalid relay URL: ${e.message ?: e.javaClass.simpleName}"
    }
    val conn = try {
        url.openConnection() as HttpURLConnection
    } catch (e: Exception) {
        return "Unreachable: ${e.message ?: e.javaClass.simpleName}"
    }
    return try {
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.requestMethod = "GET"
        conn.useCaches = false
        val code = conn.responseCode
        val stream = if (code in 200..399) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val obj = try {
            JSONObject(text)
        } catch (_: Exception) {
            null
        }
        if (code == 200 && obj != null) {
            val phoneConnected = obj.optBoolean("phoneConnected", false)
            val phoneVersion = obj.optString("phoneVersion", "")
            if (phoneConnected) {
                "Relay reachable — phoneConnected: true" +
                    if (phoneVersion.isNotBlank()) " (phone v$phoneVersion)" else ""
            } else {
                "Relay reachable — phoneConnected: false (app or tunnel offline)"
            }
        } else {
            val err = obj?.optString("error")?.takeIf { it.isNotBlank() }
            "Relay HTTP $code" + if (err != null) " ($err)" else ""
        }
    } catch (e: Exception) {
        "Unreachable: ${e.message ?: e.javaClass.simpleName}"
    } finally {
        try {
            conn.disconnect()
        } catch (_: Exception) {
        }
    }
}

private fun maskAgentToken(token: String): String {
    if (token.isEmpty()) return "—"
    if (token.length <= 8) return "•".repeat(token.length)
    return token.take(4) + "•".repeat(12) + token.takeLast(4)
}

@Composable
private fun AgentUrlRow(
    label: String,
    url: String,
    accent: Color = CrimsonPalette.Ember,
    onCopy: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = mt.logBackground,
        border = BorderStroke(1.dp, mt.divider),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MtType.labelEyebrow,
                    color = mt.ink3,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = url,
                    style = MtType.numericXs.copy(fontSize = 12.sp),
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = onCopy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) {
                CopyIcon(color = mt.logOk, size = 14.dp)
                Spacer(modifier = Modifier.width(5.dp))
                Text("Copy", style = MtType.labelBadge, color = mt.logOk)
            }
        }
    }
}

@Composable
private fun AgentToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val mt = MaterialTheme.mtColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MtType.bodyLg.copy(fontWeight = FontWeight.SemiBold),
                color = mt.ink,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MtType.bodySm,
                color = mt.ink3,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = CrimsonPalette.Crimson,
                uncheckedThumbColor = CrimsonPalette.TextSecondary,
                uncheckedTrackColor = Color(0xFF232330),
                uncheckedBorderColor = CrimsonPalette.GlassBorder,
            ),
        )
    }
}

@Composable
private fun AgentEndpointRow(endpoint: AgentEndpoint) {
    val mt = MaterialTheme.mtColors
    val methodColor = when (endpoint.method) {
        "GET" -> CrimsonPalette.SuccessGreen
        "POST" -> CrimsonPalette.Ember
        "PUT" -> CrimsonPalette.Amber
        "DELETE" -> CrimsonPalette.LossRed
        else -> mt.ink2
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = methodColor.copy(alpha = 0.13f),
            border = BorderStroke(1.dp, methodColor.copy(alpha = 0.35f)),
        ) {
            Text(
                text = endpoint.method,
                style = MtType.labelChip.copy(fontSize = 9.sp),
                color = methodColor,
                modifier = Modifier
                    .width(46.dp)
                    .padding(vertical = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = endpoint.path,
                style = MtType.numericXs.copy(fontSize = 11.5.sp),
                color = mt.ink,
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = endpoint.description,
                style = MtType.caption,
                color = mt.ink3,
            )
        }
    }
}
