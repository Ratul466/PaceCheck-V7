package com.me.focus

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight

private data class TutorialPage(val title: String, val intro: String, val points: List<String>)

private val TUTORIAL_PAGES = listOf(
    TutorialPage(
        "Your day, in factors",
        "PaceCheck splits your day into factors, like Study, Rest and Idle, and compares each day with your routine.",
        listOf(
            "Plan tab: set a weekday and a weekend routine, with a target for each factor.",
            "Goals are reached (Study, Rest). Budgets are stayed under (Idle).",
            "Today tab: tap Start on a factor. Time is counted from the clock, even if the app is closed."
        )
    ),
    TutorialPage(
        "Edit factors and times",
        "Nothing is fixed. You choose how many factors you have and what they are called.",
        listOf(
            "Plan tab, Factors: rename, add or remove factors at any time.",
            "Type hours and minutes straight into a field, or use - and +.",
            "Pick which days are weekend days with the day buttons."
        )
    ),
    TutorialPage(
        "Tasks and hold to complete",
        "Tasks are the things you want to finish. Each one belongs to a factor.",
        listOf(
            "Add a task on Today or Plan, with an optional target time.",
            "Press and hold a task or a factor card until it fills with green to complete it.",
            "Let go early and nothing happens. After completing, tap Undo to take it back."
        )
    ),
    TutorialPage(
        "Apps and the guard",
        "The Usage tab shows time in your apps. Tag each one as Study, Normal or Distracting.",
        listOf(
            "Study app time is saved for every day.",
            "While a guarded factor runs, opening a distracting app shows a block screen.",
            "The guard needs Usage access and Display over other apps. Settings explains how to allow them."
        )
    ),
    TutorialPage(
        "Schedule and reminders",
        "Plan when things should happen with time blocks, for example Study at 18:00 for an hour.",
        listOf(
            "Plan tab, Schedule: add a block with a factor, a start time, a length and the days.",
            "If you are not on it when the time comes, you get a reminder.",
            "Move it to another day, do it later today, or skip it for today."
        )
    ),
    TutorialPage(
        "Stats for every day",
        "Every day is saved, so you can look back at any of them.",
        listOf(
            "Stats tab: drag the slider or tap a bar to pick a day.",
            "See each factor against its target, tasks done, study app time and distractions.",
            "Replay this tour any time from Settings."
        )
    )
)

/** A short tour of the app. It can be left at any page with Skip or the back button, and replayed from Settings. */
@Composable
fun TutorialScreen(onClose: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(0) }
    val last = TUTORIAL_PAGES.size - 1
    val current = TUTORIAL_PAGES[page.coerceIn(0, last)]

    BackHandler { if (page > 0) page-- else onClose() }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { inner ->
        Column(
            Modifier
                .padding(inner)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            ScreenHeader("Quick tour", "Page ${page + 1} of ${TUTORIAL_PAGES.size}") {
                TextButton(onClick = onClose) { Text("Skip") }
            }
            LinearProgressIndicator(
                progress = { (page + 1) / TUTORIAL_PAGES.size.toFloat() },
                modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            PaceCard {
                Text(current.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(current.intro, style = MaterialTheme.typography.bodyLarge)
                current.points.forEach { point ->
                    Text("•  $point", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                if (page > 0) {
                    OutlinedButton(onClick = { page-- }, modifier = Modifier.weight(1f)) { Text("Back") }
                }
                if (page < last) {
                    Button(onClick = { page++ }, modifier = Modifier.weight(1f)) { Text("Next") }
                } else {
                    Button(onClick = onClose, modifier = Modifier.weight(1f)) { Text("Done") }
                }
            }
        }
    }
}
