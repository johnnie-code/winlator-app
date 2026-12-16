package com.antigem.mt5control

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun JobsScreen(
    sharedFolderName: String?,
    onGoToSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mt = MaterialTheme.mtColors
    val hasFolder = !sharedFolderName.isNullOrBlank()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    text = "BUILD DESK · V2 PREVIEW",
                    style = MtType.labelEyebrow,
                    color = mt.secondaryDeep,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Build desk",
                    style = MtType.headlineLg,
                    color = mt.ink,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Upload .mq5 experts, compile with MetaEditor, and run Strategy Tester backtests via the Winlator watcher.",
                    style = MtType.bodySm,
                    color = mt.ink2,
                )
            }
        }

        // Folder status card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, mt.divider),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        FolderIcon(color = mt.secondaryText, size = 18.dp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "SHARED FOLDER",
                            style = MtType.labelEyebrow.copy(fontSize = 9.5.sp),
                            color = mt.ink3,
                        )
                        Text(
                            text = if (hasFolder) "…/$sharedFolderName/mt5ctl/jobs" else "Not configured yet",
                            style = MtType.numericXs.copy(fontSize = 12.sp),
                            color = if (hasFolder) mt.ink else mt.ink3,
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (hasFolder) mt.profitContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.height(22.dp),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (hasFolder) "CONNECTED" else "SETUP",
                                style = MtType.labelChip,
                                color = if (hasFolder) mt.profit else mt.ink2,
                            )
                        }
                    }
                }
            }
        }

        // v2 Preview card pointing to PROTOCOL.md
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .warmShadow(level = 1, cornerRadius = 20.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, mt.divider),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.height(22.dp),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "V2 ROADMAP",
                                    style = MtType.labelChip,
                                    color = mt.warning,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Job Queue & Backtest UI",
                            style = MtType.titleMd,
                            color = mt.ink,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "The Winlator watcher (watch.bat) already supports compile and Strategy Tester jobs via mt5ctl/jobs/job_*/request.txt as specified in PROTOCOL.md.",
                        style = MtType.bodySm,
                        color = mt.ink2,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(11.dp),
                        color = mt.logBackground,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "PROTOCOL.md · v2 job contract",
                                style = MtType.numericXs,
                                color = mt.logAccent,
                            )
                            Text(
                                text = "mt5ctl/jobs/job_<ts>/request.txt → request.done",
                                style = MtType.numericXs,
                                color = mt.logText,
                            )
                            Text(
                                text = "status.txt · compile.log (UTF-16LE) · report.html",
                                style = MtType.numericXs,
                                color = mt.logMuted,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    if (!hasFolder) {
                        Button(
                            onClick = onGoToSetup,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text("Configure shared folder in Setup", style = MtType.buttonMd)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onGoToSetup,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.4.dp, mt.outlineStrong),
                        ) {
                            Text("Manage folder & scripts in Setup", style = MtType.buttonMd, color = mt.ink)
                        }
                    }
                }
            }
        }
    }
}
