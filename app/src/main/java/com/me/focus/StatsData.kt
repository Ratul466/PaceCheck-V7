package com.me.focus

import android.content.Context
import java.time.LocalDate
import kotlin.math.roundToInt

/*
 * Numbers for the Stats tab: the summary over a span of days, the bars of the day-by-day graph,
 * and everything about one chosen day.
 */

data class DayBar(val date: LocalDate, val pct: Int?)

/** one factor's time against its target, over a day or a span of days */
data class FactorTotal(val factor: String, val targetMs: Long, val actualMs: Long, val budget: Boolean) {
    val pct: Int get() = if (targetMs <= 0L) 0 else (actualMs * 100 / targetMs).toInt()
    val shortMs: Long get() = maxOf(0L, targetMs - actualMs)
    val overMs: Long get() = maxOf(0L, actualMs - targetMs)
}

data class StatsState(
    val span: Int,
    val bars: List<DayBar>,
    val overallPct: Int?,
    val previousPct: Int?,
    val trendPoints: Int?,
    val totals: List<FactorTotal>,
    val weakest: FactorTotal?,
    val best: DayBar?,
    val lowest: DayBar?,
    val trackedDays: Int,
    val streak: Int,
    val focusName: String,
    val focusMs: Long,
    val studyAppMs: Long,
    val weekdayPct: Int?,
    val weekendPct: Int?,
    val tasksDone: Int,
    val goal: Int,
    val distraction: DistractionDay
)

/** everything saved about a single day */
data class DayDetail(
    val date: LocalDate,
    val type: DayType,
    val hasData: Boolean,
    val alignment: Int?,
    val totals: List<FactorTotal>,
    val tasksDone: List<Task>,
    val studyApps: List<Pair<String, Long>>,
    val studyAppMs: Long,
    val distraction: DistractionDay
)

private fun average(values: List<Int>): Int? =
    if (values.isEmpty()) null else (values.sum() / values.size.toDouble()).roundToInt()

/** records for the days that count: tracked days, and today only once something has been logged */
private fun countedRecords(store: Store, days: List<LocalDate>, today: LocalDate, nowMs: Long): List<DayRecord?> =
    days.map { d ->
        val r = store.dayRecord(d, nowMs)
        if (r != null && (d != today || r.actualMs.values.any { it > 0L })) r else null
    }

/** one bar per day from [from] to [to]; days that were never tracked have no percentage */
fun buildBars(store: Store, from: LocalDate, to: LocalDate, today: LocalDate, nowMs: Long): List<DayBar> {
    if (to.isBefore(from)) return emptyList()
    val count = (to.toEpochDay() - from.toEpochDay() + 1).toInt().coerceAtMost(400)
    val days = (0 until count).map { from.plusDays(it.toLong()) }
    val records = countedRecords(store, days, today, nowMs)
    return days.mapIndexed { i, d -> DayBar(d, records[i]?.alignment) }
}

fun buildStats(store: Store, span: Int, today: LocalDate, nowMs: Long): StatsState {
    val from = today.minusDays((span - 1).toLong())
    val days = (0 until span).map { from.plusDays(it.toLong()) }
    val records = countedRecords(store, days, today, nowMs)
    val bars = days.mapIndexed { i, d -> DayBar(d, records[i]?.alignment) }
    val counted = records.filterNotNull()

    val prevDays = (1..span).map { from.minusDays(it.toLong()) }
    val prevCounted = countedRecords(store, prevDays, today, nowMs).filterNotNull()

    val overall = average(counted.map { it.alignment })
    val previous = average(prevCounted.map { it.alignment })
    val trend = if (overall != null && previous != null) overall - previous else null

    val totals = FACTORS.map { f ->
        FactorTotal(
            f,
            counted.sumOf { it.routine.targetMin(f) * 60_000L },
            counted.sumOf { it.actualMs[f] ?: 0L },
            FactorRegistry.isBudget(f)
        )
    }.filter { it.targetMs > 0L }
    val weakest = totals
        .filter { !it.budget && it.pct < 100 }
        .minByOrNull { it.pct }

    val tracked = bars.filter { it.pct != null }
    val best = tracked.maxByOrNull { it.pct ?: 0 }
    val lowest = tracked.minByOrNull { it.pct ?: 0 }
    val focusName = FactorRegistry.focus()?.name ?: ""

    return StatsState(
        span = span,
        bars = bars,
        overallPct = overall,
        previousPct = previous,
        trendPoints = trend,
        totals = totals,
        weakest = weakest,
        best = best,
        lowest = if (tracked.size >= 2 && lowest != best) lowest else null,
        trackedDays = counted.size,
        streak = store.streak(nowMs),
        focusName = focusName,
        focusMs = counted.sumOf { it.actualMs[focusName] ?: 0L },
        studyAppMs = store.studyUseTotal(from, today),
        weekdayPct = average(counted.filter { it.type == DayType.WEEKDAY }.map { it.alignment }),
        weekendPct = average(counted.filter { it.type == DayType.WEEKEND }.map { it.alignment }),
        tasksDone = store.tasks().count { t ->
            val d = t.doneOn
            d != null && !d.isBefore(from) && !d.isAfter(today)
        },
        goal = store.goal(),
        distraction = store.distractionTotal(from, today)
    )
}

fun buildDayDetail(ctx: Context, store: Store, date: LocalDate, nowMs: Long): DayDetail {
    val targets = store.targetsFor(date)
    val actual = store.dayMs(date, nowMs)
    val totals = FACTORS.map { f ->
        FactorTotal(f, targets.second.targetMin(f) * 60_000L, actual[f] ?: 0L, FactorRegistry.isBudget(f))
    }
    val use = store.studyUse(date)
    val done = store.tasks().filter { it.doneOn == date }.sortedBy { it.doneAtMs }
    val distraction = store.distractionDay(date)
    val has = actual.values.any { it > 0L } || done.isNotEmpty() || use.isNotEmpty() || distraction.totalMs > 0L
    return DayDetail(
        date = date,
        type = targets.first,
        hasData = has,
        alignment = store.dayRecord(date, nowMs)?.alignment,
        totals = totals,
        tasksDone = done,
        studyApps = use.entries.sortedByDescending { it.value }.take(4).map { Pair(Usage.label(ctx, it.key), it.value) },
        studyAppMs = use.values.sum(),
        distraction = distraction
    )
}

fun shareSummaryText(s: StatsState): String =
    "My PaceCheck summary for the last ${s.span} days: " +
        "${s.overallPct ?: 0}% aligned with my routine, " +
        "${s.streak} day streak, ${dur(s.focusMs)} of ${s.focusName.ifEmpty { "focus" }} time."
