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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val UpdateModalBg = Color(0xEE12121A)
private val UpdateCardBg = Color(0xFF1A1A24)
private val UpdateAccentCrimson = Color(0xFFE11D48)
private val UpdateAccentEmber = Color(0xFFF97316)
private val UpdateTextPrimary = Color(0xFFF9FAFB)
private val UpdateTextSecondary = Color(0xFF9CA3AF)

@Composable
fun UpdateDialog(
    state: UpdaterState,
    onUpdateNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val info = state.updateInfo ?: return
    if (state.dismissed) return

    Dialog(
        onDismissRequest = { if (!state.downloading) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !state.downloading,
            dismissOnClickOutside = !state.downloading,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = UpdateModalBg,
            border = BorderStroke(1.dp, Color(0x40EF4444)),
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MtLogoIcon(size = 40.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MT5 Control",
                            color = UpdateTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Version ${info.versionName}",
                            color = UpdateTextSecondary,
                            fontSize = 12.5.sp,
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = UpdateAccentEmber.copy(alpha = 0.18f),
                    ) {
                        Text(
                            text = "NEW",
                            color = UpdateAccentEmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "UPDATE NOW!",
                    color = UpdateTextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = info.summary,
                    color = UpdateTextSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                )

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = UpdateCardBg,
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        info.bullets.forEach { bullet ->
                            Row(
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(UpdateAccentEmber),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = bullet,
                                    color = UpdateTextPrimary,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                )
                            }
                        }
                    }
                }

                if (state.downloading) {
                    Spacer(modifier = Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { state.downloadProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = UpdateAccentCrimson,
                        trackColor = UpdateCardBg,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Downloading update… ${(state.downloadProgress * 100).toInt()}%",
                        color = UpdateTextSecondary,
                        fontSize = 12.sp,
                    )
                }

                if (!state.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = state.errorMessage,
                        color = Color(0xFFFF6B6B),
                        fontSize = 12.5.sp,
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !state.downloading,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Text(
                            text = "Later",
                            color = UpdateTextSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Button(
                        onClick = onUpdateNow,
                        enabled = !state.downloading,
                        modifier = Modifier
                            .weight(1.4f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = UpdateAccentCrimson,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(
                            text = if (state.downloading) "Downloading…" else "Update Now",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
