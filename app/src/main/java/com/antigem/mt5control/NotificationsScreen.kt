package com.antigem.mt5control

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun NotificationsScreen(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val log by NotificationCenter.log.collectAsState()
    val prefs by NotificationCenter.prefs.collectAsState()
    val unread = log.count { !it.read }
    var showClearConfirm by remember { mutableStateOf(false) }
    var prefsExpanded by remember { mutableStateOf(false) }
    val now = remember(log) { System.currentTimeMillis() }
    val enabledPrefs = listOf(prefs.trades, prefs.risk, prefs.bot, prefs.system).count { it }

    Column(
        modifier = modifier
            .fillMaxSize()
            .crimsonBackdrop()
            .navigationBarsPadding(),
    ) {
        // Compact 52dp overlay header: back square, eyebrow, title, status chip.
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
                IconAction(
                    contentDescription = "Close notifications",
                    onClick = onBack,
                    size = 30.dp,
                ) { tint -> CloseXIcon(color = tint, size = 15.dp) }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ALERT INBOX",
                        style = MtType.labelEyebrow,
                        color = CrimsonPalette.Crimson,
                        maxLines = 1,
                    )
                    Text(
                        text = "Notifications",
                        style = MtType.headlineMd.copy(fontSize = 17.sp, lineHeight = 20.sp),
                        color = CrimsonPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (unread > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    InboxChip(text = "$unread NEW", accent = CrimsonPalette.Crimson)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(CrimsonPalette.Hairline),
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PrimaryButton(
                        text = "Mark all read",
                        onClick = {
                            if (unread > 0) {
                                NotificationCenter.markAllRead(context)
                                onShowMessage("All notifications marked as read")
                            }
                        },
                        enabled = unread > 0,
                        height = 32.dp,
                        haptic = true,
                        leadingIcon = { fg -> CheckIcon(color = fg, size = 13.dp) },
                    )
                    OutlineButton(
                        text = "Send test",
                        onClick = {
                            NotificationCenter.sendTest(context)
                            onShowMessage("Test notification sent")
                        },
                        height = 32.dp,
                        haptic = true,
                    )
                    OutlineButton(
                        text = "Clear",
                        onClick = { showClearConfirm = true },
                        enabled = log.isNotEmpty(),
                        height = 32.dp,
                        accent = if (log.isNotEmpty()) CrimsonPalette.LossRed else CrimsonPalette.TextMuted,
                        container = if (log.isNotEmpty()) CrimsonPalette.LossContainer else Color.Transparent,
                    )
                }
            }

            item {
                GlassCard(
                    cornerRadius = 12.dp,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressScale(haptic = true) { prefsExpanded = !prefsExpanded }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ALERT CATEGORIES",
                                style = MtType.labelEyebrow,
                                color = CrimsonPalette.Crimson,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "$enabledPrefs of 4 on · in-app + push",
                                style = MtType.caption,
                                color = CrimsonPalette.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(CrimsonPalette.Ink3)
                                .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            ChevronIcon(
                                color = CrimsonPalette.TextSecondary,
                                expanded = prefsExpanded,
                                size = 12.dp,
                            )
                        }
                    }
                    if (prefsExpanded) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(CrimsonPalette.Hairline),
                        )
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            NotifPrefRow(
                                title = "Trades",
                                subtitle = "Position opens and closes",
                                checked = prefs.trades,
                                onCheckedChange = {
                                    NotificationCenter.setCategoryEnabled(context, NotifCategory.TRADE, it)
                                },
                            )
                            NotifPrefRow(
                                title = "Risk & alerts",
                                subtitle = "Kill switch, price alerts, EA warnings",
                                checked = prefs.risk,
                                onCheckedChange = {
                                    NotificationCenter.setCategoryEnabled(context, NotifCategory.RISK, it)
                                },
                            )
                            NotifPrefRow(
                                title = "Bots & jobs",
                                subtitle = "Bot starts/stops and compile or backtest results",
                                checked = prefs.bot,
                                onCheckedChange = {
                                    NotificationCenter.setCategoryEnabled(context, NotifCategory.BOT, it)
                                },
                            )
                            NotifPrefRow(
                                title = "System & VPS",
                                subtitle = "Bridge status, account switches, VPS events",
                                checked = prefs.system,
                                onCheckedChange = {
                                    NotificationCenter.setCategoryEnabled(context, NotifCategory.SYSTEM, it)
                                },
                            )
                        }
                    }
                }
            }

            if (log.isEmpty()) {
                item {
                    EmptyState(
                        title = "No notifications yet",
                        subtitle = "Trade fills, risk alerts, bot lifecycle events and system warnings will appear here.",
                    )
                }
            } else {
                items(
                    items = log.asReversed(),
                    key = { it.id },
                ) { entry ->
                    NotificationEntryCard(entry = entry, now = now)
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = Color(0xFF15151A),
            titleContentColor = CrimsonPalette.TextPrimary,
            textContentColor = CrimsonPalette.TextSecondary,
            shape = RoundedCornerShape(14.dp),
            title = {
                Text(
                    text = "Clear notification log?",
                    style = MtType.titleLg.copy(fontSize = 15.sp, lineHeight = 19.sp),
                    color = CrimsonPalette.TextPrimary,
                )
            },
            text = {
                Text(
                    text = "This removes all in-app notifications and cancels their Android notifications. Preferences are kept.",
                    style = MtType.bodyMd,
                    color = CrimsonPalette.TextSecondary,
                )
            },
            confirmButton = {
                PrimaryButton(
                    text = "Clear all",
                    onClick = {
                        showClearConfirm = false
                        NotificationCenter.clearLog(context)
                        onShowMessage("Notifications cleared")
                    },
                    height = 38.dp,
                )
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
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
private fun InboxChip(text: String, accent: Color) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .height(20.dp)
            .clip(shape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), shape)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MtType.labelChip,
            color = accent,
            maxLines = 1,
        )
    }
}

@Composable
private fun ChevronIcon(
    color: Color,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp,
) {
    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = if (expanded) 180f else 0f },
    ) {
        val w = this.size.width
        val h = this.size.height
        val sw = 1.5.dp.toPx()
        drawLine(color, Offset(w * 0.18f, h * 0.36f), Offset(w * 0.5f, h * 0.68f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.5f, h * 0.68f), Offset(w * 0.82f, h * 0.36f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
private fun NotifPrefRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp),
                color = CrimsonPalette.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MtType.caption,
                color = CrimsonPalette.TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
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

@Composable
private fun NotificationEntryCard(
    entry: NotifEntry,
    now: Long,
) {
    val accent = when (entry.category) {
        NotifCategory.TRADE -> CrimsonPalette.Emerald
        NotifCategory.RISK -> CrimsonPalette.LossRed
        NotifCategory.BOT -> CrimsonPalette.Ember
        NotifCategory.SYSTEM -> CrimsonPalette.Amber
    }
    val label = when (entry.category) {
        NotifCategory.TRADE -> "TRADE"
        NotifCategory.RISK -> "RISK"
        NotifCategory.BOT -> "BOT"
        NotifCategory.SYSTEM -> "SYSTEM"
    }
    val unread = !entry.read
    val ageMs = (now - entry.ts).coerceAtLeast(0L)
    val shape = RoundedCornerShape(10.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CrimsonPalette.Ink2)
            .drawBehind {
                if (unread) {
                    drawRect(
                        color = CrimsonPalette.Crimson,
                        topLeft = Offset.Zero,
                        size = Size(2.dp.toPx(), size.height),
                    )
                }
            }
            .border(1.dp, CrimsonPalette.Hairline, shape)
            .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MtType.labelChip,
                    color = accent,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = fmtRelative(ageMs),
                    style = MtType.numericXs.copy(fontSize = 10.5.sp, lineHeight = 13.sp),
                    color = CrimsonPalette.TextMuted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (unread) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(CrimsonPalette.Crimson),
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = entry.title,
                style = MtType.bodyLg.copy(
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                ),
                color = if (unread) CrimsonPalette.TextPrimary else CrimsonPalette.TextSecondary,
            )
            if (entry.body.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.body,
                    style = MtType.bodySm,
                    color = if (unread) CrimsonPalette.TextSecondary else CrimsonPalette.TextMuted,
                )
            }
        }
    }
}
