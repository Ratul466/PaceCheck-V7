package com.me.focus

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    /** bumps every time the app comes to the front, so permission status refreshes after returning from system settings */
    private var resumeTick by mutableIntStateOf(0)

    /** the chosen look; changing it re-themes the whole app at once */
    private var appearance by mutableStateOf(Appearance())

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        startWatch()
        resumeTick++
    }

    private fun startWatch() {
        try {
            startForegroundService(Intent(this, WatchService::class.java))
        } catch (e: Exception) {
            // Android refused right now; the next launch retries
        }
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings(this)
        }
    }

    /**
     * Asks Android to run this window at the display's highest refresh rate (120Hz on phones that have it),
     * at the same resolution. Compose follows the display's frame clock, so animations then render at that rate.
     */
    @Suppress("DEPRECATION")
    private fun requestHighRefreshRate() {
        try {
            val disp = if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay
            if (disp == null) return
            val current = disp.mode
            var best = current
            for (m in disp.supportedModes) {
                val sameSize = m.physicalWidth == current.physicalWidth && m.physicalHeight == current.physicalHeight
                if (sameSize && m.refreshRate > best.refreshRate) best = m
            }
            val lp = window.attributes
            lp.preferredDisplayModeId = best.modeId
            lp.preferredRefreshRate = best.refreshRate
            window.attributes = lp
        } catch (e: Exception) {
            // not supported on this phone; it simply stays at its normal rate
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        appearance = Store(this).appearance()
        requestHighRefreshRate()
        Alerts.createChannels(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        startWatch()
        setContent {
            val dark = resolveDark(appearance)
            // keep status and navigation bar icons readable when the chosen mode differs from the system's
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
                )
                onDispose { }
            }
            PaceTheme(appearance) {
                App(
                    ctx = this,
                    resumeTick = resumeTick,
                    appearance = appearance,
                    onAppearance = { a ->
                        appearance = a
                        Store(this).saveAppearance(a)
                    },
                    onRequestNotifications = { requestNotifications() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        checkpoint()
        requestHighRefreshRate()
        resumeTick++
        if (!WatchService.running) startWatch()
    }

    override fun onPause() {
        checkpoint()
        super.onPause()
    }

    /** keeps today's record and the bedtime / 18-hour limits current; every write is already saved to disk */
    private fun checkpoint() {
        try {
            Alerts.enforceLimits(this, Store(this))
        } catch (e: Exception) {
            // never block the screen because of bookkeeping
        }
    }
}

private val TAB_LABELS = listOf("Today", "Plan", "Track", "Usage", "Stats")

@Composable
fun App(
    ctx: Context,
    resumeTick: Int,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    onRequestNotifications: () -> Unit
) {
    val store = remember { Store(ctx) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // first open: ask for the weekday and weekend routines before anything else
    var onboarding by rememberSaveable { mutableStateOf(!store.hasRoutines()) }

    var tutorial by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = onboarding && store.hasRoutines()) { onboarding = false }
    BackHandler(enabled = !onboarding && showSettings) { showSettings = false }
    BackHandler(enabled = !onboarding && !showSettings && tab != 0) { tab = 0 }

    if (onboarding) {
        OnboardingScreen(
            store = store,
            canCancel = store.hasRoutines(),
            onDone = {
                onboarding = false
                if (!store.tutorialSeen()) tutorial = true
            }
        )
        return
    }

    if (tutorial) {
        TutorialScreen(onClose = {
            store.markTutorialSeen()
            tutorial = false
        })
        return
    }

    if (showSettings) {
        SettingsScreen(
            ctx = ctx,
            store = store,
            resumeTick = resumeTick,
            onRequestNotifications = onRequestNotifications,
            goTab = { t ->
                tab = t
                showSettings = false
            },
            onRunSetup = {
                showSettings = false
                onboarding = true
            },
            onReplayTutorial = {
                showSettings = false
                tutorial = true
            },
            appearance = appearance,
            onAppearance = onAppearance,
            onClose = { showSettings = false }
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                TAB_LABELS.forEachIndexed { i, label ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { NavGlyph(i) },
                        label = { Text(label) },
                        alwaysShowLabel = true
                    )
                }
            }
        }
    ) { inner ->
        Box(Modifier.padding(inner).fillMaxSize()) {
            Crossfade(targetState = tab, animationSpec = tween(220), label = "tabs") { t ->
                when (t) {
                    0 -> TodayTab(ctx, store, resumeTick, goTrack = { tab = 2 }, openSettings = { showSettings = true })
                    1 -> PlanTab(store)
                    2 -> TrackTab(ctx, store)
                    3 -> UsageTab(ctx, store, resumeTick)
                    else -> StatsTab(ctx, store)
                }
            }
        }
    }
}
