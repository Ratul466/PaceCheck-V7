package com.me.focus

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Turns typed hours and minutes into total minutes.
 * Empty fields count as zero, so "90" in minutes alone works. Returns null for anything that is not
 * a plain non-negative number or that exceeds 24 hours, so bad input can never crash or corrupt data.
 */
fun parseDuration(hours: String, minutes: String): Int? {
    val h = hours.trim()
    val m = minutes.trim()
    if (h.isEmpty() && m.isEmpty()) return 0
    if (!h.all { it.isDigit() } || !m.all { it.isDigit() }) return null
    val hv: Long = if (h.isEmpty()) 0L else (h.toLongOrNull() ?: return null)
    val mv: Long = if (m.isEmpty()) 0L else (m.toLongOrNull() ?: return null)
    val total = hv * 60L + mv
    return if (total in 0L..1440L) total.toInt() else null
}

@Composable
fun DurationFields(
    hours: String,
    minutes: String,
    onHours: (String) -> Unit,
    onMinutes: (String) -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        OutlinedTextField(
            value = hours,
            onValueChange = { text -> if (text.length <= 3 && text.all { c -> c.isDigit() }) onHours(text) },
            label = { Text("Hours") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = minutes,
            onValueChange = { text -> if (text.length <= 4 && text.all { c -> c.isDigit() }) onMinutes(text) },
            label = { Text("Minutes") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun AddTaskDialog(onSave: (name: String, factor: String, targetMin: Int) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var factor by remember { mutableStateOf(FACTORS.first()) }
    var hoursText by remember { mutableStateOf("") }
    var minutesText by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New task") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.s)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= MAX_TASK_NAME) name = it },
                    label = { Text("Task name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Counts as", style = MaterialTheme.typography.labelLarge)
                FactorChips(factor) { factor = it }
                Text("Target time (optional)", style = MaterialTheme.typography.labelLarge)
                DurationFields(hoursText, minutesText, { hoursText = it }, { minutesText = it })
                val message = problem
                if (message != null) Caption(message, MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val target = parseDuration(hoursText, minutesText)
                if (name.isBlank()) {
                    problem = "Give the task a name."
                } else if (target == null) {
                    problem = "Enter the target as whole numbers, for example 1 hour 30 minutes."
                } else {
                    onSave(name.trim(), factor, target)
                    onDismiss()
                }
            }) { Text("Add task") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * Type a duration and add it to a factor (and optionally an open task), for today or yesterday.
 * [onSave] returns an error message to show, or null when the time was saved.
 */
@Composable
fun AddTimeDialog(
    openTasks: List<Task>,
    defaultFactor: String,
    defaultTaskId: Long,
    onSave: (factor: String, minutes: Int, taskId: Long, daysAgo: Int) -> String?,
    onDismiss: () -> Unit
) {
    val initialTask = openTasks.firstOrNull { it.id == defaultTaskId }
    var factor by remember { mutableStateOf(initialTask?.factor ?: defaultFactor) }
    var taskId by remember { mutableStateOf(initialTask?.id ?: 0L) }
    var daysAgo by remember { mutableStateOf(0) }
    var hoursText by remember { mutableStateOf("") }
    var minutesText by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val chosen = openTasks.firstOrNull { it.id == taskId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add time") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.s)
            ) {
                Text("Counts as", style = MaterialTheme.typography.labelLarge)
                FactorChips(factor) { factor = it }
                Text("Day", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    ChoiceChip("Today", daysAgo == 0, Modifier.weight(1f)) { daysAgo = 0 }
                    ChoiceChip("Yesterday", daysAgo == 1, Modifier.weight(1f)) { daysAgo = 1 }
                }
                Text("How long", style = MaterialTheme.typography.labelLarge)
                DurationFields(hoursText, minutesText, { hoursText = it }, { minutesText = it })
                if (openTasks.isNotEmpty()) {
                    Box {
                        OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                if (chosen == null) "Task: none" else "Task: ${chosen.name}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("No task") },
                                onClick = {
                                    taskId = 0L
                                    menuOpen = false
                                }
                            )
                            openTasks.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = {
                                        taskId = t.id
                                        factor = t.factor
                                        menuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
                val message = problem
                if (message != null) Caption(message, MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val minutes = parseDuration(hoursText, minutesText)
                if (minutes == null) {
                    problem = "Use whole numbers only, up to 24 hours."
                } else if (minutes < 1) {
                    problem = "Enter a duration greater than zero."
                } else {
                    val err = onSave(factor, minutes, taskId, daysAgo)
                    if (err == null) onDismiss() else problem = err
                }
            }) { Text("Add time") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * A task card. Press and hold anywhere on it (not on the buttons) and it fills with green;
 * letting go early drains it back, holding for [HOLD_MS] marks the task done.
 */
@Composable
fun TaskCard(row: TaskRow, onToggleTrack: () -> Unit, onComplete: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val c = categoryColor(row.task.factor)
    HoldSurface(
        holdKey = row.task.id,
        onComplete = onComplete,
        baseBorder = if (row.active) c else colors.outlineVariant,
        modifier = modifier
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    row.task.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    CategoryTag(row.task.factor)
                    val progressText = when {
                        row.task.targetMin > 0 -> "${dur(row.spentMs)} of ${durMin(row.task.targetMin)}"
                        row.spentMs >= 60_000L -> dur(row.spentMs)
                        else -> "No target"
                    }
                    Text(progressText, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
            if (row.active) {
                TextButton(onClick = onToggleTrack) { Text("Stop") }
            } else {
                FilledTonalButton(onClick = onToggleTrack) { Text("Start") }
            }
        }
        if (row.task.targetMin > 0) ProgressLine(row.progress, c)
    }
}

/** a finished task, with the undo that reopens it and rolls back any time that was credited */
@Composable
fun DoneTaskCard(task: Task, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val minuteOfDay = ((task.doneAtMs - dayStartMs(dateOf(task.doneAtMs))) / 60_000L).toInt()
    PaceCard(modifier = modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    task.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    CategoryTag(task.factor)
                    val counted = if (task.spentMs >= 60_000L) ", ${dur(task.spentMs)} counted" else ""
                    Text(
                        "Done at ${fmt(minuteOfDay.coerceIn(0, 1439))}$counted",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            TextButton(onClick = onUndo) { Text("Undo") }
        }
    }
}
