package com.antigem.mt5control

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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

    // Seeded MT5 Control bot: always shown first so there is one obvious
    // start/stop surface even before anything has been saved.
    val controlBot = remember(bots, context) {
        bots.firstOrNull { it.id == "mt5_control" }
            ?: bots.firstOrNull { it.templateId == "crimson_trend" }
            ?: defaultSeedBot(context)
    }
    val savedBots = bots.filter { it.id != controlBot.id }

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
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // ---- Compact header ----
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BOTS · STRATEGY VAULT",
                        style = MtType.labelEyebrow,
                        color = CrimsonPalette.TextMuted,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Deploy a strategy",
                        style = MtType.headlineLg,
                        color = CrimsonPalette.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "MT5 Control, built-in strategies and custom experts — compiled and attached by Kurenai.",
                        style = MtType.bodySm,
                        color = CrimsonPalette.TextSecondary,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = CrimsonPalette.Ink2,
                    border = BorderStroke(1.dp, CrimsonPalette.Hairline),
                ) {
                    Text(
                        text = "${bots.size} saved",
                        style = MtType.numericXs,
                        color = CrimsonPalette.TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        maxLines = 1,
                    )
                }
            }
        }

        if (flags.killSwitch) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = CrimsonPalette.LossRed.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, CrimsonPalette.LossRed.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AlertTriangleIcon(color = CrimsonPalette.LossRed, size = 15.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Kill switch is engaged. Release it on the Desk before starting a bot.",
                            style = MtType.bodySm,
                            color = mt.onLossContainer,
                        )
                    }
                }
            }
        }

        // ---- Seeded MT5 Control card (start / stop + auto-start) ----
        item {
            var autoStart by remember { mutableStateOf(BotController.isAutoStartEnabled(context)) }
            Mt5ControlCard(
                bot = controlBot,
                run = run,
                eaOnline = ui.online,
                autoStart = autoStart,
                onAutoStartChange = { checked ->
                    autoStart = checked
                    BotController.setAutoStartEnabled(context, checked)
                    if (checked) BotController.maybeAutoStart(context)
                    onShowMessage(
                        if (checked) {
                            "Auto-start on launch enabled"
                        } else {
                            "Auto-start on launch disabled"
                        },
                    )
                },
                onStart = { startBot(controlBot) },
                onStop = stopBot,
                onRestart = { startBot(controlBot) },
                onEdit = {
                    configRequest = BotConfigRequest(
                        template = BotCatalog.template(controlBot.templateId),
                        instance = controlBot,
                    )
                },
                onDismissError = {
                    BotController.clearError(context)
                    readyBotId = controlBot.id
                },
            )
        }

        // ---- Saved configurations (dense rows) ----
        if (savedBots.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Saved bots",
                    eyebrow = "CONFIGURATIONS",
                    count = "${savedBots.size}",
                )
            }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CrimsonPalette.Ink2)
                        .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(12.dp)),
                ) {
                    savedBots.forEachIndexed { idx, bot ->
                        val template = BotCatalog.template(bot.templateId)
                        val accent = template?.let { botAccent(it) } ?: CrimsonPalette.Ember
                        DenseRow(
                            title = bot.name,
                            subtitle = "${bot.symbol} · ${bot.period} · ${accountLabel(bot.accountId, runtime.brokerProfiles)}",
                            leading = { BotGlyphTile(accent = accent, size = 24.dp, iconSize = 13.dp) },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (bot.updatedAt > 0L) {
                                        Text(
                                            text = fmtRelative((now - bot.updatedAt).coerceAtLeast(0L)),
                                            style = MtType.caption.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
                                            color = CrimsonPalette.TextMuted,
                                            maxLines = 1,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(8.dp))
                                            .pressScale(haptic = true) { deleteTarget = bot },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CloseXIcon(color = CrimsonPalette.TextMuted, size = 12.dp)
                                    }
                                }
                            },
                            onClick = {
                                configRequest = BotConfigRequest(
                                    template = template,
                                    instance = bot,
                                )
                            },
                        )
                        if (idx < savedBots.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 46.dp)
                                    .height(1.dp)
                                    .background(CrimsonPalette.Hairline),
                            )
                        }
                    }
                }
            }
        }

        // ---- Strategy templates: compact 2-column grid ----
        item {
            SectionHeader(
                title = "Strategy vault",
                eyebrow = "BUILT-IN MT5",
                count = "${BotCatalog.templates.size}",
            )
        }
        items(
            items = BotCatalog.templates.chunked(2),
            key = { row -> "template_row_${row.first().id}" },
        ) { rowTemplates ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowTemplates.forEach { template ->
                    StrategyCard(
                        template = template,
                        saved = bots.any { it.id == template.id || it.templateId == template.id },
                        onConfigure = {
                            val instance = BotStore.instanceOf(context, template.id)
                            configRequest = BotConfigRequest(template = template, instance = instance)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowTemplates.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        // ---- Custom experts ----
        item {
            SectionHeader(
                title = "Custom experts",
                eyebrow = "MQL5",
                count = "${customExperts.size}",
            )
        }

        if (customExperts.isEmpty()) {
            item {
                EmptyState(
                    title = "No custom experts yet",
                    subtitle = "Upload or edit an .mq5 expert in Jobs, or PUT /v1/experts/{name} through the Agent API.",
                )
            }
        } else {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CrimsonPalette.Ink2)
                        .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(12.dp)),
                ) {
                    customExperts.forEachIndexed { idx, expert ->
                        val saved = bots.any {
                            it.templateId == "custom" &&
                                it.expertName.equals(expert.name, ignoreCase = true)
                        }
                        DenseRow(
                            title = expert.name,
                            subtitle = if (expert.isBuiltIn) "Built-in expert" else "Custom MQL5 expert",
                            leading = {
                                BotGlyphTile(
                                    accent = CrimsonPalette.Ember,
                                    size = 24.dp,
                                    iconSize = 13.dp,
                                    isCode = true,
                                )
                            },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (saved) {
                                        CheckIcon(color = CrimsonPalette.Emerald, size = 13.dp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = "Configure",
                                        style = MtType.buttonMd.copy(fontSize = 10.5.sp),
                                        color = CrimsonPalette.Ember,
                                    )
                                }
                            },
                            onClick = {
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
                        if (idx < customExperts.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 46.dp)
                                    .height(1.dp)
                                    .background(CrimsonPalette.Hairline),
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(4.dp)) }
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
            containerColor = MaterialTheme.mtColors.dialogSurface,
            titleContentColor = CrimsonPalette.TextPrimary,
            textContentColor = CrimsonPalette.TextSecondary,
            shape = RoundedCornerShape(14.dp),
            title = {
                Text(
                    text = "Delete ${toDelete.name}?",
                    style = MtType.titleLg.copy(fontSize = 15.sp),
                    color = CrimsonPalette.TextPrimary,
                )
            },
            text = {
                Text(
                    text = "The saved configuration is removed from this device. The strategy template stays available in the vault.",
                    style = MtType.bodyMd,
                    color = CrimsonPalette.TextSecondary,
                )
            },
            confirmButton = {
                PrimaryButton(
                    text = "Delete",
                    onClick = {
                        deleteTarget = null
                        BotStore.delete(context, toDelete.id)
                        if (readyBotId == toDelete.id) readyBotId = null
                        onShowMessage("Deleted ${toDelete.name}")
                    },
                    height = 38.dp,
                )
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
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
private fun Mt5ControlCard(
    bot: BotInstance,
    run: BotRun,
    eaOnline: Boolean,
    autoStart: Boolean,
    onAutoStartChange: (Boolean) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onEdit: () -> Unit,
    onDismissError: () -> Unit,
) {
    val phase = run.phase
    val template = BotCatalog.template(bot.templateId)
    val detail = "${bot.symbol} · ${bot.period} · ${template?.strategyLabel ?: bot.expertName}"
    val busy = phase == BotPhase.STARTING || phase == BotPhase.ATTACHING
    val running = phase == BotPhase.RUNNING
    val elapsed = if (run.startedAt > 0L) {
        (System.currentTimeMillis() - run.startedAt).coerceAtLeast(0L)
    } else {
        0L
    }

    GlassCard(
        cornerRadius = 12.dp,
        accentGlow = running,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BotGlyphTile(
                accent = CrimsonPalette.Crimson,
                size = 32.dp,
                iconSize = 16.dp,
            )
            Spacer(modifier = Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "MT5 CONTROL",
                    style = MtType.labelEyebrow.copy(fontSize = 9.sp, lineHeight = 12.sp),
                    color = CrimsonPalette.TextMuted,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = bot.name,
                    style = MtType.titleMd.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = CrimsonPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = detail,
                    style = MtType.numericXs.copy(fontSize = 9.5.sp, lineHeight = 13.sp),
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            BotPhasePill(phase = phase)
        }

        if (busy) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = CrimsonPalette.Ember,
                trackColor = CrimsonPalette.Ink3,
            )
        }

        if (phase != BotPhase.STOPPED && run.message.isNotBlank()) {
            val isError = phase == BotPhase.ERROR
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = if (isError) CrimsonPalette.LossRed.copy(alpha = 0.10f) else CrimsonPalette.Ink3,
                border = BorderStroke(
                    1.dp,
                    if (isError) CrimsonPalette.LossRed.copy(alpha = 0.38f) else CrimsonPalette.Hairline,
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isError) {
                        AlertTriangleIcon(color = CrimsonPalette.LossRed, size = 13.dp)
                    } else {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    when {
                                        running && eaOnline -> CrimsonPalette.Emerald
                                        running -> CrimsonPalette.Amber
                                        else -> CrimsonPalette.Amber
                                    },
                                ),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = run.message,
                        style = MtType.bodySm.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                        color = if (isError) CrimsonPalette.TextPrimary else CrimsonPalette.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (!isError && run.jobId != null) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "JOB ${run.jobId}",
                            style = MtType.numericXs.copy(fontSize = 9.sp),
                            color = CrimsonPalette.TextMuted,
                            maxLines = 1,
                        )
                    } else if (!isError && elapsed > 0L) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = fmtElapsed(elapsed),
                            style = MtType.numericXs.copy(fontSize = 9.sp),
                            color = CrimsonPalette.TextMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (phase) {
                BotPhase.STARTING, BotPhase.ATTACHING -> {
                    OutlineButton(
                        text = "Stop / cancel",
                        onClick = onStop,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                        accent = CrimsonPalette.LossRed,
                        container = CrimsonPalette.LossContainer,
                    )
                    OutlineButton(
                        text = "Edit",
                        onClick = onEdit,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                    )
                }
                BotPhase.RUNNING -> {
                    OutlineButton(
                        text = "Stop",
                        onClick = onStop,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                        accent = CrimsonPalette.LossRed,
                        container = CrimsonPalette.LossContainer,
                        leadingIcon = { tint -> PowerIcon(color = tint, size = 13.dp) },
                    )
                    OutlineButton(
                        text = "Restart",
                        onClick = onRestart,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                    )
                    IconAction(
                        contentDescription = "Edit bot",
                        onClick = onEdit,
                        size = 30.dp,
                        icon = { tint -> EditCodeIcon(color = tint, size = 15.dp) },
                    )
                }
                BotPhase.PAUSED -> {
                    PrimaryButton(
                        text = "Resume",
                        onClick = onRestart,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                    )
                    OutlineButton(
                        text = "Stop",
                        onClick = onStop,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                        accent = CrimsonPalette.LossRed,
                        container = CrimsonPalette.LossContainer,
                    )
                    IconAction(
                        contentDescription = "Edit bot",
                        onClick = onEdit,
                        size = 30.dp,
                        icon = { tint -> EditCodeIcon(color = tint, size = 15.dp) },
                    )
                }
                BotPhase.ERROR -> {
                    PrimaryButton(
                        text = "Retry start",
                        onClick = onRestart,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                    )
                    OutlineButton(
                        text = "Dismiss",
                        onClick = onDismissError,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                    )
                    IconAction(
                        contentDescription = "Edit bot",
                        onClick = onEdit,
                        size = 30.dp,
                        icon = { tint -> EditCodeIcon(color = tint, size = 15.dp) },
                    )
                }
                BotPhase.STOPPED -> {
                    PrimaryButton(
                        text = "Start",
                        onClick = onStart,
                        modifier = Modifier.weight(1.2f),
                        height = 36.dp,
                        haptic = true,
                        leadingIcon = { tint -> BoltIcon(color = tint, size = 14.dp) },
                    )
                    OutlineButton(
                        text = "Edit",
                        onClick = onEdit,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(CrimsonPalette.Hairline),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Auto-start on launch",
                    style = MtType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = CrimsonPalette.TextPrimary,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = if (autoStart) {
                        "Starts the active bot once the MT5 runtime is ready."
                    } else {
                        "Start bots manually after launch."
                    },
                    style = MtType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp),
                    color = CrimsonPalette.TextMuted,
                    maxLines = 2,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = autoStart,
                onCheckedChange = onAutoStartChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = CrimsonPalette.Crimson,
                    uncheckedThumbColor = CrimsonPalette.TextSecondary,
                    uncheckedTrackColor = CrimsonPalette.Ink3,
                    uncheckedBorderColor = CrimsonPalette.Hairline,
                ),
            )
        }
    }
}

@Composable
private fun BotGlyphTile(
    accent: Color,
    size: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    isCode: Boolean = false,
) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(accent.copy(alpha = 0.13f))
            .border(1.dp, accent.copy(alpha = 0.30f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (isCode) {
            EditCodeIcon(color = accent, size = iconSize)
        } else {
            BotIcon(color = accent, size = iconSize)
        }
    }
}

@Composable
private fun BotPhasePill(phase: BotPhase) {
    val color = when (phase) {
        BotPhase.STOPPED -> CrimsonPalette.TextMuted
        BotPhase.STARTING -> CrimsonPalette.Amber
        BotPhase.ATTACHING -> CrimsonPalette.Ember
        BotPhase.RUNNING -> CrimsonPalette.Emerald
        BotPhase.PAUSED -> CrimsonPalette.Amber
        BotPhase.ERROR -> CrimsonPalette.LossRed
    }
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.13f))
            .border(1.dp, color.copy(alpha = 0.40f), shape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color),
        )
        Text(
            text = phase.name,
            style = MtType.labelChip.copy(fontSize = 8.5.sp, lineHeight = 11.sp),
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun StrategyCard(
    template: BotTemplate,
    saved: Boolean,
    onConfigure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = botAccent(template)
    val shape = RoundedCornerShape(12.dp)
    val paramsSummary = remember(template.id) {
        template.params.take(2).joinToString(" · ") { spec ->
            val value = template.defaultParams[spec.key] ?: spec.defaultValue
            "${spec.label} $value"
        }
    }
    Column(
        modifier = modifier
            .height(116.dp)
            .clip(shape)
            .background(CrimsonPalette.Ink2)
            .border(
                1.dp,
                if (saved) accent.copy(alpha = 0.35f) else CrimsonPalette.Hairline,
                shape,
            )
            .pressScale(haptic = true, onClick = onConfigure)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(accent.copy(alpha = 0.13f))
                    .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = template.risk.label.uppercase(Locale.US),
                    style = MtType.labelChip.copy(fontSize = 8.sp, lineHeight = 10.sp),
                    color = accent,
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (saved) {
                CheckIcon(color = CrimsonPalette.Emerald, size = 12.dp)
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = template.name,
            style = MtType.titleMd.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
            color = CrimsonPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = template.tagline,
            style = MtType.bodySm.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
            color = CrimsonPalette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = if (paramsSummary.isBlank()) {
                "${template.defaultSymbol} · ${template.defaultPeriod}"
            } else {
                paramsSummary
            },
            style = MtType.numericXs.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
            color = CrimsonPalette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (saved) "Saved · edit" else "Configure",
                style = MtType.buttonMd.copy(fontSize = 10.sp, lineHeight = 13.sp),
                color = accent,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = template.defaultSymbol,
                style = MtType.numericXs.copy(fontSize = 9.sp, lineHeight = 12.sp),
                color = CrimsonPalette.TextMuted,
                maxLines = 1,
            )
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
    val accent = template?.let { botAccent(it) } ?: CrimsonPalette.Ember
    val specs = template?.params ?: emptyList()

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
                .padding(top = 28.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.94f)
                    .imePadding(),
                shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                color = MaterialTheme.mtColors.dialogSurface,
                border = BorderStroke(1.dp, CrimsonPalette.Hairline),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                ) {
                    // Sheet header
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .padding(top = 8.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            SheetHandle()
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (template != null) {
                                        "CONFIGURE STRATEGY"
                                    } else {
                                        "CONFIGURE CUSTOM EXPERT"
                                    },
                                    style = MtType.labelEyebrow.copy(fontSize = 9.sp, lineHeight = 12.sp),
                                    color = accent,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = template?.name ?: initial.expertName,
                                    style = MtType.titleLg.copy(fontSize = 15.sp, lineHeight = 19.sp),
                                    color = CrimsonPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (template != null) {
                                    Text(
                                        text = "${template.strategyLabel} · ${template.expertName}",
                                        style = MtType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp),
                                        color = CrimsonPalette.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(9.dp))
                                    .pressScale(haptic = true, onClick = onDismiss),
                                contentAlignment = Alignment.Center,
                            ) {
                                CloseXIcon(color = CrimsonPalette.TextSecondary, size = 13.dp)
                            }
                        }
                    }

                    // Scrollable form
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp)
                            .padding(top = 12.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BotField(
                            label = "Bot name",
                            value = name,
                            onValueChange = { name = it },
                            mono = false,
                        )

                        BotField(
                            label = "Symbol",
                            value = symbol,
                            onValueChange = { symbol = it.uppercase(Locale.US) },
                            isError = symbolError != null,
                            helper = symbolError ?: "Pick a quick symbol or type any broker symbol.",
                        )
                        FilterChipRow(
                            options = BotCatalog.defaultSymbols().map { ChipOption(it, it) },
                            selected = setOf(symbol.trim().uppercase(Locale.US)),
                            onToggle = { symbol = it },
                        )

                        BotGroupLabel("TIMEFRAME")
                        FilterChipRow(
                            options = periodOptions.map { ChipOption(it, it) },
                            selected = setOf(period.trim().uppercase(Locale.US)),
                            onToggle = { period = it },
                        )

                        BotGroupLabel("ACCOUNT")
                        FilterChipRow(
                            options = buildList {
                                add(ChipOption("", "Active account"))
                                profiles.forEach { profile ->
                                    val label = profile.name.ifBlank {
                                        profile.login.ifBlank { "Account" }
                                    }
                                    add(ChipOption(profile.id, label))
                                }
                            },
                            selected = setOf(accountId),
                            onToggle = { accountId = it },
                        )
                        Text(
                            text = if (profiles.isEmpty()) {
                                "No saved broker profiles yet. The active account from Setup is used."
                            } else {
                                "The chosen profile is activated before the bot starts."
                            },
                            style = MtType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp),
                            color = CrimsonPalette.TextMuted,
                        )

                        if (specs.isNotEmpty()) {
                            BotGroupLabel("STRATEGY PARAMETERS")
                            specs.forEach { spec ->
                                val value = paramValues[spec.key] ?: spec.defaultValue
                                val error = allErrors[spec.key]
                                when (spec.kind) {
                                    BotParamKind.BOOLEAN -> {
                                        val checked = value.equals("true", ignoreCase = true)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(CrimsonPalette.Ink3)
                                                .border(
                                                    1.dp,
                                                    CrimsonPalette.Hairline,
                                                    RoundedCornerShape(10.dp),
                                                )
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = spec.label,
                                                    style = MtType.caption.copy(
                                                        fontSize = 10.5.sp,
                                                        lineHeight = 13.sp,
                                                        fontWeight = FontWeight.Medium,
                                                    ),
                                                    color = CrimsonPalette.TextPrimary,
                                                )
                                                if (spec.help.isNotBlank()) {
                                                    Text(
                                                        text = spec.help,
                                                        style = MtType.caption.copy(
                                                            fontSize = 10.sp,
                                                            lineHeight = 13.sp,
                                                        ),
                                                        color = CrimsonPalette.TextMuted,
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
                                                    uncheckedTrackColor = CrimsonPalette.Ink2,
                                                    uncheckedBorderColor = CrimsonPalette.Hairline,
                                                ),
                                            )
                                        }
                                    }
                                    BotParamKind.CHOICE -> {
                                        Column {
                                            Text(
                                                text = spec.label,
                                                style = MtType.caption.copy(
                                                    fontSize = 10.5.sp,
                                                    lineHeight = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                                color = if (error != null) {
                                                    CrimsonPalette.LossRed
                                                } else {
                                                    CrimsonPalette.TextMuted
                                                },
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            FilterChipRow(
                                                options = spec.options.map { ChipOption(it.value, it.label) },
                                                selected = setOf(value),
                                                onToggle = { paramValues[spec.key] = it },
                                            )
                                            if (error != null) {
                                                Spacer(modifier = Modifier.height(3.dp))
                                                Text(
                                                    text = error,
                                                    style = MtType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp),
                                                    color = CrimsonPalette.LossRed,
                                                )
                                            } else if (spec.help.isNotBlank()) {
                                                Spacer(modifier = Modifier.height(3.dp))
                                                Text(
                                                    text = spec.help,
                                                    style = MtType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp),
                                                    color = CrimsonPalette.TextMuted,
                                                )
                                            }
                                        }
                                    }
                                    BotParamKind.NUMBER, BotParamKind.INTEGER -> {
                                        val rangeText = when {
                                            spec.min != null && spec.max != null ->
                                                "${trimBotNum(spec.min)} – ${trimBotNum(spec.max)}"
                                            spec.min != null -> "≥ ${trimBotNum(spec.min)}"
                                            spec.max != null -> "≤ ${trimBotNum(spec.max)}"
                                            else -> ""
                                        }
                                        val helper = error ?: listOfNotNull(
                                            spec.help.takeIf { it.isNotBlank() },
                                            rangeText.takeIf { it.isNotBlank() }?.let { "Range $it" },
                                        ).joinToString(" · ")
                                        BotField(
                                            label = spec.label,
                                            value = value,
                                            onValueChange = { paramValues[spec.key] = it },
                                            suffix = spec.suffix,
                                            helper = helper.ifBlank { null },
                                            isError = error != null,
                                            keyboardType = if (spec.kind == BotParamKind.INTEGER) {
                                                KeyboardType.Number
                                            } else {
                                                KeyboardType.Decimal
                                            },
                                        )
                                    }
                                    BotParamKind.TEXT -> {
                                        BotField(
                                            label = spec.label,
                                            value = value,
                                            onValueChange = { paramValues[spec.key] = it },
                                            helper = (error ?: spec.help).ifBlank { null },
                                            isError = error != null,
                                        )
                                    }
                                }
                            }
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = CrimsonPalette.Ink3,
                                border = BorderStroke(1.dp, CrimsonPalette.Hairline),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    EditCodeIcon(color = CrimsonPalette.TextMuted, size = 14.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "This custom expert runs with its own MQL5 input defaults. Kurenai compiles it, attaches it to ${symbol.ifBlank { "the chart" }} ${period} and streams its state.",
                                        style = MtType.bodySm.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                                        color = CrimsonPalette.TextSecondary,
                                    )
                                }
                            }
                        }

                        val shownError = actionError
                        if (!shownError.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = CrimsonPalette.LossRed.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, CrimsonPalette.LossRed.copy(alpha = 0.40f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AlertTriangleIcon(color = CrimsonPalette.LossRed, size = 13.dp)
                                    Spacer(modifier = Modifier.width(7.dp))
                                    Text(
                                        text = shownError,
                                        style = MtType.bodySm.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                                        color = CrimsonPalette.TextPrimary,
                                    )
                                }
                            }
                        }
                    }

                    // Sticky save / start bar (48dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(CrimsonPalette.Hairline),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CrimsonPalette.Ink1)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlineButton(
                            text = "Save",
                            onClick = { submit(false) },
                            modifier = Modifier.weight(1f),
                            height = 48.dp,
                        )
                        PrimaryButton(
                            text = "Start bot",
                            onClick = { submit(true) },
                            modifier = Modifier.weight(1.2f),
                            height = 48.dp,
                            haptic = true,
                            leadingIcon = { tint -> BoltIcon(color = tint, size = 15.dp) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BotGroupLabel(text: String) {
    Text(
        text = text,
        style = MtType.labelEyebrow.copy(fontSize = 9.sp, lineHeight = 12.sp),
        color = CrimsonPalette.TextMuted,
    )
}

@Composable
private fun BotField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    suffix: String = "",
    helper: String? = null,
    isError: Boolean = false,
    mono: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                style = MtType.caption.copy(
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (isError) CrimsonPalette.LossRed else CrimsonPalette.TextMuted,
            )
            Spacer(modifier = Modifier.height(4.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(shape)
                .background(CrimsonPalette.Ink3)
                .border(
                    if (focused) 1.5.dp else 1.dp,
                    when {
                        isError -> CrimsonPalette.LossRed
                        focused -> CrimsonPalette.Crimson
                        else -> CrimsonPalette.Hairline
                    },
                    shape,
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = (if (mono) {
                    MtType.numericSm.copy(fontSize = 12.sp, lineHeight = 16.sp)
                } else {
                    MtType.bodyMd.copy(fontSize = 12.sp, lineHeight = 16.sp)
                }).copy(color = CrimsonPalette.TextPrimary),
                cursorBrush = SolidColor(CrimsonPalette.Crimson),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { focused = it.isFocused },
            )
            if (suffix.isNotBlank()) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = suffix,
                    style = MtType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp),
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                )
            }
        }
        if (!helper.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = helper,
                style = MtType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp),
                color = if (isError) CrimsonPalette.LossRed else CrimsonPalette.TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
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
