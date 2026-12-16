package com.antigem.mt5control

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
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
    val mt = MaterialTheme.mtColors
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

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CrimsonPalette.Ember,
        unfocusedBorderColor = CrimsonPalette.GlassBorder,
        focusedTextColor = mt.ink,
        unfocusedTextColor = mt.ink,
        focusedLabelColor = CrimsonPalette.Ember,
        unfocusedLabelColor = mt.ink2,
        cursorColor = CrimsonPalette.Ember,
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(24.dp),
            color = CrimsonPalette.GlassElevated,
            border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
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
                            color = CrimsonPalette.Ember,
                        )
                        Text(
                            text = "New Trade Order",
                            style = MtType.titleLg,
                            color = mt.ink,
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = mt.ink2)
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
                        val bg = when {
                            active && kind.isBuy -> CrimsonPalette.Emerald
                            active && !kind.isBuy -> CrimsonPalette.Crimson
                            else -> CrimsonPalette.GlassSurface
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(bg)
                                .clickable {
                                    selectedKind = kind
                                    if (kind.isPending && priceText.isBlank() && activeQuote != null) {
                                        priceText = String.format(
                                            Locale.US,
                                            "%.${activeQuote.digits}f",
                                            if (kind.isBuy) activeQuote.ask else activeQuote.bid,
                                        )
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = kind.label,
                                style = MtType.labelChip,
                                color = if (active) Color.White else mt.ink2,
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
                                shape = CircleShape,
                                color = if (selected) CrimsonPalette.Ember.copy(alpha = 0.25f) else CrimsonPalette.GlassSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) CrimsonPalette.Ember else CrimsonPalette.GlassBorder,
                                ),
                                modifier = Modifier.clickable { symbol = q.symbol },
                            ) {
                                Text(
                                    text = q.symbol,
                                    style = MtType.labelChip,
                                    color = if (selected) CrimsonPalette.Ember else mt.ink2,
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
                        color = mt.ink2,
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
                    shape = RoundedCornerShape(14.dp),
                    color = CrimsonPalette.GlassSurface,
                    border = BorderStroke(1.dp, CrimsonPalette.GlassBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "% RISK POSITION CALCULATOR",
                            style = MtType.labelEyebrow,
                            color = mt.ink2,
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
                            Button(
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
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CrimsonPalette.Ember,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Text("Calc", style = MtType.labelChip, fontWeight = FontWeight.Bold)
                            }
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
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
