package com.antigem.mt5control

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Brand
// ---------------------------------------------------------------------------

/** 24dp vermilion seal containing the character 紅. The only ornament. */
@Composable
fun SealMark(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    textSize: TextUnit? = null,
    background: Color = CrimsonPalette.Crimson,
) {
    val radius = size * 0.25f
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "紅",
            color = CrimsonPalette.TextPrimary,
            fontSize = textSize ?: (size.value * 0.54f).sp,
            lineHeight = (size.value * 0.62f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** Seal + tracked KURENAI wordmark + optional tiny subtitle. */
@Composable
fun KurenaiWordmark(
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    sealSize: Dp = 24.dp,
    onClick: (() -> Unit)? = null,
) {
    val rowModifier = if (onClick != null) {
        modifier.pressScale(haptic = false, onClick = onClick)
    } else {
        modifier
    }
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SealMark(size = sealSize)
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = "KURENAI",
                style = MtType.titleMd.copy(
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    lineHeight = 15.sp,
                    letterSpacing = 0.18.em,
                ),
                color = CrimsonPalette.TextPrimary,
                maxLines = 1,
                softWrap = false,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle.uppercase(),
                    style = MtType.caption.copy(
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        letterSpacing = 0.14.em,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Layout primitives
// ---------------------------------------------------------------------------

/** Eyebrow + title + optional count + optional trailing action. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    count: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!eyebrow.isNullOrBlank()) {
                Text(
                    text = eyebrow.uppercase(),
                    style = MtType.labelEyebrow,
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MtType.titleLg,
                    color = CrimsonPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!count.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = count,
                        style = MtType.numericXs.copy(fontWeight = FontWeight.Medium),
                        color = CrimsonPalette.TextMuted,
                        maxLines = 1,
                    )
                }
            }
        }
        if (action != null) {
            Spacer(modifier = Modifier.width(8.dp))
            action()
        }
    }
}

/** Compact stat tile: eyebrow, mono value, optional sub line. */
@Composable
fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
    valueColor: Color = CrimsonPalette.TextPrimary,
    accent: Color? = null,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    val base = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(CrimsonPalette.Ink2)
        .border(1.dp, CrimsonPalette.Hairline, shape)
    val clickable = if (onClick != null) {
        base.pressScale(haptic = false, onClick = onClick)
    } else {
        base
    }
    Column(
        modifier = clickable.padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (accent != null) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = label.uppercase(),
                style = MtType.labelEyebrow.copy(fontSize = 9.sp, lineHeight = 11.sp),
                color = CrimsonPalette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MtType.numericLg.copy(fontSize = 17.sp, lineHeight = 21.sp),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!sub.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = sub,
                style = MtType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp),
                color = CrimsonPalette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Database-like compact row with leading/trailing slots. */
@Composable
fun DenseRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val base = modifier
        .fillMaxWidth()
        .then(
            if (onClick != null) {
                Modifier.pressScale(haptic = false, onClick = onClick)
            } else {
                Modifier
            },
        )
        .padding(horizontal = 12.dp, vertical = 10.dp)
    Row(
        modifier = base,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(modifier = Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MtType.titleMd,
                color = CrimsonPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MtType.bodySm,
                    color = CrimsonPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(10.dp))
            trailing()
        }
    }
}

// ---------------------------------------------------------------------------
// Inputs & filters
// ---------------------------------------------------------------------------

/** Compact 32dp segmented control: Ink2 container, active Ink3 + vermilion. */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: (T) -> String = { it.toString() },
    height: Dp = 32.dp,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(CrimsonPalette.Ink2)
            .border(1.dp, CrimsonPalette.Hairline, shape)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val innerShape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(innerShape)
                    .background(if (isSelected) CrimsonPalette.Ink3 else Color.Transparent)
                    .then(
                        if (isSelected) {
                            Modifier.border(1.dp, Color(0x33E5484D), innerShape)
                        } else {
                            Modifier
                        },
                    )
                    .pressScale(haptic = true, onClick = { onSelect(option) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label(option),
                    style = MtType.buttonMd.copy(
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (isSelected) CrimsonPalette.Crimson else CrimsonPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Compact sticky search field with magnifier, clear button and focus ring. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search",
    onClear: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val borderColor = if (focused) CrimsonPalette.Crimson else CrimsonPalette.Hairline
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(shape)
            .background(CrimsonPalette.Ink3)
            .border(if (focused) 1.5.dp else 1.dp, borderColor, shape)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(modifier = Modifier.size(14.dp)) {
            val stroke = 1.5.dp.toPx()
            val r = size.minDimension * 0.34f
            val c = Offset(size.width * 0.42f, size.height * 0.42f)
            drawCircle(
                color = CrimsonPalette.TextMuted,
                radius = r,
                center = c,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
            )
            drawLine(
                color = CrimsonPalette.TextMuted,
                start = Offset(c.x + r * 0.72f, c.y + r * 0.72f),
                end = Offset(size.width * 0.94f, size.height * 0.94f),
                strokeWidth = stroke,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MtType.bodyMd,
                    color = CrimsonPalette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MtType.bodyMd.copy(color = CrimsonPalette.TextPrimary),
                cursorBrush = SolidColor(CrimsonPalette.Crimson),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) {
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .pressScale(haptic = false) {
                        if (onClear != null) onClear() else onValueChange("")
                    },
                contentAlignment = Alignment.Center,
            ) {
                CloseXIcon(color = CrimsonPalette.TextSecondary, size = 13.dp)
            }
        }
    }
}

data class ChipOption<T>(val value: T, val label: String)

/** Horizontally scrolling pill chip rail. Selected = vermilion text + border. */
@Composable
fun <T> FilterChipRow(
    options: List<ChipOption<T>>,
    selected: Set<T>,
    onToggle: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val isSelected = option.value in selected
            val shape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .height(28.dp)
                    .clip(shape)
                    .background(if (isSelected) CrimsonPalette.CrimsonSoft else CrimsonPalette.Ink2)
                    .border(
                        1.dp,
                        if (isSelected) Color(0x88E5484D) else CrimsonPalette.Hairline,
                        shape,
                    )
                    .pressScale(haptic = true, onClick = { onToggle(option.value) })
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    style = MtType.labelChip.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (isSelected) CrimsonPalette.Crimson else CrimsonPalette.TextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Bottom sheet with drag handle, scrim fade and slide-up motion. */
@Composable
fun FilterSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
    onApply: (() -> Unit)? = null,
    applyLabel: String = "Apply",
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduced = rememberReducedMotion()
    val density = LocalDensity.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = if (reduced) KurenaiMotion.fastTween() else KurenaiMotion.springStandard,
        label = "sheetReveal",
    )
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000).copy(alpha = 0.6f * progress))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            Surface(
                modifier = modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = if (reduced) 0f else (1f - progress) * with(density) { 64.dp.toPx() }
                        alpha = if (reduced) 1f else progress.coerceIn(0f, 1f)
                    },
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                color = Color(0xFF15151A),
                border = BorderStroke(1.dp, CrimsonPalette.Hairline),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SheetHandle()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = title,
                            style = MtType.titleLg.copy(fontSize = 15.sp),
                            color = CrimsonPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (onClear != null) {
                            Text(
                                text = "Clear all",
                                style = MtType.buttonMd.copy(fontSize = 11.sp),
                                color = CrimsonPalette.Crimson,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .pressScale(haptic = true, onClick = onClear)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 2.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = content,
                    )
                    if (onApply != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        PrimaryButton(
                            text = applyLabel,
                            onClick = onApply,
                            modifier = Modifier.fillMaxWidth(),
                            height = 42.dp,
                        )
                    }
                }
            }
        }
    }
}

/** Grouped section label inside [FilterSheet]. */
@Composable
fun FilterSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(),
            style = MtType.labelEyebrow,
            color = CrimsonPalette.TextMuted,
        )
        Spacer(modifier = Modifier.height(6.dp))
        content()
    }
}

/** One short line + optional action, compact card. */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CrimsonPalette.Ink2)
            .border(1.dp, CrimsonPalette.Hairline, shape)
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Text(
            text = title,
            style = MtType.bodyLg.copy(fontWeight = FontWeight.SemiBold),
            color = CrimsonPalette.TextPrimary,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MtType.bodySm,
                color = CrimsonPalette.TextSecondary,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlineButton(
                text = actionLabel,
                onClick = onAction,
                height = 36.dp,
                modifier = Modifier.widthIn(min = 120.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Buttons & actions
// ---------------------------------------------------------------------------

/** Solid vermilion primary button, 10dp radius, 40dp tall by default. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 40.dp,
    haptic: Boolean = false,
    leadingIcon: (@Composable (Color) -> Unit)? = null,
) {
    val shape = RoundedCornerShape(10.dp)
    val bg = if (enabled) CrimsonPalette.Crimson else CrimsonPalette.Ink3
    val fg = if (enabled) Color.White else CrimsonPalette.TextMuted
    Row(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(bg)
            .pressScale(enabled = enabled, haptic = haptic, onClick = onClick)
            .semantics {
                role = Role.Button
                if (!enabled) {
                    // Disabled state is conveyed by colour + click behaviour.
                }
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leadingIcon != null) {
            leadingIcon(fg)
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MtType.buttonLg,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Hairline outline button on ink. */
@Composable
fun OutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 40.dp,
    accent: Color = CrimsonPalette.TextPrimary,
    container: Color = Color.Transparent,
    haptic: Boolean = false,
    leadingIcon: (@Composable (Color) -> Unit)? = null,
) {
    val shape = RoundedCornerShape(10.dp)
    val borderColor = when {
        !enabled -> CrimsonPalette.Hairline
        accent == CrimsonPalette.TextPrimary -> CrimsonPalette.GlassBorderStrong
        else -> accent.copy(alpha = 0.55f)
    }
    val fg = if (enabled) accent else CrimsonPalette.TextMuted
    Row(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(container)
            .border(1.dp, borderColor, shape)
            .pressScale(enabled = enabled, haptic = haptic, onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leadingIcon != null) {
            leadingIcon(fg)
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MtType.buttonMd,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 30dp square icon action (44dp touch box) with optional unread badge. */
@Composable
fun IconAction(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
    active: Boolean = false,
    size: Dp = 30.dp,
    tint: Color = CrimsonPalette.TextSecondary,
    icon: @Composable (Color) -> Unit,
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .size(width = 40.dp, height = 44.dp)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(if (active) CrimsonPalette.CrimsonSoft else CrimsonPalette.Ink2)
                .border(
                    1.dp,
                    if (active) Color(0x66E5484D) else CrimsonPalette.Hairline,
                    shape,
                )
                .pressScale(haptic = true, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            icon(if (active) CrimsonPalette.Crimson else tint)
        }
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 3.dp)
                    .height(14.dp)
                    .widthIn(min = 14.dp)
                    .clip(CircleShape)
                    .background(CrimsonPalette.Crimson)
                    .padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                    style = MtType.labelChip.copy(fontSize = 8.sp, lineHeight = 10.sp),
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Copy-to-clipboard button that morphs to a check + "Copied". */
@Composable
fun CopyButton(
    text: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    onCopied: (() -> Unit)? = null,
) {
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1400L)
            copied = false
        }
    }
    val shape = RoundedCornerShape(8.dp)
    val fg = if (copied) CrimsonPalette.Emerald else CrimsonPalette.TextSecondary
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(shape)
            .background(if (copied) CrimsonPalette.EmeraldContainer else CrimsonPalette.Ink3)
            .border(
                1.dp,
                if (copied) Color(0x402FBF71) else CrimsonPalette.Hairline,
                shape,
            )
            .pressScale(haptic = true) {
                clipboard.setText(AnnotatedString(text))
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                copied = true
                onCopied?.invoke()
                scope.launch { /* keep coroutine scope alive for the reset */ }
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (copied) {
            CheckIcon(color = fg, size = 13.dp)
            Spacer(modifier = Modifier.width(4.dp))
            Text("Copied", style = MtType.labelChip, color = fg, maxLines = 1)
        } else {
            CopyIcon(color = fg, size = 13.dp)
            if (!label.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(label, style = MtType.labelChip, color = fg, maxLines = 1)
            }
        }
    }
}

/** 36x4dp drag handle for sheets. */
@Composable
fun SheetHandle(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(width = 36.dp, height = 4.dp)
            .clip(CircleShape)
            .background(CrimsonPalette.GlassBorderStrong),
    )
}

// ---------------------------------------------------------------------------
// Quick actions sheet
// ---------------------------------------------------------------------------

/** Top-bar quick action / jump sheet: bot start-stop, tabs, recent events. */
@Composable
fun QuickActionSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onSelectTab: (NavTab) -> Unit,
    onShowMessage: (String) -> Unit = {},
    onReplayOnboarding: (() -> Unit)? = null,
) {
    if (!visible) return
    val context = LocalContext.current
    val ui by ControlStore.ui.collectAsState()
    val botState by BotStore.state.collectAsState()
    val botRun by BotController.state.collectAsState()
    var query by remember { mutableStateOf("") }

    val activeBot = remember(botState) {
        botState.activeBotId?.let { id -> botState.bots.firstOrNull { it.id == id } }
            ?: botState.bots.firstOrNull()
    }
    val botName = activeBot?.name ?: "MT5 Control"
    val botMeta = activeBot?.let { "${it.symbol} · ${it.period}" } ?: "EURUSD · H1"
    val phase = botRun.run.phase
    val running = phase == BotPhase.RUNNING || phase == BotPhase.STARTING || phase == BotPhase.ATTACHING

    val tabs = listOf(
        NavTab.DESK to "Desk",
        NavTab.MARKET to "Market",
        NavTab.CHARTS to "Charts",
        NavTab.BOTS to "Bots",
        NavTab.JOBS to "Jobs",
        NavTab.SETUP to "Setup",
    )
    val filteredTabs = remember(query) {
        val q = query.trim()
        if (q.isEmpty()) tabs else tabs.filter { it.second.contains(q, ignoreCase = true) }
    }

    FilterSheet(
        title = "Quick actions",
        onDismiss = onDismiss,
    ) {
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Jump to a tab…",
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CrimsonPalette.Ink2)
                .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(12.dp))
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ACTIVE BOT",
                        style = MtType.labelEyebrow,
                        color = CrimsonPalette.TextMuted,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = botName,
                        style = MtType.titleMd,
                        color = CrimsonPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$botMeta · ${phase.name.lowercase().replaceFirstChar { it.uppercase() }}",
                        style = MtType.caption,
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 1,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                if (running) {
                    OutlineButton(
                        text = "Stop",
                        onClick = {
                            BotController.stop(context).fold(
                                onSuccess = { onShowMessage("Bot stopped") },
                                onFailure = { onShowMessage(it.message ?: "Stop failed") },
                            )
                        },
                        accent = CrimsonPalette.LossRed,
                        container = CrimsonPalette.LossContainer,
                        height = 36.dp,
                    )
                } else {
                    PrimaryButton(
                        text = "Start bot",
                        onClick = {
                            val bot = activeBot ?: defaultSeedBot(context)
                            BotController.start(context, bot).fold(
                                onSuccess = { onShowMessage("Starting $botName") },
                                onFailure = { onShowMessage(it.message ?: "Start failed") },
                            )
                        },
                        height = 36.dp,
                        haptic = true,
                    )
                }
            }
        }

        FilterSection(title = "Jump to") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CrimsonPalette.Ink2)
                    .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(12.dp)),
            ) {
                if (filteredTabs.isEmpty()) {
                    Text(
                        text = "No tabs match \"$query\".",
                        style = MtType.bodySm,
                        color = CrimsonPalette.TextSecondary,
                        modifier = Modifier.padding(12.dp),
                    )
                } else {
                    filteredTabs.forEachIndexed { idx, (tab, label) ->
                        DenseRow(
                            title = label,
                            leading = {
                                when (tab) {
                                    NavTab.DESK -> DeskGridIcon(color = CrimsonPalette.TextSecondary, size = 16.dp)
                                    NavTab.MARKET -> MarketChartIcon(color = CrimsonPalette.TextSecondary, size = 16.dp)
                                    NavTab.CHARTS -> ChartsCandlesIcon(color = CrimsonPalette.TextSecondary, size = 16.dp)
                                    NavTab.BOTS -> BotIcon(color = CrimsonPalette.TextSecondary, size = 16.dp)
                                    NavTab.JOBS -> JobsDocIcon(color = CrimsonPalette.TextSecondary, size = 16.dp)
                                    NavTab.SETUP -> SetupChecklistIcon(color = CrimsonPalette.TextSecondary, size = 16.dp)
                                }
                            },
                            onClick = {
                                onSelectTab(tab)
                                onDismiss()
                            },
                        )
                        if (idx < filteredTabs.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 38.dp)
                                    .height(1.dp)
                                    .background(CrimsonPalette.Hairline),
                            )
                        }
                    }
                }
            }
        }

        val recent = ui.events.asReversed().take(3)
        if (recent.isNotEmpty()) {
            FilterSection(title = "Recent") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    recent.forEach { ev ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (ev.ts > 0L) fmtTime(ev.ts) else "--:--:--",
                                style = MtType.numericXs,
                                color = CrimsonPalette.TextMuted,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = ev.msg,
                                style = MtType.bodySm,
                                color = if (ev.level == "warn") CrimsonPalette.Amber else CrimsonPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (onReplayOnboarding != null) {
            OutlineButton(
                text = "Replay tour",
                onClick = {
                    onDismiss()
                    onReplayOnboarding()
                },
                modifier = Modifier.fillMaxWidth(),
                height = 38.dp,
            )
        }
    }
}

internal fun defaultSeedBot(context: Context): BotInstance {
    val template = BotCatalog.template("crimson_trend")
    return BotInstance(
        id = "mt5_control",
        templateId = "crimson_trend",
        name = "MT5 Control",
        expertName = BotCatalog.BUILTIN_EXPERT,
        symbol = "EURUSD",
        period = "H1",
        params = template?.defaultParams ?: emptyMap(),
        accountId = "",
        updatedAt = System.currentTimeMillis(),
    )
}

// ---------------------------------------------------------------------------
// First-run onboarding
// ---------------------------------------------------------------------------

private const val ONBOARDING_PREFS = "mt5_control"
internal const val ONBOARDING_DONE_KEY = "onboarding_done_v1"

internal fun isOnboardingDone(context: Context): Boolean {
    return try {
        context.applicationContext
            .getSharedPreferences(ONBOARDING_PREFS, Context.MODE_PRIVATE)
            .getBoolean(ONBOARDING_DONE_KEY, false)
    } catch (_: Exception) {
        false
    }
}

internal fun markOnboardingDone(context: Context) {
    try {
        context.applicationContext
            .getSharedPreferences(ONBOARDING_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(ONBOARDING_DONE_KEY, true)
            .apply()
    } catch (_: Exception) {
        // Non-fatal: onboarding will simply show again next launch.
    }
}

/**
 * Compact 4-step first-run tour: terminal, account, bot, charts + Kronos.
 * Persists `onboarding_done_v1` on Skip or Finish.
 */
@Composable
fun OnboardingOverlay(
    visible: Boolean,
    onFinish: () -> Unit,
    onOpenSetup: () -> Unit = {},
    onOpenCharts: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
) {
    if (!visible) return
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val runtime by RuntimeManager.state.collectAsState()
    val ui by ControlStore.ui.collectAsState()
    val botState by BotStore.state.collectAsState()
    val botRun by BotController.state.collectAsState()

    var step by remember { mutableStateOf(0) }
    var finishing by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }

    val totalSteps = 4
    val reduced = rememberReducedMotion()
    val finishScale by animateFloatAsState(
        targetValue = if (finishing) 1f else 0.55f,
        animationSpec = if (reduced) KurenaiMotion.fastTween() else KurenaiMotion.springSnappy,
        label = "finishStamp",
    )
    val finishAlpha by animateFloatAsState(
        targetValue = if (finishing) 1f else 0f,
        animationSpec = KurenaiMotion.fastTween(),
        label = "finishStampAlpha",
    )

    LaunchedEffect(finishing) {
        if (finishing) {
            delay(620L)
            markOnboardingDone(context)
            onFinish()
        }
    }

    fun advance() {
        hint = null
        if (step < totalSteps - 1) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            step += 1
        } else {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            finishing = true
        }
    }

    fun skip() {
        markOnboardingDone(context)
        onFinish()
    }

    val activeBot = remember(botState) {
        botState.activeBotId?.let { id -> botState.bots.firstOrNull { it.id == id } }
            ?: botState.bots.firstOrNull()
    }
    val botLabel = activeBot?.let { "${it.symbol} · ${it.period}" } ?: "EURUSD · H1"
    val botPhase = botRun.run.phase
    val botActive = botPhase == BotPhase.RUNNING || botPhase == BotPhase.STARTING || botPhase == BotPhase.ATTACHING
    val activeProfile = remember(runtime) {
        val selected = runtime.selectedBroker
        runtime.brokerProfiles.firstOrNull { it.id == selected } ?: runtime.brokerProfiles.firstOrNull()
    }
    val accountReady = activeProfile != null || ui.online

    Dialog(
        onDismissRequest = { if (!finishing) skip() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CrimsonPalette.Obsidian)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp),
                shape = RoundedCornerShape(16.dp),
                color = CrimsonPalette.Ink2,
                border = BorderStroke(1.dp, CrimsonPalette.Hairline),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Top chrome: step counter + close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${step + 1} OF $totalSteps",
                            style = MtType.labelEyebrow,
                            color = CrimsonPalette.Crimson,
                        )
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(9.dp))
                                .pressScale(haptic = true, onClick = { if (!finishing) skip() }),
                            contentAlignment = Alignment.Center,
                        ) {
                            CloseXIcon(color = CrimsonPalette.TextSecondary, size = 14.dp)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    // Step dots
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (i in 0 until totalSteps) {
                            Box(
                                modifier = Modifier
                                    .height(5.dp)
                                    .width(if (i == step) 18.dp else 5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            i == step -> CrimsonPalette.Crimson
                                            i < step -> CrimsonPalette.TextSecondary
                                            else -> CrimsonPalette.GlassBorderStrong
                                        },
                                    ),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    // Progress bar 2dp
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(CrimsonPalette.Ink3),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((step + 1).toFloat() / totalSteps)
                                .height(2.dp)
                                .background(CrimsonPalette.Crimson),
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))

                    if (finishing) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .graphicsLayer {
                                        scaleX = finishScale
                                        scaleY = finishScale
                                        alpha = finishAlpha
                                    }
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(CrimsonPalette.Crimson),
                                contentAlignment = Alignment.Center,
                            ) {
                                CheckIcon(color = CrimsonPalette.TextPrimary, size = 30.dp)
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Desk ready",
                                style = MtType.titleLg,
                                color = CrimsonPalette.TextPrimary,
                            )
                        }
                    } else {
                        when (step) {
                            0 -> {
                                SealMark(size = 30.dp)
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Your trading desk, always on",
                                    style = MtType.headlineMd,
                                    color = CrimsonPalette.TextPrimary,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Kurenai runs MT5 on this phone. Checking the terminal…",
                                    style = MtType.bodyMd,
                                    color = CrimsonPalette.TextSecondary,
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                OnboardingStatusRow(
                                    ready = runtime.runtimeReady || runtime.runtimeRunning,
                                    title = when {
                                        runtime.runtimeRunning -> "Terminal running"
                                        runtime.runtimeReady -> "Runtime ready"
                                        runtime.initializing -> "Initializing… ${(runtime.initProgress.coerceIn(0f, 1f) * 100).toInt()}%"
                                        runtime.downloadingInstaller -> "Downloading installer… ${(runtime.downloadProgress.coerceIn(0f, 1f) * 100).toInt()}%"
                                        else -> "Runtime not initialized"
                                    },
                                    subtitle = runtime.statusMessage ?: runtime.errorMessage,
                                    warn = runtime.initializing || runtime.downloadingInstaller,
                                )
                                hint?.let {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(it, style = MtType.caption, color = CrimsonPalette.Amber)
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                PrimaryButton(
                                    text = if (runtime.runtimeReady || runtime.runtimeRunning) "Continue" else "Start terminal",
                                    onClick = {
                                        if (runtime.runtimeReady || runtime.runtimeRunning) {
                                            advance()
                                        } else {
                                            val ok = RuntimeManager.launchMt5Terminal(context)
                                            if (ok) {
                                                hint = "Terminal starting…"
                                                advance()
                                            } else {
                                                hint = "Runtime not ready yet — open Setup to initialize."
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 40.dp,
                                    haptic = true,
                                )
                                if (!runtime.runtimeReady && !runtime.runtimeRunning) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Open Setup",
                                        style = MtType.buttonMd.copy(fontSize = 11.sp),
                                        color = CrimsonPalette.Crimson,
                                        modifier = Modifier
                                            .align(Alignment.CenterHorizontally)
                                            .clip(RoundedCornerShape(8.dp))
                                            .pressScale(haptic = true, onClick = {
                                                onOpenSetup()
                                            })
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                    )
                                }
                            }
                            1 -> {
                                Text(
                                    text = "One tap between broker accounts",
                                    style = MtType.headlineMd,
                                    color = CrimsonPalette.TextPrimary,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Keep broker profiles ready and switch without retyping credentials.",
                                    style = MtType.bodyMd,
                                    color = CrimsonPalette.TextSecondary,
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                OnboardingStatusRow(
                                    ready = accountReady,
                                    title = if (activeProfile != null) {
                                        activeProfile.name.ifBlank { "Broker profile" }
                                    } else if (ui.online) {
                                        "MT5 online"
                                    } else {
                                        "No broker profile yet"
                                    },
                                    subtitle = when {
                                        activeProfile != null && activeProfile.login.isNotBlank() ->
                                            "${activeProfile.login} · ${activeProfile.server}"
                                        activeProfile != null && activeProfile.server.isNotBlank() -> activeProfile.server
                                        ui.online -> "Account ready"
                                        else -> "Add a profile in Setup to log in automatically."
                                    },
                                    warn = false,
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                PrimaryButton(
                                    text = "Continue",
                                    onClick = { advance() },
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 40.dp,
                                    haptic = true,
                                )
                                if (!accountReady) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Open Setup",
                                        style = MtType.buttonMd.copy(fontSize = 11.sp),
                                        color = CrimsonPalette.Crimson,
                                        modifier = Modifier
                                            .align(Alignment.CenterHorizontally)
                                            .clip(RoundedCornerShape(8.dp))
                                            .pressScale(haptic = true, onClick = { onOpenSetup() })
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                    )
                                }
                            }
                            2 -> {
                                Text(
                                    text = "Start the MT5 Control bot",
                                    style = MtType.headlineMd,
                                    color = CrimsonPalette.TextPrimary,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "The seeded preset is ready to run on your broker feed.",
                                    style = MtType.bodyMd,
                                    color = CrimsonPalette.TextSecondary,
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                OnboardingStatusRow(
                                    ready = botActive,
                                    title = "MT5 Control",
                                    subtitle = "$botLabel · Crimson Trend",
                                    warn = botPhase == BotPhase.STARTING || botPhase == BotPhase.ATTACHING,
                                )
                                hint?.let {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(it, style = MtType.caption, color = CrimsonPalette.Amber)
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                if (botActive) {
                                    PrimaryButton(
                                        text = "Continue",
                                        onClick = { advance() },
                                        modifier = Modifier.fillMaxWidth(),
                                        height = 40.dp,
                                        haptic = true,
                                    )
                                } else {
                                    PrimaryButton(
                                        text = "Start bot",
                                        onClick = {
                                            val bot = activeBot ?: defaultSeedBot(context)
                                            BotController.start(context, bot).fold(
                                                onSuccess = {
                                                    hint = "Starting bot…"
                                                },
                                                onFailure = { err ->
                                                    hint = err.message ?: "Could not start the bot."
                                                },
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        height = 40.dp,
                                        haptic = true,
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = "See the broker feed, then forecast it",
                                    style = MtType.headlineMd,
                                    color = CrimsonPalette.TextPrimary,
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OnboardingBullet("Realtime MT5 candles from your broker feed.")
                                Spacer(modifier = Modifier.height(6.dp))
                                OnboardingBullet("Kronos ghost candles + confidence cone, informational by default.")
                                Spacer(modifier = Modifier.height(14.dp))
                                PrimaryButton(
                                    text = "Finish",
                                    onClick = { advance() },
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 40.dp,
                                    haptic = true,
                                )
                            }
                        }

                        if (step < totalSteps - 1) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Skip",
                                style = MtType.buttonMd,
                                color = CrimsonPalette.TextMuted,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .clip(RoundedCornerShape(8.dp))
                                    .pressScale(haptic = false, onClick = { skip() })
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingStatusRow(
    ready: Boolean,
    title: String,
    subtitle: String?,
    warn: Boolean,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CrimsonPalette.Ink3)
            .border(1.dp, CrimsonPalette.Hairline, shape)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(
                    when {
                        ready -> CrimsonPalette.EmeraldContainer
                        warn -> Color(0x24F5A524)
                        else -> CrimsonPalette.Ink2
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (ready) {
                CheckIcon(color = CrimsonPalette.Emerald, size = 13.dp)
            } else {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (warn) CrimsonPalette.Amber else CrimsonPalette.TextMuted),
                )
            }
        }
        Spacer(modifier = Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MtType.bodyMd.copy(fontWeight = FontWeight.SemiBold),
                color = CrimsonPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MtType.caption,
                    color = CrimsonPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun OnboardingBullet(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(CrimsonPalette.Crimson),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MtType.bodyMd,
            color = CrimsonPalette.TextSecondary,
        )
    }
}
