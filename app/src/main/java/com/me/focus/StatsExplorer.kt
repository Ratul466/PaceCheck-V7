package com.me.focus

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private const val WINDOW_DAYS = 30L

/**
 * The day-by-day part of the Stats tab: a graph of up to 30 days, a slider over the whole saved history,
 * previous / next day buttons, and the full detail of the chosen day. Tapping a bar also picks that day.
 */
@Composable
fun DayExplorer(ctx: Context, store: Store, today: LocalDate, goal: Int) {
    val first = remember { store.historyStart().let { if (it.isAfter(today)) today else it } }
    var selectedEpoch by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    val firstEpoch = first.toEpochDay()
    val todayEpoch = today.toEpochDay()
    val picked = selectedEpoch.coerceIn(firstEpoch, todayEpoch)
    val selected = LocalDate.ofEpochDay(picked)

    // the graph shows up to 30 days around the chosen one, never past today or before the first saved day
    var end = minOf(today, selected.plusDays(WINDOW_DAYS / 2))
    var start = end.minusDays(WINDOW_DAYS - 1)
    if (start.isBefore(first)) {
        start = first
        end = minOf(today, first.plusDays(WINDOW_DAYS - 1))
    }
    val windowStart = start
    val windowEnd = end
    val bars = remember(windowStart, windowEnd, picked) {
        buildBars(store, windowStart, windowEnd, today, System.currentTimeMillis())
    }
    val selectedIndex = (picked - windowStart.toEpochDay()).toInt()
    val detail = remember(picked) { buildDayDetail(ctx, store, selected, System.currentTimeMillis()) }
    val colors = MaterialTheme.colorScheme
    val titleFormat = remember { DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()) }
    val axisFormat = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }

    PaceCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { selectedEpoch = picked - 1 }, enabled = picked > firstEpoch) { Text("Previous") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    selected.format(titleFormat),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                if (picked == todayEpoch) Caption("Today")
            }
            TextButton(onClick = { selectedEpoch = picked + 1 }, enabled = picked < todayEpoch) { Text("Next") }
        }
        BarChart(
            bars = bars,
            goal = goal,
            selected = if (selectedIndex in bars.indices) selectedIndex else null,
            onSelect = { i -> if (i in bars.indices) selectedEpoch = bars[i].date.toEpochDay() }
        )
        if (bars.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(bars.first().date.format(axisFormat), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Text(bars.last().date.format(axisFormat), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
        if (todayEpoch > firstEpoch) {
            Slider(
                value = picked.toFloat(),
                onValueChange = { selectedEpoch = it.roundToInt().toLong().coerceIn(firstEpoch, todayEpoch) },
                valueRange = firstEpoch.toFloat()..todayEpoch.toFloat()
            )
            Caption("Drag the slider or tap a bar to look at any day since ${first.format(axisFormat)}.")
        } else {
            Caption("Your history starts today. Come back tomorrow to compare days.")
        }
    }

    DayDetailCard(detail, goal)
}

@Composable
private fun DayDetailCard(d: DayDetail, goal: Int) {
    val colors = MaterialTheme.colorScheme
    val pace = LocalPaceColors.current
    PaceCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${d.type.label()} routine", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Caption(if (d.hasData) "Everything saved for this day" else "Nothing was tracked on this day")
            }
            val a = d.alignment
            Text(
                if (a == null) "--" else "$a%",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = pctColor(a, goal)
            )
        }
        if (d.hasData) {
            d.totals.filter { it.targetMs > 0L || it.actualMs > 0L }.forEach { f ->
                val over = f.budget && f.overMs > 0L
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f)) { CategoryTag(f.factor) }
                        Text(
                            if (f.targetMs > 0L) "${dur(f.actualMs)} of ${dur(f.targetMs)}" else dur(f.actualMs),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (over) pace.bad else colors.onSurface
                        )
                    }
                    if (f.targetMs > 0L) ProgressLine((f.pct / 100f).coerceIn(0f, 1f), if (over) pace.bad else categoryColor(f.factor))
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth()) {
                StatBlock("${d.tasksDone.size}", "Tasks done", Modifier.weight(1f))
                StatBlock(dur(d.studyAppMs), "Study apps", Modifier.weight(1f))
                StatBlock(dur(d.distraction.totalMs), "Distracted", Modifier.weight(1f))
            }
            if (d.tasksDone.isNotEmpty()) {
                val names = d.tasksDone.take(5).joinToString(", ") { it.name }
                val more = if (d.tasksDone.size > 5) " and ${d.tasksDone.size - 5} more" else ""
                Caption("Done: $names$more.")
            }
            if (d.studyApps.isNotEmpty()) {
                Caption("Study apps: " + d.studyApps.joinToString(", ") { "${it.first} ${dur(it.second)}" } + ".")
            }
            if (d.distraction.events > 0 || d.distraction.taskEvents > 0) {
                Caption(
                    "Distracting apps opened ${d.distraction.events} times, " +
                        "${d.distraction.taskEvents} of them while a guarded task ran (${dur(d.distraction.taskMs)}).",
                    if (d.distraction.taskEvents > 0) pace.warn else colors.onSurfaceVariant
                )
            }
        }
    }
}
