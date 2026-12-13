package com.me.focus

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight

/*
 * Small building blocks of the Today tab, kept apart so Today.kt only arranges them.
 */

/** a factor with its progress. Start/Stop on the right; press and hold anywhere else to complete it. */
@Composable
fun FactorCard(
    f: FactorProgress,
    sessionMs: Long,
    taskName: String?,
    anyActive: Boolean,
    onToggle: () -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val pace = LocalPaceColors.current
    val haptic = LocalHapticFeedback.current
    val c = categoryColor(f.factor)
    val over = f.budget && f.overMin > 0

    HoldSurface(
        holdKey = f.factor,
        onComplete = onComplete,
        baseBorder = if (f.active) c else colors.outlineVariant,
        hint = "Keep holding to complete ${f.factor}.",
        modifier = modifier
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.factor, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val summary = if (f.budget) {
                    "${durMin(f.actualMin)} of ${durMin(f.targetMin)} budget" + if (over) ", ${durMin(f.overMin)} over" else ""
                } else {
                    "${durMin(f.actualMin)} of ${durMin(f.targetMin)}"
                }
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (f.active) {
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggle()
                }) { Text("Stop") }
            } else {
                FilledTonalButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggle()
                }) { Text(if (anyActive) "Switch" else "Start") }
            }
        }
        ProgressLine(f.progress, if (over) pace.bad else c)
        if (f.active) {
            Caption(
                if (taskName != null) "Tracking \"$taskName\" for ${dur(sessionMs)}."
                else "Tracking for ${dur(sessionMs)}. Time is counted from the clock.",
                c
            )
        }
    }
}

/** the confirmation after a hold-to-complete, with Undo (and a shortcut to add time when a task had none) */
@Composable
fun UndoBanner(
    title: String,
    detail: String,
    canUndo: Boolean,
    needsTime: Boolean,
    onUndo: () -> Unit,
    onAddTime: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pace = LocalPaceColors.current
    PaceCard(modifier = modifier, borderColor = if (canUndo) pace.good else MaterialTheme.colorScheme.outlineVariant) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Caption(detail)
        if (canUndo) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                FilledTonalButton(onClick = onUndo) { Text("Undo") }
                if (needsTime) TextButton(onClick = onAddTime) { Text("Add time") }
            }
        }
    }
}

/** the day's planned blocks, each with its status; Reschedule opens the later / another day / skip choices */
@Composable
fun ScheduleTodayCard(rows: List<SlotRow>, onReschedule: (SlotRow) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    PaceCard(modifier = modifier) {
        rows.forEach { row ->
            val style = slotStatusStyle(row.status)
            val closed = row.status == SlotStatus.SKIPPED || row.status == SlotStatus.DONE
            val labelColor by animateColorAsState(if (closed) colors.onSurfaceVariant else colors.onSurface, tween(200), label = "slot")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${fmt(row.slot.startMin)}  ${row.label}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = labelColor,
                        maxLines = 1
                    )
                    val moved = if (row.slot.moved) " (moved)" else ""
                    Text(
                        "${row.slot.block.factor}, ${durMin(row.slot.block.durationMin)}$moved, ${style.first}",
                        style = MaterialTheme.typography.labelMedium,
                        color = style.second
                    )
                }
                if (!closed) TextButton(onClick = { onReschedule(row) }) { Text("Reschedule") }
            }
        }
    }
}

/** shown only when something needed for tracking or blocking is missing */
@Composable
fun SetupNotice(perms: PermissionState, guardOn: Boolean, openSettings: () -> Unit, modifier: Modifier = Modifier) {
    val missing = listOfNotNull(
        if (!perms.notifications) "notifications for alerts" else null,
        if (!perms.usage) "usage access to see which apps are open" else null,
        if (guardOn && !perms.overlay) "display over other apps to block distracting apps" else null
    )
    if (missing.isEmpty()) return
    PaceCard(modifier = modifier, borderColor = MaterialTheme.colorScheme.primary) {
        Text("Finish setup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "Allow " + missing.joinToString(", ") + ".",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FilledTonalButton(onClick = openSettings) { Text("Review permissions") }
    }
}
