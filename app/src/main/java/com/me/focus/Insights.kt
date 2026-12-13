package com.me.focus

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * UI state builders. Screens call these and only draw the result,
 * so no calculation lives inside a composable.
 */

enum class Tone { NEUTRAL, GOOD, WARN, BAD }

// ---------------------------------------------------------------- shared

/** one factor's time against its daily target */
data class FactorProgress(
    val factor: String,
    val actualMs: Long,
    val targetMin: Int,
    val active: Boolean,
    val budget: Boolean
) {
    val actualMin: Int get() = (actualMs / 60_000L).toInt()

    /** 0..1 toward the target (for Idle this is how much of the budget is used) */
    val progress: Float
        get() = if (targetMin <= 0) 0f else (actualMs / (targetMin * 60_000f)).coerceIn(0f, 1f)

    val overMin: Int get() = maxOf(0, actualMin - targetMin)
}

private fun progressList(routine: Routine, totals: Map<String, Long>, active: ActiveSession?): List<FactorProgress> =
    FACTORS.map { FactorProgress(it, totals[it] ?: 0L, routine.targetMin(it), active?.factor == it, FactorRegistry.isBudget(it)) }

/** where a scheduled block stands right now */
enum class SlotStatus { UPCOMING, DUE, MISSED, ACTIVE, DONE, SKIPPED }

data class SlotRow(val slot: ScheduleSlot, val label: String, val status: SlotStatus)

/** the blocks planned for [date] with their status; [nowMinute] is -1 for days other than today */
fun slotRows(store: Store, date: LocalDate, active: ActiveSession?, nowMinute: Int): List<SlotRow> =
    store.slotsFor(date).map { slot ->
        val b = slot.block
        val task = store.taskById(b.taskId)
        val onIt = active != null && active.factor == b.factor && (b.taskId == 0L || active.taskId == b.taskId)
        val status = when {
            slot.skipped -> SlotStatus.SKIPPED
            task != null && task.isDone -> SlotStatus.DONE
            onIt -> SlotStatus.ACTIVE
            nowMinute < 0 || nowMinute < slot.startMin -> SlotStatus.UPCOMING
            nowMinute < slot.endMin -> SlotStatus.DUE
            else -> SlotStatus.MISSED
        }
        SlotRow(slot, task?.name ?: b.factor, status)
    }

/** a task with its live time (a running session on it counts as it happens) */
data class TaskRow(val task: Task, val spentMs: Long, val active: Boolean) {
    /** 0..1 toward the target; 0 when the task has no target */
    val progress: Float
        get() = if (task.targetMin <= 0) 0f else (spentMs / (task.targetMin * 60_000f)).coerceIn(0f, 1f)
}

private fun taskRows(store: Store, active: ActiveSession?, liveMs: Long): List<TaskRow> =
    store.tasks().map { t ->
        val isActive = active != null && active.taskId == t.id
        TaskRow(t, t.spentMs + (if (isActive) liveMs else 0L), isActive)
    }

private fun openFirst(rows: List<TaskRow>): List<TaskRow> =
    rows.filter { !it.task.isDone }
        .sortedWith(compareBy<TaskRow>({ FACTORS.indexOf(it.task.factor) }, { it.task.id }))

// ---------------------------------------------------------------- Today

data class TodayState(
    val date: LocalDate,
    val dayType: DayType,
    val routine: Routine,
    val factors: List<FactorProgress>,
    val active: ActiveSession?,
    val sessionMs: Long,
    val alignmentPct: Int,
    val goal: Int,
    val streak: Int,
    val awakeLeftMin: Int?,
    val studyAppMs: Long,
    val topStudyApps: List<Pair<String, Long>>,
    val totalMs: Long,
    val headline: String,
    val detail: String,
    val tone: Tone,
    val openTasks: List<TaskRow>,
    val doneToday: List<Task>,
    val activeTaskName: String?,
    val slots: List<SlotRow>,
    val guardOn: Boolean,
    val distraction: DistractionDay
)

fun buildToday(ctx: Context, store: Store, nowMs: Long): TodayState {
    val date = LocalDate.now()
    val targets = store.targetsFor(date)
    val routine = targets.second
    val totals = store.dayMs(date, nowMs)
    val active = store.active()
    val factors = progressList(routine, totals, active)
    val alignment = alignmentOf(routine, totals) ?: 0
    val awake = if (store.rhythmOn()) awakeInfo(routine, nowMin()) else null
    val goal = store.goal()

    val focus = FactorRegistry.focus()?.let { d -> factors.firstOrNull { it.factor == d.name } }
    val budget = factors.firstOrNull { it.budget }
    val totalMs = totals.values.sum()
    val focusTarget = focus?.targetMin ?: 0
    val focusDone = focus?.actualMin ?: 0
    val focusName = focus?.factor ?: "your goal"
    val focusLeft = focusTarget - focusDone

    val headline: String
    val detail: String
    val tone: Tone
    when {
        focus != null && focusTarget > 0 && focusDone >= focusTarget -> {
            headline = "$focusName target reached"
            detail = "You logged ${durMin(focusDone)} against a ${durMin(focusTarget)} target."
            tone = Tone.GOOD
        }
        budget != null && budget.actualMin > budget.targetMin -> {
            headline = "${budget.factor} budget used up"
            detail = "${budget.factor} is ${durMin(budget.overMin)} over your ${durMin(budget.targetMin)} budget."
            tone = Tone.WARN
        }
        totalMs == 0L && active == null -> {
            headline = "Ready when you are"
            detail = "Tap a factor to start. Time is counted automatically."
            tone = Tone.NEUTRAL
        }
        focus == null || focusTarget <= 0 -> {
            headline = "Tracking your day"
            detail = "No $focusName target is set for ${targets.first.label().lowercase()}s."
            tone = Tone.NEUTRAL
        }
        awake != null && !awake.asleep -> {
            val expected = focusTarget * awake.fraction
            if (focusDone >= expected * 0.9f) {
                headline = "On pace"
                detail = "$focusName ${durMin(focusDone)} of ${durMin(focusTarget)}, ${durMin(awake.leftMin)} of awake time left."
                tone = Tone.GOOD
            } else if (focusLeft > awake.leftMin) {
                headline = "Not enough time left"
                detail = "${durMin(focusLeft)} of $focusName to go, but only ${durMin(awake.leftMin)} awake."
                tone = Tone.BAD
            } else {
                headline = "Behind on $focusName"
                detail = "${durMin(focusLeft)} to go with ${durMin(awake.leftMin)} of awake time left."
                tone = Tone.WARN
            }
        }
        else -> {
            headline = "$focusName ${durMin(focusDone)} of ${durMin(focusTarget)}"
            detail = "${durMin(maxOf(0, focusLeft))} to go today."
            tone = Tone.NEUTRAL
        }
    }

    val use = store.studyUse(date)
    val top = use.entries
        .sortedByDescending { it.value }
        .take(3)
        .map { Pair(Usage.label(ctx, it.key), it.value) }

    val sessionMs = store.activeElapsedMs(nowMs)
    val rows = taskRows(store, active, sessionMs)
    val doneToday = rows.map { it.task }.filter { it.doneOn == date }.sortedByDescending { it.doneAtMs }
    val activeTaskName = if (active != null) store.taskById(active.taskId)?.name else null

    return TodayState(
        date = date,
        dayType = targets.first,
        routine = routine,
        factors = factors,
        active = active,
        sessionMs = sessionMs,
        alignmentPct = alignment,
        goal = goal,
        streak = store.streak(nowMs),
        awakeLeftMin = awake?.leftMin,
        studyAppMs = use.values.sum(),
        topStudyApps = top,
        totalMs = totalMs,
        headline = headline,
        detail = detail,
        tone = tone,
        openTasks = openFirst(rows),
        doneToday = doneToday,
        activeTaskName = activeTaskName,
        slots = slotRows(store, date, active, nowMin()),
        guardOn = store.guardOn(),
        distraction = store.distractionDay(date)
    )
}

// ---------------------------------------------------------------- Track

data class TrackState(
    val active: ActiveSession?,
    val sessionMs: Long,
    val factors: List<FactorProgress>,
    val startedAtMin: Int?,
    val stopsAtMin: Int?,
    val stopReason: StopReason?,
    val activeTaskName: String?,
    val openTasks: List<Task>,
    val recentEntries: List<TimeEntry>
)

fun buildTrack(store: Store, nowMs: Long): TrackState {
    val date = LocalDate.now()
    val routine = store.targetsFor(date).second
    val active = store.active()
    var startedAt: Int? = null
    var stopsAt: Int? = null
    var reason: StopReason? = null
    if (active != null) {
        startedAt = ((active.startMs - dayStartMs(dateOf(active.startMs))) / 60_000L).toInt()
        val cap = store.sessionCap(active.startMs)
        val t = Instant.ofEpochMilli(cap).atZone(ZoneId.systemDefault()).toLocalTime()
        stopsAt = t.hour * 60 + t.minute
        reason = if (cap < active.startMs + MAX_SESSION_MS) StopReason.BEDTIME else StopReason.MAX_LENGTH
    }
    return TrackState(
        active = active,
        sessionMs = store.activeElapsedMs(nowMs),
        factors = progressList(routine, store.dayMs(date, nowMs), active),
        startedAtMin = startedAt,
        stopsAtMin = stopsAt,
        stopReason = reason,
        activeTaskName = if (active != null) store.taskById(active.taskId)?.name else null,
        openTasks = openFirst(taskRows(store, active, 0L)).map { it.task },
        recentEntries = store.recentEntries(5)
    )
}

// ---------------------------------------------------------------- Plan

data class PlanState(
    val todayType: DayType,
    val weekday: Routine,
    val weekend: Routine,
    val weekendMask: Int,
    val rhythm: Boolean,
    val tasks: List<Task>,
    val factors: List<FactorDef>,
    val blocks: List<ScheduleBlock>
)

fun buildPlan(store: Store): PlanState {
    val rows = taskRows(store, null, 0L)
    val open = openFirst(rows).map { it.task }
    val done = rows.map { it.task }.filter { it.isDone }.sortedByDescending { it.doneAtMs }
    return PlanState(
        todayType = store.dayType(LocalDate.now()),
        weekday = store.routine(DayType.WEEKDAY),
        weekend = store.routine(DayType.WEEKEND),
        weekendMask = store.weekendMask(),
        rhythm = store.rhythmOn(),
        tasks = open + done,
        factors = store.factorDefs(),
        blocks = store.scheduleBlocks().sortedWith(compareBy({ it.startMin }, { it.id }))
    )
}

/** how much of the awake window the targets use; null when rhythm is off */
fun planLoad(r: Routine, rhythm: Boolean): Pair<Int, Int>? =
    if (rhythm) Pair(r.totalTargetMin, r.awakeMin) else null

