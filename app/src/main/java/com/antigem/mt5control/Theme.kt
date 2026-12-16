package com.antigem.mt5control

import com.winlator.R
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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

@Immutable
data class MtColors(
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val divider: Color,
    val outlineStrong: Color,
    val dialogSurface: Color,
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

val LightMtColors = MtColors(
    ink = Color(0xFF1A1310),
    ink2 = Color(0xFF4A3B33),
    ink3 = Color(0xFF6E5C52),
    divider = Color(0xFFE8D9CD),
    outlineStrong = Color(0xFFC7B3A4),
    dialogSurface = Color(0xFFFFFDFB),
    primaryPressed = Color(0xFFA31F15),
    primaryGraphic = Color(0xFFE2402F),
    onPrimaryMuted = Color(0xFFFFE4DF),
    primaryPill = Color(0xFFD4382B),
    primaryFooter = Color(0xFFAD251A),
    secondaryDeep = Color(0xFFB04A0E),
    secondaryText = Color(0xFF8A3608),
    secondaryRailSeparator = Color(0xFFB84A0A),
    secondaryContainerBorder = Color(0xFFF5C49B),
    warning = Color(0xFF8A5400),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFEFC9),
    onWarningContainer = Color(0xFF3D2800),
    warningContainerBorder = Color(0xFFF0D9A6),
    profit = Color(0xFF0C7A43),
    onProfit = Color(0xFFFFFFFF),
    profitContainer = Color(0xFFDDF4E4),
    onProfitContainer = Color(0xFF063A1F),
    loss = Color(0xFFC22B1F),
    onLoss = Color(0xFFFFFFFF),
    lossContainer = Color(0xFFFFE1DA),
    onLossContainer = Color(0xFF5E0F08),
    successContainerBorder = Color(0xFFBFE5CD),
    errorContainerBorder = Color(0xFFF2B6AA),
    online = Color(0xFF0C7A43),
    onlineContainer = Color(0xFFDDF4E4),
    onOnlineContainer = Color(0xFF0C7A43),
    offline = Color(0xFF6E5C52),
    offlineContainer = Color(0xFFEADCCF),
    onOfflineContainer = Color(0xFF4A3B33),
    staleBadge = Color(0xFFFFF3E6),
    onStaleBadge = Color(0xFF4A3B33),
    paused = Color(0xFFF26A1B),
    pausedText = Color(0xFF8A3608),
    haltSurface = Color(0xFF3B120C),
    onHaltSurface = Color(0xFFFFE2DB),
    haltAccent = Color(0xFFFF7A66),
    haltMuted = Color(0xFFFFB8AA),
    haltTile = Color(0xFF5E2017),
    onHaltTile = Color(0xFFFFE2DB),
    haltOutline = Color(0xFF5C221A),
    haltDecorRing = Color(0xFF4E1A13),
    logBackground = Color(0xFF1A1310),
    logText = Color(0xFFF3E7DC),
    logMuted = Color(0xFFB7A79B),
    logGutter = Color(0xFF9C877A),
    logAccent = Color(0xFFFFB37A),
    logMeta = Color(0xFF9DB2A6),
    logDivider = Color(0xFF3A2E28),
    logOk = Color(0xFF8CE8B0),
    logOkBackground = Color(0xFF16382A),
    logError = Color(0xFFFF9A8A),
    logErrorBackground = Color(0xFF4A1B15),
    logWarning = Color(0xFFFFD08A),
    disabledContainer = Color(0xFFF4E9DF),
    onDisabled = Color(0xFF6E5C52),
    disabledOutline = Color(0xFFE8D9CD),
    warmShadow = Color(0xFF4A2816),
    dialogShadow = Color(0xFF140906),
)

val DarkMtColors = MtColors(
    ink = Color(0xFFF7EFE8),
    ink2 = Color(0xFFD3C2B7),
    ink3 = Color(0xFFB5A297),
    divider = Color(0xFF2E2520),
    outlineStrong = Color(0xFF8A7568),
    dialogSurface = Color(0xFF221C19),
    primaryPressed = Color(0xFFFF8A78),
    primaryGraphic = Color(0xFFFF6F5C),
    onPrimaryMuted = Color(0xFFFFDAD3),
    primaryPill = Color(0xFF7A1810),
    primaryFooter = Color(0xFF5E0F08),
    secondaryDeep = Color(0xFFFFA069),
    secondaryText = Color(0xFFFFB07A),
    secondaryRailSeparator = Color(0xFFB84A0A),
    secondaryContainerBorder = Color(0xFF7A3A12),
    warning = Color(0xFFF2B24A),
    onWarning = Color(0xFF3A2600),
    warningContainer = Color(0xFF4A3200),
    onWarningContainer = Color(0xFFFFE3B0),
    warningContainerBorder = Color(0xFF6B4A10),
    profit = Color(0xFF4CC98A),
    onProfit = Color(0xFF062B17),
    profitContainer = Color(0xFF0F3D25),
    onProfitContainer = Color(0xFFB7F2D0),
    loss = Color(0xFFFF6F5C),
    onLoss = Color(0xFF3B0C07),
    lossContainer = Color(0xFF5E0F08),
    onLossContainer = Color(0xFFFFDAD3),
    successContainerBorder = Color(0xFF1F5A38),
    errorContainerBorder = Color(0xFF7A2017),
    online = Color(0xFF4CC98A),
    onlineContainer = Color(0xFF0F3D25),
    onOnlineContainer = Color(0xFFB7F2D0),
    offline = Color(0xFFB5A297),
    offlineContainer = Color(0xFF2A221E),
    onOfflineContainer = Color(0xFFD3C2B7),
    staleBadge = Color(0xFF2A221E),
    onStaleBadge = Color(0xFFF7EFE8),
    paused = Color(0xFFFF8B45),
    pausedText = Color(0xFFFFB07A),
    haltSurface = Color(0xFF4A1710),
    onHaltSurface = Color(0xFFFFE2DB),
    haltAccent = Color(0xFFFF7A66),
    haltMuted = Color(0xFFFFB8AA),
    haltTile = Color(0xFF5E2017),
    onHaltTile = Color(0xFFFFE2DB),
    haltOutline = Color(0xFF6B2A20),
    haltDecorRing = Color(0xFF5E2017),
    logBackground = Color(0xFF0F0C0A),
    logText = Color(0xFFF3E7DC),
    logMuted = Color(0xFFB7A79B),
    logGutter = Color(0xFF9C877A),
    logAccent = Color(0xFFFFB37A),
    logMeta = Color(0xFF9DB2A6),
    logDivider = Color(0xFF3A2E28),
    logOk = Color(0xFF8CE8B0),
    logOkBackground = Color(0xFF16382A),
    logError = Color(0xFFFF9A8A),
    logErrorBackground = Color(0xFF4A1B15),
    logWarning = Color(0xFFFFD08A),
    disabledContainer = Color(0xFF2A221E),
    onDisabled = Color(0xFFB5A297),
    disabledOutline = Color(0xFF3A2E28),
    warmShadow = Color(0xFF000000),
    dialogShadow = Color(0xFF000000),
)

val DaylightDeskLightScheme: ColorScheme = lightColorScheme(
    background = Color(0xFFFAF3EC),
    onBackground = Color(0xFF1A1310),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1310),
    surfaceVariant = Color(0xFFF4E9DF),
    onSurfaceVariant = Color(0xFF4A3B33),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFDF8F3),
    surfaceContainerHigh = Color(0xFFF4E9DF),
    surfaceContainerHighest = Color(0xFFEADCCF),
    primary = Color(0xFFC22B1F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE1DA),
    onPrimaryContainer = Color(0xFF5E0F08),
    secondary = Color(0xFFF26A1B),
    onSecondary = Color(0xFF1F0D02),
    secondaryContainer = Color(0xFFFFE2CC),
    onSecondaryContainer = Color(0xFF4A1B03),
    tertiary = Color(0xFF8A5400),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFEFC9),
    onTertiaryContainer = Color(0xFF3D2800),
    error = Color(0xFFC22B1F),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE1DA),
    onErrorContainer = Color(0xFF5E0F08),
    outline = Color(0xFFE2D2C6),
    outlineVariant = Color(0xFFEADCCF),
    scrim = Color(0xFF1A1310),
    inverseSurface = Color(0xFF332721),
    inverseOnSurface = Color(0xFFFAF3EC),
    inversePrimary = Color(0xFFFF8A78),
    surfaceTint = Color(0xFFC22B1F),
)

val DaylightDeskDarkScheme: ColorScheme = darkColorScheme(
    background = Color(0xFF14100E),
    onBackground = Color(0xFFF7EFE8),
    surface = Color(0xFF1D1815),
    onSurface = Color(0xFFF7EFE8),
    surfaceVariant = Color(0xFF2A221E),
    onSurfaceVariant = Color(0xFFD3C2B7),
    surfaceContainerLowest = Color(0xFF0F0C0A),
    surfaceContainerLow = Color(0xFF1D1815),
    surfaceContainer = Color(0xFF221C19),
    surfaceContainerHigh = Color(0xFF2A221E),
    surfaceContainerHighest = Color(0xFF332924),
    primary = Color(0xFFFF6F5C),
    onPrimary = Color(0xFF3B0C07),
    primaryContainer = Color(0xFF6E150D),
    onPrimaryContainer = Color(0xFFFFDAD3),
    secondary = Color(0xFFFF8B45),
    onSecondary = Color(0xFF3A1603),
    secondaryContainer = Color(0xFF5A2606),
    onSecondaryContainer = Color(0xFFFFDCC5),
    tertiary = Color(0xFFF2B24A),
    onTertiary = Color(0xFF3A2600),
    tertiaryContainer = Color(0xFF4A3200),
    onTertiaryContainer = Color(0xFFFFE3B0),
    error = Color(0xFFFF6F5C),
    onError = Color(0xFF3B0C07),
    errorContainer = Color(0xFF5E0F08),
    onErrorContainer = Color(0xFFFFDAD3),
    outline = Color(0xFF4A3C34),
    outlineVariant = Color(0xFF332924),
    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFFF4E9DF),
    inverseOnSurface = Color(0xFF1A1310),
    inversePrimary = Color(0xFFC22B1F),
    surfaceTint = Color(0xFFFF6F5C),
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
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(13.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

val LocalMtColors = staticCompositionLocalOf { LightMtColors }

val MaterialTheme.mtColors: MtColors
    @Composable
    @ReadOnlyComposable
    get() = LocalMtColors.current

/**
 * Warm-tinted soft shadow per DESIGN.md §4.4 (never neutral grey/black M3 defaults).
 * Level 0 = none, 1 = raised card, 2 = hero/primary button, 3 = dialog.
 */
fun Modifier.warmShadow(level: Int, cornerRadius: Dp = 20.dp): Modifier = composed {
    if (level <= 0) return@composed this
    val mt = MaterialTheme.mtColors
    val baseColor = if (level >= 3) mt.dialogShadow else mt.warmShadow
    val baseAlpha = when (level) {
        1 -> 0.09f
        2 -> 0.16f
        else -> 0.28f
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
        // Outer soft halo
        drawRoundRect(
            color = baseColor.copy(alpha = baseAlpha * 0.35f),
            topLeft = Offset(-s * 0.4f, y * 0.55f),
            size = Size(size.width + s * 0.8f, size.height + s * 0.6f),
            cornerRadius = CornerRadius(r + s * 0.4f, r + s * 0.4f),
        )
        // Inner core shadow
        drawRoundRect(
            color = baseColor.copy(alpha = baseAlpha * 0.65f),
            topLeft = Offset(0f, y * 0.35f),
            size = Size(size.width, size.height + s * 0.25f),
            cornerRadius = CornerRadius(r, r),
        )
    }
}

@Composable
fun Mt5ControlTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) DaylightDeskDarkScheme else DaylightDeskLightScheme
    val mt = if (darkTheme) DarkMtColors else LightMtColors
    CompositionLocalProvider(LocalMtColors provides mt) {
        MaterialTheme(
            colorScheme = scheme,
            typography = MtTypography,
            shapes = MtShapes,
            content = content,
        )
    }
}
