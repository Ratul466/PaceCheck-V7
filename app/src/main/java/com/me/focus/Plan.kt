package com.me.focus

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

/** quick-apply presets, one row of chips; a preset sets Study, Rest and Idle targets, wake time and bedtime */
@Composable
fun PresetsCard(weekday: Routine, weekend: Routine, onPick: (String) -> Unit) {
    PaceCard {
        Text("Quick apply", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Presets.NAMES.forEach { name ->
                val selected = Presets.applyTo(weekday, Presets.weekday(name)) == weekday &&
                    Presets.applyTo(weekend, Presets.weekend(name)) == weekend
                ChoiceChip(name, selected, Modifier.weight(1f)) { onPick(name) }
            }
        }
        Caption("Student favours study, Balanced splits the day, Light keeps targets gentle. They apply to your first three factors; others keep their targets.")
    }
}

/** which days are weekend days, and whether the day and night rhythm is used */
@Composable
fun WeekSetupCard(mask: Int, rhythm: Boolean, onMask: (Int) -> Unit, onRhythm: (Boolean) -> Unit) {
    PaceCard(contentPadding = Space.s, spacing = Space.s) {
        Column(Modifier.padding(horizontal = Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            Text("Weekend days", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            DayChips(mask, onChange = onMask)
            Caption("Tap any days. They use your weekend routine, the others use your weekday routine.")
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ToggleRow(
            "Day and night rhythm",
            "Uses wake-up and bedtime for pace, quiet hours, and to stop a running session at bedtime.",
            rhythm,
            onChange = onRhythm
        )
    }
}

/**
 * Plan: everything you set up, in four clear sections: factors, routines, schedule and tasks.
 */
@Composable
fun PlanTab(store: Store) {
    var rev by remember { mutableIntStateOf(0) }
    val plan = remember(rev) { buildPlan(store) }
    var pendingPreset by remember { mutableStateOf<String?>(null) }
    var showAddTask by remember { mutableStateOf(false) }
    var showAddBlock by remember { mutableStateOf(false) }
    var showAddTime by remember { mutableStateOf(false) }
    var removeTarget by remember { mutableStateOf<Task?>(null) }
    val colors = MaterialTheme.colorScheme

    fun save(weekday: Routine, weekend: Routine, mask: Int, rhythm: Boolean) {
        store.saveSetup(weekday, weekend, mask, rhythm)
        rev++
    }

    pendingPreset?.let { name ->
        ConfirmDialog(
            title = "Apply the $name preset?",
            text = "This changes the targets it covers on both routines. Past days keep the targets they had.",
            confirmLabel = "Apply",
            onConfirm = {
                store.applyPreset(name)
                pendingPreset = null
                rev++
            },
            onDismiss = { pendingPreset = null }
        )
    }

    removeTarget?.let { task ->
        ConfirmDialog(
            title = "Remove task?",
            text = "\"${task.name}\" will be deleted. Time already counted toward your day stays.",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                store.removeTask(task.id)
                removeTarget = null
                rev++
            },
            onDismiss = { removeTarget = null }
        )
    }

    if (showAddTask) {
        AddTaskDialog(
            onSave = { name, factor, target ->
                store.addTask(name, factor, target)
                rev++
            },
            onDismiss = { showAddTask = false }
        )
    }

    if (showAddBlock) {
        AddBlockDialog(
            openTasks = plan.tasks.filter { !it.isDone },
            onSave = { factor, taskId, start, length, mask ->
                val error = store.addScheduleBlock(factor, taskId, start, length, mask, null)
                if (error == null) rev++
                error
            },
            onDismiss = { showAddBlock = false }
        )
    }

    if (showAddTime) {
        AddTimeDialog(
            openTasks = plan.tasks.filter { !it.isDone },
            defaultFactor = FACTORS.first(),
            defaultTaskId = 0L,
            onSave = { factor, minutes, taskId, daysAgo ->
                val result = store.addManualTime(factor, minutes, taskId, daysAgo)
                if (result.error == null) rev++
                result.error
            },
            onDismiss = { showAddTime = false }
        )
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        item(key = "header") { ScreenHeader("Plan", "Factors, routines, schedule and tasks.") }

        // ---------------- factors ----------------
        item(key = "factors-label") { SectionLabel("Factors") }
        item(key = "factors") { FactorEditor(store, plan.factors, onChanged = { rev++ }) }

        // ---------------- routines ----------------
        item(key = "routines-label") { SectionLabel("Routines") }
        item(key = "today") {
            PaceCard(borderColor = colors.primary) {
                Text(
                    "Today is a ${plan.todayType.label().lowercase()}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Caption("PaceCheck is using your ${plan.todayType.label().lowercase()} routine. Changes apply from today on, and past days keep the targets they had.")
            }
        }
        item(key = "week-setup") {
            WeekSetupCard(
                mask = plan.weekendMask,
                rhythm = plan.rhythm,
                onMask = { save(plan.weekday, plan.weekend, it, plan.rhythm) },
                onRhythm = { save(plan.weekday, plan.weekend, plan.weekendMask, it) }
            )
        }
        item(key = "weekday") {
            RoutineEditor("Weekday routine", plan.weekday, plan.rhythm) {
                save(it, plan.weekend, plan.weekendMask, plan.rhythm)
            }
        }
        item(key = "weekend") {
            RoutineEditor("Weekend routine", plan.weekend, plan.rhythm) {
                save(plan.weekday, it, plan.weekendMask, plan.rhythm)
            }
        }
        item(key = "presets") { PresetsCard(plan.weekday, plan.weekend) { pendingPreset = it } }

        // ---------------- schedule ----------------
        item(key = "schedule-header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionLabel("Schedule") }
                TextButton(onClick = { showAddBlock = true }) { Text("Add block") }
            }
        }
        if (plan.blocks.isEmpty()) {
            item(key = "schedule-empty") {
                PaceCard(modifier = Modifier.animateItem()) {
                    Text("No time blocks yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Caption("Plan when each factor happens, for example Study at 18:00 for an hour. If you are not on it when the time comes, PaceCheck reminds you and lets you move it to another day, do it later or skip it.")
                }
            }
        }
        items(plan.blocks, key = { "block-${it.id}" }) { b ->
            ScheduleBlockCard(
                block = b,
                taskName = plan.tasks.firstOrNull { it.id == b.taskId }?.name,
                onRemove = {
                    store.removeScheduleBlock(b.id)
                    rev++
                },
                modifier = Modifier.animateItem()
            )
        }

        // ---------------- tasks ----------------
        item(key = "tasks-header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionLabel("Tasks") }
                TextButton(onClick = { showAddTime = true }) { Text("Add time") }
                TextButton(onClick = { showAddTask = true }) { Text("Add task") }
            }
        }

        if (plan.tasks.isEmpty()) {
            item(key = "tasks-empty") {
                PaceCard(modifier = Modifier.animateItem()) {
                    Text("No tasks yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Caption("Tasks show up on the Today tab. Give each one a name, a factor and an optional target time. There is no limit.")
                }
            }
        }

        items(plan.tasks, key = { "plan-task-${it.id}" }) { t ->
            PaceCard(modifier = Modifier.animateItem()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            t.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            CategoryTag(t.factor)
                            val target = if (t.targetMin > 0) "Target ${durMin(t.targetMin)}" else "No target"
                            val status = if (t.isDone) "done" else "open"
                            Text("$target, $status", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        }
                        if (t.spentMs >= 60_000L) Caption("${dur(t.spentMs)} counted")
                    }
                    if (t.isDone) {
                        TextButton(onClick = {
                            store.reopenTask(t.id)
                            rev++
                        }) { Text("Reopen") }
                    }
                    TextButton(onClick = { removeTarget = t }) { Text("Remove", color = colors.error) }
                }
            }
        }
    }
}
