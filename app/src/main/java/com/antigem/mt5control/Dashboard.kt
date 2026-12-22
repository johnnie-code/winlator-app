package com.antigem.mt5control

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class NavTab(val label: String) {
    DESK("Desk"),
    MARKET("Market"),
    CHARTS("Charts"),
    BOTS("Bots"),
    JOBS("Jobs"),
    SETUP("Setup"),
}

@Composable
fun DaylightTopBar(
    ui: UiState,
    flags: ControlFlags,
    subtitle: String? = null,
    runtimeRunning: Boolean = false,
    unreadCount: Int = 0,
    onOpenNotifications: (() -> Unit)? = null,
    onOpenAgent: (() -> Unit)? = null,
    onStopTerminal: (() -> Unit)? = null,
    onLaunchTerminal: (() -> Unit)? = null,
    onOpenQuickActions: (() -> Unit)? = null,
) {
    val isHalted = ui.online && ((ui.snapshot?.ea?.halted == true) || flags.killSwitch)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CrimsonPalette.Ink1)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KurenaiWordmark(
                modifier = Modifier.weight(1f),
                subtitle = subtitle ?: "Trading ops",
                sealSize = 24.dp,
                onClick = onOpenQuickActions,
            )
            Spacer(modifier = Modifier.width(4.dp))
            if (runtimeRunning && onStopTerminal != null) {
                TopBarActionPill(
                    text = "Stop",
                    onClick = onStopTerminal,
                    primary = false,
                    loss = true,
                )
                Spacer(modifier = Modifier.width(4.dp))
            } else if (onLaunchTerminal != null && !runtimeRunning) {
                TopBarActionPill(
                    text = "Terminal",
                    onClick = onLaunchTerminal,
                    primary = true,
                    loss = false,
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            if (onOpenNotifications != null) {
                IconAction(
                    contentDescription = "Notifications",
                    onClick = onOpenNotifications,
                    badgeCount = unreadCount,
                    size = 30.dp,
                    tint = if (unreadCount > 0) CrimsonPalette.Crimson else CrimsonPalette.TextSecondary,
                ) { tint -> BellIcon(color = tint, size = 16.dp) }
            }
            if (onOpenAgent != null) {
                IconAction(
                    contentDescription = "Agent access",
                    onClick = onOpenAgent,
                    size = 30.dp,
                ) { tint -> AgentIcon(color = tint, size = 16.dp) }
            }
            Spacer(modifier = Modifier.width(2.dp))
            ConnectionBadge(online = ui.online, halted = isHalted)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(CrimsonPalette.Hairline),
        )
    }
}

@Composable
private fun TopBarActionPill(
    text: String,
    onClick: () -> Unit,
    primary: Boolean,
    loss: Boolean,
) {
    val shape = RoundedCornerShape(6.dp)
    val bg = when {
        primary -> CrimsonPalette.Crimson
        loss -> CrimsonPalette.LossContainer
        else -> CrimsonPalette.Ink2
    }
    val fg = when {
        primary -> Color.White
        loss -> CrimsonPalette.LossRed
        else -> CrimsonPalette.TextPrimary
    }
    val borderColor = when {
        primary -> Color.Transparent
        loss -> Color(0x66F0565B)
        else -> CrimsonPalette.Hairline
    }
    Box(
        modifier = Modifier.height(44.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(30.dp)
                .clip(shape)
                .background(bg)
                .border(1.dp, borderColor, shape)
                .pressScale(haptic = true, onClick = onClick)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MtType.labelChip.copy(fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold),
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun ConnectionBadge(
    online: Boolean,
    halted: Boolean,
) {
    val bg: Color
    val fg: Color
    val border: Color
    val label: String
    when {
        halted -> {
            bg = CrimsonPalette.CrimsonSoft
            fg = CrimsonPalette.Crimson
            border = Color(0x66E5484D)
            label = "HALTED"
        }
        online -> {
            bg = CrimsonPalette.EmeraldContainer
            fg = CrimsonPalette.Emerald
            border = Color(0x332FBF71)
            label = "EA LIVE"
        }
        else -> {
            bg = CrimsonPalette.Ink2
            fg = CrimsonPalette.TextSecondary
            border = CrimsonPalette.Hairline
            label = "OFFLINE"
        }
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .height(26.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (halted) {
                LockIcon(color = fg, size = 10.dp)
            } else {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(fg),
                )
            }
            Text(
                text = label,
                style = MtType.labelChip.copy(
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = fg,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
fun SignalRail(
    ui: UiState,
    flags: ControlFlags,
    activeTab: NavTab,
    sharedFolderName: String?,
) {
    val snap = ui.snapshot
    val isHalted = ui.online && ((snap?.ea?.halted == true) || flags.killSwitch)

    val fg: Color
    val chipFg: Color
    val items: List<String>
    val chipText: String

    when {
        activeTab == NavTab.SETUP -> {
            fg = CrimsonPalette.TextSecondary
            chipFg = CrimsonPalette.Crimson
            items = listOf(
                "SETUP GUIDE",
                if (ui.online) "EA ONLINE" else "AWAITING EA",
            )
            chipText = if (ui.online) "READY" else "STEP"
        }
        activeTab == NavTab.MARKET -> {
            fg = CrimsonPalette.TextSecondary
            chipFg = CrimsonPalette.Emerald
            val sym = snap?.ea?.symbol?.ifBlank { null } ?: "MARKET"
            val qCount = snap?.quotes?.size ?: 0
            items = listOf(sym, "$qCount QUOTES", "CHARTS & HISTORY")
            chipText = if (ui.online) "LIVE" else "IDLE"
        }
        activeTab == NavTab.CHARTS -> {
            fg = CrimsonPalette.TextSecondary
            chipFg = CrimsonPalette.Emerald
            val cs = ControlStore.chart.value
            val sym = cs.symbol.ifBlank { snap?.ea?.symbol?.ifBlank { null } ?: "CHARTS" }
            val tf = cs.timeframe.ifBlank { "M15" }
            items = listOf(sym, tf, "${cs.bars.size} BARS")
            chipText = if (ui.online) "LIVE" else "IDLE"
        }
        activeTab == NavTab.BOTS -> {
            fg = CrimsonPalette.TextSecondary
            chipFg = CrimsonPalette.TextSecondary
            val templates = BotCatalog.templates.size
            items = listOf("BOT FOUNDRY", "$templates TEMPLATES", "CONFIGURE & RUN")
            chipText = "AUTO"
        }
        activeTab == NavTab.JOBS -> {
            fg = CrimsonPalette.TextSecondary
            chipFg = CrimsonPalette.Amber
            val folderSeg = if (sharedFolderName.isNullOrBlank()) "NO FOLDER" else "D:/MT5CTL/JOBS"
            items = listOf("JOBS DESK", folderSeg, "COMPILE & TEST")
            chipText = "LIVE"
        }
        isHalted -> {
            fg = CrimsonPalette.Crimson
            chipFg = CrimsonPalette.Crimson
            val openCount = snap?.positions?.size ?: 0
            items = listOf("HALTED BY KILL SWITCH", "$openCount OPEN", "NO NEW ENTRIES")
            chipText = if (ui.lastStateAt > 0L) fmtTime(ui.lastStateAt) else "--:--:--"
        }
        ui.online && snap != null -> {
            fg = CrimsonPalette.TextSecondary
            chipFg = CrimsonPalette.TextSecondary
            val eqStr = fmtCompactNum(snap.account.equity)
            val flt = snap.account.equity - snap.account.balance
            val fltStr = (if (flt >= 0.0) "+" else "") + fmtCompactNum(flt)
            val list = mutableListOf("EQ $eqStr", "FLT $fltStr")
            if (snap.stats.ticks > 0L) list.add("TICKS ${fmtInt(snap.stats.ticks)}")
            if (snap.stats.tradesToday > 0L) list.add("TRADES ${snap.stats.tradesToday}")
            items = list
            chipText = if (ui.lastStateAt > 0L) fmtTime(ui.lastStateAt) else fmtTime(System.currentTimeMillis())
        }
        else -> {
            fg = CrimsonPalette.TextMuted
            chipFg = CrimsonPalette.TextMuted
            val lastStr = if (ui.lastStateAt > 0L) "LAST STATE ${fmtTime(ui.lastStateAt)}" else "NO STATE YET"
            items = listOf("NO SIGNAL", lastStr, "RETRYING")
            val elapsedMs = if (ui.lastStateAt > 0L && ui.now >= ui.lastStateAt) ui.now - ui.lastStateAt else 0L
            chipText = if (elapsedMs > 0L) fmtElapsed(elapsedMs) else "IDLE"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CrimsonPalette.Obsidian),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(CrimsonPalette.Hairline),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .padding(horizontal = 14.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                items.forEachIndexed { idx, seg ->
                    if (idx > 0) {
                        Text(
                            text = "·",
                            style = MtType.numericXs.copy(
                                fontSize = 9.5.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = CrimsonPalette.TextMuted,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = seg,
                        style = MtType.numericXs.copy(
                            fontSize = 9.5.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .height(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.dp, CrimsonPalette.GlassBorderStrong, RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = chipText,
                    style = MtType.numericXs.copy(
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = chipFg,
                    maxLines = 1,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(CrimsonPalette.Hairline),
        )
    }
}

@Composable
fun DaylightBottomNav(
    activeTab: NavTab,
    onSelect: (NavTab) -> Unit,
) {
    val tabs = listOf(
        NavTab.DESK,
        NavTab.MARKET,
        NavTab.CHARTS,
        NavTab.BOTS,
        NavTab.JOBS,
        NavTab.SETUP,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CrimsonPalette.Ink1)
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(CrimsonPalette.Hairline),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val selected = tab == activeTab
                val iconColor = if (selected) CrimsonPalette.Crimson else CrimsonPalette.TextMuted
                val labelColor = if (selected) CrimsonPalette.TextPrimary else CrimsonPalette.TextMuted
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pressScale(haptic = true) { onSelect(tab) },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp, vertical = 5.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) Color(0x0FE5484D) else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            when (tab) {
                                NavTab.DESK -> DeskGridIcon(color = iconColor, size = 15.dp)
                                NavTab.MARKET -> MarketChartIcon(color = iconColor, size = 15.dp)
                                NavTab.CHARTS -> ChartsCandlesIcon(color = iconColor, size = 15.dp)
                                NavTab.BOTS -> BotIcon(color = iconColor, size = 15.dp)
                                NavTab.JOBS -> JobsDocIcon(color = iconColor, size = 15.dp)
                                NavTab.SETUP -> SetupChecklistIcon(color = iconColor, size = 15.dp)
                            }
                            Text(
                                text = tab.label,
                                style = MtType.caption.copy(
                                    fontSize = 9.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = labelColor,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .width(24.dp)
                                .height(2.dp)
                                .clip(CircleShape)
                                .background(CrimsonPalette.Crimson),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DeskScreen(
    ui: UiState,
    flags: ControlFlags,
    onShowMessage: (String) -> Unit = {},
    runtimeRunning: Boolean = false,
    onContinueTerminal: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val mt = MaterialTheme.mtColors
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val snap = ui.snapshot
    val positions = snap?.positions ?: emptyList()
    val eventsDesc = remember(ui.events) { ui.events.asReversed().take(50) }
    val isHalted = ui.online && ((snap?.ea?.halted == true) || flags.killSwitch)
    val guards by ControlStore.guards.collectAsState()
    val botState by BotStore.state.collectAsState()
    val botRun by BotController.state.collectAsState()
    val kronos by KronosStore.state.collectAsState()

    val activeBot = remember(botState) {
        botState.activeBotId?.let { id -> botState.bots.firstOrNull { it.id == id } }
            ?: botState.bots.firstOrNull()
    }
    val fallbackBot = remember { defaultSeedBot(context) }
    val displayBot = activeBot ?: fallbackBot

    var showKillConfirm by remember { mutableStateOf(false) }
    var showReleaseConfirm by remember { mutableStateOf(false) }
    var showCloseAllConfirm by remember { mutableStateOf(false) }
    var showOrderTicket by remember { mutableStateOf(false) }
    var editingPos by remember { mutableStateOf<Position?>(null) }

    if (showOrderTicket) {
        OrderTicketDialog(
            initialSymbol = snap?.ea?.symbol?.ifBlank { null } ?: snap?.quotes?.firstOrNull()?.symbol ?: "EURUSD",
            initialIsBuy = true,
            quotes = snap?.quotes ?: emptyList(),
            account = snap?.account,
            onDismiss = { showOrderTicket = false },
            onSubmitted = { msg ->
                showOrderTicket = false
                onShowMessage(msg)
            },
        )
    }

    editingPos?.let { pos ->
        EditSlTpDialog(
            pos = pos,
            onSave = { sl, tp ->
                ControlStore.enqueueCommand(
                    type = "modify_pos",
                    symbol = pos.symbol,
                    sl = sl,
                    tp = tp,
                    ticket = pos.ticket,
                )
                onShowMessage("Modify #${pos.ticket} queued")
                editingPos = null
            },
            onDismiss = { editingPos = null },
        )
    }

    if (showKillConfirm) {
        KillSwitchConfirmDialog(
            positions = positions,
            currency = snap?.account?.currency ?: "USD",
            onConfirm = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                showKillConfirm = false
                ControlStore.setKillSwitch(true)
            },
            onDismiss = { showKillConfirm = false },
        )
    }

    if (showReleaseConfirm) {
        ReleaseKillSwitchConfirmDialog(
            pauseEntriesOn = flags.pauseEntries,
            onConfirm = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                showReleaseConfirm = false
                ControlStore.setKillSwitch(false)
            },
            onDismiss = { showReleaseConfirm = false },
        )
    }

    if (showCloseAllConfirm) {
        CloseAllConfirmDialog(
            positions = positions,
            currency = snap?.account?.currency ?: "USD",
            onConfirm = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                showCloseAllConfirm = false
                ControlStore.incrementCloseAll()
            },
            onDismiss = { showCloseAllConfirm = false },
        )
    }

    val closedDeals = snap?.history ?: emptyList()
    val closedCount = closedDeals.size
    val wins = closedDeals.count { (it.profit + it.swap + it.commission) > 0.0 }
    val winRateText = if (closedCount > 0) "${(wins * 100) / closedCount}%" else "—"
    val winRateSub = if (closedCount > 0) "$closedCount closed" else "no closed deals"

    val account = snap?.account
    val drawdownPct = if (account != null && account.balance > 0.0) {
        ((account.balance - account.equity) / account.balance * 100.0).coerceAtLeast(0.0)
    } else {
        0.0
    }
    val drawdownText = if (account != null) String.format(Locale.US, "%.2f%%", drawdownPct) else "—"

    val biasRaw = kronos.bias.trim().lowercase(Locale.US)
    val biasLabel = when (biasRaw) {
        "bullish", "up", "long", "buy" -> "Bullish"
        "bearish", "down", "short", "sell" -> "Bearish"
        "neutral" -> "Neutral"
        else -> "Neutral"
    }
    val biasColor = when (biasLabel) {
        "Bullish" -> CrimsonPalette.Emerald
        "Bearish" -> CrimsonPalette.LossRed
        else -> CrimsonPalette.TextPrimary
    }
    val biasSub = if (biasRaw.isNotBlank() && kronos.confidence > 0.0) {
        "${(kronos.confidence.coerceIn(0.0, 1.0) * 100.0).toInt()}% confidence"
    } else {
        "no forecast"
    }

    val botPhase = botRun.run.phase
    val botActive = botPhase == BotPhase.RUNNING ||
        botPhase == BotPhase.STARTING ||
        botPhase == BotPhase.ATTACHING

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (runtimeRunning && onContinueTerminal != null) {
            item {
                GlassCard(
                    cornerRadius = 12.dp,
                    accentGlow = true,
                    contentPadding = PaddingValues(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "PC RUNNING IN BACKGROUND",
                                style = MtType.labelEyebrow,
                                color = CrimsonPalette.Crimson,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Wine / MT5 is still alive. Jump straight back in.",
                                style = MtType.bodySm,
                                color = mt.ink2,
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        PrimaryButton(
                            text = "Continue PC",
                            onClick = onContinueTerminal,
                            height = 34.dp,
                            haptic = true,
                        )
                    }
                }
            }
        }
        if (!ui.online) {
            item {
                OfflineWarnBanner(lastStateAt = ui.lastStateAt, now = ui.now)
            }
            item {
                AccountStripCard(
                    account = snap?.account,
                    staleLabel = if (ui.lastStateAt > 0L && ui.now >= ui.lastStateAt) {
                        "STALE ${fmtElapsed(ui.now - ui.lastStateAt)}"
                    } else {
                        "NO DATA"
                    },
                    dimmed = true,
                )
            }
        } else if (isHalted) {
            item {
                HaltedBannerCard(
                    openCount = positions.size,
                    account = snap?.account,
                    sinceTs = ui.lastStateAt,
                )
            }
            item {
                AccountStripCard(account = snap?.account)
            }
        } else {
            item {
                AccountStripCard(account = snap?.account)
            }
        }

        item {
            BotStatusCard(
                ui = ui,
                flags = flags,
                isHalted = isHalted,
                bot = displayBot,
                phase = botPhase,
                onStart = {
                    BotController.start(context, displayBot).fold(
                        onSuccess = { onShowMessage("Starting ${displayBot.name}") },
                        onFailure = { onShowMessage(it.message ?: "Start failed") },
                    )
                },
                onStop = {
                    BotController.stop(context).fold(
                        onSuccess = { onShowMessage("Bot stopped") },
                        onFailure = { onShowMessage(it.message ?: "Stop failed") },
                    )
                },
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "Positions",
                        value = positions.size.toString(),
                        sub = if (positions.isEmpty()) "flat" else "${fmtPlain(positions.sumOf { it.volume })} lots",
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Win rate",
                        value = winRateText,
                        sub = winRateSub,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "Drawdown",
                        value = drawdownText,
                        sub = "floating vs balance",
                        valueColor = if (drawdownPct > 0.0) CrimsonPalette.LossRed else CrimsonPalette.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Kronos bias",
                        value = biasLabel,
                        sub = biasSub,
                        valueColor = biasColor,
                        accent = if (biasRaw.isNotBlank()) biasColor else null,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item {
            SectionHeader(
                title = "Positions",
                eyebrow = "Desk",
                count = positions.size.toString(),
                modifier = Modifier.padding(top = 4.dp),
                action = {
                    OutlineButton(
                        text = "New Order",
                        onClick = { showOrderTicket = true },
                        height = 34.dp,
                        haptic = true,
                        leadingIcon = { color -> PlusIcon(color = color, size = 13.dp) },
                    )
                },
            )
        }

        if (positions.isEmpty()) {
            item {
                EmptyState(
                    title = "No open positions",
                    subtitle = if (ui.online) {
                        "Flat — waiting for the next signal."
                    } else {
                        "Last known state: flat."
                    },
                )
            }
        } else {
            items(positions, key = { it.ticket }) { pos ->
                PositionRowCard(
                    pos = pos,
                    currency = snap?.account?.currency ?: "USD",
                    onBreakEven = {
                        ControlStore.enqueueCommand(type = "breakeven", symbol = pos.symbol, ticket = pos.ticket)
                        onShowMessage("Break-even #${pos.ticket} queued")
                    },
                    onHalfClose = {
                        val half = (pos.volume / 2.0).coerceAtLeast(0.01)
                        ControlStore.enqueueCommand(type = "close_pos", symbol = pos.symbol, volume = half, ticket = pos.ticket)
                        onShowMessage("50% close #${pos.ticket} queued")
                    },
                    onEditSlTp = { editingPos = pos },
                    onReverse = {
                        ControlStore.enqueueCommand(type = "reverse_pos", symbol = pos.symbol, ticket = pos.ticket)
                        onShowMessage("Reverse #${pos.ticket} queued")
                    },
                    onClose = {
                        ControlStore.enqueueCommand(type = "close_pos", symbol = pos.symbol, ticket = pos.ticket)
                        onShowMessage("Close #${pos.ticket} queued")
                    },
                )
            }
        }

        item {
            RiskGuardrailsCard(
                guards = guards,
                onSaveGuards = { next ->
                    ControlStore.updateGuards(next)
                    onShowMessage("Risk guardrails updated")
                },
                onQuickClose = { cmd, label ->
                    ControlStore.enqueueCommand(type = cmd)
                    onShowMessage("$label queued")
                },
            )
        }

        item {
            val sig = ui.lastSignal
            SectionHeader(
                title = "Last signal",
                eyebrow = "Desk",
                count = if (sig != null && sig.ts > 0L && ui.now >= sig.ts) fmtRelative(ui.now - sig.ts) else null,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        item {
            LastSignalCard(signal = ui.lastSignal)
        }

        item {
            val totalLots = positions.sumOf { it.volume }
            val meta = when {
                !ui.online -> "Unavailable offline"
                isHalted -> "Kill switch engaged"
                positions.isNotEmpty() -> "${positions.size} open ${if (positions.size == 1) "position" else "positions"} · ${fmtPlain(totalLots)} lots"
                else -> "Kill switch, close all, pause"
            }
            SectionHeader(
                title = "Controls",
                eyebrow = "Desk",
                count = meta,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        item {
            ControlsBlock(
                online = ui.online,
                isHalted = isHalted,
                positionsCount = positions.size,
                flags = flags,
                onPauseToggle = { paused ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    ControlStore.setPauseEntries(paused)
                },
                onCloseAllClick = { showCloseAllConfirm = true },
                onKillSwitchClick = { showKillConfirm = true },
                onReleaseKillSwitchClick = { showReleaseConfirm = true },
            )
        }

        item {
            SectionHeader(
                title = "Event log",
                eyebrow = "Desk",
                count = if (eventsDesc.isEmpty()) "0 events" else "Newest first",
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        item {
            EventLogCard(events = eventsDesc)
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Bridge 127.0.0.1:8765",
                    style = MtType.numericXs.copy(fontSize = 9.5.sp),
                    color = CrimsonPalette.TextMuted,
                )
                Text(
                    text = "Foreground service running",
                    style = MtType.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = CrimsonPalette.Emerald,
                )
            }
        }
    }
}

@Composable
private fun AccountStripCard(
    account: Account?,
    staleLabel: String? = null,
    dimmed: Boolean = false,
) {
    val currency = account?.currency?.takeIf { it.isNotBlank() } ?: "USD"
    val loginStr = if (account != null && account.login != 0L) account.login.toString() else "—"
    val balance = account?.balance ?: 0.0
    val equity = account?.equity ?: 0.0
    val floating = equity - balance
    val valueColor = if (dimmed) CrimsonPalette.TextSecondary else CrimsonPalette.TextPrimary

    GlassCard(
        cornerRadius = 12.dp,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "ACCOUNT · $loginStr · $currency",
                style = MtType.labelEyebrow,
                color = CrimsonPalette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!staleLabel.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .height(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CrimsonPalette.Ink3)
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = staleLabel,
                        style = MtType.labelChip.copy(fontSize = 8.5.sp),
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AccountStat(
                label = "Balance",
                value = if (account != null) fmtNumber(balance) else "—",
                valueColor = valueColor,
                modifier = Modifier.weight(1f),
            )
            AccountStat(
                label = "Equity",
                value = if (account != null) fmtNumber(equity) else "—",
                valueColor = valueColor,
                modifier = Modifier.weight(1f),
            )
            AccountStat(
                label = "Floating P/L",
                value = if (account != null) fmtSignedPlain(floating) else "—",
                valueColor = when {
                    account == null || dimmed -> valueColor
                    floating > 0.0 -> CrimsonPalette.Emerald
                    floating < 0.0 -> CrimsonPalette.LossRed
                    else -> valueColor
                },
                modifier = Modifier.weight(1f),
            )
        }
        if (account != null) {
            Spacer(modifier = Modifier.height(6.dp))
            val meta = buildString {
                append("Margin ${fmtNumber(account.margin)}")
                append(" · Free ${fmtNumber(account.freeMargin)}")
                if (account.leverage > 0L) append(" · 1:${account.leverage}")
                if (account.server.isNotBlank()) append(" · ${account.server}")
            }
            Text(
                text = meta,
                style = MtType.numericXs.copy(fontSize = 9.sp, lineHeight = 12.sp),
                color = CrimsonPalette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AccountStat(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(Locale.US),
            style = MtType.labelEyebrow.copy(fontSize = 8.5.sp, lineHeight = 11.sp),
            color = CrimsonPalette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MtType.numericMd.copy(
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun OfflineWarnBanner(lastStateAt: Long, now: Long) {
    val elapsedText = if (lastStateAt > 0L && now >= lastStateAt) {
        "No state for ${fmtElapsed(now - lastStateAt)}. "
    } else {
        "Waiting for first EA push. "
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = CrimsonPalette.Ink2,
        border = BorderStroke(1.dp, CrimsonPalette.Amber.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CrimsonPalette.Amber.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                AlertTriangleIcon(color = CrimsonPalette.Amber, size = 16.dp)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "EA offline",
                    style = MtType.titleMd,
                    color = CrimsonPalette.TextPrimary,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = "${elapsedText}The EA pushes every second — check Winlator, MT5 and Algo Trading.",
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun HaltedBannerCard(
    openCount: Int,
    account: Account?,
    sinceTs: Long,
) {
    val currency = account?.currency?.takeIf { it.isNotBlank() } ?: "USD"
    val floating = if (account != null) account.equity - account.balance else 0.0

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = CrimsonPalette.CrimsonSoft,
        border = BorderStroke(1.dp, Color(0x66E5484D)),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CrimsonPalette.Crimson.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    PowerIcon(color = CrimsonPalette.Crimson, size = 16.dp)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "KILL SWITCH ON",
                        style = MtType.labelEyebrow,
                        color = CrimsonPalette.Crimson,
                    )
                    Text(
                        text = "Trading halted",
                        style = MtType.titleLg,
                        color = CrimsonPalette.TextPrimary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            val sinceStr = if (sinceTs > 0L) " · since ${fmtTime(sinceTs)}" else ""
            Text(
                text = "$openCount open ${if (openCount == 1) "position" else "positions"}$sinceStr",
                style = MtType.caption,
                color = CrimsonPalette.TextSecondary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "The EA closed every position it owned and blocks new entries until you release it.",
                style = MtType.bodySm,
                color = CrimsonPalette.TextPrimary.copy(alpha = 0.86f),
            )
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = Color(0x33E5484D))
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Floating P/L",
                    style = MtType.caption,
                    color = CrimsonPalette.TextSecondary,
                )
                Text(
                    text = "${fmtSignedPlain(floating)} $currency",
                    style = MtType.numericXs.copy(fontWeight = FontWeight.Bold),
                    color = CrimsonPalette.TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun BotStatusCard(
    ui: UiState,
    flags: ControlFlags,
    isHalted: Boolean,
    bot: BotInstance,
    phase: BotPhase,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val snap = ui.snapshot
    val ea = snap?.ea
    val acc = snap?.account

    val dotColor: Color
    val statusText: String
    val statusTextColor: Color
    val rightMeta: String
    when {
        !ui.online -> {
            dotColor = CrimsonPalette.TextMuted
            val ago = if (ui.lastStateAt > 0L && ui.now >= ui.lastStateAt) {
                "last seen ${fmtElapsed(ui.now - ui.lastStateAt)} ago"
            } else {
                "waiting for EA push"
            }
            statusText = "Offline — $ago"
            statusTextColor = mt.ink2
            rightMeta = ""
        }
        isHalted -> {
            dotColor = CrimsonPalette.Crimson
            statusText = "Halted — no entries"
            statusTextColor = CrimsonPalette.Crimson
            val openCount = snap?.positions?.size ?: 0
            rightMeta = if (openCount == 0) "flat · awaiting resume" else "$openCount open"
        }
        ea?.paused == true || flags.pauseEntries -> {
            dotColor = CrimsonPalette.Amber
            statusText = "Paused — entries blocked"
            statusTextColor = CrimsonPalette.TextPrimary
            val openCount = snap?.positions?.size ?: 0
            rightMeta = "managing $openCount ${if (openCount == 1) "position" else "positions"}"
        }
        else -> {
            dotColor = CrimsonPalette.Emerald
            statusText = "Running — entries open"
            statusTextColor = CrimsonPalette.TextPrimary
            rightMeta = if (ea != null && ea.magic != 0L) "magic ${ea.magic}" else ""
        }
    }

    val running = phase == BotPhase.RUNNING || phase == BotPhase.STARTING || phase == BotPhase.ATTACHING
    val starting = phase == BotPhase.STARTING || phase == BotPhase.ATTACHING

    val metaLine = buildString {
        if (bot.symbol.isNotBlank()) append(bot.symbol)
        if (bot.period.isNotBlank()) {
            if (isNotEmpty()) append(" · ")
            append(bot.period)
        }
        if (!acc?.server.isNullOrBlank()) {
            if (isNotEmpty()) append(" · ")
            append(acc?.server)
        }
        if (!ea?.name.isNullOrBlank()) {
            if (isNotEmpty()) append(" · ")
            append(ea?.name)
        }
    }.ifBlank { "No EA metadata yet" }

    val history = snap?.history ?: emptyList()
    val startOfDay = remember(history) {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val todayDeals = history.filter { it.ts >= startOfDay }
    val hasTodayDeals = todayDeals.isNotEmpty()
    val pnlToday = if (snap == null) {
        null
    } else if (hasTodayDeals) {
        todayDeals.sumOf { it.profit + it.swap + it.commission }
    } else {
        acc?.let { it.equity - it.balance } ?: 0.0
    }
    val pnlColor = when {
        pnlToday == null -> CrimsonPalette.TextMuted
        pnlToday > 0.0 -> CrimsonPalette.Emerald
        pnlToday < 0.0 -> CrimsonPalette.LossRed
        else -> CrimsonPalette.TextPrimary
    }
    val tradesToday = snap?.stats?.tradesToday ?: 0L
    val closedDeals = history
    val closedCount = closedDeals.size
    val wins = closedDeals.count { (it.profit + it.swap + it.commission) > 0.0 }
    val winRateText = if (closedCount > 0) "${(wins * 100) / closedCount}%" else "—"

    GlassCard(
        cornerRadius = 12.dp,
        accentGlow = running && ui.online && !isHalted,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = bot.name.ifBlank { "MT5 Control" },
                        style = MtType.titleLg,
                        color = CrimsonPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (ea != null && ea.version.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "v${ea.version}",
                            style = MtType.numericXs.copy(fontSize = 9.sp),
                            color = CrimsonPalette.TextMuted,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = metaLine,
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            BotPhasePill(phase = phase)
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusText,
                    style = MtType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = statusTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (rightMeta.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = rightMeta,
                        style = MtType.numericXs.copy(fontSize = 9.sp),
                        color = CrimsonPalette.TextMuted,
                        maxLines = 1,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (running) {
                OutlineButton(
                    text = if (starting) "Starting" else "Stop",
                    onClick = onStop,
                    enabled = !starting,
                    height = 32.dp,
                    accent = CrimsonPalette.LossRed,
                    container = CrimsonPalette.LossContainer,
                    haptic = true,
                )
            } else {
                PrimaryButton(
                    text = "Start",
                    onClick = onStart,
                    height = 32.dp,
                    haptic = true,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(CrimsonPalette.Hairline),
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BotMetric(
                label = "P/L today",
                value = if (pnlToday == null) "—" else fmtSignedPlain(pnlToday),
                valueColor = pnlColor,
                modifier = Modifier.weight(1f),
            )
            BotMetric(
                label = "Trades",
                value = fmtInt(tradesToday),
                modifier = Modifier.weight(1f),
            )
            BotMetric(
                label = "Win rate",
                value = winRateText,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BotPhasePill(phase: BotPhase) {
    val label: String
    val bg: Color
    val fg: Color
    when (phase) {
        BotPhase.RUNNING -> {
            label = "RUNNING"
            bg = CrimsonPalette.EmeraldContainer
            fg = CrimsonPalette.Emerald
        }
        BotPhase.STARTING, BotPhase.ATTACHING -> {
            label = phase.name
            bg = CrimsonPalette.Amber.copy(alpha = 0.14f)
            fg = CrimsonPalette.Amber
        }
        BotPhase.PAUSED -> {
            label = "PAUSED"
            bg = CrimsonPalette.Amber.copy(alpha = 0.14f)
            fg = CrimsonPalette.Amber
        }
        BotPhase.ERROR -> {
            label = "ERROR"
            bg = CrimsonPalette.LossContainer
            fg = CrimsonPalette.LossRed
        }
        BotPhase.STOPPED -> {
            label = "STOPPED"
            bg = CrimsonPalette.Ink3
            fg = CrimsonPalette.TextSecondary
        }
    }
    Box(
        modifier = Modifier
            .height(20.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MtType.labelChip.copy(
                fontSize = 8.5.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun BotMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = CrimsonPalette.TextPrimary,
) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(Locale.US),
            style = MtType.labelEyebrow.copy(fontSize = 8.5.sp, lineHeight = 11.sp),
            color = CrimsonPalette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MtType.numericSm.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PositionRowCard(
    pos: Position,
    currency: String,
    onBreakEven: () -> Unit,
    onHalfClose: () -> Unit,
    onEditSlTp: () -> Unit,
    onReverse: () -> Unit,
    onClose: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    var expanded by remember { mutableStateOf(false) }
    val isBuy = pos.type.equals("buy", ignoreCase = true)
    val isSell = pos.type.equals("sell", ignoreCase = true)
    val sideBg = when {
        isBuy -> CrimsonPalette.EmeraldContainer
        isSell -> CrimsonPalette.LossContainer
        else -> CrimsonPalette.Ink3
    }
    val sideFg = when {
        isBuy -> CrimsonPalette.Emerald
        isSell -> CrimsonPalette.LossRed
        else -> CrimsonPalette.TextSecondary
    }
    val arrow = if (isSell) "▼" else "▲"
    val sideText = when {
        isBuy -> "BUY"
        isSell -> "SELL"
        else -> pos.type.uppercase(Locale.US).ifBlank { "—" }
    }
    val pnlColor = when {
        pos.profit > 0.0 -> mt.profit
        pos.profit < 0.0 -> mt.loss
        else -> mt.ink
    }
    val pnlArrow = when {
        pos.profit > 0.0 -> "▲ "
        pos.profit < 0.0 -> "▼ "
        else -> ""
    }
    val shape = RoundedCornerShape(12.dp)
    val borderColor = if (expanded) Color(0x55E5484D) else CrimsonPalette.Hairline

    val accessibleSummary = "${pos.symbol} $sideText ${fmtPlain(pos.volume)} lots, " +
        "ticket ${pos.ticket}, profit ${fmtSignedPlain(pos.profit)} $currency"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CrimsonPalette.Ink2)
            .border(1.dp, borderColor, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(haptic = false) { expanded = !expanded }
                .semantics(mergeDescendants = true) {
                    contentDescription = accessibleSummary
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .height(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(sideBg)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$arrow $sideText",
                    style = MtType.labelChip.copy(fontSize = 8.5.sp),
                    color = sideFg,
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = pos.symbol.ifBlank { "—" },
                        style = MtType.titleMd,
                        color = CrimsonPalette.TextPrimary,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${fmtPlain(pos.volume)} lots",
                        style = MtType.numericXs.copy(fontSize = 9.5.sp),
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 1,
                    )
                }
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = "#${pos.ticket} · open ${fmtPrice(pos.openPrice)}",
                    style = MtType.caption.copy(fontSize = 10.sp),
                    color = CrimsonPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = "SL ${fmtPriceOrDash(pos.sl)}   TP ${fmtPriceOrDash(pos.tp)}",
                    style = MtType.numericXs.copy(fontSize = 9.5.sp),
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "$pnlArrow${fmtSignedPlain(pos.profit)}",
                    style = MtType.numericSm.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = pnlColor,
                    maxLines = 1,
                )
                Text(
                    text = currency,
                    style = MtType.labelChip.copy(fontSize = 8.5.sp),
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PositionActionPill("Break-Even", CrimsonPalette.Emerald, onBreakEven)
                PositionActionPill("50% Close", CrimsonPalette.Amber, onHalfClose)
                PositionActionPill("Edit SL/TP", CrimsonPalette.TextSecondary, onEditSlTp)
                PositionActionPill("Reverse", CrimsonPalette.Ember, onReverse)
                PositionActionPill("Close", CrimsonPalette.Crimson, onClose)
            }
        }
    }
}

@Composable
private fun PositionActionPill(
    label: String,
    accent: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(shape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), shape)
            .pressScale(haptic = true, onClick = onClick)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MtType.labelChip.copy(fontWeight = FontWeight.Bold),
            color = accent,
            maxLines = 1,
        )
    }
}

@Composable
private fun CompactField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(Locale.US),
            style = MtType.labelEyebrow.copy(fontSize = 8.sp, lineHeight = 10.sp),
            color = CrimsonPalette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(shape)
                .background(CrimsonPalette.Ink3)
                .border(1.dp, CrimsonPalette.Hairline, shape)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                textStyle = MtType.numericSm.copy(
                    color = CrimsonPalette.TextPrimary,
                    fontSize = 12.sp,
                ),
                cursorBrush = SolidColor(CrimsonPalette.Crimson),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun RiskGuardrailsCard(
    guards: RiskGuards,
    onSaveGuards: (RiskGuards) -> Unit,
    onQuickClose: (String, String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var dailyLossText by remember(guards.dailyLossPct) {
        mutableStateOf(if (guards.dailyLossPct > 0.0) guards.dailyLossPct.toString() else "0")
    }
    var maxSpreadText by remember(guards.maxSpreadPts) {
        mutableStateOf(guards.maxSpreadPts.toString())
    }
    var trailingPtsText by remember(guards.trailingPts) {
        mutableStateOf(guards.trailingPts.toString())
    }

    GlassCard(
        cornerRadius = 12.dp,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(haptic = true) { expanded = !expanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShieldIcon(color = CrimsonPalette.TextSecondary, size = 16.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Risk guardrails",
                        style = MtType.titleMd,
                        color = CrimsonPalette.TextPrimary,
                    )
                    Text(
                        text = "Daily loss ${guards.dailyLossPct}% · Spread ${guards.maxSpreadPts} · Trail ${guards.trailingPts}",
                        style = MtType.caption,
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (expanded) "Hide" else "Edit",
                style = MtType.labelChip,
                color = CrimsonPalette.Crimson,
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CompactField(
                        label = "Daily loss %",
                        value = dailyLossText,
                        onValueChange = { dailyLossText = it },
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f),
                    )
                    CompactField(
                        label = "Max spread",
                        value = maxSpreadText,
                        onValueChange = { maxSpreadText = it },
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    CompactField(
                        label = "Trail pts",
                        value = trailingPtsText,
                        onValueChange = { trailingPtsText = it },
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                PrimaryButton(
                    text = "Save guardrails",
                    onClick = {
                        onSaveGuards(
                            RiskGuards(
                                dailyLossPct = (dailyLossText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0),
                                maxSpreadPts = (maxSpreadText.toIntOrNull() ?: 0).coerceAtLeast(0),
                                trailingPts = (trailingPtsText.toIntOrNull() ?: 0).coerceAtLeast(0),
                                trailingStepPts = guards.trailingStepPts,
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    height = 36.dp,
                    haptic = true,
                )

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "BATCH CLOSE",
                    style = MtType.labelEyebrow,
                    color = CrimsonPalette.TextMuted,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PositionActionPill("Close Winners", CrimsonPalette.Emerald) {
                        onQuickClose("close_winners", "Close Winners")
                    }
                    PositionActionPill("Close Losers", CrimsonPalette.LossRed) {
                        onQuickClose("close_losers", "Close Losers")
                    }
                    PositionActionPill("Close Buys", CrimsonPalette.Ember) {
                        onQuickClose("close_buys", "Close Buys")
                    }
                    PositionActionPill("Close Sells", CrimsonPalette.Ember) {
                        onQuickClose("close_sells", "Close Sells")
                    }
                }
            }
        }
    }
}

@Composable
private fun EditSlTpDialog(
    pos: Position,
    onSave: (Double, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var slText by remember { mutableStateOf(if (pos.sl > 0.0) pos.sl.toString() else "0") }
    var tpText by remember { mutableStateOf(if (pos.tp > 0.0) pos.tp.toString() else "0") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 340.dp),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF15151A),
            border = BorderStroke(1.dp, CrimsonPalette.Hairline),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Modify #${pos.ticket} (${pos.symbol})",
                    style = MtType.titleLg.copy(fontSize = 15.sp),
                    color = CrimsonPalette.TextPrimary,
                )
                Spacer(modifier = Modifier.height(12.dp))
                CompactField(
                    label = "Stop loss (0 = remove)",
                    value = slText,
                    onValueChange = { slText = it },
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(10.dp))
                CompactField(
                    label = "Take profit (0 = remove)",
                    value = tpText,
                    onValueChange = { tpText = it },
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlineButton(
                        text = "Cancel",
                        onClick = onDismiss,
                        height = 38.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    PrimaryButton(
                        text = "Apply",
                        onClick = {
                            val sl = slText.toDoubleOrNull() ?: 0.0
                            val tp = tpText.toDoubleOrNull() ?: 0.0
                            onSave(sl, tp)
                        },
                        height = 38.dp,
                        haptic = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun LastSignalCard(signal: LastSignal?) {
    val mt = MaterialTheme.mtColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = CrimsonPalette.Ink2,
        border = BorderStroke(1.dp, CrimsonPalette.Hairline),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (signal == null) {
                Text(
                    text = "NO SIGNAL YET",
                    style = MtType.labelEyebrow,
                    color = CrimsonPalette.TextMuted,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "The EA has not evaluated a setup since it started.",
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                )
            } else {
                val actionLower = signal.action.lowercase(Locale.US)
                val chipBg = when (actionLower) {
                    "buy" -> mt.profitContainer
                    "sell" -> mt.lossContainer
                    else -> CrimsonPalette.Ink3
                }
                val chipFg = when (actionLower) {
                    "buy" -> mt.profit
                    "sell" -> mt.loss
                    else -> CrimsonPalette.TextSecondary
                }
                val chipLabel = when (actionLower) {
                    "buy" -> "▲ BUY"
                    "sell" -> "▼ SELL"
                    else -> signal.action.uppercase(Locale.US).ifBlank { "HOLD" }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(chipBg)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = chipLabel,
                            style = MtType.labelChip,
                            color = chipFg,
                            maxLines = 1,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = signal.reason.ifBlank { "Signal evaluated" },
                        style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                        color = CrimsonPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (signal.price != 0.0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = fmtPrice(signal.price),
                            style = MtType.numericSm.copy(fontWeight = FontWeight.Medium),
                            color = CrimsonPalette.TextPrimary,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                val metaText = buildString {
                    if (signal.price != 0.0) append("at ").append(fmtPrice(signal.price))
                    if (signal.ts > 0L) {
                        if (isNotEmpty()) append(" · ")
                        append(fmtTime(signal.ts))
                    }
                }.ifBlank { "Timestamp unavailable" }
                Text(
                    text = metaText,
                    style = MtType.caption,
                    color = CrimsonPalette.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun ControlsBlock(
    online: Boolean,
    isHalted: Boolean,
    positionsCount: Int,
    flags: ControlFlags,
    onPauseToggle: (Boolean) -> Unit,
    onCloseAllClick: () -> Unit,
    onKillSwitchClick: () -> Unit,
    onReleaseKillSwitchClick: () -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val pauseEnabled = online && !isHalted

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = CrimsonPalette.Ink2,
            border = BorderStroke(1.dp, CrimsonPalette.Hairline),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pause entries",
                        style = MtType.titleMd,
                        color = if (pauseEnabled) CrimsonPalette.TextPrimary else CrimsonPalette.TextMuted,
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = if (isHalted) {
                            "Unavailable while the kill switch is engaged."
                        } else {
                            "Blocks new trades. Open positions stay managed with SL/TP."
                        },
                        style = MtType.bodySm,
                        color = if (pauseEnabled) CrimsonPalette.TextSecondary else CrimsonPalette.TextMuted,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(
                        checked = flags.pauseEntries,
                        onCheckedChange = onPauseToggle,
                        enabled = pauseEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = CrimsonPalette.Amber,
                            checkedBorderColor = CrimsonPalette.Amber,
                            uncheckedThumbColor = CrimsonPalette.TextSecondary,
                            uncheckedTrackColor = CrimsonPalette.Ink3,
                            uncheckedBorderColor = CrimsonPalette.GlassBorderStrong,
                            disabledCheckedThumbColor = CrimsonPalette.TextMuted,
                            disabledCheckedTrackColor = CrimsonPalette.Ink3,
                            disabledUncheckedThumbColor = CrimsonPalette.TextMuted,
                            disabledUncheckedTrackColor = CrimsonPalette.Ink3,
                            disabledUncheckedBorderColor = CrimsonPalette.Hairline,
                        ),
                    )
                    if (flags.pauseEntries && pauseEnabled) {
                        Text(
                            text = "ON",
                            style = MtType.labelChip.copy(fontSize = 8.sp),
                            color = CrimsonPalette.Amber,
                        )
                    }
                }
            }
        }

        val closeAllEnabled = online && !isHalted && positionsCount > 0
        OutlineButton(
            text = "Close all positions",
            onClick = onCloseAllClick,
            enabled = closeAllEnabled,
            modifier = Modifier.fillMaxWidth(),
            height = 40.dp,
            container = CrimsonPalette.Ink2,
            haptic = true,
            leadingIcon = { color -> CloseXIcon(color = color, size = 15.dp) },
        )

        if (isHalted) {
            OutlineButton(
                text = "Release kill switch",
                onClick = onReleaseKillSwitchClick,
                modifier = Modifier.fillMaxWidth(),
                height = 42.dp,
                accent = CrimsonPalette.Crimson,
                container = CrimsonPalette.CrimsonSoft,
                haptic = true,
                leadingIcon = { color -> PowerIcon(color = color, size = 15.dp) },
            )
            Text(
                text = "Trading resumes unless Pause entries is on.",
                style = MtType.caption,
                color = CrimsonPalette.TextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            PrimaryButton(
                text = "Kill switch",
                onClick = onKillSwitchClick,
                enabled = online,
                modifier = Modifier.fillMaxWidth(),
                height = 44.dp,
                haptic = true,
                leadingIcon = { color -> PowerIcon(color = color, size = 15.dp) },
            )
            Text(
                text = "Emergency stop: closes every EA position and blocks new entries.",
                style = MtType.caption,
                color = CrimsonPalette.TextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun EventLogCard(events: List<EventItem>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = CrimsonPalette.Obsidian,
        border = BorderStroke(1.dp, CrimsonPalette.Hairline),
    ) {
        if (events.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No events yet",
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextMuted,
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                val visible = events.take(6)
                visible.forEachIndexed { idx, ev ->
                    val isWarn = ev.level == "warn"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = if (ev.ts > 0L) fmtTime(ev.ts) else "--:--:--",
                            style = MtType.numericXs.copy(fontSize = 9.5.sp, lineHeight = 14.sp),
                            color = CrimsonPalette.TextMuted,
                            maxLines = 1,
                            modifier = Modifier.width(58.dp),
                        )
                        Box(
                            modifier = Modifier
                                .width(12.dp)
                                .padding(top = 4.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (isWarn) {
                                AlertTriangleIcon(color = CrimsonPalette.Amber, size = 11.dp)
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(CrimsonPalette.TextMuted),
                                )
                            }
                        }
                        Text(
                            text = ev.msg,
                            style = MtType.numericXs.copy(
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                fontWeight = if (isWarn) FontWeight.Medium else FontWeight.Normal,
                            ),
                            color = if (isWarn) CrimsonPalette.Amber else CrimsonPalette.TextPrimary.copy(alpha = 0.88f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (idx < visible.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            thickness = 1.dp,
                            color = CrimsonPalette.Hairline,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KillSwitchConfirmDialog(
    positions: List<Position>,
    currency: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val count = positions.size
    val body = if (count == 0) {
        "Blocks all new entries until you release it. The EA stays halted — even across app and EA restarts."
    } else {
        val plural = if (count == 1) "1 open EA position" else "$count open EA positions"
        "Closes all $plural and blocks new entries until you release it. The EA stays halted — even across app and EA restarts."
    }
    val consequences = buildList {
        positions.take(3).forEach { p ->
            add("Closes ${p.symbol} ${fmtPlain(p.volume)} · ${fmtSignedPlain(p.profit)} $currency")
        }
        if (positions.size > 3) {
            add("And ${positions.size - 3} more open positions")
        }
        add("Blocks every new entry")
        add("Stays halted across restarts")
    }
    DaylightConfirmDialog(
        isPowerIcon = true,
        title = "Engage kill switch?",
        body = body,
        consequences = consequences,
        confirmLabel = "Engage kill switch",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
private fun CloseAllConfirmDialog(
    positions: List<Position>,
    currency: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val count = positions.size
    val plural = if (count == 1) "1 open position" else "$count open positions"
    val body = "Sends one close-all command to the EA for its $plural. Pause and kill-switch states stay unchanged."
    val consequences = buildList {
        positions.take(3).forEach { p ->
            add("Closes ${p.symbol} ${fmtPlain(p.volume)} · ${fmtSignedPlain(p.profit)} $currency")
        }
        if (positions.size > 3) {
            add("And ${positions.size - 3} more open positions")
        }
        add("Existing SL/TP stop being watched")
    }
    DaylightConfirmDialog(
        isPowerIcon = false,
        title = if (count <= 1) "Close all positions?" else "Close all $count open positions?",
        body = body,
        consequences = consequences,
        confirmLabel = "Close all",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
private fun ReleaseKillSwitchConfirmDialog(
    pauseEntriesOn: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val body = if (pauseEntriesOn) {
        "Kill switch will be released, though Pause entries is still ON so new trades stay blocked."
    } else {
        "Trading resumes unless Pause entries is on. The EA starts looking for entries again."
    }
    DaylightConfirmDialog(
        isPowerIcon = true,
        title = "Release kill switch?",
        body = body,
        consequences = listOf(
            "Clears halt flag on the bridge",
            "EA resumes normal operation on next poll",
        ),
        confirmLabel = "Release",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
private fun DaylightConfirmDialog(
    isPowerIcon: Boolean,
    title: String,
    body: String,
    consequences: List<String>,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 340.dp)
                    .warmShadow(level = 3, cornerRadius = 14.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF15151A),
                border = BorderStroke(1.dp, CrimsonPalette.Hairline),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(CrimsonPalette.CrimsonSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isPowerIcon) {
                                PowerIcon(color = CrimsonPalette.Crimson, size = 16.dp)
                            } else {
                                CloseXIcon(color = CrimsonPalette.Crimson, size = 15.dp)
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = title,
                            style = MtType.titleLg.copy(fontSize = 15.sp),
                            color = CrimsonPalette.TextPrimary,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = body,
                        style = MtType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp),
                        color = CrimsonPalette.TextSecondary,
                    )
                    if (consequences.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = CrimsonPalette.Ink3,
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                consequences.forEach { item ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(4.dp)
                                                .clip(CircleShape)
                                                .background(CrimsonPalette.Crimson),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = item,
                                            style = MtType.bodySm.copy(fontWeight = FontWeight.Medium),
                                            color = CrimsonPalette.TextPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    PrimaryButton(
                        text = confirmLabel,
                        onClick = onConfirm,
                        modifier = Modifier.fillMaxWidth(),
                        height = 38.dp,
                        haptic = true,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .pressScale(haptic = false, onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Cancel",
                            style = MtType.buttonMd,
                            color = CrimsonPalette.TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

// ---- Formatting helpers ----

internal fun fmtNumber(value: Double): String =
    String.format(Locale.US, "%,.2f", value)

internal fun fmtCompactNum(value: Double): String =
    String.format(Locale.US, "%,.2f", value)

internal fun fmtInt(value: Long): String =
    String.format(Locale.US, "%,d", value)

internal fun fmtSignedPlain(value: Double): String {
    val n = String.format(Locale.US, "%,.2f", abs(value))
    return when {
        value > 0.0 -> "+$n"
        value < 0.0 -> "-$n"
        else -> n
    }
}

internal fun fmtPlain(value: Double): String {
    return try {
        BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    } catch (_: Exception) {
        value.toString()
    }
}

internal fun fmtPrice(value: Double): String {
    if (value == 0.0) return "0"
    return try {
        val s = String.format(Locale.US, "%.5f", value)
        BigDecimal(s).stripTrailingZeros().toPlainString()
    } catch (_: Exception) {
        value.toString()
    }
}

internal fun fmtPriceOrDash(value: Double): String = if (value == 0.0) "—" else fmtPrice(value)

internal fun fmtTime(ts: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ts))

internal fun fmtElapsed(ms: Long): String {
    val totalSecs = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSecs / 60L
    val secs = totalSecs % 60L
    return when {
        mins >= 60L -> "${mins / 60L}h ${mins % 60L}m"
        mins > 0L -> "${mins}m ${secs}s"
        else -> "${secs}s"
    }
}

internal fun fmtRelative(ms: Long): String {
    val totalSecs = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSecs / 60L
    return when {
        totalSecs < 60L -> "${totalSecs}s ago"
        mins < 60L -> "$mins min ago"
        else -> "${mins / 60L}h ago"
    }
}
