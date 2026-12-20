package com.antigem.mt5control

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * "24/7 VPS mode" card shown on the Setup tab. Surfaces the state of
 * [VpsManager] (wake lock, uptime, auto-restore, battery exemption) and lets
 * the user toggle keep-alive / auto-restore and request battery exemption.
 */
@Composable
fun VpsCard(
    modifier: Modifier = Modifier,
    onShowMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val mt = MaterialTheme.mtColors
    val status by VpsManager.status.collectAsState()

    val active = status.enabled && status.serviceRunning
    val uptimeMs = status.uptimeMs.coerceAtLeast(0L)

    GlassCard(
        modifier = modifier,
        cornerRadius = 20.dp,
        accentGlow = status.enabled,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "24/7 VPS MODE",
                    style = MtType.labelEyebrow,
                    color = mt.secondaryDeep,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Always-on trading host",
                    style = MtType.titleMd,
                    color = mt.ink,
                )
            }
            VpsStatusPill(
                text = when {
                    !status.enabled -> "DISABLED"
                    active -> "ACTIVE"
                    else -> "IDLE"
                },
                color = when {
                    !status.enabled -> mt.ink3
                    active -> CrimsonPalette.SuccessGreen
                    else -> CrimsonPalette.Amber
                },
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Keeps CrimsonDesk awake and restores MT5 if the PC session drops while the phone is idle.",
            style = MtType.bodySm,
            color = mt.ink2,
        )

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF101017),
                border = BorderStroke(1.dp, mt.divider),
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        text = "UPTIME",
                        style = MtType.labelEyebrow,
                        color = mt.ink3,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (status.startedAt > 0L) fmtElapsed(uptimeMs) else "—",
                        style = MtType.numericSm.copy(fontWeight = FontWeight.Medium),
                        color = mt.ink,
                        maxLines = 1,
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
                        text = "RESTARTS",
                        style = MtType.labelEyebrow,
                        color = mt.ink3,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = status.restarts.toString(),
                        style = MtType.numericSm.copy(fontWeight = FontWeight.Medium),
                        color = if (status.restarts > 0) CrimsonPalette.Amber else mt.ink,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VpsStatusPill(
                text = when {
                    !status.serviceRunning -> "KEEP-ALIVE OFF"
                    status.wakeLockHeld -> "WAKE LOCK HELD"
                    else -> "KEEP-ALIVE ON"
                },
                color = if (status.serviceRunning) CrimsonPalette.SuccessGreen else mt.ink3,
            )
            VpsStatusPill(
                text = if (status.batteryExempt) "BATTERY EXEMPT" else "BATTERY OPTIMIZED",
                color = if (status.batteryExempt) CrimsonPalette.SuccessGreen else CrimsonPalette.Amber,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(
                        if (status.eaOnline) CrimsonPalette.SuccessGreen
                        else if (status.runtimeRunning) CrimsonPalette.Amber
                        else mt.ink3,
                    ),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (status.eaOnline) "EA online — heartbeats flowing"
                else if (status.runtimeRunning) "MT5 PC running — waiting for EA heartbeat"
                else "EA offline",
                style = MtType.bodySm,
                color = if (status.eaOnline) CrimsonPalette.SuccessGreen else mt.ink2,
                modifier = Modifier.weight(1f),
            )
            if (status.lastHeartbeatAt > 0L) {
                val now = System.currentTimeMillis()
                val age = (now - status.lastHeartbeatAt).coerceAtLeast(0L)
                Text(
                    text = "HB ${fmtRelative(age)}",
                    style = MtType.numericXs,
                    color = mt.ink3,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        VpsToggleRow(
            title = "Keep alive",
            subtitle = "Hold a partial wake lock and keep the bridge service sticky.",
            checked = status.enabled,
            onCheckedChange = { enabled ->
                VpsManager.setEnabled(context, enabled)
                if (enabled) {
                    VpsManager.startKeepAlive(context)
                    onShowMessage("VPS keep-alive enabled")
                } else {
                    VpsManager.stopKeepAlive(context)
                    onShowMessage("VPS keep-alive disabled")
                }
            },
        )

        Spacer(modifier = Modifier.height(6.dp))

        VpsToggleRow(
            title = "Auto-restore MT5",
            subtitle = "Relaunch the PC session if it stops unexpectedly (throttled to once per minute).",
            checked = status.autoRestore,
            onCheckedChange = { enabled ->
                VpsManager.setAutoRestore(context, enabled)
                onShowMessage(if (enabled) "Auto-restore enabled" else "Auto-restore disabled")
            },
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (status.batteryExempt) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CheckIcon(color = CrimsonPalette.SuccessGreen, size = 16.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Battery optimization is disabled for CrimsonDesk.",
                    style = MtType.bodySm,
                    color = mt.ink2,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Button(
                onClick = { VpsManager.requestBatteryExemption(context) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CrimsonPalette.Ember.copy(alpha = 0.18f),
                    contentColor = CrimsonPalette.Ember,
                ),
                border = BorderStroke(1.2.dp, CrimsonPalette.Ember.copy(alpha = 0.6f)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            ) {
                Text(
                    text = "Allow background activity (battery exemption)",
                    style = MtType.buttonMd,
                    color = CrimsonPalette.Ember,
                )
            }
        }

        val warning = when {
            !status.lastWarning.isNullOrBlank() -> status.lastWarning
            status.enabled && !status.serviceRunning ->
                "Keep-alive is enabled but the wake lock is not active. Toggle Keep alive off and on."
            status.enabled && !status.batteryExempt ->
                "Android battery optimization may suspend background trading. Grant battery exemption for reliable 24/7 operation."
            status.enabled && status.runtimeExpected && !status.runtimeRunning ->
                "MT5 PC session is down. Auto-restore will attempt a relaunch."
            else -> null
        }
        if (!warning.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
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
                        text = warning,
                        style = MtType.bodySm,
                        color = mt.onWarningContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun VpsStatusPill(
    text: String,
    color: Color,
) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
    ) {
        Text(
            text = text,
            style = MtType.labelChip,
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun VpsToggleRow(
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
