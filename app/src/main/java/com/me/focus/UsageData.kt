package com.me.focus

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

// ---------------------------------------------------------------- Usage

data class AppUsage(val pkg: String, val label: String, val millis: Long, val role: AppRole)

data class UsageState(
    val granted: Boolean,
    val apps: List<AppUsage>,
    val studyApps: List<AppUsage>,
    val totalMs: Long,
    val studyMs: Long,
    val distractingMs: Long,
    val distractingApps: List<AppUsage> = emptyList()
) {
    val topDistraction: AppUsage? get() = apps.filter { it.role == AppRole.DISTRACTING }.maxByOrNull { it.millis }
}

/** loads app usage off the main thread; works (with saved numbers) even when usage access is missing */
suspend fun loadUsage(ctx: Context, store: Store): UsageState = withContext(Dispatchers.Default) {
    val granted = Usage.hasAccess(ctx)
    val study = store.studyApps()
    val dist = store.distracting()
    val today = LocalDate.now()

    val live: List<Pair<String, Long>> = if (granted) Usage.todayByApp(ctx) else emptyList()
    val savedStudy: Map<String, Long> = if (granted) Usage.saveStudyFrom(store, live) else store.studyUse(today)

    fun roleFor(pkg: String): AppRole = when {
        pkg in study -> AppRole.STUDY
        pkg in dist -> AppRole.DISTRACTING
        else -> AppRole.NEUTRAL
    }

    val apps = live.take(40).map { AppUsage(it.first, Usage.label(ctx, it.first), it.second, roleFor(it.first)) }
    val studyList = study
        .filter { Usage.isInstalled(ctx, it) }
        .map { pkg -> AppUsage(pkg, Usage.label(ctx, pkg), savedStudy[pkg] ?: 0L, AppRole.STUDY) }
        .sortedWith(compareByDescending<AppUsage> { it.millis }.thenBy { it.label.lowercase() })

    val liveMs = live.associate { Pair(it.first, it.second) }
    val distractList = dist
        .filter { Usage.isInstalled(ctx, it) }
        .map { pkg -> AppUsage(pkg, Usage.label(ctx, pkg), liveMs[pkg] ?: 0L, AppRole.DISTRACTING) }
        .sortedWith(compareByDescending<AppUsage> { it.millis }.thenBy { it.label.lowercase() })

    UsageState(
        granted = granted,
        apps = apps,
        studyApps = studyList,
        totalMs = live.sumOf { it.second },
        studyMs = studyList.sumOf { it.millis },
        distractingMs = apps.filter { it.role == AppRole.DISTRACTING }.sumOf { it.millis },
        distractingApps = distractList
    )
}

// ---------------------------------------------------------------- Permissions

data class PermissionState(
    val usage: Boolean,
    val notifications: Boolean,
    val popup: Boolean,
    val battery: Boolean,
    val overlay: Boolean
) {
    val coreMissing: Boolean get() = !usage || !notifications
}

fun readPermissions(ctx: Context): PermissionState {
    val nm = ctx.getSystemService(NotificationManager::class.java)
    val pm = ctx.getSystemService(PowerManager::class.java)
    return PermissionState(
        usage = Usage.hasAccess(ctx),
        notifications = nm?.areNotificationsEnabled() ?: false,
        popup = if (Build.VERSION.SDK_INT >= 34) (nm?.canUseFullScreenIntent() ?: false) else true,
        battery = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false,
        overlay = canDrawOverlay(ctx)
    )
}
