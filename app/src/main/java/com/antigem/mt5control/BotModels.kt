package com.antigem.mt5control

import java.util.Locale

enum class BotRisk(val label: String) {
    CONSERVATIVE("Conservative"),
    BALANCED("Balanced"),
    AGGRESSIVE("Aggressive"),
}

enum class BotParamKind {
    NUMBER,
    INTEGER,
    BOOLEAN,
    CHOICE,
    TEXT,
}

data class BotParamOption(
    val value: String,
    val label: String,
)

data class BotParamSpec(
    val key: String,
    val label: String,
    val kind: BotParamKind,
    val defaultValue: String,
    val options: List<BotParamOption> = emptyList(),
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null,
    val suffix: String = "",
    val help: String = "",
)

data class BotTemplate(
    val id: String,
    val name: String,
    val tagline: String,
    val description: String,
    val risk: BotRisk,
    val badge: String,
    val strategyLabel: String,
    val expertName: String = "MT5Control",
    val defaultSymbol: String,
    val defaultPeriod: String,
    val defaultParams: Map<String, String>,
    val params: List<BotParamSpec>,
    val tags: List<String>,
    val accent: String = "crimson",
)

object BotCatalog {
    const val BUILTIN_EXPERT = "MT5Control"

    private fun baseParams(
        strategy: String,
        fastPeriod: String = "9",
        slowPeriod: String = "21",
        breakoutLookback: String = "20",
        rsiPeriod: String = "14",
        rsiOversold: String = "30",
        rsiOverbought: String = "70",
        lot: String = "0.01",
        riskPercent: String = "0.5",
        stopLossPoints: String = "300",
        takeProfitPoints: String = "600",
        maxSpreadPoints: String = "30",
        magic: String,
    ): Map<String, String> = linkedMapOf(
        "InpStrategy" to strategy,
        "InpFastPeriod" to fastPeriod,
        "InpSlowPeriod" to slowPeriod,
        "InpBreakoutLookback" to breakoutLookback,
        "InpRsiPeriod" to rsiPeriod,
        "InpRsiOversold" to rsiOversold,
        "InpRsiOverbought" to rsiOverbought,
        "InpLot" to lot,
        "InpUseRiskPercent" to "false",
        "InpRiskPercent" to riskPercent,
        "InpStopLossPoints" to stopLossPoints,
        "InpTakeProfitPoints" to takeProfitPoints,
        "InpMaxSpreadPoints" to maxSpreadPoints,
        "InpMagic" to magic,
        "InpEnableTrading" to "true",
        "InpKronosBias" to "false",
        "InpKronosMinConfidence" to "55.0",
        // InpControlUrl / InpAuthToken are injected at start time from RelayConfig.
        "InpPushSeconds" to "1",
    )

    private fun lotParam(default: String) = BotParamSpec(
        key = "InpLot",
        label = "Lot size",
        kind = BotParamKind.NUMBER,
        defaultValue = default,
        min = 0.01,
        max = 5.0,
        step = 0.01,
        suffix = " lots",
        help = "Fixed trade size used when risk-based sizing is off.",
    )

    private fun useRiskParam() = BotParamSpec(
        key = "InpUseRiskPercent",
        label = "Risk-based sizing",
        kind = BotParamKind.BOOLEAN,
        defaultValue = "false",
        help = "Size each position from stop distance and risk percentage.",
    )

    private fun riskPercentParam(default: String) = BotParamSpec(
        key = "InpRiskPercent",
        label = "Risk per trade",
        kind = BotParamKind.NUMBER,
        defaultValue = default,
        min = 0.05,
        max = 5.0,
        step = 0.05,
        suffix = "%",
        help = "Percent of account balance risked per trade.",
    )

    private fun stopLossParam(default: String) = BotParamSpec(
        key = "InpStopLossPoints",
        label = "Stop loss",
        kind = BotParamKind.INTEGER,
        defaultValue = default,
        min = 0.0,
        max = 5000.0,
        step = 1.0,
        suffix = " pts",
        help = "Stop loss in points (0 disables the stop).",
    )

    private fun takeProfitParam(default: String) = BotParamSpec(
        key = "InpTakeProfitPoints",
        label = "Take profit",
        kind = BotParamKind.INTEGER,
        defaultValue = default,
        min = 0.0,
        max = 10000.0,
        step = 1.0,
        suffix = " pts",
        help = "Take profit in points (0 disables the target).",
    )

    private fun maxSpreadParam(default: String) = BotParamSpec(
        key = "InpMaxSpreadPoints",
        label = "Max spread",
        kind = BotParamKind.INTEGER,
        defaultValue = default,
        min = 0.0,
        max = 500.0,
        step = 1.0,
        suffix = " pts",
        help = "Skip entries when spread exceeds this many points (0 = no limit).",
    )

    private fun fastPeriodParam(default: String) = BotParamSpec(
        key = "InpFastPeriod",
        label = "Fast EMA",
        kind = BotParamKind.INTEGER,
        defaultValue = default,
        min = 2.0,
        max = 100.0,
        step = 1.0,
        suffix = " bars",
        help = "Lookback of the faster EMA.",
    )

    private fun slowPeriodParam(default: String) = BotParamSpec(
        key = "InpSlowPeriod",
        label = "Slow EMA",
        kind = BotParamKind.INTEGER,
        defaultValue = default,
        min = 3.0,
        max = 200.0,
        step = 1.0,
        suffix = " bars",
        help = "Lookback of the slower EMA; must differ from the fast EMA.",
    )

    private fun breakoutLookbackParam(default: String) = BotParamSpec(
        key = "InpBreakoutLookback",
        label = "Channel lookback",
        kind = BotParamKind.INTEGER,
        defaultValue = default,
        min = 2.0,
        max = 200.0,
        step = 1.0,
        suffix = " bars",
        help = "Closed bars used to build the Donchian high/low channel.",
    )

    private fun rsiPeriodParam(default: String) = BotParamSpec(
        key = "InpRsiPeriod",
        label = "RSI period",
        kind = BotParamKind.INTEGER,
        defaultValue = default,
        min = 2.0,
        max = 100.0,
        step = 1.0,
        suffix = " bars",
        help = "Lookback of the RSI indicator.",
    )

    private fun rsiOversoldParam(default: String) = BotParamSpec(
        key = "InpRsiOversold",
        label = "Oversold level",
        kind = BotParamKind.NUMBER,
        defaultValue = default,
        min = 1.0,
        max = 49.0,
        step = 1.0,
        help = "Buy when RSI recovers back above this level.",
    )

    private fun rsiOverboughtParam(default: String) = BotParamSpec(
        key = "InpRsiOverbought",
        label = "Overbought level",
        kind = BotParamKind.NUMBER,
        defaultValue = default,
        min = 51.0,
        max = 99.0,
        step = 1.0,
        help = "Sell when RSI drops back below this level.",
    )

    private fun commonParams(
        lotDefault: String,
        riskDefault: String,
        slDefault: String,
        tpDefault: String,
        spreadDefault: String,
    ): List<BotParamSpec> = listOf(
        lotParam(lotDefault),
        useRiskParam(),
        riskPercentParam(riskDefault),
        stopLossParam(slDefault),
        takeProfitParam(tpDefault),
        maxSpreadParam(spreadDefault),
    )

    val templates: List<BotTemplate> = listOf(
        BotTemplate(
            id = "crimson_trend",
            name = "Crimson Trend",
            tagline = "Ride clean EMA momentum",
            description = "Follows clean EMA crossovers on closed bars, entering with the trend and a fixed stop and target.",
            risk = BotRisk.BALANCED,
            badge = "MOST POPULAR",
            strategyLabel = "EMA Crossover",
            expertName = BUILTIN_EXPERT,
            defaultSymbol = "EURUSD",
            defaultPeriod = "M15",
            defaultParams = baseParams(
                strategy = "0",
                fastPeriod = "9",
                slowPeriod = "21",
                lot = "0.01",
                riskPercent = "0.5",
                stopLossPoints = "300",
                takeProfitPoints = "600",
                maxSpreadPoints = "30",
                magic = "20261216",
            ),
            params = commonParams(
                lotDefault = "0.01",
                riskDefault = "0.5",
                slDefault = "300",
                tpDefault = "600",
                spreadDefault = "30",
            ) + listOf(
                fastPeriodParam("9"),
                slowPeriodParam("21"),
            ),
            tags = listOf("Forex", "Trend", "EMA"),
        ),
        BotTemplate(
            id = "crimson_breakout",
            name = "Crimson Breakout",
            tagline = "Trade range expansion",
            description = "Enters when a closed bar breaks out of the Donchian channel, aiming to catch the start of a new range expansion.",
            risk = BotRisk.BALANCED,
            badge = "NEW",
            strategyLabel = "Donchian Breakout",
            expertName = BUILTIN_EXPERT,
            defaultSymbol = "EURUSD",
            defaultPeriod = "H1",
            defaultParams = baseParams(
                strategy = "1",
                breakoutLookback = "20",
                lot = "0.01",
                riskPercent = "0.5",
                stopLossPoints = "350",
                takeProfitPoints = "700",
                maxSpreadPoints = "30",
                magic = "20261217",
            ),
            params = commonParams(
                lotDefault = "0.01",
                riskDefault = "0.5",
                slDefault = "350",
                tpDefault = "700",
                spreadDefault = "30",
            ) + listOf(
                breakoutLookbackParam("20"),
            ),
            tags = listOf("Forex", "Breakout", "Range"),
        ),
        BotTemplate(
            id = "crimson_reversion",
            name = "Crimson Reversion",
            tagline = "Fade stretched RSI extremes",
            description = "Fades stretched RSI readings by buying recoveries out of oversold and selling drops back below overbought.",
            risk = BotRisk.CONSERVATIVE,
            badge = "STEADY",
            strategyLabel = "RSI Mean Reversion",
            expertName = BUILTIN_EXPERT,
            defaultSymbol = "EURUSD",
            defaultPeriod = "M15",
            defaultParams = baseParams(
                strategy = "2",
                rsiPeriod = "14",
                rsiOversold = "30",
                rsiOverbought = "70",
                lot = "0.01",
                riskPercent = "0.25",
                stopLossPoints = "250",
                takeProfitPoints = "400",
                maxSpreadPoints = "25",
                magic = "20261218",
            ),
            params = commonParams(
                lotDefault = "0.01",
                riskDefault = "0.25",
                slDefault = "250",
                tpDefault = "400",
                spreadDefault = "25",
            ) + listOf(
                rsiPeriodParam("14"),
                rsiOversoldParam("30"),
                rsiOverboughtParam("70"),
            ),
            tags = listOf("Forex", "Mean Reversion", "RSI"),
        ),
        BotTemplate(
            id = "crimson_scalper",
            name = "Crimson Scalper",
            tagline = "Fast M5 momentum bursts",
            description = "A fast EMA crossover tuned for quick M5 momentum bursts with tight stops and a higher lot size.",
            risk = BotRisk.AGGRESSIVE,
            badge = "HIGH ENERGY",
            strategyLabel = "Fast EMA Crossover",
            expertName = BUILTIN_EXPERT,
            defaultSymbol = "EURUSD",
            defaultPeriod = "M5",
            defaultParams = baseParams(
                strategy = "0",
                fastPeriod = "5",
                slowPeriod = "13",
                lot = "0.02",
                riskPercent = "1.0",
                stopLossPoints = "150",
                takeProfitPoints = "250",
                maxSpreadPoints = "20",
                magic = "20261219",
            ),
            params = commonParams(
                lotDefault = "0.02",
                riskDefault = "1.0",
                slDefault = "150",
                tpDefault = "250",
                spreadDefault = "20",
            ) + listOf(
                fastPeriodParam("5"),
                slowPeriodParam("13"),
            ),
            tags = listOf("Forex", "Scalp", "Momentum"),
        ),
    )

    fun template(id: String): BotTemplate? = templates.firstOrNull { it.id == id }

    fun defaultSymbols(): List<String> = listOf(
        "EURUSD",
        "GBPUSD",
        "USDJPY",
        "XAUUSD",
        "AUDUSD",
        "USDCAD",
        "BTCUSD",
    )

    fun timeframeOptions(): List<String> = listOf(
        "M5",
        "M15",
        "M30",
        "H1",
        "H4",
    )

    fun timeframeValue(period: String): String = when (period.trim().uppercase(Locale.US)) {
        "M1" -> "1"
        "M5" -> "5"
        "M15" -> "15"
        "M30" -> "30"
        "H1" -> "16385"
        "H4" -> "16388"
        "D1" -> "16408"
        "W1" -> "32769"
        else -> "15"
    }
}
