package com.antigem.mt5control

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun NotificationsScreen(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mt = MaterialTheme.mtColors
    val log by NotificationCenter.log.collectAsState()
    val prefs by NotificationCenter.prefs.collectAsState()
    val unread = log.count { !it.read }
    var showClearConfirm by remember { mutableStateOf(false) }
    val now = remember(log) { System.currentTimeMillis() }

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
                    text = "ALERT INBOX",
                    style = MtType.labelEyebrow,
                    color = mt.secondaryDeep,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Notifications",
                    style = MtType.headlineMd,
                    color = mt.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (unread > 0) {
                Surface(
                    shape = CircleShape,
                    color = CrimsonPalette.Crimson,
                ) {
                    Text(
                        text = "$unread NEW",
                        style = MtType.labelChip,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = {
                            if (unread > 0) {
                                NotificationCenter.markAllRead(context)
                                onShowMessage("All notifications marked as read")
                            }
                        },
                        enabled = unread > 0,
                        modifier = Modifier.height(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonPalette.Crimson,
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFF1E1E28),
                            disabledContentColor = CrimsonPalette.TextMuted,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                    ) {
                        CheckIcon(
                            color = if (unread > 0) Color.White else CrimsonPalette.TextMuted,
                            size = 15.dp,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Mark all read", style = MtType.buttonMd, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            NotificationCenter.sendTest(context)
                            onShowMessage("Test notification sent")
                        },
                        modifier = Modifier.height(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, mt.outlineStrong),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text("Send test", style = MtType.buttonMd, color = mt.ink, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showClearConfirm = true },
                        enabled = log.isNotEmpty(),
                        modifier = Modifier.height(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (log.isNotEmpty()) mt.loss.copy(alpha = 0.45f) else mt.divider,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text(
                            text = "Clear",
                            style = MtType.buttonMd,
                            color = if (log.isNotEmpty()) mt.onLossContainer else mt.ink3,
                            maxLines = 1,
                        )
                    }
                }
            }

            item {
                GlassCard(
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "ALERT CATEGORIES",
                            style = MtType.labelEyebrow,
                            color = mt.secondaryDeep,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "in-app + push",
                            style = MtType.caption,
                            color = mt.ink3,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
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

            if (log.isEmpty()) {
                item {
                    GlassCard(
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(22.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            BellIcon(color = mt.ink3, size = 30.dp)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "No notifications yet",
                                style = MtType.titleMd,
                                color = mt.ink,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Trade fills, risk alerts, bot lifecycle events and system warnings will appear here.",
                                style = MtType.bodySm,
                                color = mt.ink2,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = log.asReversed(),
                    key = { it.id },
                ) { entry ->
                    NotificationEntryCard(entry = entry, now = now)
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = CrimsonPalette.GlassSurfaceSolid,
            titleContentColor = CrimsonPalette.TextPrimary,
            textContentColor = CrimsonPalette.TextSecondary,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Clear notification log?",
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text("This removes all in-app notifications and cancels their Android notifications. Preferences are kept.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        NotificationCenter.clearLog(context)
                        onShowMessage("Notifications cleared")
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonPalette.LossRed,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Clear all", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel", color = CrimsonPalette.Ember)
                }
            },
        )
    }
}

@Composable
private fun NotifPrefRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val mt = MaterialTheme.mtColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                color = mt.ink,
            )
            Text(
                text = subtitle,
                style = MtType.caption,
                color = mt.ink3,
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
                uncheckedTrackColor = Color(0xFF232330),
                uncheckedBorderColor = CrimsonPalette.GlassBorder,
            ),
        )
    }
}

@Composable
private fun NotificationEntryCard(
    entry: NotifEntry,
    now: Long,
) {
    val mt = MaterialTheme.mtColors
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

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (unread) Color(0xE6171722) else Color(0xAA121218),
        border = BorderStroke(
            1.dp,
            if (unread) accent.copy(alpha = 0.42f) else mt.glassBorder,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                when (entry.category) {
                    NotifCategory.TRADE -> MarketChartIcon(color = accent, size = 16.dp)
                    NotifCategory.RISK -> AlertTriangleIcon(color = accent, size = 15.dp)
                    NotifCategory.BOT -> BotIcon(color = accent, size = 17.dp)
                    NotifCategory.SYSTEM -> BoltIcon(color = accent, size = 15.dp)
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = label,
                            style = MtType.labelChip,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = fmtRelative(ageMs),
                        style = MtType.caption,
                        color = mt.ink3,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (unread) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(CrimsonPalette.Crimson),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = entry.title,
                    style = MtType.bodyLg.copy(
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                    ),
                    color = if (unread) mt.ink else mt.ink2,
                )
                if (entry.body.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = entry.body,
                        style = MtType.bodySm,
                        color = if (unread) mt.ink2 else mt.ink3,
                    )
                }
            }
        }
    }
}
