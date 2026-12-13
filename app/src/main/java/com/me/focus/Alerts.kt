package com.me.focus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import java.time.LocalDate

/**
 * Every notification the app shows goes through here.
 * Each kind has one fixed id, so a repeat replaces the old one instead of stacking up.
 */
object Alerts {
    const val CH_STATUS = "status_v2"
    const val CH_LOUD = "alert_loud_v2"
    const val CH_SOFT = "alert_soft_v2"

    const val ID_STATUS = 1
    const val ID_NAG = 2
    const val ID_IDLE = 3
    const val ID_SUGGEST = 4
    const val ID_BEDTIME = 5
    const val ID_CHECKIN = 6
    const val ID_GUARD = 8
    const val ID_TEST = 9
    private const val ID_SCHED_BASE = 100_000

    const val ACTION_SNOOZE = "com.me.focus.SNOOZE"
    const val ACTION_SWITCH = "com.me.focus.SWITCH"
    const val ACTION_SCHED = "com.me.focus.SCHED"
    const val EXTRA_NOTIF = "notif"
    const val EXTRA_FACTOR = "factor"
    const val EXTRA_BLOCK = "block"
    const val EXTRA_DATE = "date"
    const val EXTRA_OP = "op"
    const val OP_TOMORROW = "tomorrow"
    const val OP_LATER = "later"
    const val OP_SKIP = "skip"

    private val VIBRATION = longArrayOf(0, 600, 250, 600, 250, 900)
    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun createChannels(ctx: Context) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.deleteNotificationChannel("now")
            nm.deleteNotificationChannel("nag")
            nm.deleteNotificationChannel("prompt_v2")

            nm.createNotificationChannel(
                NotificationChannel(CH_STATUS, "Current activity", NotificationManager.IMPORTANCE_LOW)
            )

            val loud = NotificationChannel(CH_LOUD, "Strong alerts (alarm sound)", NotificationManager.IMPORTANCE_HIGH)
            loud.description = "Pop-up reminders with alarm sound and strong vibration"
            loud.enableVibration(true)
            loud.vibrationPattern = VIBRATION
            loud.enableLights(true)
            loud.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            val alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            loud.setSound(
                alarm,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            nm.createNotificationChannel(loud)

            val soft = NotificationChannel(CH_SOFT, "Pop-up alerts (normal sound)", NotificationManager.IMPORTANCE_HIGH)
            soft.description = "Pop-up reminders with the normal notification sound"
            soft.enableVibration(true)
            soft.vibrationPattern = VIBRATION
            soft.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            nm.createNotificationChannel(soft)
        } catch (e: Exception) {
            // channels will be retried the next time the app starts
        }
    }

    fun canNotify(ctx: Context): Boolean =
        ctx.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: false

    fun cancel(ctx: Context, id: Int) {
        try {
            ctx.getSystemService(NotificationManager::class.java)?.cancel(id)
        } catch (e: Exception) {
            // ignore
        }
    }

    fun cancelAll(ctx: Context) {
        try {
            ctx.getSystemService(NotificationManager::class.java)?.cancelAll()
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun openApp(ctx: Context, requestCode: Int): PendingIntent = PendingIntent.getActivity(
        ctx, requestCode,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        FLAGS
    )

    private fun switchIntent(ctx: Context, requestCode: Int, factor: String?, notifId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, requestCode,
            Intent(ctx, ActionReceiver::class.java)
                .setAction(ACTION_SWITCH)
                .putExtra(EXTRA_FACTOR, factor ?: "")
                .putExtra(EXTRA_NOTIF, notifId),
            FLAGS
        )

    // ------------------------------------------------------------ status

    private fun statusText(store: Store, nowMs: Long): String {
        val a = store.active() ?: return "Not tracking. Tap a factor to start."
        val today = store.factorMs(LocalDate.now(), a.factor, nowMs)
        val target = store.targetsFor(LocalDate.now()).second.targetMin(a.factor)
        val targetText = if (target > 0) " of ${durMin(target)}" else ""
        return "${dur(today)}$targetText today"
    }

    /** the ongoing notification: shows the running factor with a live clock and one-tap buttons to switch */
    fun statusNotification(ctx: Context, store: Store, nowMs: Long = System.currentTimeMillis()): Notification {
        val a = store.active()
        val b = Notification.Builder(ctx, CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat_pace)
            .setContentTitle(
                if (a == null) "PaceCheck"
                else store.taskById(a.taskId)?.let { "${a.factor}: ${it.name}" } ?: a.factor
            )
            .setContentText(statusText(store, nowMs))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(ctx, 0))
        if (a != null) {
            b.setUsesChronometer(true).setShowWhen(true).setWhen(a.startMs)
        }
        // Android shows at most three buttons, so Stop comes first and the rest fill the remaining places
        val options = ArrayList<Pair<String, String?>>()
        if (a != null) options.add(Pair("Stop", null))
        for (f in FACTORS) if (a == null || f != a.factor) options.add(Pair(f, f))
        options.take(3).forEachIndexed { i, opt ->
            b.addAction(0, opt.first, switchIntent(ctx, 200 + i, opt.second, ID_STATUS))
        }
        return b.build()
    }

    fun refreshStatus(ctx: Context, store: Store, nowMs: Long = System.currentTimeMillis()) {
        try {
            ctx.getSystemService(NotificationManager::class.java)?.notify(ID_STATUS, statusNotification(ctx, store, nowMs))
        } catch (e: Exception) {
            // ignore
        }
    }

    /** one tap from anywhere (app, notification button, alert button): finish the running factor and start [factor] */
    fun switchFactor(
        ctx: Context,
        store: Store,
        factor: String?,
        nowMs: Long = System.currentTimeMillis(),
        taskId: Long? = null
    ): SwitchResult {
        val result = store.switchTo(factor, nowMs, taskId)
        if (result.changed) refreshStatus(ctx, store, nowMs)
        return result
    }

    /** closes a session that ran past bedtime (or the 18-hour limit) and tells the user, exactly once */
    fun enforceLimits(ctx: Context, store: Store, nowMs: Long = System.currentTimeMillis()): StopInfo? {
        val stop = store.checkpoint(nowMs)
        if (stop != null) {
            refreshStatus(ctx, store, nowMs)
            val why = if (stop.reason == StopReason.BEDTIME) "at bedtime" else "after the 18-hour limit"
            alert(
                ctx, ID_BEDTIME,
                "${stop.factor} stopped $why",
                "${dur(stop.bankedMs)} was saved. Tap a factor to start again.",
                withSnooze = false
            )
        }
        return stop
    }

    // ------------------------------------------------------------ alerts

    /** a heads-up notification builder following the user's sound and pop-up settings; null when notifications are blocked */
    private fun alertBuilder(ctx: Context, store: Store, nm: NotificationManager, id: Int, title: String, text: String): Notification.Builder {
        val loud = store.loud()
        val open = openApp(ctx, id)
        val b = Notification.Builder(ctx, if (loud) CH_LOUD else CH_SOFT)
            .setSmallIcon(R.drawable.ic_stat_pace)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(if (loud) Notification.CATEGORY_ALARM else Notification.CATEGORY_REMINDER)
            .setColor(0xFF1A5FC9.toInt())
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setContentIntent(open)
        val fullScreenOk = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
        if (store.popup() && fullScreenOk) b.setFullScreenIntent(open, true)
        return b
    }

    /** pop-up (heads-up) alert following the user's sound and pop-up settings */
    fun alert(
        ctx: Context,
        id: Int,
        title: String,
        text: String,
        withSnooze: Boolean = true,
        switchTo: String? = null
    ) {
        try {
            if (!canNotify(ctx)) return
            val store = Store(ctx)
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            val b = alertBuilder(ctx, store, nm, id, title, text)
            if (switchTo != null) {
                b.addAction(0, "Start $switchTo", switchIntent(ctx, id * 10 + 1, switchTo, id))
            }
            if (withSnooze) {
                val snooze = PendingIntent.getBroadcast(
                    ctx, id * 10 + 2,
                    Intent(ctx, ActionReceiver::class.java).setAction(ACTION_SNOOZE).putExtra(EXTRA_NOTIF, id),
                    FLAGS
                )
                b.addAction(0, "Snooze 10 min", snooze)
            }
            nm.notify(id, b.build())
        } catch (e: Exception) {
            // notifications blocked; nothing else to do
        }
    }

    private fun scheduleIntent(ctx: Context, notifId: Int, opIndex: Int, slot: ScheduleSlot, op: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, notifId * 10 + opIndex,
            Intent(ctx, ActionReceiver::class.java)
                .setAction(ACTION_SCHED)
                .putExtra(EXTRA_BLOCK, slot.block.id)
                .putExtra(EXTRA_DATE, slot.date.toString())
                .putExtra(EXTRA_OP, op)
                .putExtra(EXTRA_NOTIF, notifId),
            FLAGS
        )

    /** the notification id used for one block's reminder */
    fun scheduleNotifId(blockId: Long): Int = ID_SCHED_BASE + (blockId % 90_000L).toInt()

    /** "it is time for X and you are not doing it": move it to tomorrow, later today, or skip it today */
    fun scheduleMissed(ctx: Context, slot: ScheduleSlot, what: String) {
        try {
            if (!canNotify(ctx)) return
            val store = Store(ctx)
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            val id = scheduleNotifId(slot.block.id)
            val b = alertBuilder(
                ctx, store, nm, id,
                "Time for $what",
                "Planned for ${fmt(slot.startMin)}, ${durMin(slot.block.durationMin)}. You are not on it yet. What would you like to do?"
            )
            b.addAction(0, "Tomorrow", scheduleIntent(ctx, id, 1, slot, OP_TOMORROW))
            b.addAction(0, "Later today", scheduleIntent(ctx, id, 2, slot, OP_LATER))
            b.addAction(0, "Skip today", scheduleIntent(ctx, id, 3, slot, OP_SKIP))
            nm.notify(id, b.build())
        } catch (e: Exception) {
            // notifications blocked; the schedule card in the app still shows the slot
        }
    }

    /** shown instead of the block screen when the overlay permission is missing */
    fun guardFallback(ctx: Context, appName: String, what: String, strict: Boolean) {
        if (strict) {
            alert(ctx, ID_GUARD, "Stop. $what is running", "You opened $appName. Close it and get back to work.")
        } else {
            alert(ctx, ID_GUARD, "Back to work", "$appName is open while $what is running. Pause the task in PaceCheck if you need a break.")
        }
    }

    fun idleAlert(ctx: Context, factor: String, idleMin: Long) {
        val focus = FactorRegistry.focus()?.name
        alert(
            ctx, ID_IDLE,
            "$factor for $idleMin min",
            if (focus != null) "Ready to get going? Start $focus with one tap." else "Ready to get going?",
            switchTo = focus
        )
    }

    fun focusSuggestion(ctx: Context, appName: String, factor: String) {
        alert(
            ctx, ID_SUGGEST,
            "Studying in $appName?",
            "Your timer is not on $factor. Switch so this time counts.",
            switchTo = factor
        )
    }

    fun checkIn(ctx: Context, factor: String, leftMin: Int, sleepInMin: Int) {
        alert(
            ctx, ID_CHECKIN,
            "$factor target: ${durMin(leftMin)} to go",
            "Bedtime is in about ${durMin(sleepInMin)}. A short session now keeps you on track.",
            switchTo = factor
        )
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            when (intent.action) {
                Alerts.ACTION_SNOOZE -> {
                    Store(context).snoozeFor(10)
                    Alerts.cancel(context, intent.getIntExtra(Alerts.EXTRA_NOTIF, Alerts.ID_NAG))
                }
                Alerts.ACTION_SCHED -> handleSchedule(context, intent)
                Alerts.ACTION_SWITCH -> {
                    val f = intent.getStringExtra(Alerts.EXTRA_FACTOR) ?: ""
                    Alerts.switchFactor(context, Store(context), if (f.isEmpty()) null else f)
                    val notif = intent.getIntExtra(Alerts.EXTRA_NOTIF, 0)
                    if (notif != 0 && notif != Alerts.ID_STATUS) Alerts.cancel(context, notif)
                }
            }
        } catch (e: Exception) {
            // never crash from a notification button
        }
    }

    /** the three buttons on a missed-schedule reminder */
    private fun handleSchedule(context: Context, intent: Intent) {
        val store = Store(context)
        val blockId = intent.getLongExtra(Alerts.EXTRA_BLOCK, 0L)
        val date = try {
            LocalDate.parse(intent.getStringExtra(Alerts.EXTRA_DATE) ?: "")
        } catch (e: Exception) {
            LocalDate.now()
        }
        when (intent.getStringExtra(Alerts.EXTRA_OP)) {
            Alerts.OP_SKIP -> store.skipSlot(blockId, date)
            Alerts.OP_TOMORROW -> store.moveSlotToDay(blockId, date, date.plusDays(1))
            Alerts.OP_LATER -> {
                val later = ((nowMin() + 60 + 4) / 5) * 5
                // too late in the day for "later": the plan moves to tomorrow instead of being lost
                if (store.moveSlotLater(blockId, date, later) != null) store.moveSlotToDay(blockId, date, date.plusDays(1))
            }
        }
        Alerts.cancel(context, intent.getIntExtra(Alerts.EXTRA_NOTIF, Alerts.scheduleNotifId(blockId)))
    }
}
