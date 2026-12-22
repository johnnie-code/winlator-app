package com.antigem.mt5control

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import kotlin.math.floor

private enum class OrderKind(val cmd: String, val label: String, val isPending: Boolean, val isBuy: Boolean) {
    BUY("buy", "BUY", false, true),
    SELL("sell", "SELL", false, false),
    BUY_LIMIT("buy_limit", "BUY LIMIT", true, true),
    SELL_LIMIT("sell_limit", "SELL LIMIT", true, false),
    BUY_STOP("buy_stop", "BUY STOP", true, true),
    SELL_STOP("sell_stop", "SELL STOP", true, false),
}

@Composable
fun OrderTicketDialog(
    initialSymbol: String,
    initialIsBuy: Boolean = true,
    quotes: List<Quote>,
    account: Account?,
    onDismiss: () -> Unit,
    onSubmitted: (String) -> Unit,
) {
    var selectedKind by remember {
        mutableStateOf(if (initialIsBuy) OrderKind.BUY else OrderKind.SELL)
    }
    var symbol by remember { mutableStateOf(initialSymbol.ifBlank { quotes.firstOrNull()?.symbol ?: "EURUSD" }) }
    var lotsText by remember { mutableStateOf("0.01") }
    var priceText by remember { mutableStateOf("") }
    var slText by remember { mutableStateOf("") }
    var tpText by remember { mutableStateOf("") }

    // % Risk Position Calculator
    var riskPctText by remember { mutableStateOf("1.0") }
    var slPtsText by remember { mutableStateOf("300") }

    val activeQuote = quotes.firstOrNull { it.symbol.equals(symbol.trim(), ignoreCase = true) }

    val mt = MaterialTheme.mtColors

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CrimsonPalette.Crimson,
        unfocusedBorderColor = CrimsonPalette.Hairline,
        focusedTextColor = CrimsonPalette.TextPrimary,
        unfocusedTextColor = CrimsonPalette.TextPrimary,
        focusedLabelColor = CrimsonPalette.Crimson,
        unfocusedLabelColor = CrimsonPalette.TextSecondary,
        cursorColor = CrimsonPalette.Crimson,
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(14.dp),
            color = mt.dialogSurface,
            border = BorderStroke(1.dp, CrimsonPalette.Hairline),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "ORDER TICKET",
                            style = MtType.labelEyebrow,
                            color = CrimsonPalette.Crimson,
                        )
                        Text(
                            text = "New trade order",
                            style = MtType.titleLg.copy(fontSize = 15.sp),
                            color = CrimsonPalette.TextPrimary,
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = CrimsonPalette.TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Order Type Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OrderKind.entries.forEach { kind ->
                        val active = kind == selectedKind
                        Box(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (active) CrimsonPalette.CrimsonSoft else CrimsonPalette.Ink2,
                                )
                                .border(
                                    1.dp,
                                    if (active) CrimsonPalette.Crimson.copy(alpha = 0.8f)
                                    else CrimsonPalette.Hairline,
                                    RoundedCornerShape(8.dp),
                                )
                                .pressScale(haptic = true) {
                                    selectedKind = kind
                                    if (kind.isPending && priceText.isBlank() && activeQuote != null) {
                                        priceText = String.format(
                                            Locale.US,
                                            "%.${activeQuote.digits}f",
                                            if (kind.isBuy) activeQuote.ask else activeQuote.bid,
                                        )
                                    }
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = kind.label,
                                style = MtType.labelChip.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (active) CrimsonPalette.Crimson else CrimsonPalette.TextSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Symbol quick chips if quotes available
                if (quotes.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        quotes.forEach { q ->
                            val selected = q.symbol.equals(symbol.trim(), ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) CrimsonPalette.Ink3 else CrimsonPalette.Ink2,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) mt.outlineStrong else CrimsonPalette.Hairline,
                                ),
                                modifier = Modifier.clickable { symbol = q.symbol },
                            ) {
                                Text(
                                    text = q.symbol,
                                    style = MtType.labelChip,
                                    color = if (selected) CrimsonPalette.TextPrimary else CrimsonPalette.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                OutlinedTextField(
                    value = symbol,
                    onValueChange = { symbol = it },
                    label = { Text("Symbol") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (activeQuote != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Bid ${activeQuote.bid}  ·  Ask ${activeQuote.ask}  ·  Spread ${activeQuote.spread} pts",
                        style = MtType.numericXs,
                        color = CrimsonPalette.TextSecondary,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = lotsText,
                        onValueChange = { lotsText = it },
                        label = { Text("Volume (Lots)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                    if (selectedKind.isPending) {
                        OutlinedTextField(
                            value = priceText,
                            onValueChange = { priceText = it },
                            label = { Text("Entry Price") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // % Risk Position Calculator
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CrimsonPalette.Ink2,
                    border = BorderStroke(1.dp, CrimsonPalette.Hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "% RISK POSITION CALCULATOR",
                            style = MtType.labelEyebrow,
                            color = CrimsonPalette.TextSecondary,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = riskPctText,
                                onValueChange = { riskPctText = it },
                                label = { Text("Risk %") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                colors = fieldColors,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = slPtsText,
                                onValueChange = { slPtsText = it },
                                label = { Text("SL (pts)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = fieldColors,
                                modifier = Modifier.weight(1f),
                            )
                            OutlineButton(
                                text = "Calc",
                                onClick = {
                                    val bal = account?.balance ?: 1000.0
                                    val pct = riskPctText.toDoubleOrNull() ?: 1.0
                                    val slPts = slPtsText.toDoubleOrNull() ?: 300.0
                                    val pt = activeQuote?.point ?: 0.00001
                                    if (bal > 0 && pct > 0 && slPts > 0 && pt > 0) {
                                        val riskMoney = bal * (pct / 100.0)
                                        val contractFactor = if (pt < 0.001) 100_000.0 else 100.0
                                        val rawLots = riskMoney / (slPts * pt * contractFactor)
                                        val stepped = (floor(rawLots * 100.0) / 100.0).coerceAtLeast(0.01)
                                        lotsText = String.format(Locale.US, "%.2f", stepped)
                                        // Also auto-fill SL price if quote is available
                                        if (activeQuote != null) {
                                            val refPrice = if (selectedKind.isPending && (priceText.toDoubleOrNull() ?: 0.0) > 0.0) {
                                                priceText.toDouble()
                                            } else if (selectedKind.isBuy) {
                                                activeQuote.ask
                                            } else {
                                                activeQuote.bid
                                            }
                                            val slPrice = if (selectedKind.isBuy) {
                                                refPrice - slPts * pt
                                            } else {
                                                refPrice + slPts * pt
                                            }
                                            slText = String.format(Locale.US, "%.${activeQuote.digits}f", slPrice)
                                        }
                                    }
                                },
                                height = 38.dp,
                                accent = CrimsonPalette.Ember,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = slText,
                        onValueChange = { slText = it },
                        label = { Text("Stop Loss (0=none)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = tpText,
                        onValueChange = { tpText = it },
                        label = { Text("Take Profit (0=none)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                val submitColor = if (selectedKind.isBuy) CrimsonPalette.Emerald else CrimsonPalette.Crimson
                Button(
                    onClick = {
                        val cleanSym = symbol.trim()
                        val vol = lotsText.toDoubleOrNull()?.coerceAtLeast(0.01) ?: 0.01
                        val pr = if (selectedKind.isPending) priceText.toDoubleOrNull() ?: 0.0 else 0.0
                        val sl = slText.toDoubleOrNull() ?: 0.0
                        val tp = tpText.toDoubleOrNull() ?: 0.0
                        if (cleanSym.isNotEmpty() && (!selectedKind.isPending || pr > 0.0)) {
                            ControlStore.enqueueCommand(
                                type = selectedKind.cmd,
                                symbol = cleanSym,
                                volume = vol,
                                price = pr,
                                sl = sl,
                                tp = tp,
                                comment = "Desk ${selectedKind.label}",
                            )
                            onSubmitted("${selectedKind.label} $cleanSym (${vol}L) queued")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(38.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = submitColor,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = "Submit ${selectedKind.label} (${lotsText.ifBlank { "0.01" }} lots)",
                        style = MtType.buttonMd,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
