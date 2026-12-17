package com.antigem.mt5control

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

private enum class JobsSection(val label: String) {
    BUILD("EA & Attach"),
    BACKTEST("Backtest"),
    RESULTS("Queue & Replay"),
}

private val PRESET_SYMBOLS = listOf("EURUSD", "XAUUSD", "Volatility 75 Index")
private val PERIODS = listOf("M1", "M5", "M15", "H1", "H4", "D1")
private val TESTER_MODELS = listOf(
    0 to "Every tick",
    1 to "1 min OHLC",
    2 to "Open prices",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JobsScreen(
    sharedFolderName: String?,
    onGoToSetup: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mt = MaterialTheme.mtColors
    val jobsUi by JobManager.state.collectAsState()

    DisposableEffect(Unit) {
        JobManager.startPolling(context)
        onDispose { JobManager.stopPolling() }
    }

    var section by remember { mutableStateOf(JobsSection.BUILD) }
    var selectedExpert by remember { mutableStateOf("MT5Control") }
    var showCodeEditor by remember { mutableStateOf(false) }

    LaunchedEffect(jobsUi.experts) {
        if (jobsUi.experts.isNotEmpty() && jobsUi.experts.none { it.name == selectedExpert }) {
            selectedExpert = jobsUi.experts.first().name
        }
    }

    // Backtest form state
    var btSymbol by remember { mutableStateOf("EURUSD") }
    var btPeriod by remember { mutableStateOf("H1") }
    var btModel by remember { mutableIntStateOf(1) }
    var btFrom by remember { mutableStateOf("2025.01.01") }
    var btTo by remember { mutableStateOf("2025.06.01") }
    var btDeposit by remember { mutableStateOf("10000") }
    var btCurrency by remember { mutableStateOf("USD") }
    var btLeverage by remember { mutableStateOf("100") }
    var btVisual by remember { mutableStateOf(false) }

    // Attach form state
    var attachSymbol by remember { mutableStateOf("EURUSD") }
    var attachPeriod by remember { mutableStateOf("H1") }

    val mq5Picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            JobManager.importMq5FromUri(context, uri)
                .onSuccess { entry ->
                    selectedExpert = entry.name
                    onShowMessage("Imported ${entry.name}.mq5")
                }
                .onFailure { err ->
                    onShowMessage(err.message ?: "Import failed")
                }
        }
    }

    if (showCodeEditor) {
        val initialCode = remember(selectedExpert) {
            JobManager.readExpertSource(context, selectedExpert)
        }
        Mq5CodeEditorDialog(
            expertName = selectedExpert,
            initialCode = initialCode,
            onSaveAndCompile = { newCode ->
                JobManager.saveExpertSource(context, selectedExpert, newCode)
                    .onSuccess {
                        showCodeEditor = false
                        JobManager.submitCompileJob(context, selectedExpert)
                            .onSuccess {
                                onShowMessage("Saved & queued compile for $selectedExpert")
                                section = JobsSection.RESULTS
                            }
                            .onFailure { onShowMessage(it.message ?: "Compile failed") }
                    }
                    .onFailure { onShowMessage("Save failed: ${it.message}") }
            },
            onDismiss = { showCodeEditor = false },
        )
    }

    val selectedJob = jobsUi.jobs.firstOrNull { it.id == jobsUi.selectedJobId } ?: jobsUi.jobs.firstOrNull()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CRIMSONDESK · STRATEGY LAB",
                        style = MtType.labelEyebrow,
                        color = mt.secondaryDeep,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Jobs & Backtest",
                        style = MtType.headlineLg,
                        color = mt.ink,
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = CrimsonPalette.GlassSurface,
                    border = BorderStroke(1.dp, mt.glassBorder),
                    modifier = Modifier.clickable { onGoToSetup() },
                ) {
                    Text(
                        text = if (sharedFolderName.isNullOrBlank()) "SETUP" else "MT5CTL",
                        style = MtType.labelChip,
                        color = mt.secondaryText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Segmented pill switcher
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = CrimsonPalette.GlassSurface,
                border = BorderStroke(1.dp, mt.glassBorder),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    JobsSection.entries.forEach { tab ->
                        val active = tab == section
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .then(
                                    if (active) {
                                        Modifier.background(
                                            Brush.horizontalGradient(
                                                listOf(CrimsonPalette.Crimson, CrimsonPalette.Ember),
                                            ),
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable { section = tab },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tab.label,
                                style = MtType.labelBadge,
                                color = if (active) Color.White else mt.ink2,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Active / Latest job live status banner
        if (selectedJob != null) {
            item {
                ActiveJobBanner(
                    job = selectedJob,
                    onWatchVisual = {
                        if (!RuntimeManager.launchVisualBacktest(context)) {
                            onGoToSetup()
                            onShowMessage("Initialize Wine/Box64 runtime first")
                        }
                    },
                    onInspect = { section = JobsSection.RESULTS },
                )
            }
        }

        when (section) {
            JobsSection.BUILD -> {
                // Upload & Compile Card
                item {
                    GlassCard(accentGlow = true) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "EXPERT LIBRARY",
                                    style = MtType.labelEyebrow,
                                    color = mt.secondaryDeep,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Upload & Compile .mq5",
                                    style = MtType.titleLg,
                                    color = mt.ink,
                                )
                            }
                            OutlinedButton(
                                onClick = { mq5Picker.launch(arrayOf("*/*")) },
                                shape = CircleShape,
                                border = BorderStroke(1.dp, CrimsonPalette.Ember.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "+ Upload .mq5",
                                    style = MtType.labelBadge,
                                    color = mt.secondaryText,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            jobsUi.experts.forEach { expert ->
                                val isSelected = expert.name == selectedExpert
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedExpert = expert.name },
                                    label = {
                                        Text(
                                            text = if (expert.isBuiltIn) "${expert.name} (Built-in)" else expert.name,
                                            style = MtType.bodySm.copy(fontWeight = FontWeight.Medium),
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = Color.White,
                                    ),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { showCodeEditor = true },
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, CrimsonPalette.Ember.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = CrimsonPalette.GlassSurface,
                                ),
                            ) {
                                EditCodeIcon(color = CrimsonPalette.Ember, size = 18.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit Code", style = MtType.buttonMd, color = CrimsonPalette.Ember)
                            }
                            Button(
                                onClick = {
                                    JobManager.submitCompileJob(context, selectedExpert)
                                        .onSuccess {
                                            onShowMessage("Compile queued for $selectedExpert")
                                            section = JobsSection.RESULTS
                                        }
                                        .onFailure { onShowMessage(it.message ?: "Compile failed") }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CrimsonPalette.Crimson,
                                    contentColor = Color.White,
                                ),
                            ) {
                                BoltIcon(color = Color.White, size = 18.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Compile",
                                    style = MtType.buttonMd,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Attach EA to Chart Card
                item {
                    GlassCard {
                        Text(
                            text = "LIVE TERMINAL",
                            style = MtType.labelEyebrow,
                            color = mt.secondaryDeep,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Attach EA to Chart",
                            style = MtType.titleLg,
                            color = mt.ink,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Writes attach.ini and restarts MT5 with $selectedExpert attached and Algo Trading enabled.",
                            style = MtType.bodySm,
                            color = mt.ink2,
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = attachSymbol,
                            onValueChange = { attachSymbol = it },
                            label = { Text("Symbol") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            PRESET_SYMBOLS.forEach { sym ->
                                FilterChip(
                                    selected = attachSymbol.equals(sym, ignoreCase = true),
                                    onClick = { attachSymbol = sym },
                                    label = { Text(sym, style = MtType.caption) },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            PERIODS.forEach { tf ->
                                FilterChip(
                                    selected = attachPeriod == tf,
                                    onClick = { attachPeriod = tf },
                                    label = { Text(tf, style = MtType.caption) },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                JobManager.submitAttachJob(context, selectedExpert, attachSymbol, attachPeriod)
                                    .onSuccess {
                                        onShowMessage("Attaching $selectedExpert on $attachSymbol $attachPeriod")
                                    }
                                    .onFailure { onShowMessage(it.message ?: "Attach failed") }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonPalette.Ember,
                                contentColor = Color(0xFF1A0900),
                            ),
                        ) {
                            Text("Attach to Chart", style = MtType.buttonMd)
                        }
                    }
                }
            }

            JobsSection.BACKTEST -> {
                item {
                    GlassCard(accentGlow = true) {
                        Text(
                            text = "STRATEGY TESTER",
                            style = MtType.labelEyebrow,
                            color = mt.secondaryDeep,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Backtest Runner",
                            style = MtType.titleLg,
                            color = mt.ink,
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Text("Expert", style = MtType.caption, color = mt.ink3)
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            jobsUi.experts.forEach { expert ->
                                FilterChip(
                                    selected = expert.name == selectedExpert,
                                    onClick = { selectedExpert = expert.name },
                                    label = { Text(expert.name, style = MtType.caption) },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = btSymbol,
                            onValueChange = { btSymbol = it },
                            label = { Text("Symbol") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            PRESET_SYMBOLS.forEach { sym ->
                                FilterChip(
                                    selected = btSymbol.equals(sym, ignoreCase = true),
                                    onClick = { btSymbol = sym },
                                    label = { Text(sym, style = MtType.caption) },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Timeframe", style = MtType.caption, color = mt.ink3)
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            PERIODS.forEach { tf ->
                                FilterChip(
                                    selected = btPeriod == tf,
                                    onClick = { btPeriod = tf },
                                    label = { Text(tf, style = MtType.caption) },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Tick Model", style = MtType.caption, color = mt.ink3)
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TESTER_MODELS.forEach { (id, label) ->
                                FilterChip(
                                    selected = btModel == id,
                                    onClick = { btModel = id },
                                    label = { Text(label, style = MtType.caption) },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = btFrom,
                                onValueChange = { btFrom = it },
                                label = { Text("From (YYYY.MM.DD)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = btTo,
                                onValueChange = { btTo = it },
                                label = { Text("To (YYYY.MM.DD)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = btDeposit,
                                onValueChange = { btDeposit = it },
                                label = { Text("Deposit") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1.2f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = btCurrency,
                                onValueChange = { btCurrency = it },
                                label = { Text("Ccy") },
                                singleLine = true,
                                modifier = Modifier.weight(0.8f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = btLeverage,
                                onValueChange = { btLeverage = it },
                                label = { Text("1:Lev") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(0.8f),
                                shape = RoundedCornerShape(12.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF181822),
                            border = BorderStroke(1.dp, mt.glassBorder),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Visual Mode",
                                        style = MtType.titleMd,
                                        color = mt.ink,
                                    )
                                    Text(
                                        text = "Watch Backtest in MT5 live inside the embedded runtime",
                                        style = MtType.caption,
                                        color = mt.ink3,
                                    )
                                }
                                Switch(
                                    checked = btVisual,
                                    onCheckedChange = { btVisual = it },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = CrimsonPalette.Ember,
                                    ),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                JobManager.submitBacktestJob(
                                    context = context,
                                    expertName = selectedExpert,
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
                                    onShowMessage("Backtest queued for $selectedExpert ($btSymbol $btPeriod)")
                                    section = JobsSection.RESULTS
                                }.onFailure {
                                    onShowMessage(it.message ?: "Failed to queue backtest")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonPalette.Crimson,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text("Run Backtest", style = MtType.buttonLg)
                        }

                        if (btVisual) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    if (!RuntimeManager.launchVisualBacktest(context)) {
                                        onGoToSetup()
                                        onShowMessage("Initialize Wine/Box64 runtime first")
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.2.dp, CrimsonPalette.Ember),
                            ) {
                                Text(
                                    text = "Watch Backtest in MT5",
                                    style = MtType.buttonMd,
                                    color = CrimsonPalette.Ember,
                                )
                            }
                        }
                    }
                }
            }

            JobsSection.RESULTS -> {
                if (selectedJob?.report != null) {
                    item {
                        BacktestResultsCard(
                            job = selectedJob,
                            report = selectedJob.report,
                        )
                    }
                }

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

                item {
                    GlassCard {
                        Text(
                            text = "JOB QUEUE",
                            style = MtType.labelEyebrow,
                            color = mt.secondaryDeep,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Recent Jobs (${jobsUi.jobs.size})",
                            style = MtType.titleLg,
                            color = mt.ink,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        if (jobsUi.jobs.isEmpty()) {
                            Text(
                                text = "No jobs yet. Compile an EA or launch a Strategy Tester backtest to see live progress here.",
                                style = MtType.bodySm,
                                color = mt.ink3,
                            )
                        } else {
                            jobsUi.jobs.forEachIndexed { idx, job ->
                                val isSel = job.id == selectedJob?.id
                                JobQueueRow(
                                    job = job,
                                    selected = isSel,
                                    onClick = { JobManager.selectJob(job.id) },
                                )
                                if (idx < jobsUi.jobs.lastIndex) {
                                    HorizontalDivider(color = mt.divider, modifier = Modifier.padding(vertical = 8.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun ActiveJobBanner(
    job: Mt5Job,
    onWatchVisual: () -> Unit,
    onInspect: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val badgeBg = when (job.state) {
        JobState.DONE -> mt.profitContainer
        JobState.ERROR -> mt.lossContainer
        JobState.RUNNING -> MaterialTheme.colorScheme.secondaryContainer
        JobState.QUEUED -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeFg = when (job.state) {
        JobState.DONE -> mt.profit
        JobState.ERROR -> mt.loss
        JobState.RUNNING -> mt.secondaryText
        JobState.QUEUED -> mt.ink2
    }

    GlassCard(
        accentGlow = job.state == JobState.RUNNING,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${job.type.label.uppercase(Locale.US)} · ${job.expert}",
                    style = MtType.labelEyebrow,
                    color = mt.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = job.message.ifBlank { job.stage },
                    style = MtType.bodyMd.copy(fontWeight = FontWeight.Medium),
                    color = mt.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (job.ex5Path.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "EX5 · ${job.ex5Path}",
                        style = MtType.numericXs,
                        color = if (job.state == JobState.DONE) mt.logOk else mt.logWarning,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (job.stage == "compile" && job.state == JobState.ERROR) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "No .ex5 produced — see compiler output",
                        style = MtType.caption,
                        color = mt.loss,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = badgeBg,
            ) {
                Text(
                    text = job.state.wire.uppercase(Locale.US),
                    style = MtType.labelChip,
                    color = badgeFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
        if (job.visual && (job.state == JobState.RUNNING || job.state == JobState.QUEUED)) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onWatchVisual,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CrimsonPalette.Ember),
            ) {
                Text("Watch Backtest in MT5", style = MtType.buttonMd, color = CrimsonPalette.Ember)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onInspect) {
                    Text("Inspect Details", style = MtType.caption, color = mt.secondaryText)
                }
            }
        }
    }
}

@Composable
private fun BacktestResultsCard(
    job: Mt5Job,
    report: BacktestReport,
) {
    val mt = MaterialTheme.mtColors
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

    GlassCard(accentGlow = true) {
        Text(
            text = "BACKTEST REPORT · ${job.symbol} ${job.period}",
            style = MtType.labelEyebrow,
            color = mt.secondaryDeep,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = job.expert,
            style = MtType.titleLg,
            color = mt.ink,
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
                valueColor = if (report.netProfit >= 0) mt.profit else mt.loss,
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = "PROFIT FACTOR",
                value = String.format(Locale.US, "%.2f", report.profitFactor),
                valueColor = mt.ink,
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
                valueColor = mt.loss,
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = "WIN RATE (${report.totalTrades})",
                value = String.format(Locale.US, "%.1f%%", report.winRatePct),
                valueColor = mt.profit,
                modifier = Modifier.weight(1f),
            )
        }

        // Equity Curve Canvas
        if (report.equityCurve.size >= 2) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "EQUITY CURVE",
                style = MtType.labelEyebrow,
                color = mt.ink3,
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
                    .height(150.dp),
            )
        }

        // Interactive Trade Replay Scrubber
        if (deals.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = mt.divider)
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "TRADE REPLAY (${replayIndex + 1}/${deals.size})",
                    style = MtType.labelEyebrow,
                    color = mt.secondaryDeep,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            isPlaying = false
                            if (replayIndex > 0) replayIndex--
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text("<", style = MtType.buttonMd, color = mt.ink)
                    }
                    Button(
                        onClick = {
                            if (!isPlaying && replayIndex >= deals.lastIndex) {
                                replayIndex = 0
                            }
                            isPlaying = !isPlaying
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonPalette.Crimson,
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text(if (isPlaying) "Pause" else "Play", style = MtType.labelBadge)
                    }
                    OutlinedButton(
                        onClick = {
                            isPlaying = false
                            if (replayIndex < deals.lastIndex) replayIndex++
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text(">", style = MtType.buttonMd, color = mt.ink)
                    }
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
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF161620),
                border = BorderStroke(1.dp, mt.glassBorder),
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
                            color = mt.ink,
                        )
                        Text(
                            text = "${currentDeal.time} @ ${currentDeal.price}",
                            style = MtType.numericXs,
                            color = mt.ink3,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = fmtSignedPlain(currentDeal.profit),
                            style = MtType.numericSm.copy(fontWeight = FontWeight.Bold),
                            color = if (currentDeal.profit >= 0) mt.profit else mt.loss,
                        )
                        Text(
                            text = "Bal ${fmtNumber(currentDeal.balance)}",
                            style = MtType.numericXs,
                            color = mt.ink2,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    val mt = MaterialTheme.mtColors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF161620),
        border = BorderStroke(1.dp, mt.glassBorder),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(text = label, style = MtType.labelEyebrow.copy(fontSize = 9.5.sp), color = mt.ink3)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MtType.numericMd.copy(fontWeight = FontWeight.Bold),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EquityCurveCanvas(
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
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0A0A10),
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

            // Baseline dashed line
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

@Composable
private fun CompileLogCard(job: Mt5Job) {
    val mt = MaterialTheme.mtColors
    GlassCard {
        Text(
            text = "COMPILER OUTPUT · ${job.expert}",
            style = MtType.labelEyebrow,
            color = mt.secondaryDeep,
        )
        Spacer(modifier = Modifier.height(6.dp))
        if (job.compileErrors.isNotEmpty() || job.compileWarnings.isNotEmpty()) {
            val hasErrors = job.compileErrors.isNotEmpty()
            Text(
                text = "${job.compileErrors.size} error(s), ${job.compileWarnings.size} warning(s)",
                style = MtType.bodySm.copy(fontWeight = FontWeight.Bold),
                color = if (hasErrors) mt.loss else mt.logWarning,
            )
            Spacer(modifier = Modifier.height(6.dp))
        }
        if (job.ex5Path.isNotBlank()) {
            Text(
                text = "EX5: ${job.ex5Path}",
                style = MtType.numericXs,
                color = if (job.state == JobState.DONE) mt.logOk else mt.logWarning,
            )
            Spacer(modifier = Modifier.height(6.dp))
        } else if (job.stage == "compile" && job.state == JobState.ERROR) {
            Text(
                text = "No .ex5 was produced or found in any MQL5\\Experts folder.",
                style = MtType.bodySm.copy(fontWeight = FontWeight.Bold),
                color = mt.loss,
            )
            Spacer(modifier = Modifier.height(6.dp))
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = mt.logBackground,
            border = BorderStroke(1.dp, mt.logDivider),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (job.compileLogLines.isEmpty()) {
                    Text(
                        text = "No compiler output was captured.",
                        style = MtType.caption,
                        color = mt.secondaryDeep,
                    )
                } else {
                    job.compileLogLines.take(30).forEach { line ->
                        val lineColor = when {
                            line.contains("error", ignoreCase = true) && !line.contains("0 error", ignoreCase = true) -> mt.logError
                            line.contains("warning", ignoreCase = true) && !line.contains("0 warning", ignoreCase = true) -> mt.logWarning
                            line.contains("0 error", ignoreCase = true) -> mt.logOk
                            else -> mt.logText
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

@Composable
private fun JobQueueRow(
    job: Mt5Job,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val stateColor = when (job.state) {
        JobState.DONE -> mt.profit
        JobState.ERROR -> mt.loss
        JobState.RUNNING -> CrimsonPalette.Ember
        JobState.QUEUED -> mt.ink3
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0x1AE11D48) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(stateColor),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${job.type.label}: ${job.expert}" +
                    if (job.symbol.isNotBlank()) " (${job.symbol} ${job.period})" else "",
                style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                color = mt.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = job.message.ifBlank { job.stage },
                style = MtType.caption,
                color = mt.ink3,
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

@Composable
private fun Mq5CodeEditorDialog(
    expertName: String,
    initialCode: String,
    onSaveAndCompile: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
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
            shape = RoundedCornerShape(22.dp),
            color = CrimsonPalette.Obsidian,
            border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MQL5 SOURCE EDITOR",
                            style = MtType.labelEyebrow,
                            color = CrimsonPalette.Ember,
                        )
                        Text(
                            text = "$expertName.mq5 · $lineCount lines",
                            style = MtType.titleMd,
                            color = mt.ink,
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = mt.ink2)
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
                    color = Color(0xFF0B0B10),
                    border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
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
