package com.me.focus

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * The time-of-day schedule: the cards and dialogs used by the Plan tab (building blocks)
 * and the Today tab (seeing and rescheduling today's blocks).
 */

@Composable
fun slotStatusStyle(status: SlotStatus): Pair<String, Color> {
    val pace = LocalPaceColors.current
    val colors = MaterialTheme.colorScheme
    return when (status) {
        SlotStatus.UPCOMING -> Pair("Upcoming", colors.onSurfaceVariant)
        SlotStatus.DUE -> Pair("Now", colors.primary)
        SlotStatus.MISSED -> Pair("Missed", pace.warn)
        SlotStatus.ACTIVE -> Pair("In progress", pace.good)
        SlotStatus.DONE -> Pair("Done", pace.good)
        SlotStatus.SKIPPED -> Pair("Skipped today", colors.onSurfaceVariant)
    }
}

private fun timeRange(startMin: Int, durationMin: Int): String =
    "${fmt(startMin)} to ${fmt((startMin + durationMin) % 1440)}"

/** one repeating block in the Plan tab */
@Composable
fun ScheduleBlockCard(block: ScheduleBlock, taskName: String?, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    PaceCard(modifier = modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(timeRange(block.startMin, block.durationMin), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    CategoryTag(block.factor)
                    if (taskName != null) {
                        Text(taskName, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
                    }
                }
                val d = block.date
                Caption(if (d != null) "Only on ${d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))}" else daysText(block.daysMask))
            }
            TextButton(onClick = onRemove) { Text("Remove", color = colors.error) }
        }
    }
}

/** build a new block: factor, optional task, start time, length and repeat days, all typed or tapped */
@Composable
fun AddBlockDialog(
    openTasks: List<Task>,
    onSave: (factor: String, taskId: Long, startMin: Int, durationMin: Int, daysMask: Int) -> String?,
    onDismiss: () -> Unit
) {
    var factor by remember { mutableStateOf(FACTORS.first()) }
    var taskId by remember { mutableStateOf(0L) }
    var start by remember { mutableIntStateOf(9 * 60) }
    var duration by remember { mutableIntStateOf(60) }
    var mask by remember { mutableIntStateOf(ALL_DAYS_MASK) }
    var problem by remember { mutableStateOf<String?>(null) }
    val tasks = openTasks.filter { it.factor == factor }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a time block") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Text("Factor", style = MaterialTheme.typography.labelLarge)
                FactorChips(factor) {
                    factor = it
                    taskId = 0L
                }
                if (tasks.isNotEmpty()) {
                    Text("Task (optional)", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        ChoiceChip("Any", taskId == 0L, Modifier.width(96.dp)) { taskId = 0L }
                        tasks.forEach { t ->
                            ChoiceChip(t.name, taskId == t.id, Modifier.width(144.dp)) { taskId = t.id }
                        }
                    }
                }
                TimeField("Starts at", start, 1439, { start = it }, clock = true, step = 15)
                TimeField("Length", duration, MAX_BLOCK_MIN, { duration = it }, step = 15)
                Text("Repeats on", style = MaterialTheme.typography.labelLarge)
                DayChips(mask) { mask = it }
                val message = problem
                if (message != null) Caption(message, MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val error = onSave(factor, taskId, start, duration, mask)
                if (error == null) onDismiss() else problem = error
            }) { Text("Add block") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * The choices for a block that is not going to happen as planned:
 * later today, another day, or skip it for today. Each callback returns a message when it could not be done.
 */
@Composable
fun RescheduleDialog(
    row: SlotRow,
    onLater: () -> String?,
    onDay: (LocalDate) -> String?,
    onSkip: () -> String?,
    onDismiss: () -> Unit
) {
    var pickDay by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val fmtDay = remember { DateTimeFormatter.ofPattern("EEEE d MMM", Locale.getDefault()) }

    fun finish(result: String?) {
        if (result == null) onDismiss() else problem = result
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(row.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Caption("Planned for ${timeRange(row.slot.startMin, row.slot.block.durationMin)}.")
                FilledTonalButton(onClick = { finish(onLater()) }, modifier = Modifier.fillMaxWidth()) { Text("Do it later today") }
                FilledTonalButton(onClick = { pickDay = !pickDay }, modifier = Modifier.fillMaxWidth()) { Text("Move to another day") }
                if (pickDay) {
                    for (offset in 1L..7L) {
                        val d = row.slot.date.plusDays(offset)
                        val name = if (offset == 1L) "Tomorrow" else d.format(fmtDay)
                        OutlinedButton(onClick = { finish(onDay(d)) }, modifier = Modifier.fillMaxWidth()) { Text(name) }
                    }
                }
                OutlinedButton(onClick = { finish(onSkip()) }, modifier = Modifier.fillMaxWidth()) { Text("Skip today") }
                val message = problem
                if (message != null) Caption(message, MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** the new start time for "later today": about an hour from now (or from the planned start), on a 5-minute mark */
fun laterStartMin(plannedStart: Int): Int = ((maxOf(nowMin(), plannedStart) + 60 + 4) / 5) * 5
