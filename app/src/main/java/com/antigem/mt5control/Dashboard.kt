package com.antigem.mt5control

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
) {
    val mt = MaterialTheme.mtColors
    val isHalted = ui.online && ((ui.snapshot?.ea?.halted == true) || flags.killSwitch)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xB308080D))
            .statusBarsPadding()
            .height(62.dp)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MtLogoIcon(size = 34.dp)
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "CrimsonDesk",
                style = MtType.headlineMd,
                color = mt.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MtType.caption,
                    color = mt.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (runtimeRunning && onStopTerminal != null) {
            OutlinedButton(
                onClick = onStopTerminal,
                modifier = Modifier.height(30.dp),
                shape = CircleShape,
                border = BorderStroke(1.dp, mt.loss.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = mt.lossContainer,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            ) {
                Text(
                    text = "Stop MT5",
                    style = MtType.labelBadge,
                    color = mt.onLossContainer,
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
        }
        if (onLaunchTerminal != null && !runtimeRunning) {
            Button(
                onClick = onLaunchTerminal,
                modifier = Modifier.height(30.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CrimsonPalette.Crimson,
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            ) {
                Text(
                    text = "Terminal",
                    style = MtType.labelBadge,
                    color = Color.White,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
        }
        if (onOpenNotifications != null) {
            TopBarIconButton(
                onClick = onOpenNotifications,
                badgeCount = unreadCount,
                contentDescription = "Notifications",
            ) { tint -> BellIcon(color = tint, size = 18.dp) }
            Spacer(modifier = Modifier.width(6.dp))
        }
        if (onOpenAgent != null) {
            TopBarIconButton(
                onClick = onOpenAgent,
                badgeCount = 0,
                contentDescription = "Agent access",
            ) { tint -> AgentIcon(color = tint, size = 18.dp) }
            Spacer(modifier = Modifier.width(6.dp))
        }
        ConnectionBadge(online = ui.online, halted = isHalted)
    }
}

@Composable
private fun TopBarIconButton(
    onClick: () -> Unit,
    badgeCount: Int,
    contentDescription: String,
    icon: @Composable (tint: Color) -> Unit,
) {
    val mt = MaterialTheme.mtColors
    Box {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = Color(0xFF171720),
            border = BorderStroke(1.dp, Color(0x33FFFFFF)),
            modifier = Modifier
                .size(34.dp)
                .semantics { this.contentDescription = contentDescription },
        ) {
            Box(contentAlignment = Alignment.Center) {
                icon(if (badgeCount > 0) CrimsonPalette.Ember else mt.ink2)
            }
        }
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(CrimsonPalette.Crimson),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                    style = MtType.labelBadge.copy(fontSize = 8.sp),
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun ConnectionBadge(
    online: Boolean,
    halted: Boolean,
) {
    val mt = MaterialTheme.mtColors
    val bg: Color
    val fg: Color
    val label: String
    when {
        halted -> {
            bg = MaterialTheme.colorScheme.primary
            fg = MaterialTheme.colorScheme.onPrimary
            label = "HALTED"
        }
        online -> {
            bg = mt.onlineContainer
            fg = mt.onOnlineContainer
            label = "ONLINE"
        }
        else -> {
            bg = mt.offlineContainer
            fg = mt.ink2
            label = "OFFLINE"
        }
    }

    Surface(
        shape = CircleShape,
        color = bg,
        modifier = Modifier
            .height(30.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when {
                halted -> {
                    LockIcon(color = fg, size = 12.dp)
                }
                online -> {
                    PulseDot(color = mt.online)
                }
                else -> {
                    Canvas(modifier = Modifier.size(8.dp)) {
                        drawCircle(color = mt.ink3)
                        drawLine(
                            color = bg,
                            start = Offset(0f, size.height),
                            end = Offset(size.width, 0f),
                            strokeWidth = 1.8.dp.toPx(),
                        )
                    }
                }
            }
            Text(
                text = label,
                style = MtType.labelBadge,
                color = fg,
            )
        }
    }
}

@Composable
private fun PulseDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "onlinePulse")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseProgress",
    )
    Box(modifier = Modifier.size(14.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxR = size.minDimension / 2f
            drawCircle(
                color = color.copy(alpha = (1f - progress) * 0.35f),
                radius = maxR * (0.4f + progress * 0.6f),
            )
            drawCircle(
                color = color,
                radius = 3.5.dp.toPx(),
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
    val mt = MaterialTheme.mtColors
    val snap = ui.snapshot
    val isHalted = ui.online && ((snap?.ea?.halted == true) || flags.killSwitch)

    val bg: Color
    val fg: Color
    val sepColor: Color
    val items: List<String>
    val chipText: String

    when {
        activeTab == NavTab.SETUP -> {
            bg = Color(0xAA16121A)
            fg = CrimsonPalette.Ember
            sepColor = CrimsonPalette.Crimson
            items = listOf(
                "SETUP GUIDE",
                if (ui.online) "EA ONLINE" else "AWAITING EA",
            )
            chipText = if (ui.online) "READY" else "STEP"
        }
        activeTab == NavTab.MARKET -> {
            bg = Color(0xAA16121A)
            fg = CrimsonPalette.Emerald
            sepColor = CrimsonPalette.Ember
            val sym = snap?.ea?.symbol?.ifBlank { null } ?: "MARKET"
            val qCount = snap?.quotes?.size ?: 0
            items = listOf(sym, "$qCount QUOTES", "CHARTS & HISTORY")
            chipText = if (ui.online) "LIVE" else "IDLE"
        }
        activeTab == NavTab.CHARTS -> {
            bg = Color(0xAA16121A)
            fg = CrimsonPalette.Emerald
            sepColor = CrimsonPalette.Ember
            val cs = ControlStore.chart.value
            val sym = cs.symbol.ifBlank { snap?.ea?.symbol?.ifBlank { null } ?: "CHARTS" }
            val tf = cs.timeframe.ifBlank { "M15" }
            items = listOf(sym, tf, "${cs.bars.size} BARS")
            chipText = if (ui.online) "LIVE" else "IDLE"
        }
        activeTab == NavTab.BOTS -> {
            bg = Color(0xAA16121A)
            fg = CrimsonPalette.Ember
            sepColor = CrimsonPalette.Crimson
            val templates = BotCatalog.templates.size
            items = listOf("BOT FOUNDRY", "$templates TEMPLATES", "CONFIGURE & RUN")
            chipText = "AUTO"
        }
        activeTab == NavTab.JOBS -> {
            bg = Color(0xAA16121A)
            fg = Color(0xFFFDBA74)
            sepColor = CrimsonPalette.Ember
            val folderSeg = if (sharedFolderName.isNullOrBlank()) "NO FOLDER" else "D:/MT5CTL/JOBS"
            items = listOf("JOBS DESK", folderSeg, "COMPILE & TEST")
            chipText = "LIVE"
        }
        isHalted -> {
            bg = mt.haltSurface
            fg = mt.onHaltSurface
            sepColor = mt.haltAccent
            val openCount = snap?.positions?.size ?: 0
            items = listOf("HALTED BY KILL SWITCH", "$openCount OPEN", "NO NEW ENTRIES")
            chipText = if (ui.lastStateAt > 0L) fmtTime(ui.lastStateAt) else "--:--:--"
        }
        ui.online && snap != null -> {
            bg = Color(0xAA16121A)
            fg = CrimsonPalette.TextPrimary
            sepColor = CrimsonPalette.Ember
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
            bg = Color(0x99121218)
            fg = mt.ink2
            sepColor = mt.outlineStrong
            val lastStr = if (ui.lastStateAt > 0L) "LAST STATE ${fmtTime(ui.lastStateAt)}" else "NO STATE YET"
            items = listOf("NO SIGNAL", lastStr, "RETRYING")
            val elapsedMs = if (ui.lastStateAt > 0L && ui.now >= ui.lastStateAt) ui.now - ui.lastStateAt else 0L
            chipText = if (elapsedMs > 0L) fmtElapsed(elapsedMs) else "IDLE"
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(bg)
            .padding(horizontal = 20.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items.forEachIndexed { idx, seg ->
                if (idx > 0) {
                    Text(
                        text = "///",
                        style = MtType.numericXs.copy(fontWeight = FontWeight.Bold),
                        color = sepColor,
                        maxLines = 1,
                    )
                }
                Text(
                    text = seg,
                    style = MtType.numericXs.copy(fontWeight = FontWeight.Medium),
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .height(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, sepColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                .padding(horizontal = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = chipText,
                style = MtType.numericXs.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun DaylightBottomNav(
    activeTab: NavTab,
    onSelect: (NavTab) -> Unit,
) {
    val mt = MaterialTheme.mtColors
    val tabs = listOf(NavTab.DESK, NavTab.MARKET, NavTab.CHARTS, NavTab.BOTS, NavTab.JOBS, NavTab.SETUP)
    val pillBrush = Brush.horizontalGradient(
        colors = listOf(CrimsonPalette.Crimson, CrimsonPalette.Ember),
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .warmShadow(level = 2, cornerRadius = 32.dp),
            shape = RoundedCornerShape(32.dp),
            color = Color(0xE614141C),
            border = BorderStroke(1.dp, Color(0x33FFFFFF)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    val selected = tab == activeTab
                    val fg = if (selected) Color.White else mt.ink2
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(23.dp))
                            .then(
                                if (selected) {
                                    Modifier.background(brush = pillBrush)
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { onSelect(tab) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            when (tab) {
                                NavTab.DESK -> DeskGridIcon(color = fg, size = 15.dp)
                                NavTab.MARKET -> MarketChartIcon(color = fg, size = 15.dp)
                                NavTab.CHARTS -> ChartsCandlesIcon(color = fg, size = 15.dp)
                                NavTab.BOTS -> BotIcon(color = fg, size = 15.dp)
                                NavTab.JOBS -> JobsDocIcon(color = fg, size = 15.dp)
                                NavTab.SETUP -> SetupChecklistIcon(color = fg, size = 15.dp)
                            }
                            Text(
                                text = tab.label,
                                style = MtType.bodySm.copy(
                                    fontSize = 9.5.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = fg,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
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
    val snap = ui.snapshot
    val positions = snap?.positions ?: emptyList()
    val eventsDesc = remember(ui.events) { ui.events.asReversed().take(50) }
    val isHalted = ui.online && ((snap?.ea?.halted == true) || flags.killSwitch)
    val guards by ControlStore.guards.collectAsState()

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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (runtimeRunning && onContinueTerminal != null) {
            item {
                GlassCard(
                    cornerRadius = 18.dp,
                    accentGlow = true,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "PC RUNNING IN BACKGROUND",
                                style = MtType.labelEyebrow,
                                color = CrimsonPalette.Ember,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Wine / MT5 is still alive. Jump straight back in.",
                                style = MtType.bodySm,
                                color = mt.ink2,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = onContinueTerminal,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonPalette.Ember,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.height(38.dp),
                        ) {
                            Text(
                                text = "Continue PC",
                                style = MtType.labelChip,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
        if (!ui.online) {
            item {
                OfflineWarnBanner(lastStateAt = ui.lastStateAt, now = ui.now)
            }
            item {
                LastKnownAccountCard(account = snap?.account, lastStateAt = ui.lastStateAt, now = ui.now)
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
                CompactAccountSummaryCard(account = snap?.account)
            }
        } else {
            item {
                AccountHeroCard(account = snap?.account)
            }
        }

        item {
            EaStatusCard(
                ui = ui,
                flags = flags,
                isHalted = isHalted,
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionEyebrowRow(
                    eyebrow = "OPEN POSITIONS",
                    meta = if (positions.isEmpty()) "none" else "${positions.size} open",
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Button(
                    onClick = { showOrderTicket = true },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonPalette.Ember,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.height(34.dp),
                ) {
                    PlusIcon(color = Color.White, size = 14.dp)
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("New Order", style = MtType.labelChip, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (positions.isEmpty()) {
            item {
                EmptyPositionsCard(online = ui.online)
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
            SectionEyebrowRow(
                eyebrow = "LAST SIGNAL",
                meta = if (sig != null && sig.ts > 0L && ui.now >= sig.ts) fmtRelative(ui.now - sig.ts) else "",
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
            SectionEyebrowRow(
                eyebrow = "CONTROLS",
                meta = meta,
                metaColor = if (isHalted) MaterialTheme.colorScheme.primary else mt.ink3,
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
            SectionEyebrowRow(
                eyebrow = "EVENT LOG",
                meta = if (eventsDesc.isEmpty()) "0 events" else "Newest first",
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
                    style = MtType.numericXs.copy(fontSize = 10.5.sp),
                    color = mt.ink3,
                )
                Text(
                    text = "Foreground service running",
                    style = MtType.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = mt.profit,
                )
            }
        }
    }
}

@Composable
private fun SectionEyebrowRow(
    eyebrow: String,
    meta: String = "",
    metaColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val mt = MaterialTheme.mtColors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = eyebrow.uppercase(Locale.US),
            style = MtType.labelEyebrow,
            color = mt.ink3,
        )
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = MtType.caption,
                color = metaColor ?: mt.ink3,
            )
        }
    }
}

@Composable
private fun AccountHeroCard(account: Account?) {
    val mt = MaterialTheme.mtColors
    val currency = account?.currency?.takeIf { it.isNotBlank() } ?: "USD"
    val loginStr = if (account != null && account.login != 0L) account.login.toString() else "—"
    val balance = account?.balance ?: 0.0
    val equity = account?.equity ?: 0.0
    val floating = equity - balance
    val margin = account?.margin ?: 0.0
    val freeMargin = account?.freeMargin ?: 0.0
    val leverage = account?.leverage ?: 0L

    val heroGradient = Brush.linearGradient(
        colors = listOf(
            Color(0xFFE11D48),
            Color(0xFF9F1239),
            Color(0xFF260912),
        ),
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .warmShadow(level = 2, cornerRadius = 22.dp),
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color(0x55FB7185)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroGradient),
        ) {
            SunPostmark(
                ringColor = Color.White.copy(alpha = 0.14f),
                modifier = Modifier.matchParentSize(),
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "DEMO ACCOUNT · $loginStr",
                        style = MtType.labelEyebrow,
                        color = Color.White,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Balance",
                        style = MtType.caption.copy(fontSize = 11.5.sp),
                        color = mt.onPrimaryMuted,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (account != null) fmtNumber(balance) else "—",
                            style = MtType.displayXl,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = currency,
                            style = MtType.bodyMd.copy(fontWeight = FontWeight.Bold),
                            color = mt.onPrimaryMuted,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = mt.primaryPill,
                            modifier = Modifier.height(26.dp),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "EQUITY ${if (account != null) fmtNumber(equity) else "—"}",
                                    style = MtType.numericXs.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
                                    color = Color.White,
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.height(26.dp),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                val arrow = if (floating >= 0.0) "▲" else "▼"
                                val sign = if (floating > 0.0) "+" else ""
                                Text(
                                    text = "$arrow FLOATING $sign${if (account != null) fmtNumber(floating) else "—"}",
                                    style = MtType.numericXs.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSecondary,
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .background(mt.primaryFooter)
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Margin ${fmtNumber(margin)}  ·  Free ${fmtNumber(freeMargin)}",
                        style = MtType.caption.copy(fontSize = 10.5.sp),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (leverage > 0L) {
                        Text(
                            text = "Leverage 1:$leverage",
                            style = MtType.caption.copy(fontSize = 10.5.sp),
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineWarnBanner(lastStateAt: Long, now: Long) {
    val mt = MaterialTheme.mtColors
    val elapsedText = if (lastStateAt > 0L && now >= lastStateAt) {
        "No state for ${fmtElapsed(now - lastStateAt)}. "
    } else {
        "Waiting for first EA push. "
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xCC181210),
        border = BorderStroke(1.dp, mt.warningContainerBorder),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(mt.warningContainer),
                contentAlignment = Alignment.Center,
            ) {
                AlertTriangleIcon(color = mt.warning, size = 20.dp)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "EA offline",
                    style = MtType.titleMd,
                    color = mt.ink,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${elapsedText}The EA pushes every second — check Winlator, MT5 and Algo Trading.",
                    style = MtType.bodySm,
                    color = mt.ink2,
                )
            }
        }
    }
}

@Composable
private fun LastKnownAccountCard(
    account: Account?,
    lastStateAt: Long,
    now: Long,
) {
    val mt = MaterialTheme.mtColors
    val currency = account?.currency?.takeIf { it.isNotBlank() } ?: "USD"
    val loginStr = if (account != null && account.login != 0L) account.login.toString() else "—"
    val staleLabel = if (lastStateAt > 0L && now >= lastStateAt) {
        "STALE ${fmtElapsed(now - lastStateAt)}"
    } else {
        "NO DATA"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = CrimsonPalette.GlassSurface,
        border = BorderStroke(1.dp, mt.glassBorder),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "LAST KNOWN ACCOUNT · $loginStr",
                    style = MtType.labelEyebrow,
                    color = mt.ink2,
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = mt.ink2,
                    modifier = Modifier.height(20.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = staleLabel,
                            style = MtType.labelChip,
                            color = mt.staleBadge,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = if (account != null) fmtNumber(account.balance) else "—",
                    style = MtType.displayLg,
                    color = mt.ink2,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = currency,
                    style = MtType.bodyMd.copy(fontWeight = FontWeight.Bold),
                    color = mt.ink3,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            val eqText = if (account != null) fmtNumber(account.equity) else "—"
            val flt = if (account != null) account.equity - account.balance else 0.0
            val fltText = if (account != null) fmtSignedPlain(flt) else "—"
            Text(
                text = "EQUITY $eqText  ·  Floating $fltText before drop",
                style = MtType.caption,
                color = mt.ink2,
            )
        }
    }
}

@Composable
private fun HaltedBannerCard(
    openCount: Int,
    account: Account?,
    sinceTs: Long,
) {
    val mt = MaterialTheme.mtColors
    val currency = account?.currency?.takeIf { it.isNotBlank() } ?: "USD"
    val floating = if (account != null) account.equity - account.balance else 0.0

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .warmShadow(level = 2, cornerRadius = 20.dp),
        shape = RoundedCornerShape(20.dp),
        color = mt.haltSurface,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            SunPostmark(
                ringColor = mt.haltDecorRing,
                modifier = Modifier.matchParentSize(),
            )
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(mt.haltTile),
                        contentAlignment = Alignment.Center,
                    ) {
                        PowerIcon(color = mt.haltAccent, size = 20.dp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "KILL SWITCH ON",
                            style = MtType.labelEyebrow,
                            color = mt.haltAccent,
                        )
                        Text(
                            text = "Trading halted",
                            style = MtType.headlineMd,
                            color = mt.onHaltSurface,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                val sinceStr = if (sinceTs > 0L) " · since ${fmtTime(sinceTs)}" else ""
                Text(
                    text = "$openCount open ${if (openCount == 1) "position" else "positions"}$sinceStr",
                    style = MtType.caption,
                    color = mt.haltMuted,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "The EA closed every position it owned and is blocking new entries. It stays halted across app and EA restarts until you release it.",
                    style = MtType.bodySm,
                    color = mt.onHaltSurface,
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = mt.haltOutline)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Floating P/L",
                        style = MtType.caption,
                        color = mt.haltMuted,
                    )
                    Text(
                        text = "${fmtSignedPlain(floating)} $currency",
                        style = MtType.numericXs.copy(fontWeight = FontWeight.Bold),
                        color = mt.onHaltSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactAccountSummaryCard(account: Account?) {
    val mt = MaterialTheme.mtColors
    val currency = account?.currency?.takeIf { it.isNotBlank() } ?: "USD"
    val balance = account?.balance ?: 0.0
    val equity = account?.equity ?: 0.0
    val floating = equity - balance
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = CrimsonPalette.GlassSurface,
        border = BorderStroke(1.dp, mt.glassBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CompactStat("BALANCE", if (account != null) fmtNumber(balance) else "—")
            CompactStat("EQUITY", if (account != null) fmtNumber(equity) else "—")
            CompactStat("FLOATING", if (account != null) fmtSignedPlain(floating) else "—")
            CompactStat("CCY", currency)
        }
    }
}

@Composable
private fun CompactStat(label: String, value: String) {
    val mt = MaterialTheme.mtColors
    Column {
        Text(text = label, style = MtType.labelEyebrow.copy(fontSize = 9.5.sp), color = mt.ink3)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, style = MtType.numericSm.copy(fontWeight = FontWeight.Medium), color = mt.ink)
    }
}

@Composable
private fun EaStatusCard(
    ui: UiState,
    flags: ControlFlags,
    isHalted: Boolean,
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
            dotColor = mt.ink3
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
            dotColor = MaterialTheme.colorScheme.primary
            statusText = "Halted — no entries"
            statusTextColor = MaterialTheme.colorScheme.primary
            val openCount = snap?.positions?.size ?: 0
            rightMeta = if (openCount == 0) "flat · awaiting resume" else "$openCount open"
        }
        ea?.paused == true || flags.pauseEntries -> {
            dotColor = mt.paused
            statusText = "Paused — entries blocked"
            statusTextColor = mt.ink
            val openCount = snap?.positions?.size ?: 0
            rightMeta = "managing $openCount ${if (openCount == 1) "position" else "positions"}"
        }
        else -> {
            dotColor = mt.profit
            statusText = "Running — entries open"
            statusTextColor = mt.ink
            rightMeta = if (ea != null && ea.magic != 0L) "magic ${ea.magic}" else ""
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 92.dp),
        shape = RoundedCornerShape(20.dp),
        color = CrimsonPalette.GlassSurface,
        border = BorderStroke(1.dp, if (ui.online && !isHalted) Color(0x4010B981) else mt.glassBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(
                        if (ui.online && !isHalted) MaterialTheme.colorScheme.primaryContainer else mt.offlineContainer,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                BoltIcon(
                    color = if (ui.online && !isHalted) MaterialTheme.colorScheme.primary else mt.ink3,
                    size = 20.dp,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = ea?.name?.ifBlank { "MT5Control" } ?: "MT5Control",
                        style = MtType.titleLg,
                        color = mt.ink,
                    )
                    if (ea != null && ea.version.isNotBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.height(20.dp),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "v${ea.version}",
                                    style = MtType.numericXs.copy(fontSize = 10.sp),
                                    color = mt.ink2,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                val marketLine = buildString {
                    if (!ea?.symbol.isNullOrBlank()) append(ea?.symbol)
                    if (!ea?.timeframe.isNullOrBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(ea?.timeframe?.removePrefix("PERIOD_"))
                    }
                    if (!acc?.server.isNullOrBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(acc?.server)
                    }
                }.ifBlank { "No EA metadata yet" }
                Text(
                    text = marketLine,
                    style = MtType.bodySm.copy(fontWeight = FontWeight.Medium),
                    color = mt.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = statusText,
                            style = MtType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = statusTextColor,
                        )
                    }
                    if (rightMeta.isNotBlank()) {
                        Text(
                            text = rightMeta,
                            style = MtType.numericXs.copy(fontSize = 10.sp),
                            color = mt.ink3,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPositionsCard(online: Boolean) {
    val mt = MaterialTheme.mtColors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 104.dp),
        shape = RoundedCornerShape(20.dp),
        color = CrimsonPalette.GlassSurface,
        border = BorderStroke(1.dp, mt.glassBorder),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                FolderIcon(color = mt.ink3, size = 20.dp)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "No open positions",
                    style = MtType.bodyLg.copy(fontWeight = FontWeight.SemiBold),
                    color = mt.ink,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (online) {
                        "Flat — waiting for the next signal."
                    } else {
                        "Last known state: flat."
                    },
                    style = MtType.caption.copy(fontSize = 11.5.sp),
                    color = mt.ink3,
                )
            }
        }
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
    val tileBg = when {
        isBuy -> mt.profitContainer
        isSell -> mt.lossContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val tileFg = when {
        isBuy -> mt.profit
        isSell -> mt.loss
        else -> mt.ink2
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

    val accessibleSummary = "${pos.symbol} $sideText ${fmtPlain(pos.volume)} lots, " +
        "ticket ${pos.ticket}, profit ${fmtSignedPlain(pos.profit)} $currency"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 98.dp)
            .clickable { expanded = !expanded }
            .semantics(mergeDescendants = true) {
                contentDescription = accessibleSummary
            },
        shape = RoundedCornerShape(20.dp),
        color = CrimsonPalette.GlassSurface,
        border = BorderStroke(1.dp, if (expanded) CrimsonPalette.Ember.copy(alpha = 0.6f) else mt.glassBorder),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tileBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = arrow, fontSize = 10.sp, color = tileFg)
                        Text(
                            text = sideText,
                            style = MtType.labelChip,
                            color = tileFg,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = pos.symbol.ifBlank { "—" },
                            style = MtType.titleLg,
                            color = mt.ink,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.height(20.dp),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "${fmtPlain(pos.volume)} lots",
                                    style = MtType.labelChip.copy(fontSize = 9.5.sp),
                                    color = mt.ink2,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "#${pos.ticket} · open ${fmtPrice(pos.openPrice)}",
                        style = MtType.caption.copy(fontSize = 11.5.sp),
                        color = mt.ink2,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "SL ${fmtPriceOrDash(pos.sl)}   TP ${fmtPriceOrDash(pos.tp)}",
                        style = MtType.numericXs.copy(fontSize = 10.5.sp),
                        color = mt.ink3,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "$pnlArrow${fmtSignedPlain(pos.profit)}",
                        style = MtType.numericMd.copy(fontWeight = FontWeight.Medium),
                        color = pnlColor,
                    )
                    Text(
                        text = currency,
                        style = MtType.labelEyebrow.copy(fontSize = 10.sp),
                        color = mt.ink3,
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PositionActionPill("Break-Even", CrimsonPalette.Emerald, onBreakEven)
                    PositionActionPill("50% Close", CrimsonPalette.Ember, onHalfClose)
                    PositionActionPill("Edit SL/TP", mt.ink2, onEditSlTp)
                    PositionActionPill("Reverse", CrimsonPalette.Ember, onReverse)
                    PositionActionPill("Close", CrimsonPalette.Crimson, onClose)
                }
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
    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MtType.labelChip,
            color = accent,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun RiskGuardrailsCard(
    guards: RiskGuards,
    onSaveGuards: (RiskGuards) -> Unit,
    onQuickClose: (String, String) -> Unit,
) {
    val mt = MaterialTheme.mtColors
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

    GlassCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShieldIcon(color = CrimsonPalette.Ember, size = 18.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "RISK GUARDRAILS & BATCH CLOSE",
                        style = MtType.labelEyebrow,
                        color = CrimsonPalette.Ember,
                    )
                    Text(
                        text = "Daily Loss ${guards.dailyLossPct}% · Spread ${guards.maxSpreadPts} · Trail ${guards.trailingPts}",
                        style = MtType.caption,
                        color = mt.ink2,
                    )
                }
            }
            Text(
                text = if (expanded) "Hide" else "Edit",
                style = MtType.labelChip,
                color = CrimsonPalette.Ember,
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 12.dp)) {
                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CrimsonPalette.Ember,
                    unfocusedBorderColor = CrimsonPalette.GlassBorder,
                    focusedTextColor = mt.ink,
                    unfocusedTextColor = mt.ink,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = dailyLossText,
                        onValueChange = { dailyLossText = it },
                        label = { Text("Daily Loss %") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = maxSpreadText,
                        onValueChange = { maxSpreadText = it },
                        label = { Text("Max Spread") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = trailingPtsText,
                        onValueChange = { trailingPtsText = it },
                        label = { Text("Trail (pts)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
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
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonPalette.Ember),
                ) {
                    Text("Save Guardrails", color = Color.White, style = MtType.buttonMd)
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "BATCH CLOSE",
                    style = MtType.labelEyebrow,
                    color = mt.ink3,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PositionActionPill("Close Winners", CrimsonPalette.Emerald) {
                        onQuickClose("close_winners", "Close Winners")
                    }
                    PositionActionPill("Close Losers", CrimsonPalette.Crimson) {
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
    val mt = MaterialTheme.mtColors
    var slText by remember { mutableStateOf(if (pos.sl > 0.0) pos.sl.toString() else "0") }
    var tpText by remember { mutableStateOf(if (pos.tp > 0.0) pos.tp.toString() else "0") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = CrimsonPalette.GlassElevated,
            border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Modify #${pos.ticket} (${pos.symbol})",
                    style = MtType.titleLg,
                    color = mt.ink,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = slText,
                    onValueChange = { slText = it },
                    label = { Text("Stop Loss (0 = remove)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = tpText,
                    onValueChange = { tpText = it },
                    label = { Text("Take Profit (0 = remove)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = mt.ink2)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val sl = slText.toDoubleOrNull() ?: 0.0
                            val tp = tpText.toDoubleOrNull() ?: 0.0
                            onSave(sl, tp)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonPalette.Ember),
                    ) {
                        Text("Apply", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun LastSignalCard(signal: LastSignal?) {
    val mt = MaterialTheme.mtColors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 92.dp),
        shape = RoundedCornerShape(20.dp),
        color = CrimsonPalette.GlassSurface,
        border = BorderStroke(1.dp, mt.glassBorder),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (signal == null) {
                Text(
                    text = "NO SIGNAL YET",
                    style = MtType.labelEyebrow,
                    color = mt.ink3,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "The EA has not evaluated a setup since it started.",
                    style = MtType.bodyMd,
                    color = mt.ink2,
                )
            } else {
                val actionLower = signal.action.lowercase(Locale.US)
                val chipBg = when (actionLower) {
                    "buy" -> mt.profitContainer
                    "sell" -> mt.lossContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
                val chipFg = when (actionLower) {
                    "buy" -> mt.profit
                    "sell" -> mt.loss
                    else -> mt.ink2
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
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = chipBg,
                        modifier = Modifier.height(28.dp),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = chipLabel,
                                style = MtType.labelChip,
                                color = chipFg,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = signal.reason.ifBlank { "Signal evaluated" },
                        style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                        color = mt.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (signal.price != 0.0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = fmtPrice(signal.price),
                            style = MtType.numericSm.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            color = mt.ink,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                val metaText = buildString {
                    if (signal.price != 0.0) append("at ").append(fmtPrice(signal.price))
                    if (signal.ts > 0L) {
                        if (isNotEmpty()) append(" · ")
                        append(fmtTime(signal.ts))
                    }
                }.ifBlank { "Timestamp unavailable" }
                Text(
                    text = metaText,
                    style = MtType.caption.copy(fontSize = 11.5.sp),
                    color = mt.ink2,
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

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Pause entries card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isHalted) 72.dp else 86.dp),
            shape = RoundedCornerShape(20.dp),
            color = CrimsonPalette.GlassSurface,
            border = BorderStroke(1.dp, mt.glassBorder),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pause entries",
                        style = MtType.titleMd,
                        color = if (pauseEnabled) mt.ink else mt.onDisabled,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isHalted) {
                            "Unavailable while the kill switch is engaged."
                        } else {
                            "Blocks new trades. Open positions stay managed with SL/TP."
                        },
                        style = MtType.bodySm,
                        color = if (pauseEnabled) mt.ink3 else mt.onDisabled,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(
                        checked = flags.pauseEntries,
                        onCheckedChange = onPauseToggle,
                        enabled = pauseEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = MaterialTheme.colorScheme.secondary,
                            checkedBorderColor = MaterialTheme.colorScheme.secondary,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = mt.offlineContainer,
                            uncheckedBorderColor = mt.outlineStrong,
                            disabledCheckedThumbColor = Color.White,
                            disabledCheckedTrackColor = mt.disabledContainer,
                            disabledUncheckedThumbColor = Color.White,
                            disabledUncheckedTrackColor = mt.disabledContainer,
                            disabledUncheckedBorderColor = mt.disabledOutline,
                        ),
                    )
                    if (flags.pauseEntries && pauseEnabled) {
                        Text(
                            text = "ON",
                            style = MtType.labelChip.copy(fontSize = 10.sp),
                            color = mt.secondaryText,
                        )
                    }
                }
            }
        }

        // Close all positions button
        val closeAllEnabled = online && !isHalted && positionsCount > 0
        OutlinedButton(
            onClick = onCloseAllClick,
            enabled = closeAllEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(15.dp),
            border = BorderStroke(
                width = 1.4.dp,
                color = if (closeAllEnabled) mt.outlineStrong else mt.disabledOutline,
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = mt.ink,
                disabledContainerColor = mt.disabledContainer,
                disabledContentColor = mt.onDisabled,
            ),
        ) {
            CloseXIcon(
                color = if (closeAllEnabled) mt.ink else mt.onDisabled,
                size = 18.dp,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Close all positions",
                style = MtType.buttonMd,
            )
        }

        // Kill switch OR Release kill switch
        if (isHalted) {
            OutlinedButton(
                onClick = onReleaseKillSwitchClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, mt.haltAccent),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = mt.haltSurface,
                    contentColor = mt.onHaltSurface,
                ),
            ) {
                PowerIcon(color = mt.haltAccent, size = 18.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Release kill switch",
                    style = MtType.buttonLg,
                )
            }
            Text(
                text = "Trading resumes unless Pause entries is on.",
                style = MtType.caption,
                color = mt.ink3,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Button(
                onClick = onKillSwitchClick,
                enabled = online,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .then(if (online) Modifier.warmShadow(level = 2, cornerRadius = 16.dp) else Modifier),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = mt.disabledContainer,
                    disabledContentColor = mt.onDisabled,
                ),
            ) {
                PowerIcon(
                    color = if (online) MaterialTheme.colorScheme.onPrimary else mt.onDisabled,
                    size = 18.dp,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Kill switch",
                    style = MtType.buttonLg,
                )
            }
            Text(
                text = "Emergency stop: closes every EA position and blocks new entries.",
                style = MtType.caption,
                color = mt.ink3,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun EventLogCard(events: List<EventItem>) {
    val mt = MaterialTheme.mtColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = CrimsonPalette.GlassSurface,
        border = BorderStroke(1.dp, mt.glassBorder),
    ) {
        if (events.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No events yet",
                    style = MtType.bodyMd,
                    color = mt.ink3,
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                val visible = events.take(25)
                visible.forEachIndexed { idx, ev ->
                    val isWarn = ev.level == "warn"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(20.dp)
                                .padding(top = 3.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (isWarn) {
                                AlertTriangleIcon(color = mt.warning, size = 15.dp)
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(mt.ink3),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (ev.ts > 0L) fmtTime(ev.ts) else "--:--:--",
                                style = MtType.numericXs,
                                color = mt.ink3,
                            )
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = ev.msg,
                                style = MtType.bodySm.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = if (isWarn) FontWeight.Medium else FontWeight.Normal,
                                ),
                                color = if (isWarn) mt.ink else mt.ink2,
                            )
                        }
                    }
                    if (idx < visible.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 36.dp, end = 16.dp),
                            thickness = 1.dp,
                            color = mt.divider,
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
    val mt = MaterialTheme.mtColors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .width(334.dp)
                .warmShadow(level = 3, cornerRadius = 28.dp),
            shape = RoundedCornerShape(28.dp),
            color = mt.dialogSurface,
            border = BorderStroke(1.dp, mt.divider),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPowerIcon) {
                        PowerIcon(color = MaterialTheme.colorScheme.primary, size = 24.dp)
                    } else {
                        CloseXIcon(color = MaterialTheme.colorScheme.primary, size = 22.dp)
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = title,
                    style = MtType.headlineLg.copy(fontSize = 24.sp, lineHeight = 29.sp),
                    color = mt.ink,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = body,
                    style = MtType.bodyMd.copy(fontSize = 13.5.sp),
                    color = mt.ink2,
                    textAlign = TextAlign.Center,
                )
                if (consequences.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            consequences.forEach { item ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = item,
                                        style = MtType.bodySm.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        color = mt.ink,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = onConfirm,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(text = confirmLabel, style = MtType.buttonLg)
                }
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Text(
                        text = "Cancel",
                        style = MtType.buttonMd,
                        color = mt.ink2,
                    )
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
