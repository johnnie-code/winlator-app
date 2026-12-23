package com.antigem.mt5control

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Standalone Profile tab: MT5 accounts, settings, agent access, notifications
 * and app info. Replaces SetupScreen, NotificationsScreen and AgentAccessScreen
 * as top-level destinations.
 *
 * [onShowMessage] is invoked for transient feedback. [modifier] is applied to
 * the outermost scrolling container so callers (e.g. [MainActivity]) can size
 * it as a full screen.
 *
 * Signature: ProfileScreen(onShowMessage, modifier)
 */
@Composable
fun ProfileScreen(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mt = MaterialTheme.mtColors

    val ui by ControlStore.ui.collectAsState()
    val runtime by RuntimeManager.state.collectAsState()
    val botStore by BotStore.state.collectAsState()
    val notifPrefs by NotificationCenter.prefs.collectAsState()
    val notifLog by NotificationCenter.log.collectAsState()
    val agentState by AgentApiServer.state.collectAsState()

    val credentials = runtime.brokerCredentials
    val configured = credentials.login.isNotBlank() && credentials.server.isNotBlank()
    val profiles = runtime.brokerProfiles
    val activeProfile = profiles.firstOrNull { sameAccount(credentials.login, credentials.server, it) }
    val activeProfileId = activeProfile?.id
    val live = ui.snapshot?.account
    val online = ui.online && live != null

    val balanceText = if (online) "${live!!.currency} ${fmtNumber(live.balance)}" else "—"
    val leverageText = if (online) "1:${live.leverage}" else "—"
    val loginText = if (online) live!!.login.toString() else credentials.login.ifBlank { "—" }
    val serverText = if (online) live!!.server else credentials.server.ifBlank { "—" }
    val currencyText = if (online) live!!.currency else "USD"

    val unread = notifLog.count { !it.read }
    val activeBot = botStore.bots.firstOrNull { it.id == botStore.activeBotId }
    val kronosBias = activeBot?.params?.get("InpKronosBias") == "true"

    // ------------------------------------------------------------------
    // Account form state
    // ------------------------------------------------------------------
    var editingId by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    var editLogin by remember { mutableStateOf("") }
    var editPassword by remember { mutableStateOf("") }
    var editServer by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val editingProfile = editingId?.let { id -> profiles.firstOrNull { it.id == id } }

    LaunchedEffect(editingId) {
        val profile = editingProfile
        if (profile != null) {
            editName = profile.name
            editLogin = profile.login
            editPassword = profile.password
            editServer = profile.server
            formError = null
        }
    }

    fun resetForm() {
        editingId = null
        editName = ""
        editLogin = ""
        editPassword = ""
        editServer = ""
        formError = null
    }

    fun startEdit(profile: BrokerProfile) {
        editingId = profile.id
    }

    fun saveAccount() {
        val cleanLogin = editLogin.trim()
        val cleanServer = editServer.trim()
        if (cleanLogin.isBlank() || cleanServer.isBlank()) {
            formError = "Login and server are required"
            return
        }
        formError = null
        val name = editName.trim().ifBlank { "$cleanLogin @ $cleanServer" }
        RuntimeManager.saveBrokerProfile(context, name, cleanLogin, editPassword, cleanServer)
        val newId = "${cleanLogin}_${cleanServer}".lowercase()
        val freshProfiles = RuntimeManager.state.value.brokerProfiles
        val currentEditingId = editingId
        if (currentEditingId != null && currentEditingId != newId) {
            RuntimeManager.deleteBrokerProfile(context, currentEditingId)
        }
        val profile = freshProfiles.firstOrNull {
            it.id == newId &&
                it.login.equals(cleanLogin, ignoreCase = true) &&
                it.server.equals(cleanServer, ignoreCase = true)
        } ?: BrokerProfile(id = newId, name = name, login = cleanLogin, password = editPassword, server = cleanServer)
        RuntimeManager.activateBrokerProfile(context, profile)
        resetForm()
        onShowMessage("Saved & activated ${profile.name}")
    }

    fun deleteAccount(profile: BrokerProfile) {
        val wasActive = sameAccount(credentials.login, credentials.server, profile)
        val label = profile.name.ifBlank { "${profile.login} @ ${profile.server}" }
        RuntimeManager.deleteBrokerProfile(context, profile.id)
        if (wasActive) {
            RuntimeManager.saveBrokerCredentials(context, "", "", "")
        }
        if (editingId == profile.id) resetForm()
        onShowMessage(
            if (wasActive) "Deleted $label and cleared auto-login"
            else "Deleted saved account $label",
        )
    }

    fun activateAccount(profile: BrokerProfile) {
        val alreadyActive = activeProfileId == profile.id
        RuntimeManager.activateBrokerProfile(context, profile)
        val label = profile.name.ifBlank { "${profile.login} @ ${profile.server}" }
        onShowMessage(
            if (alreadyActive) "Refreshed active account: $label"
            else "Switched active account to $label",
        )
    }

    fun clearCredentials() {
        RuntimeManager.saveBrokerCredentials(context, "", "", "")
        onShowMessage("Auto-login credentials cleared")
    }

    // ------------------------------------------------------------------
    // Settings state
    // ------------------------------------------------------------------
    var autoStart by remember { mutableStateOf(BotController.isAutoStartEnabled(context)) }
    var notificationsOn by remember {
        mutableStateOf(notifPrefs.trades && notifPrefs.risk && notifPrefs.bot && notifPrefs.system)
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

    // ------------------------------------------------------------------
    // Agent access state
    // ------------------------------------------------------------------
    var relayUrlInput by remember { mutableStateOf(RelayConfig.relayUrl(context)) }
    var probeResult by remember { mutableStateOf<String?>(null) }
    var probing by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .padding(14.dp)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SectionHeader(title = "Control center", eyebrow = "Profile")
        Spacer(modifier = Modifier.height(14.dp))

        // ================= MT5 Accounts =================
        SectionCard(
            title = "MT5 Accounts",
            eyebrow = "Broker accounts",
            action = {
                val chip = when {
                    configured -> "ACTIVE"
                    profiles.isNotEmpty() -> "${profiles.size} SAVED"
                    else -> "NONE"
                }
                Text(
                    text = chip,
                    style = MtType.labelChip.copy(fontWeight = FontWeight.Bold),
                    color = if (configured) CrimsonPalette.Emerald else CrimsonPalette.TextSecondary,
                )
            },
        ) {
            // Active account summary
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp)),
                color = if (configured) CrimsonPalette.EmeraldContainer else CrimsonPalette.Ink3,
                border = BorderStroke(
                    1.dp,
                    if (configured) Color(0x402FBF71) else CrimsonPalette.Hairline,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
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
                            text = activeProfile
                                ?.name
                                ?.takeIf { it.isNotBlank() }
                                ?: "${credentials.login.ifBlank { "—" }} @ ${credentials.server.ifBlank { "—" }}",
                            style = MtType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = CrimsonPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (configured) {
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = "Login $loginText · $serverText",
                                style = MtType.caption,
                                color = CrimsonPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (configured) {
                        OutlineButton(
                            text = "Clear",
                            onClick = { clearCredentials() },
                            height = 30.dp,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Live account data
            if (online) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricTile(
                        label = "Balance",
                        value = balanceText,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Leverage",
                        value = leverageText,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                DenseRow(
                    title = "Login",
                    subtitle = loginText,
                )
                DenseRow(
                    title = "Server",
                    subtitle = serverText,
                )
                DenseRow(
                    title = "Currency",
                    subtitle = currencyText,
                )
            } else {
                Text(
                    text = "Connect the terminal to see live balance, equity and leverage.",
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Saved accounts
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
                    OutlineButton(
                        text = "Cancel edit",
                        onClick = { resetForm() },
                        height = 30.dp,
                    )
                }
            }
            if (profiles.isEmpty()) {
                Text(
                    text = "No accounts saved yet. Fill in the details below to save your first MT5 account.",
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    profiles.forEach { profile ->
                        val active = activeProfileId == profile.id
                        DenseRow(
                            title = profile.name.ifBlank { "${profile.login} @ ${profile.server}" },
                            subtitle = "${profile.login} · ${profile.server}",
                            leading = {
                                PersonIcon(
                                    color = if (active) CrimsonPalette.Emerald else mt.ink3,
                                    iconSize = 16.dp,
                                )
                            },
                            trailing = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    if (active) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(CrimsonPalette.EmeraldContainer)
                                                .border(
                                                    1.dp,
                                                    Color(0x402FBF71),
                                                    RoundedCornerShape(6.dp),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "ACTIVE",
                                                style = MtType.labelChip.copy(fontSize = 8.sp),
                                                color = CrimsonPalette.Emerald,
                                                maxLines = 1,
                                            )
                                        }
                                    } else {
                                        OutlineButton(
                                            text = "Use",
                                            onClick = { activateAccount(profile) },
                                            height = 30.dp,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    IconAction(
                                        contentDescription = "Edit ${profile.name}",
                                        onClick = { startEdit(profile) },
                                        size = 22.dp,
                                        tint = CrimsonPalette.TextSecondary,
                                    ) {
                                        EditCodeIcon(color = CrimsonPalette.TextSecondary, size = 14.dp)
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    IconAction(
                                        contentDescription = "Delete ${profile.name}",
                                        onClick = { deleteAccount(profile) },
                                        size = 22.dp,
                                        tint = CrimsonPalette.LossRed,
                                    ) {
                                        CloseXIcon(color = CrimsonPalette.LossRed, size = 14.dp)
                                    }
                                }
                            },
                        )
                        if (profile != profiles.last()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.72f)
                                    .padding(start = 76.dp)
                                    .height(1.dp)
                                    .background(CrimsonPalette.Hairline),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Add / edit account form
            Text(
                text = if (editingProfile != null) "EDIT ACCOUNT" else "ADD ACCOUNT",
                style = MtType.labelEyebrow,
                color = CrimsonPalette.Crimson,
            )
            if (editingProfile != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Editing: ${editingProfile.name.ifBlank { "${editingProfile.login} @ ${editingProfile.server}" }}",
                    style = MtType.caption,
                    color = CrimsonPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))

            OutlinedTextField(
                value = editName,
                onValueChange = { editName = it },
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
                value = editLogin,
                onValueChange = { editLogin = it },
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
                value = editPassword,
                onValueChange = { editPassword = it },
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
                value = editServer,
                onValueChange = { editServer = it },
                label = { Text("Server", style = MtType.caption) },
                singleLine = true,
                textStyle = MtType.bodyMd.copy(color = CrimsonPalette.TextPrimary),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
            )
            formError?.let { error ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = error,
                    style = MtType.caption,
                    color = CrimsonPalette.LossRed,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrimaryButton(
                    text = "Save account",
                    onClick = { saveAccount() },
                    modifier = Modifier.weight(1f),
                    height = 38.dp,
                    haptic = true,
                )
                OutlineButton(
                    text = "Cancel",
                    onClick = { resetForm() },
                    modifier = Modifier.weight(1f),
                    height = 38.dp,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // ================= Settings =================
        SectionCard(
            title = "Settings",
            eyebrow = "Preferences",
        ) {
            SettingRow(
                title = "Auto-start on app launch",
                subtitle = "Starts the MT5 Control bot automatically when the app opens.",
                checked = autoStart,
                onChange = { checked ->
                    autoStart = checked
                    BotController.setAutoStartEnabled(context, checked)
                    if (checked) BotController.maybeAutoStart(context)
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
            val notifOn = listOf(notifPrefs.trades, notifPrefs.risk, notifPrefs.bot, notifPrefs.system).count { it }
            SettingRow(
                title = "Notifications",
                subtitle = if (notifOn == 4) "All categories on" else "$notifOn / 4 categories",
                checked = notificationsOn,
                onChange = { checked ->
                    notificationsOn = checked
                    NotificationCenter.setCategoryEnabled(context, NotifCategory.TRADE, checked)
                    NotificationCenter.setCategoryEnabled(context, NotifCategory.RISK, checked)
                    NotificationCenter.setCategoryEnabled(context, NotifCategory.BOT, checked)
                    NotificationCenter.setCategoryEnabled(context, NotifCategory.SYSTEM, checked)
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
            SettingRow(
                title = "Kronos bias",
                subtitle = if (activeBot == null) "No active bot" else "Filters EA trades by the Kronos forecast bias",
                checked = kronosBias,
                enabled = activeBot != null,
                onChange = { checked ->
                    activeBot?.let { bot ->
                        val params = bot.params.toMutableMap()
                        if (checked) {
                            params["InpKronosBias"] = "true"
                        } else {
                            params.remove("InpKronosBias")
                        }
                        BotStore.save(context, bot.copy(params = params))
                    }
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
            DenseRow(
                title = "Theme",
                subtitle = "Ink & Vermilion · dark",
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(CrimsonPalette.Crimson),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Dark",
                            style = MtType.bodySm,
                            color = CrimsonPalette.TextPrimary,
                        )
                    }
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
            DenseRow(
                title = "Display",
                subtitle = "Compact cards · hairline borders · 14dp grid",
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // ================= Agent Access =================
        SectionCard(
            title = "Agent Access",
            eyebrow = "Agent API",
        ) {
            // MT5 PC runtime status
            val rtStatus = when {
                runtime.runtimeRunning -> "RUNNING" to CrimsonPalette.Emerald
                runtime.runtimeReady -> "READY" to mt.ink3
                runtime.initializing -> "INITIALIZING…" to CrimsonPalette.Amber
                else -> "STOPPED" to CrimsonPalette.TextMuted
            }
            DenseRow(
                title = "MT5 PC runtime",
                subtitle = runtime.statusMessage?.ifBlank { rtStatus.first.lowercase() } ?: rtStatus.first.lowercase(),
                trailing = {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(rtStatus.second.copy(alpha = 0.12f))
                            .border(1.dp, rtStatus.second.copy(alpha = 0.45f), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = rtStatus.first,
                            style = MtType.labelChip.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                            color = rtStatus.second,
                            maxLines = 1,
                        )
                    }
                },
            )
            if (runtime.runtimeReady && !runtime.runtimeRunning) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlineButton(
                    text = "Launch terminal",
                    onClick = {
                        val ok = RuntimeManager.launchMt5Terminal(context)
                        if (ok) onShowMessage("MT5 terminal launching")
                        else onShowMessage("Runtime not ready yet")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    height = 36.dp,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Agent API server
            val agentSubtitle = when {
                agentState.error != null -> agentState.error?.toString() ?: "Unknown error"
                agentState.running -> "Live on ${agentState.localUrl}${agentState.lanUrl?.let { " · LAN $it" } ?: ""}"
                else -> "Stopped"
            }
            SettingRow(
                title = "Agent API server",
                subtitle = agentSubtitle,
                checked = agentState.enabled,
                onChange = { AgentApiServer.setEnabled(context, it) },
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Relay URL
            Text(
                text = "Relay URL",
                style = MtType.labelEyebrow,
                color = CrimsonPalette.Crimson,
            )
            Spacer(modifier = Modifier.height(2.dp))
            OutlinedTextField(
                value = relayUrlInput,
                onValueChange = { relayUrlInput = it },
                label = { Text("Public relay endpoint", style = MtType.caption) },
                placeholder = { Text("https://relay.example.com", style = MtType.bodySm) },
                singleLine = true,
                textStyle = MtType.bodyMd.copy(color = CrimsonPalette.TextPrimary),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlineButton(
                text = "Save relay URL",
                onClick = {
                    RelayConfig.setRelayUrl(context, relayUrlInput)
                    relayUrlInput = RelayConfig.relayUrl(context)
                    onShowMessage("Relay URL saved")
                },
                modifier = Modifier.fillMaxWidth(),
                height = 36.dp,
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Bridge URL
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Bridge URL",
                        style = MtType.labelEyebrow,
                        color = CrimsonPalette.Crimson,
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = "http://127.0.0.1:8765",
                        style = MtType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                        color = CrimsonPalette.TextPrimary,
                        maxLines = 1,
                    )
                    Text(
                        text = "Loopback MT5 bridge (EA → phone)",
                        style = MtType.caption,
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 1,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                CopyButton(
                    text = "http://127.0.0.1:8765",
                    label = "Bridge",
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Relay health probe
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                OutlineButton(
                    text = if (probing) "Checking…" else "Probe relay health",
                    onClick = {
                        val base = RelayConfig.relayUrl(context)
                        if (!base.isBlank()) {
                            probing = true
                            probeResult = null
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { probeRelayHealth(base) }
                                probeResult = result
                                probing = false
                                onShowMessage(result)
                            }
                        } else {
                            onShowMessage("Set a relay URL first")
                        }
                    },
                    enabled = RelayConfig.relayUrl(context).isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    height = 36.dp,
                )
                if (probing) {
                    RefreshIcon(color = CrimsonPalette.TextSecondary, iconSize = 16.dp)
                }
            }
            probeResult?.let { result ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = result,
                    style = MtType.caption,
                    color = if (result.startsWith("Relay reachable")) CrimsonPalette.Emerald else CrimsonPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Agent token
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = maskToken(agentState.token),
                    style = MtType.numericSm.copy(color = CrimsonPalette.TextPrimary),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (agentState.token.isNotBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    CopyButton(
                        text = agentState.token,
                        label = "Token",
                        onCopied = { onShowMessage("Agent token copied") },
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlineButton(
                text = "Rotate token",
                onClick = {
                    val token = AgentApiServer.rotateToken(context)
                    onShowMessage("Agent token rotated · ${maskToken(token)}")
                },
                enabled = agentState.token.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                height = 36.dp,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // ================= Notifications =================
        SectionCard(
            title = "Notifications",
            eyebrow = "Alerts",
            action = {
                if (unread > 0) {
                    Text(
                        text = "$unread unread",
                        style = MtType.labelChip.copy(fontWeight = FontWeight.Bold),
                        color = CrimsonPalette.Amber,
                    )
                }
            },
        ) {
            val categories = listOf(
                Pair(NotifCategory.TRADE, Triple("TRADE", "Position opens and closes", CrimsonPalette.Emerald)),
                Pair(NotifCategory.RISK, Triple("RISK", "EA alerts, price alerts, kill switch", CrimsonPalette.LossRed)),
                Pair(NotifCategory.BOT, Triple("BOT", "Bot actions and job results", CrimsonPalette.Ember)),
                Pair(NotifCategory.SYSTEM, Triple("SYSTEM", "Bridge status and system events", CrimsonPalette.Amber)),
            )
            categories.forEachIndexed { index, item ->
                val (category, triple) = item
                val (title, desc, color) = triple
                val enabled = when (category) {
                    NotifCategory.TRADE -> notifPrefs.trades
                    NotifCategory.RISK -> notifPrefs.risk
                    NotifCategory.BOT -> notifPrefs.bot
                    NotifCategory.SYSTEM -> notifPrefs.system
                }
                DenseRow(
                    title = title,
                    subtitle = desc,
                    leading = {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(color),
                        )
                    },
                    trailing = {
                        Switch(
                            checked = enabled,
                            onCheckedChange = { checked ->
                                NotificationCenter.setCategoryEnabled(context, category, checked)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = color,
                                checkedTrackColor = color.copy(alpha = 0.20f),
                                uncheckedThumbColor = CrimsonPalette.TextMuted,
                                uncheckedTrackColor = CrimsonPalette.Ink3,
                            ),
                        )
                    },
                )
                if (index < categories.lastIndex) {
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            PrimaryButton(
                text = "Send test alert",
                onClick = {
                    NotificationCenter.sendTest(context)
                    onShowMessage("Test alert sent")
                },
                modifier = Modifier.fillMaxWidth(),
                height = 38.dp,
                haptic = true,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlineButton(
                    text = "Mark all read",
                    onClick = {
                        NotificationCenter.markAllRead(context)
                        onShowMessage("Notifications marked read")
                    },
                    modifier = Modifier.weight(1f),
                    height = 36.dp,
                )
                OutlineButton(
                    text = "Clear log",
                    onClick = {
                        NotificationCenter.clearLog(context)
                        onShowMessage("Notification log cleared")
                    },
                    modifier = Modifier.weight(1f),
                    height = 36.dp,
                    accent = CrimsonPalette.LossRed,
                    container = CrimsonPalette.LossContainer,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // ================= About / App info =================
        SectionCard(
            title = "About",
            eyebrow = "App info",
        ) {
            DenseRow(
                title = "Version",
                subtitle = com.winlator.BuildConfig.VERSION_NAME,
            )
            Spacer(modifier = Modifier.height(8.dp))
            DenseRow(
                title = "Build",
                subtitle = com.winlator.BuildConfig.VERSION_CODE.toString(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            DenseRow(
                title = "Release notes",
                subtitle = "View on GitHub",
                trailing = {
                    ExternalLinkIcon(color = CrimsonPalette.TextSecondary, size = 14.dp)
                },
                onClick = {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/johnnie-code/winlator-app/releases/latest"),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
            )
        }
    }
}

/** Compact section card with hairline border and an ink background. */
@Composable
private fun SectionCard(
    title: String,
    eyebrow: String?,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CrimsonPalette.Ink2)
            .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(12.dp)),
    ) {
        SectionHeader(
            title = title,
            eyebrow = eyebrow,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 2.dp),
            action = action,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            content = content,
        )
    }
}

/** Settings row: title, optional subtitle, trailing switch. */
@Composable
private fun SettingRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    DenseRow(
        title = title,
        subtitle = subtitle,
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = CrimsonPalette.Crimson,
                    uncheckedThumbColor = CrimsonPalette.TextSecondary,
                    uncheckedTrackColor = CrimsonPalette.Ink3,
                    uncheckedBorderColor = CrimsonPalette.GlassBorder,
                ),
            )
        },
    )
}

/** True when the saved credentials match a saved broker profile. */
private fun sameAccount(aLogin: String, aServer: String, profile: BrokerProfile): Boolean =
    aLogin.isNotBlank() && aServer.isNotBlank() &&
        aLogin.trim().equals(profile.login.trim(), ignoreCase = true) &&
        aServer.trim().equals(profile.server.trim(), ignoreCase = true)

/** Mask a secret so only the last 4 characters remain visible. */
private fun maskToken(token: String): String =
    if (token.isBlank()) "Not set" else "•••••••• ${token.takeLast(4)}"

/** Probe GET <base>/health on the relay and return a human-readable result. */
private fun probeRelayHealth(baseUrl: String): String {
    val url = try {
        java.net.URL(baseUrl.trimEnd('/') + "/health")
    } catch (e: Exception) {
        return "Invalid relay URL: ${e.message ?: e.javaClass.simpleName}"
    }
    val conn = try {
        url.openConnection() as java.net.HttpURLConnection
    } catch (e: Exception) {
        return "Unreachable: ${e.message ?: e.javaClass.simpleName}"
    }
    return try {
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.requestMethod = "GET"
        conn.useCaches = false
        val code = conn.responseCode
        val text = (if (code in 200..399) conn.inputStream else conn.errorStream)
            ?.bufferedReader(StandardCharsets.UTF_8)
            ?.use { it.readText() }
            .orEmpty()
        val obj = try {
            org.json.JSONObject(text)
        } catch (_: Exception) {
            null
        }
        if (code == 200 && obj != null) {
            val phoneConnected = obj.optBoolean("phoneConnected", false)
            val phoneVersion = obj.optString("phoneVersion", "")
            "Relay reachable — phoneConnected: $phoneConnected" +
                if (phoneVersion.isNotBlank()) " (phone v$phoneVersion)" else ""
        } else {
            "Relay returned HTTP $code${if (text.isNotBlank()) ": $text" else ""}"
        }
    } catch (e: Exception) {
        "Probe failed: ${e.message ?: e.javaClass.simpleName}"
    } finally {
        conn.disconnect()
    }
}

// ---------------------------------------------------------------------------
// Local icons (kept in this file so no other module is touched)
// ---------------------------------------------------------------------------

@Composable
private fun PersonIcon(color: Color, modifier: Modifier = Modifier, iconSize: Dp = 20.dp) {
    Canvas(modifier = modifier.size(iconSize)) {
        val w = size.width
        val h = size.height
        val sw = 1.8.dp.toPx()
        drawCircle(
            color = color,
            center = Offset(w * 0.5f, h * 0.32f),
            radius = w * 0.20f,
            style = Stroke(width = sw),
        )
        val body = Path().apply {
            moveTo(w * 0.24f, h * 0.62f)
            lineTo(w * 0.24f, h * 0.92f)
            lineTo(w * 0.76f, h * 0.92f)
            lineTo(w * 0.76f, h * 0.62f)
            close()
        }
        drawPath(body, color = color, style = Stroke(width = sw))
    }
}

@Composable
private fun RefreshIcon(color: Color, modifier: Modifier = Modifier, iconSize: Dp = 16.dp) {
    Canvas(modifier = modifier.size(iconSize)) {
        val w = size.width
        val h = size.height
        val sw = 1.8.dp.toPx()
        val arc = Path().apply {
            addArc(
                oval = Rect(w * 0.20f, h * 0.20f, w * 0.80f, h * 0.80f),
                startAngleDegrees = 120f,
                sweepAngleDegrees = 270f,
            )
        }
        drawPath(arc, color = color, style = Stroke(width = sw, cap = StrokeCap.Round))
        drawLine(
            color = color,
            start = Offset(w * 0.66f, h * 0.42f),
            end = Offset(w * 0.80f, h * 0.32f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(w * 0.66f, h * 0.42f),
            end = Offset(w * 0.60f, h * 0.28f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
    }
}
