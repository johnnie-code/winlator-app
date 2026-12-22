package com.antigem.mt5control

import com.winlator.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold),
)

val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold),
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.Bold),
)

/**
 * Ink & Vermilion palette.
 * Matte obsidian, warm paper text, restrained vermilion, amber only for
 * warnings and jade only for profit / long / online.
 */
object CrimsonPalette {
    val Obsidian = Color(0xFF08080A)
    val Ink1 = Color(0xFF0E0E11)
    val Ink2 = Color(0xFF141417)
    val Ink3 = Color(0xFF1B1B20)
    val GlassSurface = Color(0xFF141417)
    val GlassSurfaceSolid = Color(0xFF141417)
    val GlassElevated = Color(0xFF1B1B20)
    val Hairline = Color(0x14FFFFFF)
    val GlassBorder = Color(0x14FFFFFF)
    val GlassBorderStrong = Color(0x26FFFFFF)
    val Crimson = Color(0xFFE5484D)
    val CrimsonDeep = Color(0xFFC23A3F)
    val CrimsonSoft = Color(0xFF2A1416)
    val Ember = Color(0xFFE8703A)
    val Emerald = Color(0xFF2FBF71)
    val EmeraldContainer = Color(0xFF12261C)
    val SuccessGreen = Color(0xFF2FBF71)
    val Amber = Color(0xFFF5A524)
    val GlassHighlight = Color(0x12FFFFFF)
    val LossRed = Color(0xFFF0565B)
    val LossContainer = Color(0xFF2A1416)
    val TextPrimary = Color(0xFFF2EFE9)
    val TextSecondary = Color(0xFFA8A6A0)
    val TextMuted = Color(0xFF6E6C67)
}

@Immutable
data class MtColors(
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val divider: Color,
    val outlineStrong: Color,
    val dialogSurface: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val glassBorderActive: Color,
    val primaryPressed: Color,
    val primaryGraphic: Color,
    val onPrimaryMuted: Color,
    val primaryPill: Color,
    val primaryFooter: Color,
    val secondaryDeep: Color,
    val secondaryText: Color,
    val secondaryRailSeparator: Color,
    val secondaryContainerBorder: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningContainerBorder: Color,
    val profit: Color,
    val onProfit: Color,
    val profitContainer: Color,
    val onProfitContainer: Color,
    val loss: Color,
    val onLoss: Color,
    val lossContainer: Color,
    val onLossContainer: Color,
    val successContainerBorder: Color,
    val errorContainerBorder: Color,
    val online: Color,
    val onlineContainer: Color,
    val onOnlineContainer: Color,
    val offline: Color,
    val offlineContainer: Color,
    val onOfflineContainer: Color,
    val staleBadge: Color,
    val onStaleBadge: Color,
    val paused: Color,
    val pausedText: Color,
    val haltSurface: Color,
    val onHaltSurface: Color,
    val haltAccent: Color,
    val haltMuted: Color,
    val haltTile: Color,
    val onHaltTile: Color,
    val haltOutline: Color,
    val haltDecorRing: Color,
    val logBackground: Color,
    val logText: Color,
    val logMuted: Color,
    val logGutter: Color,
    val logAccent: Color,
    val logMeta: Color,
    val logDivider: Color,
    val logOk: Color,
    val logOkBackground: Color,
    val logError: Color,
    val logErrorBackground: Color,
    val logWarning: Color,
    val disabledContainer: Color,
    val onDisabled: Color,
    val disabledOutline: Color,
    val warmShadow: Color,
    val dialogShadow: Color,
)

val CrimsonMtColors = MtColors(
    ink = CrimsonPalette.TextPrimary,
    ink2 = CrimsonPalette.TextSecondary,
    ink3 = CrimsonPalette.TextMuted,
    divider = Color(0x14FFFFFF),
    outlineStrong = Color(0x26FFFFFF),
    dialogSurface = Color(0xFF15151A),
    glassSurface = CrimsonPalette.GlassSurface,
    glassBorder = CrimsonPalette.GlassBorder,
    glassBorderActive = Color(0x55E5484D),
    primaryPressed = Color(0xFFC23A3F),
    primaryGraphic = CrimsonPalette.Crimson,
    onPrimaryMuted = Color(0xFFF2EFE9),
    primaryPill = Color(0xFFE5484D),
    primaryFooter = Color(0xFF2A1416),
    secondaryDeep = CrimsonPalette.Ember,
    secondaryText = Color(0xFFE8703A),
    secondaryRailSeparator = Color(0xFFE8703A),
    secondaryContainerBorder = Color(0x44E8703A),
    warning = Color(0xFFF5A524),
    onWarning = Color(0xFF1F1200),
    warningContainer = Color(0x24F5A524),
    onWarningContainer = Color(0xFFF6C36A),
    warningContainerBorder = Color(0x40F5A524),
    profit = CrimsonPalette.Emerald,
    onProfit = Color(0xFF032318),
    profitContainer = CrimsonPalette.EmeraldContainer,
    onProfitContainer = Color(0xFF7AD9A3),
    loss = CrimsonPalette.LossRed,
    onLoss = Color(0xFFFFFFFF),
    lossContainer = CrimsonPalette.LossContainer,
    onLossContainer = Color(0xFFF08A8E),
    successContainerBorder = Color(0x402FBF71),
    errorContainerBorder = Color(0x44F0565B),
    online = CrimsonPalette.Emerald,
    onlineContainer = CrimsonPalette.EmeraldContainer,
    onOnlineContainer = Color(0xFF7AD9A3),
    offline = CrimsonPalette.TextMuted,
    offlineContainer = Color(0xFF141417),
    onOfflineContainer = CrimsonPalette.TextSecondary,
    staleBadge = Color(0xFF1B1B20),
    onStaleBadge = CrimsonPalette.TextPrimary,
    paused = CrimsonPalette.Amber,
    pausedText = Color(0xFFF5A524),
    haltSurface = Color(0xFF221012),
    onHaltSurface = Color(0xFFF2EFE9),
    haltAccent = Color(0xFFE5484D),
    haltMuted = Color(0xFFB8A6A4),
    haltTile = Color(0xFF2A1416),
    onHaltTile = Color(0xFFF2EFE9),
    haltOutline = Color(0x66E5484D),
    haltDecorRing = Color(0x26E5484D),
    logBackground = Color(0xFF0B0B0D),
    logText = Color(0xFFE8E5DF),
    logMuted = Color(0xFFA8A6A0),
    logGutter = Color(0xFF6E6C67),
    logAccent = Color(0xFFE8703A),
    logMeta = Color(0xFF2FBF71),
    logDivider = Color(0x14FFFFFF),
    logOk = Color(0xFF2FBF71),
    logOkBackground = Color(0x1F2FBF71),
    logError = Color(0xFFF08A8E),
    logErrorBackground = Color(0x24F0565B),
    logWarning = Color(0xFFF5A524),
    disabledContainer = Color(0xFF1B1B20),
    onDisabled = CrimsonPalette.TextMuted,
    disabledOutline = Color(0x14FFFFFF),
    warmShadow = Color(0xFF000000),
    dialogShadow = Color(0xFF000000),
)

val CrimsonDarkScheme: ColorScheme = darkColorScheme(
    background = CrimsonPalette.Obsidian,
    onBackground = CrimsonPalette.TextPrimary,
    surface = CrimsonPalette.Ink2,
    onSurface = CrimsonPalette.TextPrimary,
    surfaceVariant = CrimsonPalette.Ink3,
    onSurfaceVariant = CrimsonPalette.TextSecondary,
    surfaceContainerLowest = Color(0xFF08080A),
    surfaceContainerLow = CrimsonPalette.Ink1,
    surfaceContainer = CrimsonPalette.Ink2,
    surfaceContainerHigh = CrimsonPalette.Ink3,
    surfaceContainerHighest = Color(0xFF232329),
    primary = CrimsonPalette.Crimson,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = CrimsonPalette.CrimsonSoft,
    onPrimaryContainer = CrimsonPalette.TextPrimary,
    secondary = CrimsonPalette.Ember,
    onSecondary = Color(0xFF1A0900),
    secondaryContainer = Color(0x2EE8703A),
    onSecondaryContainer = Color(0xFFF0B08C),
    tertiary = CrimsonPalette.Amber,
    onTertiary = Color(0xFF1F1200),
    tertiaryContainer = Color(0x24F5A524),
    onTertiaryContainer = Color(0xFFF6C36A),
    error = CrimsonPalette.LossRed,
    onError = Color.White,
    errorContainer = CrimsonPalette.LossContainer,
    onErrorContainer = Color(0xFFF08A8E),
    outline = CrimsonPalette.GlassBorder,
    outlineVariant = Color(0x12FFFFFF),
    scrim = Color(0xCC000000),
    inverseSurface = Color(0xFFF2EFE9),
    inverseOnSurface = Color(0xFF08080A),
    inversePrimary = CrimsonPalette.CrimsonDeep,
    surfaceTint = CrimsonPalette.Crimson,
)

/** Hard-capped app type scale: nothing above 28sp. */
object MtType {
    val displayXl = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = "tnum, lnum",
    )
    val displayLg = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.015).em,
        fontFeatureSettings = "tnum, lnum",
    )
    val headlineLg = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.012).em,
    )
    val headlineMd = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.01).em,
    )
    val titleLg = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.005).em,
    )
    val titleMd = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
    val bodyLg = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    )
    val bodyMd = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    )
    val bodySm = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp,
    )
    val caption = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.005.em,
    )
    val labelEyebrow = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 9.5.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.14.em,
    )
    val labelChip = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 9.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.05.em,
    )
    val labelBadge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.04.em,
    )
    val buttonLg = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.01.em,
    )
    val buttonMd = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.01.em,
    )
    val numericXl = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.01).em,
        fontFeatureSettings = "tnum",
    )
    val numericLg = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontFeatureSettings = "tnum",
    )
    val numericMd = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    )
    val numericSm = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontFeatureSettings = "tnum",
    )
    val numericXs = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.01.em,
        fontFeatureSettings = "tnum",
    )
}

val MtTypography = Typography(
    displayLarge = MtType.displayXl,
    displayMedium = MtType.displayLg,
    headlineLarge = MtType.headlineLg,
    headlineMedium = MtType.headlineMd,
    headlineSmall = MtType.headlineMd,
    titleLarge = MtType.titleLg,
    titleMedium = MtType.titleMd,
    titleSmall = MtType.bodyLg,
    bodyLarge = MtType.bodyLg,
    bodyMedium = MtType.bodyMd,
    bodySmall = MtType.bodySm,
    labelLarge = MtType.buttonLg,
    labelMedium = MtType.labelBadge,
    labelSmall = MtType.caption,
)

val MtShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

val LocalMtColors = staticCompositionLocalOf { CrimsonMtColors }

val MaterialTheme.mtColors: MtColors
    @Composable
    @ReadOnlyComposable
    get() = LocalMtColors.current

fun Modifier.crimsonBackdrop(): Modifier = this.drawBehind {
    drawRect(CrimsonPalette.Obsidian)
    // One restrained vermilion wash, <= 6% alpha, top-right only.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x0FE5484D), Color.Transparent),
            center = Offset(size.width * 0.88f, size.height * 0.06f),
            radius = size.maxDimension * 0.55f,
        ),
        radius = size.maxDimension * 0.55f,
        center = Offset(size.width * 0.88f, size.height * 0.06f),
    )
}

fun Modifier.warmShadow(level: Int, cornerRadius: Dp = 12.dp): Modifier = composed {
    if (level <= 0) return@composed this
    val mt = MaterialTheme.mtColors
    val baseColor = if (level >= 3) mt.dialogShadow else mt.warmShadow
    val baseAlpha = when (level) {
        1 -> 0.16f
        2 -> 0.24f
        else -> 0.36f
    }
    val offsetY = when (level) {
        1 -> 3.dp
        2 -> 5.dp
        else -> 9.dp
    }
    val spread = when (level) {
        1 -> 2.dp
        2 -> 4.dp
        else -> 7.dp
    }
    this.drawBehind {
        val r = cornerRadius.toPx()
        val y = offsetY.toPx()
        val s = spread.toPx()
        drawRoundRect(
            color = baseColor.copy(alpha = baseAlpha * 0.45f),
            topLeft = Offset(-s * 0.3f, y * 0.5f),
            size = Size(size.width + s * 0.6f, size.height + s * 0.5f),
            cornerRadius = CornerRadius(r + s * 0.3f, r + s * 0.3f),
        )
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    accentGlow: Boolean = false,
    backgroundColor: Color = CrimsonPalette.Ink2,
    borderBrush: Brush? = null,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedBorder = borderBrush ?: if (accentGlow) {
        Brush.linearGradient(
            colors = listOf(
                Color(0x55E5484D),
                Color(0x26E5484D),
            ),
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color(0x14FFFFFF),
                Color(0x0CFFFFFF),
            ),
        )
    }
    Surface(
        modifier = modifier
            .fillMaxWidth(),
        shape = shape,
        color = backgroundColor,
        border = BorderStroke(1.dp, resolvedBorder),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun Mt5ControlTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalMtColors provides CrimsonMtColors) {
        MaterialTheme(
            colorScheme = CrimsonDarkScheme,
            typography = MtTypography,
            shapes = MtShapes,
            content = content,
        )
    }
}
