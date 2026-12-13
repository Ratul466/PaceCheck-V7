package com.me.focus

import android.content.Context
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

/** what the confirmation banner needs in order to undo a completion (of a task or of a factor) */
private data class UndoInfo(
    val taskId: Long,
    val entryId: Long,
    val title: String,
    val detail: String,
    val canUndo: Boolean,
    val needsTime: Boolean
)

/**
 * Today: the live state of the day. Alignment summary, factors (hold to complete), today's schedule and tasks.
 * Setup lives in Plan and Settings, not here.
 */
@Composable
fun TodayTab(ctx: Context, store: Store, resumeTick: Int, goTrack: () -> Unit, openSettings: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val clockMs by rememberClock(15_000L)
    var rev by remember { mutableIntStateOf(0) }
    var showAddTask by remember { mutableStateOf(false) }
    var timeDialogTask by remember { mutableStateOf<Long?>(null) }
    var undo by remember { mutableStateOf<UndoInfo?>(null) }
    var reschedule by remember { mutableStateOf<SlotRow?>(null) }

    // once a minute: close sessions that ran past bedtime, save app usage, then refresh
    LaunchedEffect(clockMs / 60_000L, resumeTick) {
        Alerts.enforceLimits(ctx, store)
        withContext(Dispatchers.Default) { Usage.refreshStudyUsage(ctx, store) }
        rev++
    }

    // the confirmation banner clears itself after a few seconds
    LaunchedEffect(undo) {
        if (undo != null) {
            delay(9_000L)
            undo = null
        }
    }

    val state = remember(clockMs, rev, resumeTick) { buildToday(ctx, store, System.currentTimeMillis()) }
    val perms = remember(resumeTick) { readPermissions(ctx) }
    val dateText = remember(state.date) {
        state.date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
    }
    val accent = toneColor(state.tone)
    val colors = MaterialTheme.colorScheme
    val crashed = remember(resumeTick) { store.lastCrash().isNotEmpty() }
    val windowMs = if (state.awakeLeftMin != null) state.routine.awakeMin * 60_000L else 0L
    val ringProgress by animateFloatAsState(
        state.alignmentPct / 100f,
        spring(stiffness = Spring.StiffnessLow),
        label = "alignment"
    )

    if (showAddTask) {
        AddTaskDialog(
            onSave = { name, factor, target ->
                store.addTask(name, factor, target)
                rev++
            },
            onDismiss = { showAddTask = false }
        )
    }
    val dialogTask = timeDialogTask
    if (dialogTask != null) {
        AddTimeDialog(
            openTasks = state.openTasks.map { it.task },
            defaultFactor = FACTORS.first(),
            defaultTaskId = dialogTask,
            onSave = { factor, minutes, taskId, daysAgo ->
                val result = store.addManualTime(factor, minutes, taskId, daysAgo)
                if (result.error == null) rev++
                result.error
            },
            onDismiss = { timeDialogTask = null }
        )
    }
    val moving = reschedule
    if (moving != null) {
        RescheduleDialog(
            row = moving,
            onLater = {
                val error = store.moveSlotLater(moving.slot.block.id, moving.slot.date, laterStartMin(moving.slot.startMin))
                if (error == null) rev++
                error
            },
            onDay = { day ->
                val error = store.moveSlotToDay(moving.slot.block.id, moving.slot.date, day)
                if (error == null) rev++
                error
            },
            onSkip = {
                val ok = store.skipSlot(moving.slot.block.id, moving.slot.date)
                if (ok) rev++
                if (ok) null else "That block no longer exists."
            },
            onDismiss = { reschedule = null }
        )
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        item(key = "header") {
            ScreenHeader("Today", "$dateText, ${state.dayType.label()} routine") {
                Row {
                    TextButton(onClick = goTrack) { Text("Tracker") }
                    TextButton(onClick = openSettings) { Text("Settings") }
                }
            }
        }

        val banner = undo
        if (banner != null) {
            item(key = "undo") {
                UndoBanner(
                    title = banner.title,
                    detail = banner.detail,
                    canUndo = banner.canUndo,
                    needsTime = banner.needsTime,
                    onUndo = {
                        if (banner.taskId != 0L) store.reopenTask(banner.taskId)
                        else if (banner.entryId != 0L) store.removeEntry(banner.entryId)
                        Alerts.refreshStatus(ctx, store)
                        undo = null
                        rev++
                    },
                    onAddTime = {
                        undo = null
                        timeDialogTask = banner.taskId
                    },
                    modifier = Modifier.animateItem()
                )
            }
        }

        if (crashed) {
            item(key = "crash") {
                PaceCard(
                    modifier = Modifier.animateItem(),
                    containerColor = colors.errorContainer,
                    borderColor = colors.error
                ) {
                    Text("PaceCheck closed unexpectedly last time", fontWeight = FontWeight.SemiBold, color = colors.onErrorContainer)
                    Text("Open Settings to view or share the report.", style = MaterialTheme.typography.bodyMedium, color = colors.onErrorContainer)
                    TextButton(onClick = openSettings) { Text("View report") }
                }
            }
        }

        if (perms.coreMissing || (state.guardOn && !perms.overlay)) {
            item(key = "setup") { SetupNotice(perms, state.guardOn, openSettings, Modifier.animateItem()) }
        }

        // --- alignment summary ---
        item(key = "alignment") {
            PaceCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { ringProgress },
                            modifier = Modifier.size(72.dp),
                            color = accent,
                            strokeWidth = 8.dp,
                            trackColor = colors.surfaceContainerHighest
                        )
                        Text("${state.alignmentPct}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(state.headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(state.detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
                val left = state.awakeLeftMin
                FactorStrip(state.factors.map { Pair(it.factor, it.actualMs) }, windowMs)
                FactorLegend()
                Caption(
                    "${state.streak} day streak, goal ${state.goal}%." +
                        if (left != null) " ${durMin(left)} awake left." else ""
                )
            }
        }

        // --- factors ---
        item(key = "factors-label") { SectionLabel("Factors") }
        item(key = "factors-hint") { Caption("Press and hold a factor to credit what is left of its target. You can undo it.") }
        items(state.factors, key = { "factor-${it.factor}" }) { f ->
            FactorCard(
                f = f,
                sessionMs = state.sessionMs,
                taskName = state.activeTaskName,
                anyActive = state.active != null,
                modifier = Modifier.animateItem(),
                onToggle = {
                    Alerts.switchFactor(ctx, store, if (f.active) null else f.factor)
                    rev++
                },
                onComplete = {
                    val result = store.completeFactor(f.factor)
                    Alerts.refreshStatus(ctx, store)
                    undo = if (result.entryId != 0L) {
                        UndoInfo(0L, result.entryId, "${result.factor} completed", "Credited ${dur(result.creditedMs)} to ${result.factor}.", true, false)
                    } else {
                        UndoInfo(0L, 0L, result.factor, result.message ?: "Nothing to complete.", false, false)
                    }
                    rev++
                }
            )
        }

        // --- schedule ---
        if (state.slots.isNotEmpty()) {
            item(key = "schedule-label") { SectionLabel("Schedule today") }
            item(key = "schedule") {
                ScheduleTodayCard(state.slots, { reschedule = it }, Modifier.animateItem())
            }
        }

        // --- tasks ---
        item(key = "tasks-header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionLabel("Tasks") }
                TextButton(onClick = { timeDialogTask = 0L }) { Text("Add time") }
                TextButton(onClick = { showAddTask = true }) { Text("Add task") }
            }
        }

        if (state.openTasks.isEmpty() && state.doneToday.isEmpty()) {
            item(key = "tasks-empty") {
                PaceCard(modifier = Modifier.animateItem()) {
                    Text("No tasks yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Caption("Add anything you want to finish. Press and hold a task to mark it done, even if you forgot to start a timer.")
                }
            }
        }

        if (state.openTasks.isNotEmpty()) {
            item(key = "tasks-hint") { Caption("Press and hold a task to mark it done.") }
        }

        items(state.openTasks, key = { "task-${it.task.id}" }) { row ->
            TaskCard(
                row = row,
                modifier = Modifier.animateItem(),
                onToggleTrack = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (row.active) {
                        Alerts.switchFactor(ctx, store, null)
                    } else {
                        Alerts.switchFactor(ctx, store, row.task.factor, taskId = row.task.id)
                    }
                    rev++
                },
                onComplete = {
                    val result = store.completeTask(row.task.id)
                    if (result != null) {
                        Alerts.refreshStatus(ctx, store)
                        undo = UndoInfo(
                            taskId = result.task.id,
                            entryId = 0L,
                            title = "Marked \"${result.task.name}\" done",
                            detail = if (result.creditedMs > 0L) "Credited ${dur(result.creditedMs)} to ${result.task.factor}." else "No time was credited.",
                            canUndo = true,
                            needsTime = result.task.targetMin <= 0 && result.task.spentMs < 60_000L
                        )
                        rev++
                    }
                }
            )
        }

        if (state.doneToday.isNotEmpty()) {
            item(key = "done-label") { SectionLabel("Done today") }
            items(state.doneToday, key = { "done-${it.id}" }) { t ->
                DoneTaskCard(
                    task = t,
                    modifier = Modifier.animateItem(),
                    onUndo = {
                        store.reopenTask(t.id)
                        if (undo?.taskId == t.id) undo = null
                        rev++
                    }
                )
            }
        }
    }
}
