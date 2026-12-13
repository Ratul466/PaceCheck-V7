package com.me.focus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight

/*
 * Editing the factors themselves (names, how many, goal or budget) and the targets set for each one.
 * Used by the first-run setup and by the Plan tab.
 */

/** Targets and awake window for one kind of day, one typed field per factor. */
@Composable
fun RoutineEditor(title: String, routine: Routine, rhythm: Boolean, onChange: (Routine) -> Unit) {
    val pace = LocalPaceColors.current
    PaceCard {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        FACTORS.forEach { f ->
            key(f) {
                TimeField(
                    label = if (FactorRegistry.isBudget(f)) "$f budget (stay under)" else "$f target",
                    minutes = routine.targetMin(f),
                    maxMinutes = Routine.MAX_TARGET_MIN,
                    onChange = { onChange(routine.withTarget(f, it)) }
                )
            }
        }
        if (rhythm) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TimeField("Wake up", routine.wakeMin, 1439, { onChange(routine.copy(wakeMin = it)) }, clock = true, step = 15)
            TimeField("Bedtime", routine.sleepMin, 1439, { onChange(routine.copy(sleepMin = it)) }, clock = true, step = 15)
        }
        val load = planLoad(routine, rhythm)
        if (load != null) {
            if (load.first > load.second) {
                Caption("Targets add up to ${durMin(load.first)} but you are only awake ${durMin(load.second)}.", pace.warn)
            } else {
                Caption("Targets use ${durMin(load.first)} of your ${durMin(load.second)} awake time.")
            }
        } else {
            Caption("Goals are reached. Budgets are stayed under. Type hours and minutes, or use - and +.")
        }
    }
}

/** asks for a factor name (and, when adding, whether it is a goal or a budget) */
@Composable
fun FactorNameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    askKind: Boolean,
    onConfirm: (name: String, budget: Boolean) -> String?,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    var budget by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= FactorRegistry.MAX_NAME) name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (askKind) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        ChoiceChip("Goal", !budget, Modifier.weight(1f)) { budget = false }
                        ChoiceChip("Budget", budget, Modifier.weight(1f)) { budget = true }
                    }
                    Caption(if (budget) "A budget is a limit to stay under, like Idle." else "A goal is a target to reach, like Study.")
                }
                val message = problem
                if (message != null) Caption(message, MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val error = onConfirm(name, budget)
                if (error == null) onDismiss() else problem = error
            }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * The list of factors with rename, remove, goal/budget and the distraction block.
 * Changes are saved straight away; [onChanged] tells the screen to reload, and [onRenamed] lets setup keep its drafts in step.
 */
@Composable
fun FactorEditor(
    store: Store,
    defs: List<FactorDef>,
    onChanged: () -> Unit,
    onRenamed: (old: String, new: String) -> Unit = { _, _ -> }
) {
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var removeTarget by remember { mutableStateOf<String?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    val renaming = renameTarget
    if (renaming != null) {
        FactorNameDialog(
            title = "Rename $renaming",
            initial = renaming,
            confirmLabel = "Rename",
            askKind = false,
            onConfirm = { newName, _ ->
                val clean = FactorRegistry.clean(newName)
                val error = store.renameFactor(renaming, newName)
                if (error == null) {
                    onRenamed(renaming, clean)
                    onChanged()
                }
                error
            },
            onDismiss = { renameTarget = null }
        )
    }
    if (showAdd) {
        FactorNameDialog(
            title = "Add a factor",
            initial = "",
            confirmLabel = "Add",
            askKind = true,
            onConfirm = { newName, isBudget ->
                val error = store.addFactor(newName, isBudget)
                if (error == null) onChanged()
                error
            },
            onDismiss = { showAdd = false }
        )
    }
    val removing = removeTarget
    if (removing != null) {
        ConfirmDialog(
            title = "Remove $removing?",
            text = "Time already logged stays in your history. Tasks and schedule blocks using it move to another factor.",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                note = store.removeFactor(removing)
                removeTarget = null
                onChanged()
            },
            onDismiss = { removeTarget = null }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        defs.forEach { def ->
            key(def.name) {
                PaceCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f)) { CategoryTag(def.name) }
                        TextButton(onClick = { renameTarget = def.name }) { Text("Rename") }
                        TextButton(onClick = { removeTarget = def.name }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        ChoiceChip("Goal", !def.budget, Modifier.weight(1f)) {
                            store.setFactorKind(def.name, false)
                            onChanged()
                        }
                        ChoiceChip("Budget", def.budget, Modifier.weight(1f)) {
                            store.setFactorKind(def.name, true)
                            onChanged()
                        }
                    }
                    if (!def.budget) {
                        ToggleRow(
                            "Block distracting apps",
                            "While ${def.name} is running, distracting apps are blocked.",
                            def.guard
                        ) {
                            store.setFactorGuard(def.name, it)
                            onChanged()
                        }
                    }
                }
            }
        }
        val message = note
        if (message != null) Caption(message)
        FilledTonalButton(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) { Text("Add a factor") }
        Caption("Rename, add or remove factors freely. Goals are reached, budgets are stayed under.")
    }
}
