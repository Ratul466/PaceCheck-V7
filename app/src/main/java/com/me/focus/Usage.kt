package com.me.focus

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import java.time.LocalDate
import java.time.ZoneId

/** Everything about "which app is on screen" and "how long was it used today". */
object Usage {
    private var fg: String? = null
    private var fgClass: String? = null
    private var since = 0L
    private var lastCheck = 0L

    fun hasAccess(ctx: Context): Boolean = try {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        if (mode == AppOpsManager.MODE_DEFAULT) {
            ctx.checkCallingOrSelfPermission("android.permission.PACKAGE_USAGE_STATS") == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    } catch (e: Exception) {
        false
    }

    private fun startOfDayMs(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun homePackages(ctx: Context): Set<String> = try {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        ctx.packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName }.toSet()
    } catch (e: Exception) {
        emptySet()
    }

    /**
     * (package, milliseconds on screen today), biggest first.
     * Built from open/close events, so it only counts time an app was really in front.
     */
    fun todayByApp(ctx: Context, nowMs: Long = System.currentTimeMillis()): List<Pair<String, Long>> {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
        val events = try {
            usm.queryEvents(startOfDayMs(), nowMs)
        } catch (ex: Exception) {
            null
        }
        if (events == null) return emptyList()

        val totals = HashMap<String, Long>()
        val open = HashMap<String, Long>()

        fun close(key: String, at: Long) {
            val startedAt = open.remove(key) ?: return
            if (at > startedAt) {
                val pkg = key.substringBefore('/')
                totals[pkg] = (totals[pkg] ?: 0L) + (at - startedAt)
            }
        }

        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val key = e.packageName + "/" + (e.className ?: "")
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> if (!open.containsKey(key)) open[key] = e.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> close(key, e.timeStamp)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN ->
                    for (k in open.keys.toList()) close(k, e.timeStamp)
            }
        }
        for (k in open.keys.toList()) close(k, nowMs)

        val pm = ctx.packageManager
        val home = homePackages(ctx)
        return totals.entries
            .filter { it.value >= 60_000L }
            .filter { it.key != ctx.packageName && it.key !in home }
            .filter { pm.getLaunchIntentForPackage(it.key) != null }
            .map { Pair(it.key, it.value) }
            .sortedByDescending { it.second }
    }

    /** launchable apps installed on the phone as (package, name), sorted by name; empty if the list cannot be read */
    fun installedApps(ctx: Context): List<Pair<String, String>> = try {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != ctx.packageName }
            .map { Pair(it, label(ctx, it)) }
            .sortedBy { it.second.lowercase() }
    } catch (e: Exception) {
        emptyList()
    }

    fun isInstalled(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (e: Exception) {
        false
    }

    /**
     * Saves today's time in the user's study apps so it survives Android's short usage history.
     * An empty answer (right after midnight, or a flaky query) never wipes data that was already saved.
     * Returns the per-app study time for today.
     */
    fun saveStudyFrom(store: Store, totals: List<Pair<String, Long>>): Map<String, Long> {
        val study = store.studyApps()
        val today = totals.filter { it.first in study }.associate { Pair(it.first, it.second) }
        val date = LocalDate.now()
        if (today.isNotEmpty() || store.studyUse(date).isEmpty()) store.saveStudyUse(date, today)
        // the same numbers also tell how much time distracting apps took, which is kept for every day
        val distracting = store.distracting()
        val distractMs = totals.filter { it.first in distracting }.sumOf { it.second }
        if (distractMs > 0L || store.distractionDay(date).usageMs == 0L) store.saveDistractUsage(date, distractMs)
        return today
    }

    /** reads today's usage and saves the study part; does nothing when usage access is missing */
    fun refreshStudyUsage(ctx: Context, store: Store, nowMs: Long = System.currentTimeMillis()): Map<String, Long> {
        if (!hasAccess(ctx)) return store.studyUse(LocalDate.now())
        return saveStudyFrom(store, todayByApp(ctx, nowMs))
    }

    fun label(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    /** package currently on screen, tracked incrementally from usage events (null when screen is off) */
    fun foreground(ctx: Context): String? {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val now = System.currentTimeMillis()
        // after a long gap we may have missed events, so rebuild the picture from scratch
        if (since == 0L || now - lastCheck > 120_000L) {
            fg = null
            fgClass = null
            since = now - 6 * 3_600_000L
        }
        val events = try { usm.queryEvents(since, now) } catch (ex: Exception) { null }
        if (events == null) return fg
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    fg = e.packageName
                    fgClass = e.className
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    if (e.packageName == fg && e.className == fgClass) {
                        fg = null
                        fgClass = null
                    }
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN -> {
                    fg = null
                    fgClass = null
                }
            }
        }
        since = now - 2000L
        lastCheck = now
        return fg
    }
}
