package com.me.focus

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun roleLabel(r: AppRole): String = when (r) {
    AppRole.NEUTRAL -> "Normal"
    AppRole.STUDY -> "Study"
    AppRole.DISTRACTING -> "Distracting"
}

@Composable
private fun AppPickerDialog(ctx: Context, title: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val apps by produceState<List<Pair<String, String>>?>(null) {
        value = withContext(Dispatchers.Default) { Usage.installedApps(ctx) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val list = apps
                if (list == null) {
                    Text("Loading apps...", style = MaterialTheme.typography.bodyMedium)
                } else {
                    val shown = list.filter { it.second.contains(query.trim(), ignoreCase = true) }
                    if (shown.isEmpty()) {
                        Text("No matching apps.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(shown, key = { it.first }) { app ->
                                ListItem(
                                    headlineContent = { Text(app.second, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.clickable { onPick(app.first) },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

/** the three tags an app can have, shown as one row of buttons */
@Composable
private fun RoleChips(current: AppRole, onPick: (AppRole) -> Unit) {
    val pace = LocalPaceColors.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        listOf(AppRole.STUDY, AppRole.NEUTRAL, AppRole.DISTRACTING).forEach { role ->
            val accent = when (role) {
                AppRole.STUDY -> pace.study
                AppRole.DISTRACTING -> pace.bad
                AppRole.NEUTRAL -> null
            }
            ChoiceChip(roleLabel(role), current == role, Modifier.weight(1f), accent) { onPick(role) }
        }
    }
}

/** a short list of apps with a tag and today's time, and a button to add more */
@Composable
private fun TaggedAppsCard(
    apps: List<AppUsage>,
    empty: String,
    addLabel: String,
    note: String,
    onRemove: (AppUsage) -> Unit,
    onAdd: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    PaceCard {
        if (apps.isEmpty()) {
            Text(empty, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        apps.forEach { a ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(dur(a.millis) + " today", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                TextButton(onClick = { onRemove(a) }) { Text("Remove") }
            }
        }
        FilledTonalButton(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text(addLabel) }
        Caption(note)
    }
}

@Composable
fun UsageTab(ctx: Context, store: Store, resumeTick: Int) {
    var rev by remember { mutableIntStateOf(0) }
    var pickerRole by remember { mutableStateOf<AppRole?>(null) }
    val granted = remember(resumeTick) { Usage.hasAccess(ctx) }
    val colors = MaterialTheme.colorScheme
    val pace = LocalPaceColors.current

    // reload every 15 seconds, and straight away after a change; always off the main thread
    val usage by produceState<UsageState?>(null, granted, rev, resumeTick) {
        while (true) {
            value = try {
                loadUsage(ctx, store)
            } catch (e: Exception) {
                UsageState(granted, emptyList(), emptyList(), 0L, 0L, 0L)
            }
            delay(15_000L)
        }
    }

    val picking = pickerRole
    if (picking != null) {
        AppPickerDialog(
            ctx = ctx,
            title = if (picking == AppRole.STUDY) "Add a study app" else "Add a distracting app",
            onPick = { pkg ->
                store.setRole(pkg, picking)
                pickerRole = null
                rev++
            },
            onDismiss = { pickerRole = null }
        )
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        item { ScreenHeader("Usage", "Screen time today, with every app tagged Study, Normal or Distracting.") }

        if (!granted) {
            item {
                PaceCard(borderColor = colors.primary) {
                    Text("Usage access needed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "PaceCheck needs this permission to see which apps you use, so it can time your study apps and block distracting ones. Everything else works without it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                    Button(onClick = { openUsageAccess(ctx) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Open usage access settings")
                    }
                }
            }
        }

        val u = usage
        if (u == null) {
            item { Caption("Loading usage...") }
            return@LazyColumn
        }

        // --- summary ---
        item {
            PaceCard {
                Row(Modifier.fillMaxWidth()) {
                    StatBlock(if (u.granted) dur(u.totalMs) else "--", "Total today", Modifier.weight(1f))
                    StatBlock(dur(u.studyMs), "Study apps", Modifier.weight(1f))
                    StatBlock(if (u.granted) dur(u.distractingMs) else "--", "Distracting", Modifier.weight(1f))
                }
                if (u.granted && u.totalMs > 0L) {
                    ProgressLine(u.studyMs.toFloat() / u.totalMs, pace.study)
                    Caption("${(u.studyMs * 100 / u.totalMs).toInt()}% of your screen time is in study apps.")
                }
                val top = u.topDistraction
                if (top != null) Caption("Biggest distraction: ${top.label}, ${dur(top.millis)}.", pace.warn)
            }
        }

        // --- study apps ---
        item { SectionLabel("Study apps") }
        item {
            TaggedAppsCard(
                apps = u.studyApps,
                empty = "No study apps yet. Add the apps you learn, read or take notes with.",
                addLabel = "Add a study app",
                note = "Time in these apps is saved every day and shown on the Stats tab.",
                onRemove = {
                    store.setRole(it.pkg, AppRole.NEUTRAL)
                    rev++
                },
                onAdd = { pickerRole = AppRole.STUDY }
            )
        }

        // --- distracting apps ---
        item { SectionLabel("Distracting apps") }
        item {
            TaggedAppsCard(
                apps = u.distractingApps,
                empty = "No distracting apps yet. Add the apps that pull you away.",
                addLabel = "Add a distracting app",
                note = "These are blocked while a guarded factor is running. Turn the guard on or off in Settings.",
                onRemove = {
                    store.setRole(it.pkg, AppRole.NEUTRAL)
                    rev++
                },
                onAdd = { pickerRole = AppRole.DISTRACTING }
            )
        }

        // --- today's apps ---
        if (u.granted) {
            item { SectionLabel("Today's apps") }
            if (u.apps.isEmpty()) {
                item { PaceCard { Text("No app usage recorded yet today.", color = colors.onSurfaceVariant) } }
            } else {
                val maxMs = u.apps.maxOf { it.millis }.coerceAtLeast(1L)
                items(u.apps, key = { "app-${it.pkg}" }) { a ->
                    val accent = when (a.role) {
                        AppRole.STUDY -> pace.study
                        AppRole.DISTRACTING -> pace.bad
                        AppRole.NEUTRAL -> colors.primary
                    }
                    PaceCard(modifier = Modifier.animateItem()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                a.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(dur(a.millis), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                        }
                        ProgressLine(a.millis.toFloat() / maxMs, accent)
                        RoleChips(a.role) { role ->
                            store.setRole(a.pkg, role)
                            rev++
                        }
                    }
                }
            }
        }
    }
}
