package com.antigem.mt5control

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale

private data class BotConfigRequest(
    val template: BotTemplate?,
    val instance: BotInstance,
)

@Composable
fun BotsScreen(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mt = MaterialTheme.mtColors
    val botState by BotStore.state.collectAsState()
    val ctrlState by BotController.state.collectAsState()
    val jobsState by JobManager.state.collectAsState()
    val runtime by RuntimeManager.state.collectAsState()
    val flags by ControlStore.flags.collectAsState()
    val ui by ControlStore.ui.collectAsState()

    var readyBotId by rememberSaveable { mutableStateOf<String?>(null) }
    var configRequest by remember { mutableStateOf<BotConfigRequest?>(null) }
    var deleteTarget by remember { mutableStateOf<BotInstance?>(null) }

    LaunchedEffect(Unit) {
        try {
            JobManager.refreshAll(context)
        } catch (_: Exception) {
        }
        try {
            RuntimeManager.refreshStatus(context)
        } catch (_: Exception) {
        }
    }

    val bots = botState.bots
    val run = ctrlState.run
    val activeBot = botState.activeBotId?.let { id ->
        bots.firstOrNull { it.id == id }
    } ?: run.botId?.let { id ->
        bots.firstOrNull { it.id == id }
    }
    val readyBot = readyBotId?.let { id -> bots.firstOrNull { it.id == id } }
    val customExperts = jobsState.experts.filter {
        !it.name.equals(BotCatalog.BUILTIN_EXPERT, ignoreCase = true)
    }
    val now = System.currentTimeMillis()

    val startBot: (BotInstance) -> Unit = { bot ->
        BotController.start(context, bot)
            .onSuccess {
                readyBotId = bot.id
                onShowMessage("Starting ${bot.name}…")
            }
            .onFailure { err ->
                readyBotId = bot.id
                onShowMessage(err.message ?: "Could not start ${bot.name}")
            }
    }

    val stopBot: () -> Unit = {
        val previousId = activeBot?.id ?: readyBotId
        BotController.stop(context)
            .onSuccess {
                readyBotId = previousId
                onShowMessage("Bot stopped — entries paused")
            }
            .onFailure { err ->
                onShowMessage(err.message ?: "Could not stop bot")
            }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ---- Header ----
        item {
            Column {
                Text(
                    text = "BOT MARKETPLACE",
                    style = MtType.labelEyebrow,
                    color = mt.secondaryDeep,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Deploy a strategy",
                    style = MtType.headlineLg,
                    color = mt.ink,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Configure a built-in MT5 strategy or a custom expert, then let CrimsonDesk compile, attach and monitor it.",
                    style = MtType.bodySm,
                    color = mt.ink2,
                )
            }
        }

        // ---- Auto-start on launch ----
        item {
            var autoStart by remember { mutableStateOf(BotController.isAutoStartEnabled(context)) }
            GlassCard(
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "LAUNCH",
                            style = MtType.labelEyebrow,
                            color = mt.secondaryDeep,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Auto-start on launch",
                            style = MtType.bodyLg.copy(fontWeight = FontWeight.SemiBold),
                            color = mt.ink,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (autoStart) {
                                "Starts the active bot automatically once the MT5 runtime is ready."
                            } else {
                                "Start bots manually after launch."
                            },
                            style = MtType.bodySm,
                            color = mt.ink3,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = autoStart,
                        onCheckedChange = { checked ->
                            autoStart = checked
                            BotController.setAutoStartEnabled(context, checked)
                            if (checked) BotController.maybeAutoStart(context)
                            onShowMessage(if (checked) "Auto-start on launch enabled" else "Auto-start on launch disabled")
                        },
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
        }

        if (flags.killSwitch) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = CrimsonPalette.LossRed.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, CrimsonPalette.LossRed.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AlertTriangleIcon(color = CrimsonPalette.LossRed, size = 16.dp)
                        Spacer(modifier = Modifier.width(9.dp))
                        Text(
                            text = "Kill switch is engaged. Release it on the Desk before starting a bot.",
                            style = MtType.bodySm,
                            color = mt.onLossContainer,
                        )
                    }
                }
            }
        }

        // ---- Active / ready hero ----
        item {
            val phase = run.phase
            when {
                phase != BotPhase.STOPPED && (activeBot != null || run.botId != null) -> {
                    ActiveBotHeroCard(
                        bot = activeBot,
                        run = run,
                        eaOnline = ui.online,
                        onStop = stopBot,
                        onRetry = { activeBot?.let { startBot(it) } },
                        onDismissError = {
                            val previous = activeBot?.id
                            BotController.clearError(context)
                            if (previous != null) readyBotId = previous
                        },
                    )
                }
                readyBot != null -> {
                    ReadyBotCard(
                        bot = readyBot,
                        profiles = runtime.brokerProfiles,
                        onStart = { startBot(readyBot) },
                        onEdit = {
                            configRequest = BotConfigRequest(
                                template = BotCatalog.template(readyBot.templateId),
                                instance = readyBot,
                            )
                        },
                    )
                }
                else -> {
                    IdleBotHeroCard()
                }
            }
        }

        // ---- Saved bots (horizontal) ----
        if (bots.isNotEmpty()) {
            item {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "SAVED BOTS",
                            style = MtType.labelEyebrow,
                            color = mt.secondaryDeep,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${bots.size} configured",
                            style = MtType.caption,
                            color = mt.ink3,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(end = 4.dp),
                    ) {
                        items(bots, key = { it.id }) { bot ->
                            SavedBotCard(
                                bot = bot,
                                accountName = accountLabel(bot.accountId, runtime.brokerProfiles),
                                now = now,
                                onOpen = {
                                    configRequest = BotConfigRequest(
                                        template = BotCatalog.template(bot.templateId),
                                        instance = bot,
                                    )
                                },
                                onDelete = { deleteTarget = bot },
                            )
                        }
                    }
                }
            }
        }

        // ---- Strategy templates ----
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "STRATEGY VAULT",
                        style = MtType.labelEyebrow,
                        color = mt.secondaryDeep,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Built-in MT5 strategies",
                        style = MtType.titleMd,
                        color = mt.ink,
                    )
                }
                BotIcon(color = CrimsonPalette.Ember, size = 20.dp)
            }
        }

        items(BotCatalog.templates, key = { "template_${it.id}" }) { template ->
            StrategyCard(
                template = template,
                saved = bots.any { it.id == template.id || it.templateId == template.id },
                onConfigure = {
                    val instance = BotStore.instanceOf(context, template.id)
                    configRequest = BotConfigRequest(template = template, instance = instance)
                },
            )
        }

        // ---- Custom experts ----
        item {
            Column {
                Text(
                    text = "CUSTOM EXPERTS",
                    style = MtType.labelEyebrow,
                    color = mt.secondaryDeep,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Your uploaded MQL5 experts",
                    style = MtType.titleMd,
                    color = mt.ink,
                )
            }
        }

        if (customExperts.isEmpty()) {
            item {
                GlassCard(
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EditCodeIcon(color = mt.ink3, size = 20.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "No custom experts yet. Upload or edit an .mq5 expert in Jobs, or upload one through the Agent API (PUT /v1/experts/{name}).",
                            style = MtType.bodySm,
                            color = mt.ink2,
                        )
                    }
                }
            }
        } else {
            items(customExperts, key = { "expert_${it.name}" }) { expert ->
                CustomExpertCard(
                    expert = expert,
                    saved = bots.any {
                        it.templateId == "custom" &&
                            it.expertName.equals(expert.name, ignoreCase = true)
                    },
                    onConfigure = {
                        val existing = bots.firstOrNull {
                            it.templateId == "custom" &&
                                it.expertName.equals(expert.name, ignoreCase = true)
                        }
                        val instance = existing ?: BotInstance(
                            id = "custom_${expert.name}",
                            templateId = "custom",
                            name = expert.name,
                            expertName = expert.name,
                            symbol = "EURUSD",
                            period = "M15",
                            params = emptyMap(),
                            accountId = "",
                        )
                        configRequest = BotConfigRequest(template = null, instance = instance)
                    },
                )
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    // ---- Config sheet ----
    val request = configRequest
    if (request != null) {
        BotConfigSheet(
            template = request.template,
            initial = request.instance,
            profiles = runtime.brokerProfiles,
            onDismiss = { configRequest = null },
            onSave = { instance ->
                val saved = BotStore.save(context, instance)
                readyBotId = saved.id
                configRequest = null
                onShowMessage("Saved ${saved.name}")
            },
            onStart = { instance ->
                val saved = BotStore.save(context, instance)
                readyBotId = saved.id
                configRequest = null
                BotController.start(context, saved)
                    .onSuccess { onShowMessage("Starting ${saved.name}…") }
                    .onFailure { err ->
                        onShowMessage(err.message ?: "Could not start ${saved.name}")
                    }
            },
        )
    }

    // ---- Delete confirm ----
    val toDelete = deleteTarget
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = CrimsonPalette.GlassSurfaceSolid,
            titleContentColor = CrimsonPalette.TextPrimary,
            textContentColor = CrimsonPalette.TextSecondary,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Delete ${toDelete.name}?",
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text("The saved configuration is removed from this device. The strategy template stays available in the vault.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTarget = null
                        BotStore.delete(context, toDelete.id)
                        if (readyBotId == toDelete.id) readyBotId = null
                        onShowMessage("Deleted ${toDelete.name}")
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
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = CrimsonPalette.Ember)
                }
            },
        )
    }
}

@Composable
private fun IdleBotHeroCard() {
    val mt = MaterialTheme.mtColors
    GlassCard(
        cornerRadius = 22.dp,
        accentGlow = false,
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(CrimsonPalette.Crimson.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                BotIcon(color = CrimsonPalette.Crimson, size = 24.dp)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "NO ACTIVE BOT",
                    style = MtType.labelEyebrow,
                    color = CrimsonPalette.Ember,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "No bot is deployed",
                    style = MtType.titleLg,
                    color = mt.ink,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Pick a strategy below, tune its parameters and press Start bot.",
                    style = MtType.bodySm,
                    color = mt.ink2,
                )
            }
        }
    }
}

@Composable
private fun ReadyBotCard(
    bot: BotInstance,
    profiles: List<BrokerProfile>,
    onStart: () -> Unit,
    onEdit: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val template = BotCatalog.template(bot.templateId)
    val accent = template?.let { botAccent(it) } ?: CrimsonPalette.Ember
    GlassCard(
        cornerRadius = 22.dp,
        accentGlow = true,
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                BotIcon(color = accent, size = 22.dp)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "READY TO DEPLOY",
                    style = MtType.labelEyebrow,
                    color = CrimsonPalette.Ember,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = bot.name,
                    style = MtType.titleLg,
                    color = mt.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${bot.symbol} · ${bot.period} · ${template?.strategyLabel ?: bot.expertName}",
                    style = MtType.bodySm,
                    color = mt.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BotPhasePill(phase = BotPhase.STOPPED)
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF101017),
                border = BorderStroke(1.dp, mt.divider),
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        text = "EXPERT",
                        style = MtType.labelEyebrow,
                        color = mt.ink3,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = bot.expertName,
                        style = MtType.numericXs.copy(fontSize = 11.5.sp),
                        color = mt.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF101017),
                border = BorderStroke(1.dp, mt.divider),
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        text = "ACCOUNT",
                        style = MtType.labelEyebrow,
                        color = mt.ink3,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = accountLabel(bot.accountId, profiles),
                        style = MtType.bodySm,
                        color = mt.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onEdit,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.2.dp, mt.outlineStrong),
            ) {
                Text("Edit config", style = MtType.buttonMd, color = mt.ink)
            }
            Button(
                onClick = onStart,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CrimsonPalette.Crimson,
                    contentColor = Color.White,
                ),
            ) {
                BoltIcon(color = Color.White, size = 16.dp)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Start bot", style = MtType.buttonMd, color = Color.White)
            }
        }
    }
}

@Composable
private fun ActiveBotHeroCard(
    bot: BotInstance?,
    run: BotRun,
    eaOnline: Boolean,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val phase = run.phase
    val template = bot?.let { BotCatalog.template(it.templateId) }
    val accent = template?.let { botAccent(it) } ?: CrimsonPalette.Ember
    val busy = phase == BotPhase.STARTING || phase == BotPhase.ATTACHING
    val displayName = bot?.name ?: template?.name ?: run.botId ?: "Bot"
    val detail = if (bot != null) {
        "${bot.symbol} · ${bot.period} · ${template?.strategyLabel ?: bot.expertName}"
    } else {
        run.message
    }
    val ageMs = if (run.startedAt > 0L) {
        (System.currentTimeMillis() - run.startedAt).coerceAtLeast(0L)
    } else {
        0L
    }

    GlassCard(
        cornerRadius = 22.dp,
        accentGlow = true,
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                BotIcon(color = accent, size = 23.dp)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (phase == BotPhase.RUNNING) "ACTIVE BOT" else "BOT RUN",
                    style = MtType.labelEyebrow,
                    color = CrimsonPalette.Ember,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = displayName,
                    style = MtType.titleLg,
                    color = mt.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = detail,
                        style = MtType.bodySm,
                        color = mt.ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            BotPhasePill(phase = phase)
        }

        if (busy) {
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape),
                color = CrimsonPalette.Ember,
                trackColor = Color(0xFF232330),
            )
        }

        if (run.message.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            if (phase == BotPhase.ERROR) {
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
                        Text(
                            text = run.message,
                            style = MtType.bodySm,
                            color = mt.onLossContainer,
                        )
                    }
                }
            } else {
                Text(
                    text = run.message,
                    style = MtType.bodySm,
                    color = if (phase == BotPhase.RUNNING) mt.onProfitContainer else mt.ink2,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (phase == BotPhase.RUNNING) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (eaOnline) CrimsonPalette.SuccessGreen else CrimsonPalette.Amber,
                        ),
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = if (eaOnline) "EA online — heartbeat live" else "Waiting for EA heartbeat",
                    style = MtType.caption,
                    color = if (eaOnline) CrimsonPalette.SuccessGreen else CrimsonPalette.Amber,
                    modifier = Modifier.weight(1f),
                )
            } else if (run.jobId != null) {
                Text(
                    text = "JOB ${run.jobId}",
                    style = MtType.numericXs,
                    color = mt.ink3,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (ageMs > 0L) {
                Text(
                    text = fmtElapsed(ageMs),
                    style = MtType.numericXs,
                    color = mt.ink3,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            if (run.jobId != null && phase != BotPhase.RUNNING) {
                Text(
                    text = fmtElapsed(ageMs),
                    style = MtType.numericXs,
                    color = mt.ink3,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        when (phase) {
            BotPhase.STARTING, BotPhase.ATTACHING -> {
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.2.dp, CrimsonPalette.LossRed.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CrimsonPalette.LossRed.copy(alpha = 0.09f),
                    ),
                ) {
                    Text("Stop / Cancel", style = MtType.buttonMd, color = mt.onLossContainer)
                }
            }
            BotPhase.RUNNING -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (bot != null) {
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.2.dp, mt.outlineStrong),
                        ) {
                            Text("Restart", style = MtType.buttonMd, color = mt.ink)
                        }
                    }
                    Button(
                        onClick = onStop,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonPalette.LossRed.copy(alpha = 0.9f),
                            contentColor = Color.White,
                        ),
                    ) {
                        PowerIcon(color = Color.White, size = 15.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop bot", style = MtType.buttonMd, color = Color.White)
                    }
                }
            }
            BotPhase.PAUSED -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (bot != null) {
                        Button(
                            onClick = onRetry,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonPalette.Crimson,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text("Resume bot", style = MtType.buttonMd, color = Color.White)
                        }
                    }
                    OutlinedButton(
                        onClick = onStop,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.2.dp, CrimsonPalette.LossRed.copy(alpha = 0.55f)),
                    ) {
                        Text("Stop", style = MtType.buttonMd, color = mt.onLossContainer)
                    }
                }
            }
            BotPhase.ERROR -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (bot != null) {
                        Button(
                            onClick = onRetry,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonPalette.Crimson,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text("Retry start", style = MtType.buttonMd, color = Color.White)
                        }
                    }
                    OutlinedButton(
                        onClick = onDismissError,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.2.dp, mt.outlineStrong),
                    ) {
                        Text("Dismiss", style = MtType.buttonMd, color = mt.ink)
                    }
                }
            }
            BotPhase.STOPPED -> {
                if (bot != null) {
                    Button(
                        onClick = onRetry,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonPalette.Crimson,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Start bot", style = MtType.buttonMd, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun BotPhasePill(phase: BotPhase) {
    val color = when (phase) {
        BotPhase.STOPPED -> CrimsonPalette.TextMuted
        BotPhase.STARTING -> CrimsonPalette.Amber
        BotPhase.ATTACHING -> CrimsonPalette.Ember
        BotPhase.RUNNING -> CrimsonPalette.SuccessGreen
        BotPhase.PAUSED -> CrimsonPalette.Amber
        BotPhase.ERROR -> CrimsonPalette.LossRed
    }
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = phase.name,
                style = MtType.labelChip,
                color = color,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SavedBotCard(
    bot: BotInstance,
    accountName: String,
    now: Long,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val template = BotCatalog.template(bot.templateId)
    val accent = template?.let { botAccent(it) } ?: CrimsonPalette.Ember
    Surface(
        modifier = Modifier
            .width(218.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(18.dp),
        color = CrimsonPalette.GlassSurface,
        border = BorderStroke(1.dp, mt.glassBorder),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    BotIcon(color = accent, size = 19.dp)
                }
                Spacer(modifier = Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bot.name,
                        style = MtType.titleMd,
                        color = mt.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = template?.strategyLabel ?: "Custom expert",
                        style = MtType.caption,
                        color = mt.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center,
                ) {
                    CloseXIcon(color = mt.ink3, size = 12.dp)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = accent.copy(alpha = 0.11f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.32f)),
            ) {
                Text(
                    text = "${bot.symbol} · ${bot.period}",
                    style = MtType.numericXs.copy(fontWeight = FontWeight.Medium),
                    color = accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = accountName,
                style = MtType.caption,
                color = mt.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (bot.updatedAt > 0L) {
                    "Saved ${fmtRelative((now - bot.updatedAt).coerceAtLeast(0L))}"
                } else {
                    "Tap to configure"
                },
                style = MtType.caption,
                color = mt.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StrategyCard(
    template: BotTemplate,
    saved: Boolean,
    onConfigure: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val accent = botAccent(template)
    GlassCard(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onConfigure),
        cornerRadius = 20.dp,
        accentGlow = saved,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    ) {
                        Text(
                            text = template.badge,
                            style = MtType.labelChip,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF14141C),
                        border = BorderStroke(1.dp, mt.glassBorder),
                    ) {
                        Text(
                            text = template.risk.label.uppercase(Locale.US),
                            style = MtType.labelChip,
                            color = mt.ink2,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(9.dp))
                Text(
                    text = template.name,
                    style = MtType.titleLg,
                    color = mt.ink,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = template.tagline,
                    style = MtType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = CrimsonPalette.Ember,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                BotIcon(color = accent, size = 22.dp)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = template.description,
            style = MtType.bodySm,
            color = mt.ink2,
        )

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            template.tags.forEach { tag ->
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = Color(0xFF111118),
                    border = BorderStroke(1.dp, mt.divider),
                ) {
                    Text(
                        text = tag,
                        style = MtType.caption,
                        color = mt.ink2,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "DEFAULT PAIR",
                    style = MtType.labelEyebrow,
                    color = mt.ink3,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${template.defaultSymbol} · ${template.defaultPeriod}",
                    style = MtType.numericXs.copy(fontWeight = FontWeight.Medium),
                    color = mt.ink,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "STRATEGY",
                    style = MtType.labelEyebrow,
                    color = mt.ink3,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = template.strategyLabel,
                    style = MtType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = mt.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (saved) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    CheckIcon(color = CrimsonPalette.SuccessGreen, size = 14.dp)
                    Text(
                        text = "saved config",
                        style = MtType.caption,
                        color = CrimsonPalette.SuccessGreen,
                    )
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            Button(
                onClick = onConfigure,
                modifier = Modifier.height(40.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent.copy(alpha = 0.18f),
                    contentColor = accent,
                ),
                border = BorderStroke(1.1.dp, accent.copy(alpha = 0.55f)),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                Text(
                    text = if (saved) "Edit & deploy" else "Configure",
                    style = MtType.buttonMd,
                    color = accent,
                )
            }
        }
    }
}

@Composable
private fun CustomExpertCard(
    expert: ExpertEntry,
    saved: Boolean,
    onConfigure: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val accent = CrimsonPalette.Ember
    GlassCard(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onConfigure),
        cornerRadius = 20.dp,
        accentGlow = saved,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                EditCodeIcon(color = accent, size = 19.dp)
            }
            Spacer(modifier = Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = expert.name,
                    style = MtType.titleMd,
                    color = mt.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = if (expert.isBuiltIn) "Built-in expert" else "Custom MQL5 expert",
                    style = MtType.caption,
                    color = mt.ink3,
                    maxLines = 1,
                )
            }
            if (saved) {
                CheckIcon(color = CrimsonPalette.SuccessGreen, size = 16.dp)
                Spacer(modifier = Modifier.width(6.dp))
            }
            Button(
                onClick = onConfigure,
                modifier = Modifier.height(38.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent.copy(alpha = 0.16f),
                    contentColor = accent,
                ),
                border = BorderStroke(1.1.dp, accent.copy(alpha = 0.5f)),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) {
                Text("Configure", style = MtType.buttonMd, color = accent)
            }
        }
    }
}

@Composable
private fun BotConfigSheet(
    template: BotTemplate?,
    initial: BotInstance,
    profiles: List<BrokerProfile>,
    onDismiss: () -> Unit,
    onSave: (BotInstance) -> Unit,
    onStart: (BotInstance) -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val accent = template?.let { botAccent(it) } ?: CrimsonPalette.Ember
    val specs = template?.params ?: emptyList()
    val maxParam = specs.maxOfOrNull { it.max ?: 0.0 } ?: 0.0
    val useExtraTopInset = maxParam < 0.0 // always false; keeps layout stable

    var name by remember(initial.id) {
        mutableStateOf(initial.name.ifBlank { template?.name ?: initial.expertName })
    }
    var symbol by remember(initial.id) {
        mutableStateOf(initial.symbol.ifBlank { template?.defaultSymbol ?: "EURUSD" })
    }
    var period by remember(initial.id) {
        mutableStateOf(initial.period.ifBlank { template?.defaultPeriod ?: "M15" })
    }
    var accountId by remember(initial.id) { mutableStateOf(initial.accountId) }
    val paramValues = remember(initial.id) {
        mutableStateMapOf<String, String>().apply {
            putAll(initial.params)
            specs.forEach { spec ->
                if (!containsKey(spec.key)) put(spec.key, spec.defaultValue)
            }
        }
    }
    var actionError by remember(initial.id) { mutableStateOf<String?>(null) }

    val fieldErrors = specs.mapNotNull { spec ->
        val raw = paramValues[spec.key] ?: spec.defaultValue
        val err = validateBotParam(spec, raw)
        if (err != null) spec.key to err else null
    }.toMap()
    val crossErrors = mutableMapOf<String, String>()
    if (specs.any { it.key == "InpFastPeriod" } && specs.any { it.key == "InpSlowPeriod" }) {
        val fast = paramValues["InpFastPeriod"]?.trim()?.toDoubleOrNull()
        val slow = paramValues["InpSlowPeriod"]?.trim()?.toDoubleOrNull()
        if (fast != null && slow != null && fast == slow) {
            crossErrors["InpSlowPeriod"] = "Must differ from Fast EMA"
        }
    }
    if (specs.any { it.key == "InpRsiOversold" } && specs.any { it.key == "InpRsiOverbought" }) {
        val oversold = paramValues["InpRsiOversold"]?.trim()?.toDoubleOrNull()
        val overbought = paramValues["InpRsiOverbought"]?.trim()?.toDoubleOrNull()
        if (oversold != null && overbought != null && oversold >= overbought) {
            crossErrors["InpRsiOverbought"] = "Must be above Oversold"
        }
    }
    val allErrors = fieldErrors + crossErrors
    val symbolError = if (symbol.trim().isEmpty()) "Symbol is required" else null

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CrimsonPalette.Crimson,
        unfocusedBorderColor = mt.glassBorder,
        focusedTextColor = mt.ink,
        unfocusedTextColor = mt.ink,
        cursorColor = CrimsonPalette.Ember,
        focusedLabelColor = CrimsonPalette.Ember,
        unfocusedLabelColor = mt.ink3,
        errorBorderColor = CrimsonPalette.LossRed,
        errorLabelColor = CrimsonPalette.LossRed,
        errorTextColor = mt.ink,
        focusedSupportingTextColor = mt.ink3,
        unfocusedSupportingTextColor = mt.ink3,
        errorSupportingTextColor = CrimsonPalette.LossRed,
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        errorContainerColor = Color.Transparent,
    )

    val submit: (Boolean) -> Unit = { start ->
        val firstError = symbolError
            ?: allErrors.values.firstOrNull()
            ?: if (name.trim().isEmpty()) "Name is required" else null
        if (firstError != null) {
            actionError = firstError
        } else {
            actionError = null
            val templateId = template?.id ?: initial.templateId.ifBlank { "custom" }
            val finalExpert = template?.expertName ?: initial.expertName.ifBlank { templateId }
            val mergedParams = linkedMapOf<String, String>()
            mergedParams.putAll(initial.params)
            if (template != null) mergedParams.putAll(template.defaultParams)
            specs.forEach { spec ->
                mergedParams[spec.key] = (paramValues[spec.key] ?: spec.defaultValue).trim()
            }
            val built = initial.copy(
                name = name.trim().ifBlank { template?.name ?: initial.name.ifBlank { finalExpert } },
                templateId = templateId,
                expertName = finalExpert,
                symbol = symbol.trim().uppercase(Locale.US),
                period = period.trim().uppercase(Locale.US),
                params = mergedParams,
                accountId = accountId,
            )
            if (start) onStart(built) else onSave(built)
        }
    }

    val periodOptions = remember(template?.id, initial.period) {
        val base = BotCatalog.timeframeOptions()
        val current = initial.period.trim().uppercase(Locale.US)
        if (current.isNotEmpty() && current !in base) base + current else base
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = if (useExtraTopInset) 36.dp else 36.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.94f)
                    .imePadding(),
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                color = CrimsonPalette.GlassSurfaceSolid,
                border = BorderStroke(1.dp, mt.glassBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            BotIcon(color = accent, size = 20.dp)
                        }
                        Spacer(modifier = Modifier.width(11.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (template != null) "CONFIGURE STRATEGY" else "CONFIGURE CUSTOM EXPERT",
                                style = MtType.labelEyebrow,
                                color = mt.secondaryDeep,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = template?.name ?: initial.expertName,
                                style = MtType.titleLg,
                                color = mt.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (template != null) {
                                Text(
                                    text = "${template.strategyLabel} · ${template.expertName}",
                                    style = MtType.caption,
                                    color = mt.ink3,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1A1A24),
                            border = BorderStroke(1.dp, mt.glassBorder),
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                CloseXIcon(color = mt.ink2, size = 14.dp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // ---- Name ----
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Bot name") },
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors,
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // ---- Symbol ----
                    Text(
                        text = "SYMBOL",
                        style = MtType.labelEyebrow,
                        color = mt.ink3,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = symbol,
                        onValueChange = { symbol = it.uppercase(Locale.US) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = symbolError != null,
                        label = { Text("Symbol") },
                        supportingText = {
                            Text(
                                text = symbolError ?: "Pick a quick symbol or type any broker symbol.",
                                style = MtType.caption,
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        BotCatalog.defaultSymbols().forEach { sym ->
                            BotChoiceChip(
                                label = sym,
                                selected = symbol.trim().equals(sym, ignoreCase = true),
                                accent = accent,
                                onClick = { symbol = sym },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // ---- Timeframe ----
                    Text(
                        text = "TIMEFRAME",
                        style = MtType.labelEyebrow,
                        color = mt.ink3,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        periodOptions.forEach { tf ->
                            BotChoiceChip(
                                label = tf,
                                selected = period.trim().equals(tf, ignoreCase = true),
                                accent = accent,
                                onClick = { period = tf },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // ---- Account ----
                    Text(
                        text = "ACCOUNT",
                        style = MtType.labelEyebrow,
                        color = mt.ink3,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        BotChoiceChip(
                            label = "Active account",
                            selected = accountId.isBlank(),
                            accent = accent,
                            onClick = { accountId = "" },
                        )
                        profiles.forEach { profile ->
                            val label = profile.name.ifBlank {
                                profile.login.ifBlank { "Account" }
                            }
                            BotChoiceChip(
                                label = label,
                                selected = accountId == profile.id,
                                accent = accent,
                                onClick = { accountId = profile.id },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = if (profiles.isEmpty()) {
                            "No saved broker profiles yet. The active account from Setup is used."
                        } else {
                            "The chosen profile is activated before the bot starts."
                        },
                        style = MtType.caption,
                        color = mt.ink3,
                    )

                    // ---- Parameters ----
                    if (specs.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "STRATEGY PARAMETERS",
                            style = MtType.labelEyebrow,
                            color = mt.ink3,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            specs.forEach { spec ->
                                val value = paramValues[spec.key] ?: spec.defaultValue
                                val error = allErrors[spec.key]
                                when (spec.kind) {
                                    BotParamKind.BOOLEAN -> {
                                        val checked = value.equals("true", ignoreCase = true)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF101017))
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = spec.label,
                                                    style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                                                    color = mt.ink,
                                                )
                                                if (spec.help.isNotBlank()) {
                                                    Text(
                                                        text = spec.help,
                                                        style = MtType.caption,
                                                        color = mt.ink3,
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Switch(
                                                checked = checked,
                                                onCheckedChange = { on ->
                                                    paramValues[spec.key] = if (on) "true" else "false"
                                                },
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
                                    BotParamKind.CHOICE -> {
                                        Column {
                                            Text(
                                                text = spec.label,
                                                style = MtType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                                                color = mt.ink,
                                            )
                                            Spacer(modifier = Modifier.height(5.dp))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            ) {
                                                spec.options.forEach { option ->
                                                    BotChoiceChip(
                                                        label = option.label,
                                                        selected = value == option.value,
                                                        accent = accent,
                                                        onClick = {
                                                            paramValues[spec.key] = option.value
                                                        },
                                                    )
                                                }
                                            }
                                            if (error != null) {
                                                Spacer(modifier = Modifier.height(3.dp))
                                                Text(
                                                    text = error,
                                                    style = MtType.caption,
                                                    color = CrimsonPalette.LossRed,
                                                )
                                            } else if (spec.help.isNotBlank()) {
                                                Spacer(modifier = Modifier.height(3.dp))
                                                Text(
                                                    text = spec.help,
                                                    style = MtType.caption,
                                                    color = mt.ink3,
                                                )
                                            }
                                        }
                                    }
                                    BotParamKind.NUMBER, BotParamKind.INTEGER -> {
                                        OutlinedTextField(
                                            value = value,
                                            onValueChange = { paramValues[spec.key] = it },
                                            modifier = Modifier.fillMaxWidth(),
                                            singleLine = true,
                                            isError = error != null,
                                            label = { Text(spec.label) },
                                            suffix = {
                                                if (spec.suffix.isNotBlank()) {
                                                    Text(
                                                        text = spec.suffix,
                                                        style = MtType.caption,
                                                        color = mt.ink3,
                                                    )
                                                }
                                            },
                                            supportingText = {
                                                val rangeText = when {
                                                    spec.min != null && spec.max != null ->
                                                        "${trimBotNum(spec.min)} – ${trimBotNum(spec.max)}"
                                                    spec.min != null -> "≥ ${trimBotNum(spec.min)}"
                                                    spec.max != null -> "≤ ${trimBotNum(spec.max)}"
                                                    else -> ""
                                                }
                                                val text = error ?: listOfNotNull(
                                                    spec.help.takeIf { it.isNotBlank() },
                                                    rangeText.takeIf { it.isNotBlank() }?.let { "Range $it" },
                                                ).joinToString(" · ")
                                                Text(text = text, style = MtType.caption)
                                            },
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = if (spec.kind == BotParamKind.INTEGER) {
                                                    KeyboardType.Number
                                                } else {
                                                    KeyboardType.Decimal
                                                },
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = fieldColors,
                                        )
                                    }
                                    BotParamKind.TEXT -> {
                                        OutlinedTextField(
                                            value = value,
                                            onValueChange = { paramValues[spec.key] = it },
                                            modifier = Modifier.fillMaxWidth(),
                                            singleLine = true,
                                            isError = error != null,
                                            label = { Text(spec.label) },
                                            supportingText = {
                                                Text(
                                                    text = error ?: spec.help,
                                                    style = MtType.caption,
                                                )
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = fieldColors,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(14.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF101017),
                            border = BorderStroke(1.dp, mt.divider),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                EditCodeIcon(color = mt.ink3, size = 15.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "This custom expert runs with its own MQL5 input defaults. CrimsonDesk compiles it, attaches it to ${symbol.ifBlank { "the chart" }} ${period} and streams its state.",
                                    style = MtType.bodySm,
                                    color = mt.ink2,
                                )
                            }
                        }
                    }

                    // ---- Error summary ----
                    val shownError = actionError
                    if (!shownError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = CrimsonPalette.LossRed.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, CrimsonPalette.LossRed.copy(alpha = 0.4f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AlertTriangleIcon(color = CrimsonPalette.LossRed, size = 14.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = shownError,
                                    style = MtType.bodySm,
                                    color = mt.onLossContainer,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { submit(false) },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.2.dp, mt.outlineStrong),
                        ) {
                            Text("Save", style = MtType.buttonMd, color = mt.ink)
                        }
                        Button(
                            onClick = { submit(true) },
                            modifier = Modifier
                                .weight(1.2f)
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonPalette.Crimson,
                                contentColor = Color.White,
                            ),
                        ) {
                            BoltIcon(color = Color.White, size = 16.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start bot", style = MtType.buttonMd, color = Color.White)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun BotChoiceChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    Surface(
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.22f) else Color(0xFF14141C),
        border = BorderStroke(
            1.dp,
            if (selected) accent.copy(alpha = 0.85f) else mt.glassBorder,
        ),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MtType.labelBadge,
            color = if (selected) Color.White else mt.ink2,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

private fun botAccent(template: BotTemplate): Color = when (template.risk) {
    BotRisk.CONSERVATIVE -> CrimsonPalette.Emerald
    BotRisk.BALANCED -> CrimsonPalette.Crimson
    BotRisk.AGGRESSIVE -> CrimsonPalette.Ember
}

private fun accountLabel(accountId: String, profiles: List<BrokerProfile>): String {
    if (accountId.isBlank()) return "Active account"
    val profile = profiles.firstOrNull { it.id == accountId }
        ?: return "Account ${accountId.take(8)}"
    return profile.name.ifBlank { profile.login.ifBlank { "Account" } }
}

private fun trimBotNum(value: Double): String {
    return if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}

private fun validateBotParam(spec: BotParamSpec, raw: String): String? {
    val value = raw.trim()
    return when (spec.kind) {
        BotParamKind.NUMBER -> {
            if (value.isEmpty()) return "Enter a number"
            val n = value.toDoubleOrNull()
            when {
                n == null || n.isNaN() || n.isInfinite() -> "Enter a number"
                spec.min != null && n < spec.min -> "Minimum is ${trimBotNum(spec.min)}"
                spec.max != null && n > spec.max -> "Maximum is ${trimBotNum(spec.max)}"
                else -> null
            }
        }
        BotParamKind.INTEGER -> {
            if (value.isEmpty()) return "Enter a whole number"
            val n = value.toLongOrNull()
            when {
                n == null -> "Enter a whole number"
                spec.min != null && n.toDouble() < spec.min -> "Minimum is ${trimBotNum(spec.min)}"
                spec.max != null && n.toDouble() > spec.max -> "Maximum is ${trimBotNum(spec.max)}"
                else -> null
            }
        }
        BotParamKind.CHOICE -> {
            if (spec.options.isNotEmpty() && spec.options.none { it.value == value }) {
                "Pick one of the listed options"
            } else {
                null
            }
        }
        else -> null
    }
}
