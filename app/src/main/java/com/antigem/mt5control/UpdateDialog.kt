package com.antigem.mt5control

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun UpdateDialog(
    state: UpdaterState,
    onUpdateNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val info = state.updateInfo ?: return
    if (state.dismissed) return

    val mt = MaterialTheme.mtColors

    Dialog(
        onDismissRequest = { if (!state.downloading) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !state.downloading,
            dismissOnClickOutside = !state.downloading,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = mt.dialogSurface,
            border = BorderStroke(1.dp, CrimsonPalette.Hairline),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SealMark(size = 24.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Update available",
                            style = MtType.titleLg.copy(fontSize = 15.sp),
                            color = CrimsonPalette.TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Version ${info.versionName}",
                            style = MtType.bodyMd,
                            color = CrimsonPalette.TextSecondary,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = info.summary,
                    style = MtType.bodyMd,
                    color = CrimsonPalette.TextSecondary,
                    lineHeight = 18.sp,
                )

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = CrimsonPalette.Ink2,
                    border = BorderStroke(1.dp, CrimsonPalette.Hairline),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        info.bullets.forEach { bullet ->
                            Row(
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(CrimsonPalette.Crimson),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = bullet,
                                    style = MtType.bodyMd,
                                    color = CrimsonPalette.TextPrimary,
                                )
                            }
                        }
                    }
                }

                if (state.downloading) {
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { state.downloadProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = CrimsonPalette.Crimson,
                        trackColor = CrimsonPalette.Ink3,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Downloading update… ${(state.downloadProgress * 100).toInt()}%",
                        style = MtType.caption,
                        color = CrimsonPalette.TextMuted,
                    )
                }

                if (!state.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = state.errorMessage,
                        style = MtType.caption,
                        color = CrimsonPalette.LossRed,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !state.downloading,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .padding(horizontal = 12.dp),
                    ) {
                        Text(
                            text = "Later",
                            style = MtType.buttonMd,
                            color = CrimsonPalette.TextSecondary,
                        )
                    }
                    PrimaryButton(
                        text = if (state.downloading) "Downloading…" else "Update now",
                        onClick = onUpdateNow,
                        enabled = !state.downloading,
                        modifier = Modifier.weight(1.4f),
                        height = 38.dp,
                    )
                }
            }
        }
    }
}
