package com.me.focus

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private fun dayName(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())

private fun dayLabel(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))

private fun trendText(s: StatsState): String {
    val t = s.trendPoints
    return when {
        t == null -> "No earlier period to compare yet."
        t > 0 -> "Up $t points from the previous ${s.span} days."
        t < 0 -> "Down ${-t} points from the previous ${s.span} days."
        else -> "Same as the previous ${s.span} days."
    }
}

private fun pctText(p: Int?): String = if (p == null) "--" else "$p%"

/** the headline alignment number with the main totals for the chosen span */
@Composable
private fun SummaryCard(s: StatsState) {
    val colors = MaterialTheme.colorScheme
    PaceCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(
                pctText(s.overallPct),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                color = pctColor(s.overallPct, s.goal)
            )
            Text(
                "  aligned with your routine",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(bottom = Space.s)
            )
        }
        ProgressLine((s.overallPct ?: 0) / 100f, pctColor(s.overallPct, s.goal))
        Caption(trendText(s))
        Row(Modifier.fillMaxWidth()) {
            StatBlock(dur(s.focusMs), "${s.focusName.ifEmpty { "Focus" }} tracked", Modifier.weight(1f))
            StatBlock(dur(s.studyAppMs), "In study apps", Modifier.weight(1f))
            StatBlock("${s.streak}", "Day streak", Modifier.weight(1f))
            StatBlock("${s.tasksDone}", "Tasks done", Modifier.weight(1f))
        }
        Caption("${s.trackedDays} of the last ${s.span} days have tracked time.")
    }
}

/** distracting-app time and openings over the span, kept apart from the other numbers */
@Composable
private fun DistractionCard(ctx: Context, s: StatsState) {
    val d = s.distraction
    val pace = LocalPaceColors.current
    PaceCard {
        Text("Distracting apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth()) {
            StatBlock(dur(d.totalMs), "Time in them", Modifier.weight(1f))
            StatBlock("${d.events}", "Times opened", Modifier.weight(1f))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth()) {
            StatBlock(dur(d.taskMs), "During guarded tasks", Modifier.weight(1f))
            StatBlock("${d.taskEvents}", "Task interruptions", Modifier.weight(1f))
        }
        if (!Usage.hasAccess(ctx)) {
            Caption("Allow usage access in Settings to measure distracting apps.", pace.warn)
        } else if (d.totalMs == 0L && d.events == 0) {
            Caption("Nothing so far. Mark apps as Distracting in the Usage tab to see them here.")
        } else {
            Caption("Time comes from Android's app usage. Openings and task interruptions are counted while PaceCheck is watching.")
        }
    }
}

/** target against actual for each factor over the span */
@Composable
private fun FactorTotalsCard(s: StatsState) {
    val colors = MaterialTheme.colorScheme
    val pace = LocalPaceColors.current
    PaceCard {
        Text("Target vs actual by factor", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (s.totals.isEmpty()) {
            Text(
                "Nothing to compare yet. Start tracking on the Today tab.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        } else {
            s.totals.forEach { f ->
                val over = f.budget && f.overMs > 0L
                val barColor = if (over) pace.bad else categoryColor(f.factor)
                val summary = if (f.budget) {
                    val tail = if (f.overMs > 0L) "${dur(f.overMs)} over" else "within budget"
                    "${dur(f.actualMs)} of ${dur(f.targetMs)} budget, $tail"
                } else {
                    val tail = if (f.shortMs > 0L) "${dur(f.shortMs)} short" else "target met"
                    "${dur(f.actualMs)} actual of ${dur(f.targetMs)} target, $tail"
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f)) { CategoryTag(f.factor) }
                        Text("${f.pct}%", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    ProgressLine((f.pct / 100f).coerceIn(0f, 1f), barColor)
                    Caption(summary)
                }
            }
            val weak = s.weakest
            if (weak != null) {
                HorizontalDivider(color = colors.outlineVariant)
                Caption("Weakest factor: ${weak.factor} at ${weak.pct}% of target.", pace.warn)
            }
            Caption("Targets are summed over each day's own routine, so weekdays and weekends are compared fairly.")
        }
    }
}

@Composable
private fun WeekCard(s: StatsState) {
    PaceCard {
        Text("Weekdays and weekends", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth()) {
            StatBlock(pctText(s.weekdayPct), "Weekday alignment", Modifier.weight(1f))
            StatBlock(pctText(s.weekendPct), "Weekend alignment", Modifier.weight(1f))
        }
        val best = s.best
        val lowest = s.lowest
        if (best != null) {
            Text("Best day: ${dayName(best.date)} ${dayLabel(best.date)}, ${best.pct}%", style = MaterialTheme.typography.bodyMedium)
            if (lowest != null) {
                Text("Lowest day: ${dayName(lowest.date)} ${dayLabel(lowest.date)}, ${lowest.pct}%", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/**
 * Stats: first the day-by-day explorer, then the summary for a span, then distractions,
 * then factors and weekday/weekend, so each question has its own clearly separated card.
 */
@Composable
fun StatsTab(ctx: Context, store: Store) {
    var span by rememberSaveable { mutableStateOf(7) }
    val today = remember { LocalDate.now() }
    val s = remember(span) { buildStats(store, span, today, System.currentTimeMillis()) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        ScreenHeader("Stats", "How your days matched your routines.")

        SectionLabel("Day by day")
        DayExplorer(ctx, store, today, s.goal)

        SectionLabel("Summary")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            ChoiceChip("7 days", span == 7, Modifier.weight(1f)) { span = 7 }
            ChoiceChip("30 days", span == 30, Modifier.weight(1f)) { span = 30 }
        }
        SummaryCard(s)
        FactorTotalsCard(s)
        WeekCard(s)

        SectionLabel("Distractions")
        DistractionCard(ctx, s)

        OutlinedButton(
            onClick = { shareText(ctx, shareSummaryText(s), "Share summary") },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Share summary") }
    }
}
