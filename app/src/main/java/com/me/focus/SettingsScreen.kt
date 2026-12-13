package com.me.focus

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private enum class PendingAction { NONE, RESTORE, RESET }

@Composable
private fun SettingRow(title: String, description: String, trailing: @Composable () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun PermissionRow(title: String, okText: String, needText: String, ok: Boolean, actionLabel: String, onAction: () -> Unit) {
    val pace = LocalPaceColors.current
    SettingRow(title, if (ok) okText else needText) {
        if (ok) {
            Text("On", style = MaterialTheme.typography.labelLarge, color = pace.good)
        } else {
            FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun OptionRow(
    title: String,
    description: String,
    options: List<Pair<Int, String>>,
    selected: Int,
    onPick: (Int) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            options.forEach { o -> ChoiceChip(o.second, selected == o.first, Modifier.weight(1f)) { onPick(o.first) } }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionLabel(title)
    PaceCard(contentPadding = Space.s, spacing = 0.dp, content = content)
}

@Composable
fun SettingsScreen(
    ctx: Context,
    store: Store,
    resumeTick: Int,
    onRequestNotifications: () -> Unit,
    goTab: (Int) -> Unit,
    onRunSetup: () -> Unit,
    onReplayTutorial: () -> Unit,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    val perms = remember(resumeTick) { readPermissions(ctx) }
    val divider = MaterialTheme.colorScheme.outlineVariant
    val darkNow = resolveDark(appearance)
    var loud by remember { mutableStateOf(store.loud()) }
    var popup by remember { mutableStateOf(store.popup()) }
    var idleAlert by remember { mutableIntStateOf(store.idleAlertMin()) }
    var cooldown by remember { mutableIntStateOf(store.cooldownSec()) }
    var strict by remember { mutableStateOf(store.strict()) }
    var guardOn by remember { mutableStateOf(store.guardOn()) }
    var remind by remember { mutableStateOf(store.scheduleRemindersOn()) }
    var checkIn by remember { mutableStateOf(store.checkIn()) }
    var goal by remember { mutableIntStateOf(store.goal()) }
    var crash by remember { mutableStateOf(store.lastCrash()) }
    var testSent by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf(PendingAction.NONE) }

    when (pending) {
        PendingAction.RESTORE -> ConfirmDialog(
            title = "Restore backup?",
            text = "This replaces your routines, tracked time and study-app history with the backup in your clipboard.",
            confirmLabel = "Restore",
            onConfirm = {
                val text = readClipboardText(ctx)
                val result = if (text.isNullOrBlank()) {
                    ImportResult(false, "The clipboard is empty. Copy your backup text first.")
                } else {
                    store.importJson(text)
                }
                if (result.ok) Alerts.refreshStatus(ctx, store)
                info = result.message
                pending = PendingAction.NONE
            },
            onDismiss = { pending = PendingAction.NONE }
        )
        PendingAction.RESET -> ConfirmDialog(
            title = "Delete all data?",
            text = "Your routines, tracked time, study-app history and settings will be erased from this phone. This cannot be undone.",
            confirmLabel = "Delete everything",
            destructive = true,
            onConfirm = {
                store.resetAll()
                Alerts.cancelAll(ctx)
                loud = store.loud()
                popup = store.popup()
                idleAlert = store.idleAlertMin()
                cooldown = store.cooldownSec()
                strict = store.strict()
                guardOn = store.guardOn()
                remind = store.scheduleRemindersOn()
                checkIn = store.checkIn()
                goal = store.goal()
                crash = ""
                onAppearance(Appearance())
                info = "All data was deleted. Run setup again to choose new routines."
                pending = PendingAction.NONE
            },
            onDismiss = { pending = PendingAction.NONE }
        )
        PendingAction.NONE -> Unit
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { inner ->
        Column(
            Modifier
                .padding(inner)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            ScreenHeader("Settings", "Appearance, permissions, guard, alerts and your data.") {
                TextButton(onClick = onClose) { Text("Done") }
            }

            // ---------------- appearance ----------------
            Group("Appearance") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.s),
                    verticalArrangement = Arrangement.spacedBy(Space.s)
                ) {
                    Text("Theme", style = MaterialTheme.typography.bodyLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        listOf(0 to "System", 1 to "Light", 2 to "Dark").forEach { mode ->
                            ChoiceChip(mode.second, appearance.mode == mode.first, Modifier.weight(1f)) {
                                onAppearance(appearance.copy(mode = mode.first))
                            }
                        }
                    }
                }
                HorizontalDivider(color = divider)
                ToggleRow(
                    "Pure black dark mode",
                    if (darkNow) "True black backgrounds, easier on OLED screens and battery."
                    else "Takes effect when the app is in dark mode.",
                    appearance.pureBlack,
                    enabled = darkNow
                ) { onAppearance(appearance.copy(pureBlack = it)) }
                HorizontalDivider(color = divider)
                Column(
                    Modifier.fillMaxWidth().padding(vertical = Space.s),
                    verticalArrangement = Arrangement.spacedBy(Space.s)
                ) {
                    Text("Color palette", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = Space.m))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = Space.m),
                        horizontalArrangement = Arrangement.spacedBy(Space.s)
                    ) {
                        Palettes.all.forEach { def ->
                            PalettePreview(
                                def = def,
                                dark = darkNow,
                                pureBlack = appearance.pureBlack,
                                selected = appearance.palette == def.id
                            ) { onAppearance(appearance.copy(palette = def.id)) }
                        }
                    }
                }
            }

            // ---------------- permissions ----------------
            Group("Permissions") {
                PermissionRow(
                    "Usage access", "Allowed. Study and distracting apps can be tracked.",
                    "Needed to time study apps and detect distracting ones.", perms.usage, "Allow"
                ) { openUsageAccess(ctx) }
                HorizontalDivider(color = divider)
                PermissionRow(
                    "Notifications", "Allowed. Alerts and the quick-switch buttons can reach you.",
                    "Needed for alerts and the quick-switch notification.", perms.notifications, "Allow"
                ) { onRequestNotifications() }
                HorizontalDivider(color = divider)
                PermissionRow(
                    "Pop-up alerts", "Allowed. Alerts can appear over other apps.",
                    "Alerts may only show in the notification shade.", perms.popup, "Allow"
                ) { openPopupSettings(ctx) }
                HorizontalDivider(color = divider)
                PermissionRow(
                    "Display over other apps", "Allowed. The block screen can cover distracting apps.",
                    "Needed to block distracting apps. Without it you only get a pop-up alert.", perms.overlay, "Allow"
                ) { openOverlaySettings(ctx) }
                HorizontalDivider(color = divider)
                PermissionRow(
                    "Background activity", "Unrestricted. Alerts keep working when the screen is off.",
                    "Your phone may stop PaceCheck in the background. Tracked time is never lost.", perms.battery, "Fix"
                ) { requestBatteryExemption(ctx) }
            }
            if (perms.coreMissing || !perms.battery) {
                Caption("Some phones also hide a \"Battery\" or \"Auto-start\" switch inside App info. Use the button below if alerts still stop.")
                OutlinedButton(onClick = { openAppDetails(ctx) }, modifier = Modifier.fillMaxWidth()) { Text("Open app info") }
            }

            // ---------------- guard and reminders ----------------
            Group("Distraction guard and reminders") {
                ToggleRow(
                    "Block distracting apps",
                    "While a guarded factor is running, opening a distracting app shows a block screen. Choose which factors are guarded in the Plan tab.",
                    guardOn
                ) {
                    guardOn = it
                    store.setBool("guard", it)
                }
                HorizontalDivider(color = divider)
                ToggleRow(
                    "Schedule reminders",
                    "When a planned block starts and you are not on it, get a reminder with Tomorrow, Later today and Skip today.",
                    remind
                ) {
                    remind = it
                    store.setBool("schedRemind", it)
                }
                if (guardOn && !perms.overlay) {
                    HorizontalDivider(color = divider)
                    SettingRow("Display over other apps", "Allow it so the block screen can appear over other apps.") {
                        FilledTonalButton(onClick = { openOverlaySettings(ctx) }) { Text("Allow") }
                    }
                }
                if (guardOn && !perms.usage) {
                    HorizontalDivider(color = divider)
                    SettingRow("Usage access", "Needed to see which app is open.") {
                        FilledTonalButton(onClick = { openUsageAccess(ctx) }) { Text("Allow") }
                    }
                }
            }

            // ---------------- alerts ----------------
            Group("Alerts") {
                ToggleRow("Pop-up on screen", "Show alerts as a banner over any app and wake the screen when locked.", popup) {
                    popup = it
                    store.setBool("popup", it)
                }
                HorizontalDivider(color = divider)
                ToggleRow("Alarm sound and strong vibration", "Plays the alarm tone even if media is quiet.", loud) {
                    loud = it
                    store.setBool("loud", it)
                }
                HorizontalDivider(color = divider)
                OptionRow(
                    "Alert when idle for", "A pop-up with a one-tap Start Study button after this long on Idle.",
                    listOf(0 to "Off", 20 to "20m", 30 to "30m", 45 to "45m", 60 to "60m"), idleAlert
                ) {
                    idleAlert = it
                    store.setInt("idleAlert", it)
                }
                HorizontalDivider(color = divider)
                OptionRow(
                    "Repeat pop-up alerts every", "How often to alert when the block screen cannot be shown (no overlay permission).",
                    listOf(30 to "30s", 60 to "1m", 120 to "2m", 300 to "5m"), cooldown
                ) {
                    cooldown = it
                    store.setInt("cooldown", it)
                }
                HorizontalDivider(color = divider)
                ToggleRow("Strict mode", "Without the block screen, alert every 20 seconds with a firm stop message.", strict) {
                    strict = it
                    store.setBool("strict", it)
                }
                HorizontalDivider(color = divider)
                ToggleRow("Evening check-in", "A nudge about two hours before bedtime if your study target is slipping. Needs the day and night rhythm.", checkIn) {
                    checkIn = it
                    store.setBool("checkIn", it)
                }
            }
            OutlinedButton(
                onClick = {
                    Alerts.createChannels(ctx)
                    Alerts.alert(ctx, Alerts.ID_TEST, "Test alert", "This is how your PaceCheck alerts look. Tap to open the app.")
                    testSent = true
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Send a test alert") }
            if (testSent) {
                Caption(
                    if (perms.notifications) "No pop-up? Open notification settings and set \"Strong alerts\" to show as a pop-up on screen."
                    else "Notifications are blocked. Allow them above first.",
                    LocalPaceColors.current.warn
                )
            }
            OutlinedButton(onClick = { openNotificationSettings(ctx) }, modifier = Modifier.fillMaxWidth()) {
                Text("Open notification settings")
            }

            // ---------------- planning ----------------
            Group("Planning") {
                OptionRow(
                    "Daily goal", "A day counts toward your streak when its alignment reaches this level.",
                    listOf(60 to "60%", 70 to "70%", 80 to "80%", 90 to "90%"), goal
                ) {
                    goal = it
                    store.setInt("goal", it)
                }
                HorizontalDivider(color = divider)
                SettingRow("Plan", "Factors, weekday and weekend targets, weekend days and the schedule.") {
                    FilledTonalButton(onClick = { goTab(1) }) { Text("Edit") }
                }
                HorizontalDivider(color = divider)
                SettingRow("Apps", "Tag apps as Study or Distracting.") {
                    FilledTonalButton(onClick = { goTab(3) }) { Text("Manage") }
                }
                HorizontalDivider(color = divider)
                SettingRow("Run setup again", "Step through the routine setup from the start.") {
                    FilledTonalButton(onClick = onRunSetup) { Text("Start") }
                }
            }

            // ---------------- help ----------------
            Group("Help") {
                SettingRow("Replay the tutorial", "A short tour of factors, tasks, the guard, the schedule and Stats.") {
                    FilledTonalButton(onClick = onReplayTutorial) { Text("Replay") }
                }
            }

            // ---------------- data ----------------
            Group("Your data") {
                SettingRow("Export backup", "Share a backup of your routines, tracked time and study-app history.") {
                    FilledTonalButton(onClick = { shareText(ctx, store.exportJson(), "PaceCheck backup") }) { Text("Export") }
                }
                HorizontalDivider(color = divider)
                SettingRow("Restore backup", "Copy a backup to the clipboard, then restore it here.") {
                    FilledTonalButton(onClick = { pending = PendingAction.RESTORE }) { Text("Restore") }
                }
                HorizontalDivider(color = divider)
                SettingRow("Delete all data", "Erase everything stored by PaceCheck on this phone.") {
                    OutlinedButton(onClick = { pending = PendingAction.RESET }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (info != null) Caption(info ?: "")
            Caption("Everything is saved to the phone the moment it changes.")

            // ---------------- diagnostics ----------------
            if (crash.isNotEmpty()) {
                Group("Diagnostics") {
                    Column(Modifier.fillMaxWidth().padding(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        Text("Last crash report", fontWeight = FontWeight.SemiBold)
                        Text(crash.take(900), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            FilledTonalButton(onClick = { shareText(ctx, crash, "Send crash report") }) { Text("Share report") }
                            OutlinedButton(onClick = { store.clearCrash(); crash = "" }) { Text("Clear") }
                        }
                    }
                }
            }

            Caption("PaceCheck ${appVersion(ctx)}")
        }
    }
}
