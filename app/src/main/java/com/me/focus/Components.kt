package com.me.focus

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Locale

// ------------------------------------------------------------ formatting

fun fmt(m: Int): String = String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60)

fun dur(ms: Long): String {
    val m = ms / 60_000L
    return if (m >= 60) "${m / 60}h ${String.format(Locale.ROOT, "%02d", m % 60)}m" else "${m}m"
}

fun durMin(minutes: Int): String = dur(minutes * 60_000L)

/** a running clock such as 01:23:45 */
fun hms(ms: Long): String {
    val s = maxOf(0L, ms) / 1000L
    return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
}

// ------------------------------------------------------------ time

/** a clock value (epoch millis) that refreshes itself every [intervalMs] */
@Composable
fun rememberClock(intervalMs: Long): State<Long> = produceState(System.currentTimeMillis(), intervalMs) {
    while (true) {
        value = System.currentTimeMillis()
        delay(intervalMs)
    }
}

// ------------------------------------------------------------ layout pieces

/** the one card style used everywhere: flat surface, 1dp outline, 16dp radius */
@Composable
fun PaceCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    contentPadding: Dp = Space.m,
    spacing: Dp = Space.s,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content
        )
    }
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, action: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (action != null) action()
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = Space.s)
    )
}

@Composable
fun Caption(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
fun StatBlock(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun CategoryTag(category: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(categoryColor(category)))
        Spacer(Modifier.width(Space.s))
        Text(category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ProgressLine(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(450), label = "progress")
    LinearProgressIndicator(
        progress = { shown },
        modifier = modifier.fillMaxWidth(),
        color = color,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    )
}

/** a centred label chip used for every single-choice option in the app */
@Composable
fun ChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    onClick: () -> Unit
) {
    val colors = if (accent != null) {
        FilterChipDefaults.filterChipColors(
            selectedContainerColor = accent.copy(alpha = 0.18f),
            selectedLabelColor = accent
        )
    } else {
        FilterChipDefaults.filterChipColors()
    }
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1) },
        modifier = modifier,
        colors = colors
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** label, a value, and minus/plus buttons: the app's replacement for typing numbers */
@Composable
fun StepperRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = onMinus, contentPadding = PaddingValues(horizontal = Space.m)) { Text("-") }
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(88.dp)
        )
        FilledTonalButton(onClick = onPlus, contentPadding = PaddingValues(horizontal = Space.m)) { Text("+") }
    }
}

@Composable
fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

// ------------------------------------------------------------ charts

/** how the day so far splits between the factors, shown against the awake window */
@Composable
fun FactorStrip(parts: List<Pair<String, Long>>, windowMs: Long) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val segments = parts.map { Pair(it.second, categoryColor(it.first)) }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(24.dp)
            .clip(MaterialTheme.shapes.small)
    ) {
        drawRect(track)
        val total = maxOf(windowMs, segments.sumOf { it.first }, 1L).toFloat()
        var x = 0f
        segments.forEach { seg ->
            val w = size.width * seg.first / total
            if (w > 0f) drawRect(seg.second, topLeft = Offset(x, 0f), size = Size(w, size.height))
            x += w
        }
    }
}

/** small coloured legend for the factors */
@Composable
fun FactorLegend() {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        FACTORS.forEach { CategoryTag(it) }
    }
}

/**
 * One bar per day, coloured against the goal, with a dashed goal line.
 * With [onSelect] the bars can be tapped, and [selected] is highlighted.
 */
@Composable
fun BarChart(
    bars: List<DayBar>,
    goal: Int,
    modifier: Modifier = Modifier,
    selected: Int? = null,
    onSelect: ((Int) -> Unit)? = null
) {
    val pace = LocalPaceColors.current
    val stub = MaterialTheme.colorScheme.surfaceContainerHighest
    val goalLine = MaterialTheme.colorScheme.outline
    val highlight = MaterialTheme.colorScheme.primary
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val grow by animateFloatAsState(if (started) 1f else 0f, tween(500), label = "bars")
    val select by rememberUpdatedState(onSelect)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(140.dp)
            .pointerInput(bars.size) {
                detectTapGestures { pos ->
                    val cb = select
                    if (cb != null && bars.isNotEmpty()) {
                        cb((pos.x / size.width * bars.size).toInt().coerceIn(0, bars.size - 1))
                    }
                }
            }
    ) {
        val n = bars.size
        if (n == 0) return@Canvas
        val gap = (if (n > 10) 2.dp else 8.dp).toPx()
        val bw = (size.width - gap * (n - 1)) / n
        val minH = 3.dp.toPx()
        if (selected != null && selected in 0 until n) {
            drawRoundRect(
                highlight.copy(alpha = 0.16f),
                topLeft = Offset(selected * (bw + gap) - gap / 2f, 0f),
                size = Size(bw + gap, size.height),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
        }
        bars.forEachIndexed { i, bar ->
            val pct = bar.pct
            val h = if (pct == null) minH else maxOf(minH, size.height * pct / 100f * grow)
            val color = when {
                pct == null -> stub
                pct >= goal -> pace.good
                pct >= 50 -> pace.warn
                else -> pace.bad
            }
            drawRoundRect(
                color,
                topLeft = Offset(i * (bw + gap), size.height - h),
                size = Size(bw, h),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
        }
        val gy = size.height * (1f - goal / 100f)
        drawLine(
            goalLine,
            Offset(0f, gy),
            Offset(size.width, gy),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
        )
    }
}

// ------------------------------------------------------------ navigation glyphs

/** simple outline icons drawn in code so the app needs no icon library */
@Composable
fun NavGlyph(kind: Int) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        val stroke = Stroke(width = 2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            0 -> { // today: calendar
                drawRoundRect(color, Offset(4f * u, 5f * u), Size(16f * u, 15f * u), CornerRadius(3f * u), style = stroke)
                drawLine(color, Offset(4f * u, 10f * u), Offset(20f * u, 10f * u), 2f * u, StrokeCap.Round)
                drawLine(color, Offset(8f * u, 3f * u), Offset(8f * u, 7f * u), 2f * u, StrokeCap.Round)
                drawLine(color, Offset(16f * u, 3f * u), Offset(16f * u, 7f * u), 2f * u, StrokeCap.Round)
            }
            1 -> { // plan: list
                drawLine(color, Offset(9f * u, 7f * u), Offset(20f * u, 7f * u), 2f * u, StrokeCap.Round)
                drawLine(color, Offset(9f * u, 12f * u), Offset(20f * u, 12f * u), 2f * u, StrokeCap.Round)
                drawLine(color, Offset(9f * u, 17f * u), Offset(20f * u, 17f * u), 2f * u, StrokeCap.Round)
                drawCircle(color, 1.4f * u, Offset(4.5f * u, 7f * u))
                drawCircle(color, 1.4f * u, Offset(4.5f * u, 12f * u))
                drawCircle(color, 1.4f * u, Offset(4.5f * u, 17f * u))
            }
            2 -> { // timer
                drawCircle(color, 8f * u, Offset(12f * u, 13f * u), style = stroke)
                drawLine(color, Offset(12f * u, 13f * u), Offset(12f * u, 9f * u), 2f * u, StrokeCap.Round)
                drawLine(color, Offset(10f * u, 3f * u), Offset(14f * u, 3f * u), 2f * u, StrokeCap.Round)
            }
            3 -> { // usage: phone
                drawRoundRect(color, Offset(7f * u, 3f * u), Size(10f * u, 18f * u), CornerRadius(2.5f * u), style = stroke)
                drawLine(color, Offset(10.5f * u, 17.5f * u), Offset(13.5f * u, 17.5f * u), 2f * u, StrokeCap.Round)
            }
            else -> { // stats: bars
                drawLine(color, Offset(6f * u, 20f * u), Offset(6f * u, 13f * u), 3f * u, StrokeCap.Round)
                drawLine(color, Offset(12f * u, 20f * u), Offset(12f * u, 5f * u), 3f * u, StrokeCap.Round)
                drawLine(color, Offset(18f * u, 20f * u), Offset(18f * u, 10f * u), 3f * u, StrokeCap.Round)
            }
        }
    }
}

// ------------------------------------------------------------ appearance

/** a small mock of the app in one palette, so the choice can be judged before it is applied */
@Composable
fun PalettePreview(def: PaletteDef, dark: Boolean, pureBlack: Boolean, selected: Boolean, onClick: () -> Unit) {
    val t = tonesFor(def, dark, pureBlack)
    val shape = MaterialTheme.shapes.large
    val borderWidth by animateDpAsState(if (selected) 2.dp else 1.dp, tween(200), label = "paletteBorder")
    val borderColor by animateColorAsState(
        if (selected) t.accent else t.outlineVariant,
        tween(200),
        label = "paletteBorderColor"
    )
    Column(
        Modifier
            .width(128.dp)
            .clip(shape)
            .background(t.bg)
            .border(borderWidth, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(t.accent))
            Box(Modifier.size(14.dp).clip(CircleShape).background(lerp(t.bg, t.accent, 0.35f)))
            Box(Modifier.size(14.dp).clip(CircleShape).background(t.highest))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(t.highest)
        ) {
            Box(Modifier.fillMaxWidth(0.62f).fillMaxHeight().background(t.accent))
        }
        Column {
            Text(def.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = t.text)
            Text(
                if (selected) "Selected" else "Tap to use",
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) t.accent else t.textVariant
            )
        }
    }
}
