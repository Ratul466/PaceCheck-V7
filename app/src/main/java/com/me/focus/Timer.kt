package com.me.focus

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate

/** The tracker: one running factor, counted from the clock. Tap another factor to switch in one step. */
@Composable
fun TrackTab(ctx: Context, store: Store) {
    val haptic = LocalHapticFeedback.current
    val nowMs by rememberClock(1000L)
    var rev by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var messageVisible by remember { mutableStateOf(false) }
    var messageSeq by remember { mutableIntStateOf(0) }
    var showAddTime by remember { mutableStateOf(false) }

    fun say(text: String) {
        message = text
        messageVisible = true
        messageSeq++
    }

    // the confirmation fades away by itself
    LaunchedEffect(messageSeq) {
        if (messageSeq > 0) {
            delay(6_000L)
            messageVisible = false
        }
    }

    // close a session that has run past bedtime, even while this screen is open
    LaunchedEffect(nowMs / 5000L) {
        Alerts.enforceLimits(ctx, store)
    }

    val state = remember(nowMs, rev) { buildTrack(store, nowMs) }
    val active = state.active
    val activeFactor = state.factors.firstOrNull { it.active }
    val colors = MaterialTheme.colorScheme
    val pace = LocalPaceColors.current
    val ringProgress by animateFloatAsState(activeFactor?.progress ?: 0f, tween(600), label = "trackRing")

    fun switchTo(factor: String?) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val r = Alerts.switchFactor(ctx, store, factor)
        val ended = r.endedFactor
        val started = r.startedFactor
        val text = when {
            !r.changed -> null
            ended != null && started != null -> "$ended saved ${dur(r.bankedMs)}. Now tracking $started."
            ended != null -> "$ended saved ${dur(r.bankedMs)}. Tracking stopped."
            started != null -> "Now tracking $started."
            else -> null
        }
        if (text != null) say(text)
        rev++
    }

    if (showAddTime) {
        AddTimeDialog(
            openTasks = state.openTasks,
            defaultFactor = activeFactor?.factor ?: FACTORS.first(),
            defaultTaskId = 0L,
            onSave = { factor, minutes, taskId, daysAgo ->
                val result = store.addManualTime(factor, minutes, taskId, daysAgo)
                if (result.error == null) {
                    say("Added ${durMin(minutes)} to $factor.")
                    rev++
                }
                result.error
            },
            onDismiss = { showAddTime = false }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        ScreenHeader("Track", "Time is counted from the clock. Switch with one tap.")

        PaceCard {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Space.m)
            ) {
                val ringColor = if (activeFactor != null) categoryColor(activeFactor.factor) else colors.outline
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { ringProgress },
                        modifier = Modifier.size(240.dp),
                        color = ringColor,
                        strokeWidth = 12.dp,
                        trackColor = colors.surfaceContainerHighest
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(hms(state.sessionMs), fontSize = 40.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            active?.factor ?: "Not tracking",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                val startedAt = state.startedAtMin
                val stopsAt = state.stopsAtMin
                if (active != null && startedAt != null) {
                    val stopText = if (stopsAt != null) {
                        val why = if (state.stopReason == StopReason.BEDTIME) "bedtime" else "the 18-hour limit"
                        " It stops automatically at ${fmt(stopsAt)} ($why)."
                    } else ""
                    val taskText = state.activeTaskName?.let { " Working on \"$it\"." } ?: ""
                    Caption("Started at ${fmt(startedAt)}.$taskText The ring shows today's progress toward the ${active.factor} target.$stopText")
                } else {
                    Caption("Pick a factor below to start. Nothing to type: the start time is saved automatically.")
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            state.factors.forEach { f ->
                val c = categoryColor(f.factor)
                if (f.active) {
                    Button(
                        onClick = { switchTo(f.factor) },
                        modifier = Modifier.weight(1f).height(56.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c, contentColor = colors.background)
                    ) { Text(f.factor) }
                } else {
                    OutlinedButton(
                        onClick = { switchTo(f.factor) },
                        modifier = Modifier.weight(1f).height(56.dp)
                    ) { Text(f.factor) }
                }
            }
        }

        if (active != null) {
            OutlinedButton(onClick = { switchTo(null) }, modifier = Modifier.fillMaxWidth()) {
                Text("Stop tracking")
            }
        }

        AnimatedVisibility(
            visible = messageVisible,
            enter = fadeIn(tween(200)) + expandVertically(tween(250)),
            exit = fadeOut(tween(150)) + shrinkVertically(tween(200))
        ) {
            PaceCard(borderColor = pace.good) {
                Text(message, style = MaterialTheme.typography.bodyMedium)
            }
        }

        // --- typed time ---
        PaceCard {
            Text("Forgot to start the timer?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Caption("Type how long you spent and it is added to the factor, and to a task if you pick one.")
            FilledTonalButton(onClick = { showAddTime = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Add time by typing")
            }
            if (state.recentEntries.isNotEmpty()) {
                HorizontalDivider(color = colors.outlineVariant)
                Text("Recently added", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                state.recentEntries.forEach { e ->
                    val day = if (e.date == LocalDate.now()) "today" else "on ${e.date}"
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${dur(e.ms)} of ${e.factor}", style = MaterialTheme.typography.bodyMedium)
                            Caption(day)
                        }
                        TextButton(onClick = {
                            store.removeEntry(e.id)
                            say("Removed ${dur(e.ms)} from ${e.factor}.")
                            rev++
                        }) { Text("Undo") }
                    }
                }
            }
        }

        PaceCard {
            Text("Today", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            FactorStrip(state.factors.map { Pair(it.factor, it.actualMs) }, 0L)
            state.factors.forEach { f ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f)) { CategoryTag(f.factor) }
                    val limit = if (f.budget) "up to ${durMin(f.targetMin)}" else "of ${durMin(f.targetMin)}"
                    Text("${durMin(f.actualMin)} $limit", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        Caption("Sessions are saved to the day they happen on, even across midnight, a restart or a closed app.")
    }
}
