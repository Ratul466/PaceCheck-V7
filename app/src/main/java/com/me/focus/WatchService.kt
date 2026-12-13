package com.me.focus

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.time.LocalDate

/**
 * Background watcher. Time itself never depends on this service (sessions are wall-clock timestamps),
 * so if Android stops it nothing is lost. While it runs it:
 *  - keeps today's record and the bedtime / 18-hour limits up to date,
 *  - keeps the ongoing notification current,
 *  - saves study-app usage and records distraction time and events,
 *  - blocks distracting apps while a guarded task is running,
 *  - reminds about scheduled blocks that were missed,
 *  - alerts on long idling, studying while the timer is elsewhere, and a slipping evening target.
 */
class WatchService : Service() {
    companion object {
        @Volatile
        var running = false
        private const val TICK_MS = 5_000L
        private const val USAGE_SYNC_MS = 60_000L
        private const val STUDY_SEEN_MS = 2 * 60_000L
        private const val SUGGEST_GAP_MS = 15 * 60_000L
        private const val SCHEDULE_WINDOW_MIN = 180
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastStatusText = ""
    private var lastUsageSync = 0L
    private var studySeenSince = 0L
    private var lastTrackMs = 0L
    private var wasDistracting = false

    private val tick = object : Runnable {
        override fun run() {
            try {
                poll()
            } catch (e: Exception) {
                // never let one bad check kill the service
            }
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        Alerts.createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStatusText = ""
        try {
            val n = Alerts.statusNotification(this, Store(this))
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(Alerts.ID_STATUS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Alerts.ID_STATUS, n)
            }
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(tick)
        DistractionGuard.hide(this)
        super.onDestroy()
    }

    private fun poll() {
        val store = Store(this)
        val nowMs = System.currentTimeMillis()

        // 1) keep today's record fresh and close sessions that ran past bedtime
        Alerts.enforceLimits(this, store, nowMs)

        // 2) the ongoing notification
        updateStatus(store, nowMs)

        // 3) save study-app and distracting-app usage once a minute
        if (nowMs - lastUsageSync >= USAGE_SYNC_MS) {
            lastUsageSync = nowMs
            try {
                Usage.refreshStudyUsage(this, store, nowMs)
            } catch (e: Exception) {
                // usage data is optional
            }
        }

        val active = store.active()

        // 4) which app is in front: record distractions and run the guard
        val fg = if (Usage.hasAccess(this)) Usage.foreground(this) else null
        trackDistraction(store, active, fg, nowMs)
        runGuard(store, active, fg, nowMs)

        // alerts stay quiet while the user is asleep
        if (!store.isAwake()) return

        checkSchedule(store, active, nowMs)
        checkIdle(store, active, nowMs)
        checkStudyApps(store, active, fg, nowMs)
        checkEveningCheckIn(store, nowMs)
    }

    private fun updateStatus(store: Store, nowMs: Long) {
        val a = store.active()
        val key = a?.factor ?: ""
        val todayMinutes = if (a != null) store.factorMs(LocalDate.now(), a.factor, nowMs) / 60_000L else -1L
        val text = "$key|$todayMinutes|${a?.startMs ?: 0L}|${FACTORS.size}"
        if (text == lastStatusText) return
        lastStatusText = text
        Alerts.refreshStatus(this, store, nowMs)
    }

    /** adds the time a distracting app was in front to today's history, and counts each new opening as one event */
    private fun trackDistraction(store: Store, active: ActiveSession?, fg: String?, nowMs: Long) {
        val distracting = fg != null && fg != packageName && fg in store.distracting()
        val gap = if (lastTrackMs == 0L) 0L else minOf(nowMs - lastTrackMs, 2 * TICK_MS)
        lastTrackMs = nowMs
        if (distracting) {
            store.addDistraction(LocalDate.now(), gap, !wasDistracting, DistractionGuard.focusRunning(active))
        }
        wasDistracting = distracting
    }

    /** blocks a distracting app while a guarded session runs; removes the block as soon as it no longer applies */
    private fun runGuard(store: Store, active: ActiveSession?, fg: String?, nowMs: Long) {
        val distracting = fg != null && fg != packageName && fg in store.distracting()
        val armed = DistractionGuard.isArmed(store, active)
        if (!armed || !distracting || active == null || fg == null) {
            if (DistractionGuard.isShowing() && (!armed || fg != DistractionGuard.showingFor())) DistractionGuard.hide(this)
            return
        }
        val app = Usage.label(this, fg)
        val what = DistractionGuard.describe(store, active)
        if (DistractionGuard.show(this, fg, app, what)) return

        // no overlay permission: nudge with a pop-up instead, at the chosen interval
        if (nowMs < store.snoozeUntil()) return
        val strict = store.strict()
        val cooldown = if (strict) 20_000L else store.cooldownSec() * 1000L
        if (nowMs - store.lastNag() < cooldown) return
        store.markNag(nowMs)
        Alerts.guardFallback(this, app, what, strict)
        DistractionGuard.openPaceCheck(this)
    }

    /** a planned block has started and the user is not doing it: offer to move it, delay it or skip it */
    private fun checkSchedule(store: Store, active: ActiveSession?, nowMs: Long) {
        if (!store.scheduleRemindersOn()) return
        val date = LocalDate.now()
        val now = nowMin()
        for (slot in store.slotsFor(date)) {
            if (slot.skipped) continue
            val late = now - slot.startMin
            if (late < 0 || late > SCHEDULE_WINDOW_MIN) continue
            val block = slot.block
            val task = store.taskById(block.taskId)
            if (task != null && task.isDone) continue
            val onIt = active != null && active.factor == block.factor && (block.taskId == 0L || active.taskId == block.taskId)
            if (onIt) continue
            if (!store.markReminded("$date|sched|${block.id}|${slot.startMin}")) continue
            Alerts.scheduleMissed(this, slot, task?.name ?: block.factor)
        }
    }

    private fun checkIdle(store: Store, active: ActiveSession?, nowMs: Long) {
        val limitMin = store.idleAlertMin()
        if (limitMin <= 0 || active == null || !FactorRegistry.isBudget(active.factor)) return
        if (nowMs < store.snoozeUntil()) return
        val elapsedMin = (nowMs - active.startMs) / 60_000L
        val gapMs = limitMin * 60_000L
        if (elapsedMin < limitMin || nowMs - store.lastIdleAlert() < gapMs) return
        store.markIdleAlert(nowMs)
        Alerts.idleAlert(this, active.factor, elapsedMin)
    }

    /** study apps in front for a couple of minutes while the timer is somewhere else: offer to switch */
    private fun checkStudyApps(store: Store, active: ActiveSession?, fg: String?, nowMs: Long) {
        val focus = FactorRegistry.focus()?.name
        if (focus == null || fg == null || fg == packageName || (active != null && active.factor == focus)) {
            studySeenSince = 0L
            return
        }
        if (fg in store.studyApps()) {
            if (studySeenSince == 0L) studySeenSince = nowMs
            if (nowMs - studySeenSince >= STUDY_SEEN_MS &&
                nowMs - store.lastSuggest() >= SUGGEST_GAP_MS &&
                nowMs >= store.snoozeUntil()
            ) {
                store.markSuggest(nowMs)
                Alerts.focusSuggestion(this, Usage.label(this, fg), focus)
            }
        } else {
            studySeenSince = 0L
        }
    }

    /** once per evening, a couple of hours before bedtime, if the main goal is still far off */
    private fun checkEveningCheckIn(store: Store, nowMs: Long) {
        if (!store.checkIn() || !store.rhythmOn()) return
        val focus = FactorRegistry.focus()?.name ?: return
        val date = LocalDate.now()
        val routine = store.targetsFor(date).second
        val target = routine.targetMin(focus)
        if (target <= 0) return
        val untilSleep = ((routine.sleepMin - nowMin()) % 1440 + 1440) % 1440
        if (untilSleep > 120 || untilSleep < 105) return
        val leftMin = target - (store.factorMs(date, focus, nowMs) / 60_000L).toInt()
        if (leftMin <= 0) return
        if (!store.markReminded("$date|checkin")) return
        Alerts.checkIn(this, focus, leftMin, untilSleep)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            context.startForegroundService(Intent(context, WatchService::class.java))
        } catch (e: Exception) {
            // Android refused to start it; it will start next time the app is opened
        }
    }
}
