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

object CrimsonPalette {
    val Obsidian = Color(0xFF060609)
    val GlassSurface = Color(0xCC121218)
    val GlassSurfaceSolid = Color(0xFF121218)
    val GlassElevated = Color(0xE616161F)
    val GlassBorder = Color(0x28FFFFFF)
    val GlassBorderStrong = Color(0x40EF4444)
    val Crimson = Color(0xFFE11D48)
    val CrimsonDeep = Color(0xFFDC2626)
    val Ember = Color(0xFFF97316)
    val Emerald = Color(0xFF10B981)
    val EmeraldContainer = Color(0x1A10B981)
    val SuccessGreen = Color(0xFF22C55E)
    val Amber = Color(0xFFFBBF24)
    val GlassHighlight = Color(0x1FFFFFFF)
    val LossRed = Color(0xFFEF4444)
    val LossContainer = Color(0x26EF4444)
    val TextPrimary = Color(0xFFF9FAFB)
    val TextSecondary = Color(0xFF9CA3AF)
    val TextMuted = Color(0xFF6B7280)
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
    divider = Color(0x22FFFFFF),
    outlineStrong = Color(0x38FFFFFF),
    dialogSurface = Color(0xFF14141C),
    glassSurface = CrimsonPalette.GlassSurface,
    glassBorder = CrimsonPalette.GlassBorder,
    glassBorderActive = CrimsonPalette.GlassBorderStrong,
    primaryPressed = Color(0xFFBE123C),
    primaryGraphic = CrimsonPalette.Crimson,
    onPrimaryMuted = Color(0xFFFFD6DF),
    primaryPill = Color(0xFF9F1239),
    primaryFooter = Color(0xFF4C0519),
    secondaryDeep = CrimsonPalette.Ember,
    secondaryText = Color(0xFFFB923C),
    secondaryRailSeparator = Color(0xFFF97316),
    secondaryContainerBorder = Color(0x55F97316),
    warning = Color(0xFFF59E0B),
    onWarning = Color(0xFF1F1200),
    warningContainer = Color(0x26F59E0B),
    onWarningContainer = Color(0xFFFDE68A),
    warningContainerBorder = Color(0x4DF59E0B),
    profit = CrimsonPalette.Emerald,
    onProfit = Color(0xFF032318),
    profitContainer = CrimsonPalette.EmeraldContainer,
    onProfitContainer = Color(0xFF6EE7B7),
    loss = CrimsonPalette.LossRed,
    onLoss = Color(0xFFFFFFFF),
    lossContainer = CrimsonPalette.LossContainer,
    onLossContainer = Color(0xFFFCA5A5),
    successContainerBorder = Color(0x4410B981),
    errorContainerBorder = Color(0x55EF4444),
    online = CrimsonPalette.Emerald,
    onlineContainer = CrimsonPalette.EmeraldContainer,
    onOnlineContainer = Color(0xFF34D399),
    offline = CrimsonPalette.TextMuted,
    offlineContainer = Color(0xFF181820),
    onOfflineContainer = CrimsonPalette.TextSecondary,
    staleBadge = Color(0xFF1C1C26),
    onStaleBadge = CrimsonPalette.TextPrimary,
    paused = CrimsonPalette.Ember,
    pausedText = Color(0xFFFB923C),
    haltSurface = Color(0xFF2B070E),
    onHaltSurface = Color(0xFFFFE4E6),
    haltAccent = Color(0xFFFB7185),
    haltMuted = Color(0xFFFDA4AF),
    haltTile = Color(0xFF4C0A17),
    onHaltTile = Color(0xFFFFE4E6),
    haltOutline = Color(0x66E11D48),
    haltDecorRing = Color(0x33E11D48),
    logBackground = Color(0xFF08080D),
    logText = Color(0xFFF3F4F6),
    logMuted = Color(0xFF9CA3AF),
    logGutter = Color(0xFF6B7280),
    logAccent = Color(0xFFFB923C),
    logMeta = Color(0xFF34D399),
    logDivider = Color(0x1FFFFFFF),
    logOk = Color(0xFF34D399),
    logOkBackground = Color(0x1F10B981),
    logError = Color(0xFFFCA5A5),
    logErrorBackground = Color(0x2AEF4444),
    logWarning = Color(0xFFFCD34D),
    disabledContainer = Color(0xFF181820),
    onDisabled = CrimsonPalette.TextMuted,
    disabledOutline = Color(0x1FFFFFFF),
    warmShadow = Color(0xFF000000),
    dialogShadow = Color(0xFF000000),
)

val CrimsonDarkScheme: ColorScheme = darkColorScheme(
    background = CrimsonPalette.Obsidian,
    onBackground = CrimsonPalette.TextPrimary,
    surface = CrimsonPalette.GlassSurfaceSolid,
    onSurface = CrimsonPalette.TextPrimary,
    surfaceVariant = Color(0xFF1A1A24),
    onSurfaceVariant = CrimsonPalette.TextSecondary,
    surfaceContainerLowest = Color(0xFF040407),
    surfaceContainerLow = Color(0xFF0E0E14),
    surfaceContainer = Color(0xFF14141C),
    surfaceContainerHigh = Color(0xFF1B1B26),
    surfaceContainerHighest = Color(0xFF232330),
    primary = CrimsonPalette.Crimson,
    onPrimary = Color.White,
    primaryContainer = Color(0x38E11D48),
    onPrimaryContainer = Color(0xFFFFD6DF),
    secondary = CrimsonPalette.Ember,
    onSecondary = Color(0xFF1A0900),
    secondaryContainer = Color(0x2EF97316),
    onSecondaryContainer = Color(0xFFFDBA74),
    tertiary = Color(0xFFF59E0B),
    onTertiary = Color(0xFF1F1200),
    tertiaryContainer = Color(0x26F59E0B),
    onTertiaryContainer = Color(0xFFFDE68A),
    error = CrimsonPalette.LossRed,
    onError = Color.White,
    errorContainer = CrimsonPalette.LossContainer,
    onErrorContainer = Color(0xFFFCA5A5),
    outline = CrimsonPalette.GlassBorder,
    outlineVariant = Color(0x18FFFFFF),
    scrim = Color(0xCC000000),
    inverseSurface = Color(0xFFF9FAFB),
    inverseOnSurface = Color(0xFF09090E),
    inversePrimary = CrimsonPalette.CrimsonDeep,
    surfaceTint = CrimsonPalette.Crimson,
)

object MtType {
    val displayXl = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = "tnum, lnum",
    )
    val displayLg = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.015).em,
        fontFeatureSettings = "tnum, lnum",
    )
    val headlineLg = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 27.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.012).em,
    )
    val headlineMd = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.008).em,
    )
    val titleLg = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
    )
    val titleMd = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    )
    val bodyLg = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    val bodyMd = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    )
    val bodySm = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    )
    val caption = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.005.em,
    )
    val labelEyebrow = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.11.em,
    )
    val labelChip = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.06.em,
    )
    val labelBadge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.05.em,
    )
    val buttonLg = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.01.em,
    )
    val buttonMd = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.01.em,
    )
    val numericXl = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.01).em,
        fontFeatureSettings = "tnum",
    )
    val numericLg = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        fontFeatureSettings = "tnum",
    )
    val numericMd = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontFeatureSettings = "tnum",
    )
    val numericSm = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    )
    val numericXs = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 16.sp,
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
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

val LocalMtColors = staticCompositionLocalOf { CrimsonMtColors }

val MaterialTheme.mtColors: MtColors
    @Composable
    @ReadOnlyComposable
    get() = LocalMtColors.current

fun Modifier.crimsonBackdrop(): Modifier = this.drawBehind {
    drawRect(CrimsonPalette.Obsidian)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x2EE11D48), Color.Transparent),
            center = Offset(size.width * 0.88f, size.height * 0.08f),
            radius = size.maxDimension * 0.65f,
        ),
        radius = size.maxDimension * 0.65f,
        center = Offset(size.width * 0.88f, size.height * 0.08f),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x1FF97316), Color.Transparent),
            center = Offset(size.width * 0.10f, size.height * 0.42f),
            radius = size.maxDimension * 0.55f,
        ),
        radius = size.maxDimension * 0.55f,
        center = Offset(size.width * 0.10f, size.height * 0.42f),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x18DC2626), Color.Transparent),
            center = Offset(size.width * 0.50f, size.height * 0.92f),
            radius = size.maxDimension * 0.50f,
        ),
        radius = size.maxDimension * 0.50f,
        center = Offset(size.width * 0.50f, size.height * 0.92f),
    )
}

fun Modifier.warmShadow(level: Int, cornerRadius: Dp = 20.dp): Modifier = composed {
    if (level <= 0) return@composed this
    val mt = MaterialTheme.mtColors
    val baseColor = if (level >= 3) mt.dialogShadow else mt.warmShadow
    val baseAlpha = when (level) {
        1 -> 0.24f
        2 -> 0.36f
        else -> 0.52f
    }
    val offsetY = when (level) {
        1 -> 6.dp
        2 -> 8.dp
        else -> 14.dp
    }
    val spread = when (level) {
        1 -> 4.dp
        2 -> 6.dp
        else -> 10.dp
    }
    this.drawBehind {
        val r = cornerRadius.toPx()
        val y = offsetY.toPx()
        val s = spread.toPx()
        drawRoundRect(
            color = baseColor.copy(alpha = baseAlpha * 0.35f),
            topLeft = Offset(-s * 0.4f, y * 0.55f),
            size = Size(size.width + s * 0.8f, size.height + s * 0.6f),
            cornerRadius = CornerRadius(r + s * 0.4f, r + s * 0.4f),
        )
        drawRoundRect(
            color = baseColor.copy(alpha = baseAlpha * 0.65f),
            topLeft = Offset(0f, y * 0.35f),
            size = Size(size.width, size.height + s * 0.25f),
            cornerRadius = CornerRadius(r, r),
        )
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    accentGlow: Boolean = false,
    backgroundColor: Color = CrimsonPalette.GlassSurface,
    borderBrush: Brush? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedBorder = borderBrush ?: if (accentGlow) {
        Brush.linearGradient(
            colors = listOf(
                Color(0x66EF4444),
                Color(0x40F97316),
                Color(0x22FFFFFF),
            ),
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color(0x2EFFFFFF),
                Color(0x12FFFFFF),
            ),
        )
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .warmShadow(level = if (accentGlow) 2 else 1, cornerRadius = cornerRadius),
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
