package com.me.focus

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier

private const val SETUP_STEPS = 3

/**
 * First-run setup in three short steps: your factors, your weekday routine, your weekend routine.
 * Everything is pre-filled, so tapping Next three times is enough. Each step has a Back button
 * and the default-settings shortcut is always on the first step, so there is no dead end.
 */
@Composable
fun OnboardingScreen(store: Store, canCancel: Boolean, onDone: () -> Unit) {
    val existing = store.hasRoutines()
    var step by rememberSaveable { mutableStateOf(0) }
    var rev by remember { mutableIntStateOf(0) }
    var weekdayCode by rememberSaveable {
        mutableStateOf((if (existing) store.routine(DayType.WEEKDAY) else Presets.weekday("Student")).encode())
    }
    var weekendCode by rememberSaveable {
        mutableStateOf((if (existing) store.routine(DayType.WEEKEND) else Presets.weekend("Student")).encode())
    }
    var mask by rememberSaveable { mutableStateOf(store.weekendMask()) }
    var rhythm by rememberSaveable { mutableStateOf(store.rhythmOn()) }

    val weekday = Routine.decode(weekdayCode) ?: Presets.weekday("Student")
    val weekend = Routine.decode(weekendCode) ?: Presets.weekend("Student")
    val defs = remember(rev) { store.factorDefs() }

    BackHandler(enabled = step > 0) { step-- }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { inner ->
        Column(
            Modifier
                .padding(inner)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            ScreenHeader(
                if (existing) "Run setup again" else "Set up your routine",
                "Step ${step + 1} of $SETUP_STEPS. You can change everything later in the Plan tab."
            )
            LinearProgressIndicator(
                progress = { (step + 1) / SETUP_STEPS.toFloat() },
                modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )

            when (step) {
                0 -> {
                    SectionLabel("1. Your factors")
                    Caption("Factors are the ways you split your day. Rename them, add your own, or remove the ones you do not need.")
                    FactorEditor(
                        store = store,
                        defs = defs,
                        onChanged = { rev++ },
                        onRenamed = { old, new ->
                            weekdayCode = (Routine.decode(weekdayCode)?.renamed(old, new))?.encode() ?: weekdayCode
                            weekendCode = (Routine.decode(weekendCode)?.renamed(old, new))?.encode() ?: weekendCode
                        }
                    )
                }
                1 -> {
                    SectionLabel("2. Weekday routine")
                    PresetsCard(weekday, weekend) { name ->
                        weekdayCode = Presets.applyTo(weekday, Presets.weekday(name)).encode()
                        weekendCode = Presets.applyTo(weekend, Presets.weekend(name)).encode()
                    }
                    PaceCard(contentPadding = Space.s) {
                        ToggleRow(
                            "Day and night rhythm",
                            "Optional. Adds wake-up and bedtime so pace, quiet hours and bedtime stops work.",
                            rhythm
                        ) { rhythm = it }
                    }
                    key(rev) { RoutineEditor("Weekday routine", weekday, rhythm) { weekdayCode = it.encode() } }
                }
                else -> {
                    SectionLabel("3. Weekend routine")
                    PaceCard(contentPadding = Space.s, spacing = Space.s) {
                        Column(Modifier.padding(horizontal = Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                            Text("Weekend days", style = MaterialTheme.typography.titleMedium)
                            DayChips(mask) { mask = it }
                        }
                    }
                    key(rev) { RoutineEditor("Weekend routine", weekend, rhythm) { weekendCode = it.encode() } }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                if (step > 0) {
                    OutlinedButton(onClick = { step-- }, modifier = Modifier.weight(1f)) { Text("Back") }
                }
                if (step < SETUP_STEPS - 1) {
                    Button(onClick = { step++ }, modifier = Modifier.weight(1f)) { Text("Next") }
                } else {
                    Button(
                        onClick = {
                            store.saveSetup(weekday, weekend, mask, rhythm)
                            onDone()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Start tracking") }
                }
            }

            if (!existing && step == 0) {
                TextButton(
                    onClick = {
                        store.applyPreset("Student")
                        onDone()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Skip and use the defaults") }
            } else if (existing && canCancel) {
                TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
            }
        }
    }
}
