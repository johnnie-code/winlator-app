package com.antigem.mt5control

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private data class BotConfigRequest(
    val template: BotTemplate?,
    val instance: BotInstance,
)

@OptIn(ExperimentalLayoutApi::class)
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
    var showCompileEditor by remember { mutableStateOf(false) }
    var compileEditorExpert by remember { mutableStateOf("") }

    // ---- Upload MQ5 file picker ----
    val mq5Picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            JobManager.importMq5FromUri(context, uri)
                .onSuccess { entry ->
                    onShowMessage("Imported ${entry.name}.mq5")
                }
                .onFailure { err ->
                    onShowMessage(err.message ?: "Import failed")
                }
        }
    }

    // ---- Backtest form state ----
    var btSymbol by remember { mutableStateOf("EURUSD") }
    var btPeriod by remember { mutableStateOf("H1") }
    var btModel by remember { mutableIntStateOf(1) }
    var btFrom by remember { mutableStateOf("2025.01.01") }
    var btTo by remember { mutableStateOf("2025.06.01") }
    var btDeposit by remember { mutableStateOf("10000") }
    var btCurrency by remember { mutableStateOf("USD") }
    var btLeverage by remember { mutableStateOf("100") }
    var btVisual by remember { mutableStateOf(false) }
    var btExpert by remember { mutableStateOf(jobsState.experts.firstOrNull()?.name ?: "") }

    LaunchedEffect(Unit) {
        try {
            JobManager.refreshAll(context)
        } catch (_: Exception) {
        }
        try {
            RuntimeManager.refreshStatus(context)
        } catch (_: Exception) {
        }
        if (jobsState.experts.isNotEmpty() && btExpert.isBlank()) {
            btExpert = jobsState.experts.first().name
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

    // Count of active (non-stopped) bots for the header
    val activeCount = if (run.phase != BotPhase.STOPPED && activeBot != null) 1 else 0

    // Seeded MT5 Control bot: always shown first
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

    // ---- Compile trigger helpers ----
    val compileExpert = remember(jobsState.experts) {
        mutableStateOf(jobsState.experts.firstOrNull()?.name ?: "")
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // ============ Header ============
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BOTS",
                        style = MtType.labelEyebrow,
                        color = CrimsonPalette.TextMuted,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Bots Hub",
                        style = MtType.headlineLg,
                        color = CrimsonPalette.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Upload, compile, backtest and manage MT5 experts and indicators.",
                        style = MtType.bodySm,
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CrimsonPalette.Ink2,
                    border = BorderStroke(1.dp, CrimsonPalette.Hairline),
                ) {
                    Text(
                        text = "${activeCount} active",
                        style = MtType.numericXs,
                        color = CrimsonPalette.TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        maxLines = 1,
                    )
                }
            }
        }

        // ============ Kill switch banner ============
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

        // ============ Upload MQ5 ============
        item {
            SectionHeader(
                title = "Upload MQ5",
                eyebrow = "MQL5 SOURCE",
                count = "${jobsState.experts.size}",
            )
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = CrimsonPalette.Ink2,
                border = BorderStroke(1.dp, CrimsonPalette.Hairline),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = "Import a new .mq5 expert or indicator",
                        style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                        color = CrimsonPalette.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "The file is copied into the MT5 experts library and made available for compile and backtest.",
                        style = MtType.caption.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 2,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    PrimaryButton(
                        text = "+ Upload .mq5",
                        onClick = { mq5Picker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 44.dp,
                        haptic = true,
                    )
                }
            }
        }

        // ============ Active bots ============
        item {
            SectionHeader(
                title = "Active bots",
                eyebrow = "RUNNING",
                count = "${activeCount}",
            )
        }

        val runningBot = if (run.phase != BotPhase.STOPPED && activeBot != null) activeBot else null
        if (runningBot != null) {
            item {
                val template = BotCatalog.template(runningBot.templateId)
                val phase = run.phase
                val floatingPl = (ui.snapshot?.positions ?: emptyList()).sumOf { it.profit }
                val acc = (ui.snapshot?.account)
                val plLabel = if (floatingPl != 0.0) {
                    fmtSignedPlain(floatingPl)
                } else {
                    "—"
                }
                val plColor = if (floatingPl > 0.0) CrimsonPalette.Emerald else if (floatingPl < 0.0) CrimsonPalette.LossRed else CrimsonPalette.TextMuted
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = CrimsonPalette.Ink2,
                    border = BorderStroke(1.dp, CrimsonPalette.Hairline),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BotGlyphTile(
                                accent = template?.let { botAccent(it) } ?: CrimsonPalette.Ember,
                                size = 32.dp,
                                iconSize = 16.dp,
                            )
                            Spacer(modifier = Modifier.width(9.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = runningBot.name,
                                    style = MtType.titleMd.copy(fontSize = 13.sp, lineHeight = 17.sp),
                                    color = CrimsonPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(1.dp))
                                Text(
                                    text = "${runningBot.symbol} · ${runningBot.period} · ${template?.strategyLabel ?: runningBot.expertName}",
                                    style = MtType.numericXs.copy(fontSize = 9.5.sp, lineHeight = 13.sp),
                                    color = CrimsonPalette.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            BotPhasePill(phase = phase)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(
                                modifier = Modifier.align(Alignment.CenterVertically),
                                horizontalAlignment = Alignment.End,
                            ) {
                                Text(
                                    text = plLabel,
                                    style = MtType.numericMd.copy(fontWeight = FontWeight.Bold),
                                    color = plColor,
                                    maxLines = 1,
                                )
                                if (acc != null) {
                                    Text(
                                        text = "Eq ${fmtNumber(acc.equity)}",
                                        style = MtType.numericXs.copy(fontSize = 9.sp, lineHeight = 12.sp),
                                        color = CrimsonPalette.TextMuted,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        if (run.phase == BotPhase.STARTING || run.phase == BotPhase.ATTACHING) {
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

                        if (run.phase != BotPhase.STOPPED && run.message.isNotBlank()) {
                            val isError = run.phase == BotPhase.ERROR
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
                                                        run.phase == BotPhase.RUNNING && ui.online -> CrimsonPalette.Emerald
                                                        run.phase == BotPhase.RUNNING -> CrimsonPalette.Amber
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
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            when (run.phase) {
                                BotPhase.STARTING, BotPhase.ATTACHING -> {
                                    OutlineButton(
                                        text = "Stop / cancel",
                                        onClick = stopBot,
                                        modifier = Modifier.weight(1f),
                                        height = 36.dp,
                                        accent = CrimsonPalette.LossRed,
                                        container = CrimsonPalette.LossContainer,
                                    )
                                    OutlineButton(
                                        text = "Edit",
                                        onClick = {
                                            configRequest = BotConfigRequest(
                                                template = template,
                                                instance = runningBot,
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                        height = 36.dp,
                                    )
                                }
                                BotPhase.RUNNING -> {
                                    OutlineButton(
                                        text = "Stop",
                                        onClick = stopBot,
                                        modifier = Modifier.weight(1f),
                                        height = 36.dp,
                                        accent = CrimsonPalette.LossRed,
                                        container = CrimsonPalette.LossContainer,
                                        leadingIcon = { tint -> PowerIcon(color = tint, size = 13.dp) },
                                    )
                                    OutlineButton(
                                        text = "Restart",
                                        onClick = { startBot(runningBot) },
                                        modifier = Modifier.weight(1f),
                                        height = 36.dp,
                                    )
                                    IconAction(
                                        contentDescription = "Edit bot",
                                        onClick = {
                                            configRequest = BotConfigRequest(
                                                template = template,
                                                instance = runningBot,
                                            )
                                        },
                                        size = 30.dp,
                                        icon = { tint -> EditCodeIcon(color = tint, size = 15.dp) },
                                    )
                                }
                                BotPhase.PAUSED -> {
                                    PrimaryButton(
                                        text = "Resume",
                                        onClick = { startBot(runningBot) },
                                        modifier = Modifier.weight(1f),
                                        height = 36.dp,
                                    )
                                    OutlineButton(
                                        text = "Stop",
                                        onClick = stopBot,
                                        modifier = Modifier.weight(1f),
                                        height = 36.dp,
                                        accent = CrimsonPalette.LossRed,
                                        container = CrimsonPalette.LossContainer,
                                    )
                                    IconAction(
                                        contentDescription = "Edit bot",
                                        onClick = {
                                            configRequest = BotConfigRequest(
                                                template = template,
                                                instance = runningBot,
                                            )
                                        },
                                        size = 30.dp,
                                        icon = { tint -> EditCodeIcon(color = tint, size = 15.dp) },
                                    )
                                }
                                BotPhase.ERROR -> {
                                    PrimaryButton(
                                        text = "Retry start",
                                        onClick = { startBot(runningBot) },
                                        modifier = Modifier.weight(1f),
                                        height = 36.dp,
                                    )
                                    OutlineButton(
                                        text = "Dismiss",
                                        onClick = {
                                            BotController.clearError(context)
                                            readyBotId = runningBot.id
                                        },
                                        modifier = Modifier.weight(1f),
                                        height = 36.dp,
                                    )
                                    IconAction(
                                        contentDescription = "Edit bot",
                                        onClick = {
                                            configRequest = BotConfigRequest(
                                                template = template,
                                                instance = runningBot,
                                            )
                                        },
                                        size = 30.dp,
                                        icon = { tint -> EditCodeIcon(color = tint, size = 15.dp) },
                                    )
                                }
                                BotPhase.STOPPED -> {
                                    PrimaryButton(
                                        text = "Start",
                                        onClick = { startBot(runningBot) },
                                        modifier = Modifier.weight(1.2f),
                                        height = 36.dp,
                                        haptic = true,
                                        leadingIcon = { tint -> BoltIcon(color = tint, size = 14.dp) },
                                    )
                                    OutlineButton(
                                        text = "Edit",
                                        onClick = {
                                            configRequest = BotConfigRequest(
                                                template = template,
                                                instance = runningBot,
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                        height = 36.dp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item {
                EmptyState(
                    title = "No active bots",
                    subtitle = "Start MT5 Control or a saved expert to begin trading.",
                    actionLabel = "Start MT5 Control",
                    onAction = { startBot(controlBot) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // ============ Saved experts ============
        item {
            SectionHeader(
                title = "Saved experts",
                eyebrow = ".MQ5 LIBRARY",
                count = "${customExperts.size}",
            )
        }

        if (customExperts.isEmpty()) {
            item {
                EmptyState(
                    title = "No custom experts yet",
                    subtitle = "Upload an .mq5 file above, or PUT /v1/experts/{name} through the Agent API.",
                    actionLabel = "Upload .mq5",
                    onAction = { mq5Picker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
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
                        val savedBot = bots.firstOrNull {
                            it.templateId == "custom" &&
                                it.expertName.equals(expert.name, ignoreCase = true)
                        }
                        val compiled = JobManager.canSkipCompile(context, expert.name)
                        DenseRow(
                            title = expert.name,
                            subtitle = if (expert.isBuiltIn) "Built-in expert" else "Custom MQL5 expert",
                            leading = {
                                BotGlyphTile(
                                    accent = if (compiled) CrimsonPalette.Emerald else CrimsonPalette.Ember,
                                    size = 24.dp,
                                    iconSize = 13.dp,
                                    isCode = true,
                                )
                            },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(8.dp))
                                            .pressScale(haptic = true) {
                                                compileExpert.value = expert.name
                                                JobManager.submitCompileJob(context, expert.name)
                                                    .onSuccess {
                                                        onShowMessage("Compile queued for ${expert.name}")
                                                    }
                                                    .onFailure { err ->
                                                        onShowMessage(err.message ?: "Compile failed")
                                                    }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "C",
                                            style = MtType.labelChip.copy(fontSize = 10.sp),
                                            color = if (compiled) CrimsonPalette.Emerald else CrimsonPalette.TextSecondary,
                                            maxLines = 1,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(8.dp))
                                            .pressScale(haptic = true) {
                                                configRequest = BotConfigRequest(
                                                    template = null,
                                                    instance = savedBot ?: BotInstance(
                                                        id = "custom_${expert.name}",
                                                        templateId = "custom",
                                                        name = expert.name,
                                                        expertName = expert.name,
                                                        symbol = "EURUSD",
                                                        period = "M15",
                                                        params = emptyMap(),
                                                        accountId = "",
                                                    ),
                                                )
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        EditCodeIcon(color = CrimsonPalette.TextSecondary, size = 13.dp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(8.dp))
                                            .pressScale(haptic = true) {
                                                deleteTarget = BotInstance(
                                                    id = expert.name,
                                                    templateId = "custom",
                                                    name = expert.name,
                                                    expertName = expert.name,
                                                    symbol = "",
                                                    period = "",
                                                    params = emptyMap(),
                                                    accountId = "",
                                                )
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CloseXIcon(color = CrimsonPalette.TextMuted, size = 12.dp)
                                    }
                                    if (compiled) {
                                        CheckIcon(color = CrimsonPalette.Emerald, size = 13.dp)
                                    }
                                }
                            },
                            onClick = {
                                configRequest = BotConfigRequest(
                                    template = null,
                                    instance = savedBot ?: BotInstance(
                                        id = "custom_${expert.name}",
                                        templateId = "custom",
                                        name = expert.name,
                                        expertName = expert.name,
                                        symbol = "EURUSD",
                                        period = "M15",
                                        params = emptyMap(),
                                        accountId = "",
                                    ),
                                )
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

        // ============ Strategy vault (preserved) ============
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

        // ============ Compile ============
        item {
            SectionHeader(
                title = "Compile",
                eyebrow = "METAEDITOR",
            )
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = CrimsonPalette.Ink2,
                border = BorderStroke(1.dp, CrimsonPalette.Hairline),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = "Compile .mq5 source",
                        style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                        color = CrimsonPalette.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Select an expert and queue it for MetaEditor compilation. A cached .ex5 skips recompilation.",
                        style = MtType.caption.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 2,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        jobsState.experts.forEach { expert ->
                            val isSelected = expert.name == compileExpert.value
                            Box(
                                modifier = Modifier
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) CrimsonPalette.CrimsonSoft else CrimsonPalette.Ink2)
                                    .border(
                                        1.dp,
                                        if (isSelected) Color(0x88E5484D) else CrimsonPalette.Hairline,
                                        RoundedCornerShape(8.dp),
                                    )
                                    .pressScale(haptic = true, onClick = { compileExpert.value = expert.name })
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = expert.name,
                                    style = MtType.labelChip.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (isSelected) CrimsonPalette.Crimson else CrimsonPalette.TextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    val latestCompile = jobsState.jobs.firstOrNull { it.type == JobType.COMPILE }
                    if (latestCompile != null) {
                        CompileStatusChip(job = latestCompile)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlineButton(
                            text = "Edit Code",
                            onClick = {
                                compileEditorExpert = compileExpert.value
                                showCompileEditor = true
                            },
                            modifier = Modifier.weight(1f),
                            height = 40.dp,
                        )
                        PrimaryButton(
                            text = "Compile",
                            onClick = {
                                if (compileExpert.value.isBlank()) {
                                    onShowMessage("Select an expert first")
                                    return@PrimaryButton
                                }
                                JobManager.submitCompileJob(context, compileExpert.value)
                                    .onSuccess {
                                        onShowMessage("Compile queued for ${compileExpert.value}")
                                    }
                                    .onFailure { err ->
                                        onShowMessage(err.message ?: "Compile failed")
                                    }
                            },
                            modifier = Modifier.weight(1.2f),
                            height = 40.dp,
                            haptic = true,
                            leadingIcon = { tint -> BoltIcon(color = tint, size = 14.dp) },
                        )
                    }
                }
            }
        }

        // ============ Backtest ============
        item {
            SectionHeader(
                title = "Backtest",
                eyebrow = "STRATEGY TESTER",
            )
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = CrimsonPalette.Ink2,
                border = BorderStroke(1.dp, CrimsonPalette.Hairline),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = "Run backtest",
                        style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                        color = CrimsonPalette.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Queue a Strategy Tester job for the selected expert. Results show when the job completes.",
                        style = MtType.caption.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 2,
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    // Expert selector
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        jobsState.experts.forEach { expert ->
                            val isSelected = expert.name == btExpert
                            Box(
                                modifier = Modifier
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) CrimsonPalette.CrimsonSoft else CrimsonPalette.Ink2)
                                    .border(
                                        1.dp,
                                        if (isSelected) Color(0x88E5484D) else CrimsonPalette.Hairline,
                                        RoundedCornerShape(8.dp),
                                    )
                                    .pressScale(haptic = true, onClick = { btExpert = expert.name })
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = expert.name,
                                    style = MtType.labelChip.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (isSelected) CrimsonPalette.Crimson else CrimsonPalette.TextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    BotField(
                        label = "Symbol",
                        value = btSymbol,
                        onValueChange = { btSymbol = it.uppercase(Locale.US) },
                    )
                    FilterChipRow(
                        options = BotCatalog.defaultSymbols().map { ChipOption(it, it) },
                        selected = setOf(btSymbol.trim().uppercase(Locale.US)),
                        onToggle = { btSymbol = it },
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Timeframe", style = MtType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp), color = CrimsonPalette.TextMuted)
                    Spacer(modifier = Modifier.height(4.dp))
                    FilterChipRow(
                        options = BotCatalog.timeframeOptions().map { ChipOption(it, it) },
                        selected = setOf(btPeriod.trim().uppercase(Locale.US)),
                        onToggle = { btPeriod = it },
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BotField(
                            label = "From",
                            value = btFrom,
                            onValueChange = { btFrom = it },
                            modifier = Modifier.weight(1f),
                        )
                        BotField(
                            label = "To",
                            value = btTo,
                            onValueChange = { btTo = it },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BotField(
                            label = "Deposit",
                            value = btDeposit,
                            onValueChange = { btDeposit = it },
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.weight(1f),
                        )
                        BotField(
                            label = "Leverage",
                            value = btLeverage,
                            onValueChange = { btLeverage = it },
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Visual mode",
                            style = MtType.bodySm.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                            color = CrimsonPalette.TextSecondary,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Switch(
                            checked = btVisual,
                            onCheckedChange = { btVisual = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = CrimsonPalette.Ember,
                                uncheckedThumbColor = CrimsonPalette.TextSecondary,
                                uncheckedTrackColor = CrimsonPalette.Ink3,
                                uncheckedBorderColor = CrimsonPalette.Hairline,
                            ),
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    PrimaryButton(
                        text = "Run Backtest",
                        onClick = {
                            JobManager.submitBacktestJob(
                                context = context,
                                expertName = btExpert,
                                symbol = btSymbol,
                                period = btPeriod,
                                model = btModel,
                                fromDate = btFrom,
                                toDate = btTo,
                                deposit = btDeposit,
                                currency = btCurrency,
                                leverage = btLeverage,
                                visual = btVisual,
                            ).onSuccess {
                                onShowMessage("Backtest queued for $btExpert ($btSymbol $btPeriod)")
                            }.onFailure {
                                onShowMessage(it.message ?: "Failed to queue backtest")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        height = 44.dp,
                        haptic = true,
                    )

                    if (btVisual) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlineButton(
                            text = "Watch Backtest in MT5",
                            onClick = {
                                if (!RuntimeManager.launchVisualBacktest(context)) {
                                    onShowMessage("Initialize Wine/Box64 runtime first")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            height = 40.dp,
                            accent = CrimsonPalette.Ember,
                        )
                    }
                }
            }
        }

        // ============ Active job banner ============
        val selectedJob = jobsState.jobs.firstOrNull { it.id == jobsState.selectedJobId } ?: jobsState.jobs.firstOrNull()
        if (selectedJob != null) {
            item {
                ActiveJobBanner(
                    job = selectedJob,
                    onWatchVisual = {
                        if (!RuntimeManager.launchVisualBacktest(context)) {
                            onShowMessage("Initialize Wine/Box64 runtime first")
                        }
                    },
                    onInspect = { /* no-op: queue is visible below */ },
                )
            }
        }

        // ============ Backtest results ============
        if (selectedJob?.report != null) {
            item {
                BacktestResultsCard(
                    job = selectedJob,
                    report = selectedJob.report,
                )
            }
        }

        // ============ Compile log ============
        if (selectedJob != null && (
                selectedJob.compileLogLines.isNotEmpty() ||
                    selectedJob.compileErrors.isNotEmpty() ||
                    selectedJob.compileWarnings.isNotEmpty() ||
                    selectedJob.ex5Path.isNotBlank() ||
                    (selectedJob.stage == "compile" && selectedJob.state == JobState.ERROR)
            )
        ) {
            item {
                CompileLogCard(job = selectedJob)
            }
        }

        // ============ Job queue ============
        item {
            SectionHeader(
                title = "Job queue",
                eyebrow = "RECENT JOBS",
                count = "${jobsState.jobs.size}",
            )
        }
        item {
            if (jobsState.jobs.isEmpty()) {
                EmptyState(
                    title = "No jobs yet",
                    subtitle = "Compile an expert or run a backtest to see live progress here.",
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CrimsonPalette.Ink2)
                        .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(12.dp)),
                ) {
                    jobsState.jobs.forEachIndexed { idx, job ->
                        JobQueueRow(
                            job = job,
                            selected = job.id == selectedJob?.id,
                            onClick = { JobManager.selectJob(job.id) },
                        )
                        if (idx < jobsState.jobs.lastIndex) {
                            HorizontalDivider(color = CrimsonPalette.Hairline, modifier = Modifier.padding(vertical = 8.dp))
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(4.dp)) }
    }

    // ============ Compile editor dialog ============
    if (showCompileEditor) {
        val initialCode = remember(compileEditorExpert) {
            JobManager.readExpertSource(context, compileEditorExpert)
        }
        Mq5CodeEditorDialog(
            expertName = compileEditorExpert,
            initialCode = initialCode,
            onSaveAndCompile = { newCode ->
                JobManager.saveExpertSource(context, compileEditorExpert, newCode)
                    .onSuccess {
                        showCompileEditor = false
                        JobManager.submitCompileJob(context, compileEditorExpert)
                            .onSuccess {
                                onShowMessage("Saved & queued compile for $compileEditorExpert")
                            }
                            .onFailure { onShowMessage(it.message ?: "Compile failed") }
                    }
                    .onFailure { onShowMessage("Save failed: ${it.message}") }
            },
            onDismiss = { showCompileEditor = false },
        )
    }

    // ============ Config sheet (preserved) ============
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

    // ============ Delete confirm (preserved) ============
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
                        // Delete the .mq5 file if it's a custom expert
                        if (toDelete.templateId == "custom") {
                            val libFile = File(JobManager.getLibraryDir(context), "${toDelete.expertName}.mq5")
                            if (libFile.exists()) libFile.delete()
                        }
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

// ============ Shared components (moved from JobsScreen) ============

@Composable
fun CompileStatusChip(job: Mt5Job) {
    val stateColor = when (job.state) {
        JobState.DONE -> CrimsonPalette.Emerald
        JobState.ERROR -> CrimsonPalette.LossRed
        JobState.RUNNING -> CrimsonPalette.Ember
        JobState.QUEUED -> CrimsonPalette.TextMuted
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Last compile: ${job.expert}",
            style = MtType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp),
            color = CrimsonPalette.TextSecondary,
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(stateColor.copy(alpha = 0.13f))
                .border(1.dp, stateColor.copy(alpha = 0.40f), RoundedCornerShape(6.dp))
                .padding(horizontal = 7.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = job.state.wire.uppercase(Locale.US),
                style = MtType.labelChip.copy(fontSize = 8.5.sp, lineHeight = 11.sp),
                color = stateColor,
                maxLines = 1,
            )
        }
    }
}

// ---- ActiveJobBanner ----
@Composable
fun ActiveJobBanner(
    job: Mt5Job,
    onWatchVisual: () -> Unit,
    onInspect: () -> Unit,
) {
    val badgeBg = when (job.state) {
        JobState.DONE -> CrimsonPalette.EmeraldContainer
        JobState.ERROR -> CrimsonPalette.LossContainer
        JobState.RUNNING -> MaterialTheme.colorScheme.secondaryContainer
        JobState.QUEUED -> CrimsonPalette.Ink3
    }
    val badgeFg = when (job.state) {
        JobState.DONE -> CrimsonPalette.Emerald
        JobState.ERROR -> CrimsonPalette.LossRed
        JobState.RUNNING -> CrimsonPalette.TextPrimary
        JobState.QUEUED -> CrimsonPalette.TextMuted
    }

    GlassCard(contentPadding = PaddingValues(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${job.type.label.uppercase(Locale.US)} · ${job.expert}",
                    style = MtType.labelEyebrow,
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = job.message.ifBlank { job.stage },
                    style = MtType.bodyMd.copy(fontWeight = FontWeight.Medium),
                    color = CrimsonPalette.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (job.ex5Path.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "EX5 · ${job.ex5Path}",
                        style = MtType.numericXs,
                        color = if (job.state == JobState.DONE) CrimsonPalette.Emerald else CrimsonPalette.Amber,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (job.stage == "compile" && job.state == JobState.ERROR) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "No .ex5 produced — see compiler output",
                        style = MtType.caption,
                        color = CrimsonPalette.LossRed,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(badgeBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = job.state.wire.uppercase(Locale.US),
                    style = MtType.labelChip,
                    color = badgeFg,
                )
            }
        }
        if (job.visual && (job.state == JobState.RUNNING || job.state == JobState.QUEUED)) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlineButton(
                text = "Watch Backtest in MT5",
                onClick = onWatchVisual,
                modifier = Modifier.fillMaxWidth(),
                height = 40.dp,
                accent = CrimsonPalette.Ember,
                container = Color.Transparent,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onInspect) {
                    Text("Inspect Details", style = MtType.caption, color = CrimsonPalette.TextSecondary)
                }
            }
        }
    }
}

// ---- BacktestResultsCard ----
@Composable
fun BacktestResultsCard(
    job: Mt5Job,
    report: BacktestReport,
) {
    val deals = report.deals
    var replayIndex by remember(job.id, deals.size) {
        mutableIntStateOf(if (deals.isNotEmpty()) deals.lastIndex else 0)
    }
    var isPlaying by remember(job.id) { mutableStateOf(false) }

    LaunchedEffect(isPlaying, replayIndex, deals.size) {
        if (isPlaying && deals.isNotEmpty()) {
            delay(450L)
            if (replayIndex < deals.lastIndex) {
                replayIndex++
            } else {
                isPlaying = false
            }
        }
    }

    GlassCard {
        Text(
            text = "BACKTEST REPORT · ${job.symbol} ${job.period}",
            style = MtType.labelEyebrow,
            color = CrimsonPalette.TextMuted,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = job.expert,
            style = MtType.titleLg,
            color = CrimsonPalette.TextPrimary,
        )
        Spacer(modifier = Modifier.height(12.dp))

        // 2x2 Summary Metrics
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricTile(
                label = "NET PROFIT",
                value = "${if (report.netProfit >= 0) "+" else ""}${fmtNumber(report.netProfit)}",
                valueColor = if (report.netProfit >= 0) CrimsonPalette.Emerald else CrimsonPalette.LossRed,
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = "PROFIT FACTOR",
                value = String.format(Locale.US, "%.2f", report.profitFactor),
                valueColor = CrimsonPalette.TextPrimary,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricTile(
                label = "MAX DRAWDOWN",
                value = String.format(Locale.US, "%.2f%%", report.maxDrawdownPct),
                valueColor = CrimsonPalette.LossRed,
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = "WIN RATE (${report.totalTrades})",
                value = String.format(Locale.US, "%.1f%%", report.winRatePct),
                valueColor = CrimsonPalette.Emerald,
                modifier = Modifier.weight(1f),
            )
        }

        // Equity Curve Canvas
        if (report.equityCurve.size >= 2) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "EQUITY CURVE",
                style = MtType.labelEyebrow,
                color = CrimsonPalette.TextMuted,
            )
            Spacer(modifier = Modifier.height(6.dp))
            val activeCurveIndex = if (deals.isNotEmpty()) {
                (replayIndex + 1).coerceIn(0, report.equityCurve.lastIndex)
            } else {
                report.equityCurve.lastIndex
            }
            EquityCurveCanvas(
                points = report.equityCurve,
                activeIndex = activeCurveIndex,
                initialDeposit = report.initialDeposit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
            )
        }

        // Interactive Trade Replay Scrubber
        if (deals.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = CrimsonPalette.Hairline)
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "TRADE REPLAY (${replayIndex + 1}/${deals.size})",
                    style = MtType.labelEyebrow,
                    color = CrimsonPalette.TextMuted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlineButton(
                        text = "<",
                        onClick = {
                            isPlaying = false
                            if (replayIndex > 0) replayIndex--
                        },
                        height = 30.dp,
                        accent = CrimsonPalette.TextPrimary,
                    )
                    Button(
                        onClick = {
                            if (!isPlaying && replayIndex >= deals.lastIndex) {
                                replayIndex = 0
                            }
                            isPlaying = !isPlaying
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonPalette.Crimson,
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text(if (isPlaying) "Pause" else "Play", style = MtType.labelBadge)
                    }
                    OutlineButton(
                        text = ">",
                        onClick = {
                            isPlaying = false
                            if (replayIndex < deals.lastIndex) replayIndex++
                        },
                        height = 30.dp,
                        accent = CrimsonPalette.TextPrimary,
                    )
                }
            }

            if (deals.size > 1) {
                Slider(
                    value = replayIndex.toFloat(),
                    onValueChange = {
                        isPlaying = false
                        replayIndex = it.toInt().coerceIn(0, deals.lastIndex)
                    },
                    valueRange = 0f..deals.lastIndex.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = CrimsonPalette.Ember,
                        activeTrackColor = CrimsonPalette.Crimson,
                        inactiveTrackColor = Color(0x33FFFFFF),
                    ),
                )
            }

            val currentDeal = deals[replayIndex]
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF161620),
                border = BorderStroke(1.dp, CrimsonPalette.Hairline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "#${currentDeal.index} · ${currentDeal.type.uppercase(Locale.US)} ${currentDeal.volume} ${currentDeal.symbol}",
                            style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                            color = CrimsonPalette.TextPrimary,
                        )
                        Text(
                            text = "${currentDeal.time} @ ${currentDeal.price}",
                            style = MtType.numericXs,
                            color = CrimsonPalette.TextMuted,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = fmtSignedPlain(currentDeal.profit),
                            style = MtType.numericSm.copy(fontWeight = FontWeight.Bold),
                            color = if (currentDeal.profit >= 0) CrimsonPalette.Emerald else CrimsonPalette.LossRed,
                        )
                        Text(
                            text = "Bal ${fmtNumber(currentDeal.balance)}",
                            style = MtType.numericXs,
                            color = CrimsonPalette.TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

// ---- EquityCurveCanvas ----
@Composable
fun EquityCurveCanvas(
    points: List<Double>,
    activeIndex: Int,
    initialDeposit: Double,
    modifier: Modifier = Modifier,
) {
    val minVal = minOf(points.minOrNull() ?: initialDeposit, initialDeposit)
    val maxVal = maxOf(points.maxOrNull() ?: initialDeposit, initialDeposit)
    val range = (maxVal - minVal).coerceAtLeast(1.0)
    val endProfit = (points.lastOrNull() ?: initialDeposit) >= initialDeposit
    val lineColor = if (endProfit) CrimsonPalette.Emerald else CrimsonPalette.Crimson

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF0B0B0D),
        border = BorderStroke(1.dp, Color(0x22FFFFFF)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
        ) {
            val w = size.width
            val h = size.height
            val baseY = h - (((initialDeposit - minVal) / range).toFloat() * h)

            drawLine(
                color = Color(0x44FFFFFF),
                start = Offset(0f, baseY),
                end = Offset(w, baseY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
            )

            val strokePath = Path()
            val fillPath = Path()
            val count = points.size
            val coords = points.mapIndexed { idx, v ->
                val x = if (count <= 1) 0f else (idx.toFloat() / (count - 1).toFloat()) * w
                val y = h - (((v - minVal) / range).toFloat() * h)
                Offset(x, y)
            }

            coords.forEachIndexed { idx, pt ->
                if (idx == 0) {
                    strokePath.moveTo(pt.x, pt.y)
                    fillPath.moveTo(pt.x, h)
                    fillPath.lineTo(pt.x, pt.y)
                } else {
                    strokePath.lineTo(pt.x, pt.y)
                    fillPath.lineTo(pt.x, pt.y)
                }
            }
            fillPath.lineTo(coords.last().x, h)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
                ),
            )
            drawPath(
                path = strokePath,
                color = lineColor,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            val activePt = coords.getOrNull(activeIndex.coerceIn(0, coords.lastIndex))
            if (activePt != null) {
                drawCircle(
                    color = CrimsonPalette.Ember.copy(alpha = 0.35f),
                    radius = 8.dp.toPx(),
                    center = activePt,
                )
                drawCircle(
                    color = CrimsonPalette.Ember,
                    radius = 4.dp.toPx(),
                    center = activePt,
                )
            }
        }
    }
}

// ---- CompileLogCard ----
@Composable
fun CompileLogCard(job: Mt5Job) {
    GlassCard {
        Text(
            text = "COMPILER OUTPUT · ${job.expert}",
            style = MtType.labelEyebrow,
            color = CrimsonPalette.TextMuted,
        )
        Spacer(modifier = Modifier.height(6.dp))
        if (job.compileErrors.isNotEmpty() || job.compileWarnings.isNotEmpty()) {
            val hasErrors = job.compileErrors.isNotEmpty()
            Text(
                text = "${job.compileErrors.size} error(s), ${job.compileWarnings.size} warning(s)",
                style = MtType.bodySm.copy(fontWeight = FontWeight.Bold),
                color = if (hasErrors) CrimsonPalette.LossRed else CrimsonPalette.Amber,
            )
            Spacer(modifier = Modifier.height(6.dp))
        }
        if (job.ex5Path.isNotBlank()) {
            Text(
                text = "EX5: ${job.ex5Path}",
                style = MtType.numericXs,
                color = if (job.state == JobState.DONE) CrimsonPalette.Emerald else CrimsonPalette.Amber,
            )
            Spacer(modifier = Modifier.height(6.dp))
        } else if (job.stage == "compile" && job.state == JobState.ERROR) {
            Text(
                text = "No .ex5 was produced or found in any MQL5\\Experts folder.",
                style = MtType.bodySm.copy(fontWeight = FontWeight.Bold),
                color = CrimsonPalette.LossRed,
            )
            Spacer(modifier = Modifier.height(6.dp))
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF0B0B0D),
            border = BorderStroke(1.dp, CrimsonPalette.Hairline),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (job.compileLogLines.isEmpty()) {
                    Text(
                        text = "No compiler output was captured.",
                        style = MtType.caption,
                        color = CrimsonPalette.TextMuted,
                    )
                } else {
                    job.compileLogLines.take(30).forEach { line ->
                        val lineColor = when {
                            line.contains("error", ignoreCase = true) && !line.contains("0 error", ignoreCase = true) -> CrimsonPalette.LossRed
                            line.contains("warning", ignoreCase = true) && !line.contains("0 warning", ignoreCase = true) -> CrimsonPalette.Amber
                            line.contains("0 error", ignoreCase = true) -> CrimsonPalette.Emerald
                            else -> CrimsonPalette.TextPrimary
                        }
                        Text(
                            text = line,
                            style = MtType.numericXs,
                            color = lineColor,
                        )
                    }
                }
            }
        }
    }
}

// ---- JobQueueRow ----
@Composable
fun JobQueueRow(
    job: Mt5Job,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val stateColor = when (job.state) {
        JobState.DONE -> CrimsonPalette.Emerald
        JobState.ERROR -> CrimsonPalette.LossRed
        JobState.RUNNING -> CrimsonPalette.Ember
        JobState.QUEUED -> CrimsonPalette.TextMuted
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0x14FFFFFF) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(stateColor),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${job.type.label}: ${job.expert}" +
                    if (job.symbol.isNotBlank()) " (${job.symbol} ${job.period})" else "",
                style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                color = CrimsonPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = job.message.ifBlank { job.stage },
                style = MtType.caption,
                color = CrimsonPalette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = job.state.wire.uppercase(Locale.US),
            style = MtType.labelChip,
            color = stateColor,
        )
    }
}

// ---- Mq5CodeEditorDialog ----
@Composable
fun Mq5CodeEditorDialog(
    expertName: String,
    initialCode: String,
    onSaveAndCompile: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var code by remember(initialCode) { mutableStateOf(initialCode) }
    val lineCount = remember(code) { code.count { it == '\n' } + 1 }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(14.dp),
            color = CrimsonPalette.Obsidian,
            border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MQL5 SOURCE EDITOR",
                            style = MtType.labelEyebrow,
                            color = CrimsonPalette.TextMuted,
                        )
                        Text(
                            text = "$expertName.mq5 · $lineCount lines",
                            style = MtType.titleMd,
                            color = CrimsonPalette.TextPrimary,
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = CrimsonPalette.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Button(
                        onClick = { onSaveAndCompile(code) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonPalette.Crimson),
                    ) {
                        Text("Save & Compile", style = MtType.labelChip, color = Color.White)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0B0B0D),
                    border = BorderStroke(1.dp, CrimsonPalette.Hairline),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                    ) {
                        BasicTextField(
                            value = code,
                            onValueChange = { code = it },
                            textStyle = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = CrimsonPalette.TextPrimary,
                            ),
                            cursorBrush = SolidColor(CrimsonPalette.Ember),
                        )
                    }
                }
            }
        }
    }
}

// ============ Preserved helpers from original BotsScreen ============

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
