package com.me.focus

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

// ------------------------------------------------------------------ domain model

/** A session that is left running is closed after this long, so a forgotten timer cannot poison the stats. */
const val MAX_SESSION_MS = 18L * 3_600_000L

val DEFAULT_DISTRACTING: Set<String> = setOf(
    "com.instagram.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
    "com.facebook.katana", "com.facebook.lite", "com.google.android.youtube",
    "com.snapchat.android", "com.twitter.android", "com.reddit.frontpage"
)

/** Well-known learning, reading and note-taking apps. Only the ones installed on the phone ever show up. */
val DEFAULT_STUDY: Set<String> = setOf(
    "com.ichi2.anki", "com.duolingo", "org.coursera.android", "com.khanacademy.android",
    "com.google.android.apps.classroom", "com.microsoft.office.onenote", "com.evernote",
    "md.obsidian", "notion.id", "com.google.android.apps.docs.editors.docs",
    "com.adobe.reader", "org.readera", "com.amazon.kindle", "com.google.android.apps.books",
    "com.quizlet.quizletandroid", "com.udemy.android", "org.wikipedia"
)

enum class DayType { WEEKDAY, WEEKEND }

enum class AppRole { STUDY, DISTRACTING, NEUTRAL }

enum class StopReason { BEDTIME, MAX_LENGTH }

fun DayType.label(): String = if (this == DayType.WEEKDAY) "Weekday" else "Weekend"

/**
 * Daily targets (minutes per factor) plus the awake window.
 * Goal factors are reached; budget factors (like Idle) are stayed under. Factors without a target count as 0.
 */
data class Routine(
    val targets: Map<String, Int>,
    val wakeMin: Int,
    val sleepMin: Int
) {
    /** length of the awake window in minutes (24h when wake and sleep are the same time) */
    val awakeMin: Int
        get() {
            val d = ((sleepMin - wakeMin) % 1440 + 1440) % 1440
            return if (d == 0) 1440 else d
        }

    fun targetMin(factor: String): Int = targets[factor] ?: 0

    /** all current factors' targets added together */
    val totalTargetMin: Int get() = FACTORS.sumOf { targetMin(it) }

    fun withTarget(factor: String, minutes: Int): Routine = copy(targets = targets + (factor to minutes)).clamped()

    fun renamed(old: String, new: String): Routine {
        if (!targets.containsKey(old)) return this
        val m = LinkedHashMap<String, Int>()
        for ((k, v) in targets) m[if (k == old) new else k] = v
        return copy(targets = m)
    }

    fun clamped(): Routine = Routine(
        targets.mapValues { it.value.coerceIn(0, MAX_TARGET_MIN) },
        Math.floorMod(wakeMin, 1440),
        Math.floorMod(sleepMin, 1440)
    )

    fun encode(): String {
        val t = JSONObject()
        for ((k, v) in targets) t.put(k, v)
        return JSONObject().put("t", t).put("w", wakeMin).put("s", sleepMin).toString()
    }

    companion object {
        const val MAX_TARGET_MIN = 960

        fun of(study: Int, rest: Int, idle: Int, wake: Int, sleep: Int): Routine =
            Routine(mapOf("Study" to study, "Rest" to rest, "Idle" to idle), wake, sleep).clamped()

        fun decode(s: String?): Routine? {
            if (s.isNullOrBlank()) return null
            return try {
                if (s.trimStart().startsWith("{")) {
                    val o = JSONObject(s)
                    val t = o.optJSONObject("t") ?: JSONObject()
                    val m = LinkedHashMap<String, Int>()
                    val keys = t.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        m[k] = t.optInt(k, 0)
                    }
                    Routine(m, o.optInt("w", 420), o.optInt("s", 1380)).clamped()
                } else {
                    // the older five-number format: study, rest, idle, wake, sleep
                    val parts = s.split('|')
                    if (parts.size != 5) return null
                    Routine.of(parts[0].toInt(), parts[1].toInt(), parts[2].toInt(), parts[3].toInt(), parts[4].toInt())
                }
            } catch (e: Exception) {
                null
            }
        }
    }
}

/** Ready-made routines for the quick-apply buttons (they set Study, Rest and Idle; other factors keep their targets). */
object Presets {
    val NAMES = listOf("Student", "Balanced", "Light")

    fun weekday(name: String): Routine = when (name) {
        "Balanced" -> Routine.of(240, 150, 90, 420, 1380)
        "Light" -> Routine.of(150, 180, 120, 450, 1380)
        else -> Routine.of(300, 120, 60, 420, 1380)
    }

    fun weekend(name: String): Routine = when (name) {
        "Balanced" -> Routine.of(120, 240, 150, 480, 0)
        "Light" -> Routine.of(60, 240, 180, 480, 0)
        else -> Routine.of(180, 180, 120, 480, 0)
    }

    /**
     * lays a preset over a routine: its Study, Rest and Idle targets go to your first three factors (by position, so renamed
     * factors still work), plus wake time and bedtime. Targets of any other factors are kept.
     */
    fun applyTo(current: Routine, preset: Routine): Routine {
        val m = LinkedHashMap(current.targets)
        FactorRegistry.DEFAULTS.forEachIndexed { i, d ->
            val target = FACTORS.getOrNull(i)
            if (target != null) m[target] = preset.targetMin(d.name)
        }
        return Routine(m, preset.wakeMin, preset.sleepMin).clamped()
    }
}

/** the running session; [taskId] is 0 when it is not tied to a custom task */
data class ActiveSession(val factor: String, val startMs: Long, val taskId: Long = 0L)

const val MAX_TASK_NAME = 60
const val MAX_ENTRIES = 200

/** how the app looks: 0 = follow the system, 1 = light, 2 = dark */
data class Appearance(val mode: Int = 0, val palette: String = "ocean", val pureBlack: Boolean = false)

/**
 * A custom task. [spentMs] is time tied to it (running sessions started on it, typed time, completion credit).
 * [creditEntryId] points at the time entry created when the task was marked done (0 = none), so undo can remove it.
 */
data class Task(
    val id: Long,
    val name: String,
    val factor: String,
    val targetMin: Int,
    val spentMs: Long,
    val createdOn: LocalDate,
    val doneOn: LocalDate?,
    val doneAtMs: Long,
    val creditEntryId: Long
) {
    val isDone: Boolean get() = doneOn != null
}

/** time added by typing it in, or credited when a task was completed; every entry can be undone */
data class TimeEntry(val id: Long, val date: LocalDate, val factor: String, val ms: Long, val taskId: Long)

data class AddTimeResult(val entry: TimeEntry?, val error: String?)

data class CompleteResult(val task: Task, val creditedMs: Long)

data class SwitchResult(val endedFactor: String?, val bankedMs: Long, val startedFactor: String?, val changed: Boolean)

data class StopInfo(val factor: String, val bankedMs: Long, val reason: StopReason)

data class DayRecord(
    val date: LocalDate,
    val type: DayType,
    val routine: Routine,
    val actualMs: Map<String, Long>,
    val alignment: Int
)

data class ImportResult(val ok: Boolean, val message: String)

const val MASK_FRI_SAT = (1 shl 4) or (1 shl 5)
const val MASK_SAT_SUN = (1 shl 5) or (1 shl 6)

fun nowMin(): Int {
    val t = LocalTime.now()
    return t.hour * 60 + t.minute
}

private fun zone(): ZoneId = ZoneId.systemDefault()

fun dayStartMs(date: LocalDate): Long = date.atStartOfDay(zone()).toInstant().toEpochMilli()

fun dateOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone()).toLocalDate()

/** first moment after [startMs] whose local clock reads [minuteOfDay] */
fun nextBoundary(startMs: Long, minuteOfDay: Int): Long {
    val z = zone()
    val start = Instant.ofEpochMilli(startMs).atZone(z)
    var cand = start.toLocalDate().atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(z)
    if (!cand.toInstant().isAfter(start.toInstant())) cand = cand.plusDays(1)
    return cand.toInstant().toEpochMilli()
}

/**
 * How well a day matched its routine, 0..100.
 * Goal factors count by how much of the target was reached (the first one weighs double);
 * time beyond a budget factor's limit takes off up to 25 points.
 * Returns null when the routine has no goal target at all.
 */
fun alignmentOf(r: Routine, actualMs: Map<String, Long>): Int? {
    val focus = FactorRegistry.focus()?.name
    var weight = 0.0
    var sum = 0.0
    var penaltySum = 0.0
    var budgets = 0
    for (def in FactorRegistry.defs) {
        val target = r.targetMin(def.name)
        val actual = actualMs[def.name] ?: 0L
        if (def.budget) {
            val budget = target * 60_000.0
            penaltySum += if (budget > 0.0) {
                minOf(1.0, maxOf(0.0, actual - budget) / budget)
            } else {
                minOf(1.0, actual / (30 * 60_000.0))
            }
            budgets++
        } else if (target > 0) {
            val w = if (def.name == focus) 2.0 else 1.0
            weight += w
            sum += w * minOf(1.0, actual.toDouble() / (target * 60_000.0))
        }
    }
    if (weight == 0.0) return null
    var score = sum / weight
    if (budgets > 0) score -= 0.25 * (penaltySum / budgets)
    return (score.coerceIn(0.0, 1.0) * 100.0).roundToInt()
}

/** minutes of awake time left and how far through the awake window we are (0..1) */
data class AwakeInfo(val leftMin: Int, val fraction: Float, val asleep: Boolean)

fun awakeInfo(r: Routine, minuteOfDay: Int): AwakeInfo {
    val awake = r.awakeMin
    val since = ((minuteOfDay - r.wakeMin) % 1440 + 1440) % 1440
    if (since < awake) {
        return AwakeInfo(awake - since, since.toFloat() / awake, false)
    }
    // outside the awake window: before waking up (nothing done yet) or after bedtime (day is over)
    val wraps = r.sleepMin < r.wakeMin
    val beforeWake = if (wraps) true else minuteOfDay < r.wakeMin
    return if (beforeWake) AwakeInfo(awake, 0f, true) else AwakeInfo(0, 1f, true)
}

// ------------------------------------------------------------------ storage

/** an in-memory copy of everything that is read often */
private class StoreSnap(
    val ledger: Map<String, Long>,
    val snaps: Map<String, String>,
    val studyUse: Map<String, Map<String, Long>>,
    val tasks: List<Task>,
    val entries: List<TimeEntry>,
    val distract: Map<String, String>
)

/**
 * Single source of truth for everything saved on the phone.
 *
 * - Time is stored as wall-clock timestamps. The running session is just (factor, start time),
 *   so it survives backgrounding, process death, reboots and overnight use with nothing to re-enter.
 * - Every important write is committed to disk immediately and goes through one lock.
 * - Reads come from an in-memory snapshot that is refreshed after each write.
 */
class Store(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    init {
        loadFactors()
        migrate()
    }

    companion object {
        const val PREFS = "focus"
        private val LOCK = Any()

        @Volatile
        private var cache: StoreSnap? = null

        private fun parseLongMap(raw: String?): Map<String, Long> {
            val out = HashMap<String, Long>()
            try {
                val o = JSONObject(raw ?: "{}")
                val keys = o.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = o.optLong(k, 0L)
                    if (v > 0L) out[k] = v
                }
            } catch (e: Exception) {
                // damaged data is treated as empty instead of crashing
            }
            return out
        }

        private fun parseStringMap(raw: String?): Map<String, String> {
            val out = HashMap<String, String>()
            try {
                val o = JSONObject(raw ?: "{}")
                val keys = o.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = o.optString(k, "")
                    if (v.isNotEmpty()) out[k] = v
                }
            } catch (e: Exception) {
                // ignore
            }
            return out
        }

        private fun parseNested(raw: String?): Map<String, Map<String, Long>> {
            val out = HashMap<String, Map<String, Long>>()
            try {
                val o = JSONObject(raw ?: "{}")
                val keys = o.keys()
                while (keys.hasNext()) {
                    val day = keys.next()
                    val inner = o.optJSONObject(day) ?: continue
                    out[day] = parseLongMap(inner.toString())
                }
            } catch (e: Exception) {
                // ignore
            }
            return out
        }

        private fun longMapJson(m: Map<String, Long>): JSONObject {
            val o = JSONObject()
            for ((k, v) in m) o.put(k, v)
            return o
        }

        private fun stringMapJson(m: Map<String, String>): JSONObject {
            val o = JSONObject()
            for ((k, v) in m) o.put(k, v)
            return o
        }

        private fun nestedJson(m: Map<String, Map<String, Long>>): JSONObject {
            val o = JSONObject()
            for ((day, inner) in m) o.put(day, longMapJson(inner))
            return o
        }

        private fun parseDate(s: String?): LocalDate? {
            if (s.isNullOrBlank()) return null
            return try { LocalDate.parse(s) } catch (e: Exception) { null }
        }

        private fun parseTasks(raw: String?): List<Task> {
            val arr = try { JSONArray(raw ?: "[]") } catch (e: Exception) { JSONArray() }
            val out = ArrayList<Task>()
            val seen = HashSet<Long>()
            for (i in 0 until arr.length()) {
                try {
                    val o = arr.getJSONObject(i)
                    val id = o.getLong("id")
                    if (!seen.add(id)) continue
                    val name = o.optString("name", "").trim().take(MAX_TASK_NAME)
                    if (name.isEmpty()) continue
                    val rawFactor = o.optString("factor", "Study")
                    out.add(
                        Task(
                            id = id,
                            name = name,
                            factor = if (rawFactor in FACTORS) rawFactor else FACTORS.first(),
                            targetMin = o.optInt("target", 0).coerceIn(0, 1440),
                            spentMs = maxOf(0L, o.optLong("spent", 0L)),
                            createdOn = parseDate(o.optString("created", "")) ?: LocalDate.now(),
                            doneOn = parseDate(o.optString("done", "")),
                            doneAtMs = o.optLong("doneAt", 0L),
                            creditEntryId = o.optLong("credit", 0L)
                        )
                    )
                } catch (e: Exception) {
                    // skip a damaged task instead of crashing
                }
            }
            return out
        }

        private fun tasksJson(list: List<Task>): JSONArray {
            val arr = JSONArray()
            for (t in list) {
                val o = JSONObject()
                    .put("id", t.id).put("name", t.name).put("factor", t.factor)
                    .put("target", t.targetMin).put("spent", t.spentMs)
                    .put("created", t.createdOn.toString())
                    .put("doneAt", t.doneAtMs).put("credit", t.creditEntryId)
                val d = t.doneOn
                if (d != null) o.put("done", d.toString())
                arr.put(o)
            }
            return arr
        }

        private fun parseEntries(raw: String?): List<TimeEntry> {
            val arr = try { JSONArray(raw ?: "[]") } catch (e: Exception) { JSONArray() }
            val out = ArrayList<TimeEntry>()
            for (i in 0 until arr.length()) {
                try {
                    val o = arr.getJSONObject(i)
                    val factor = o.getString("factor")
                    val ms = o.getLong("ms")
                    val date = parseDate(o.optString("date", "")) ?: continue
                    if (factor.isEmpty() || ms <= 0L) continue
                    out.add(TimeEntry(o.getLong("id"), date, factor, ms, o.optLong("task", 0L)))
                } catch (e: Exception) {
                    // skip a damaged entry
                }
            }
            return out
        }

        private fun entriesJson(list: List<TimeEntry>): JSONArray {
            val arr = JSONArray()
            for (e in list) {
                arr.put(
                    JSONObject().put("id", e.id).put("date", e.date.toString())
                        .put("factor", e.factor).put("ms", e.ms).put("task", e.taskId)
                )
            }
            return arr
        }

        private fun decodeSnap(enc: String): Pair<DayType, Routine>? {
            val i = enc.indexOf('|')
            if (i <= 0) return null
            val type = try {
                DayType.valueOf(enc.substring(0, i))
            } catch (e: IllegalArgumentException) {
                return null
            }
            val routine = Routine.decode(enc.substring(i + 1)) ?: return null
            return Pair(type, routine)
        }

        private fun encodeSnap(type: DayType, r: Routine): String = "${type.name}|${r.encode()}"

        private fun defaultWeekendMask(): Int {
            val bangladesh = Locale.getDefault().country == "BD" || TimeZone.getDefault().id == "Asia/Dhaka"
            return if (bangladesh) MASK_FRI_SAT else MASK_SAT_SUN
        }
    }

    private fun migrate() {
        synchronized(LOCK) {
            if (p.getInt("schema", 0) < 2) {
                // the first versions saved a block schedule; it is replaced by routines
                p.edit()
                    .remove("blocks").remove("log").remove("focus")
                    .remove("tEnd").remove("tLen").remove("tDoneAt").remove("tDoneMin")
                    .remove("reminded")
                    .putInt("schema", 2)
                    .commit()
                invalidate()
            }
        }
    }

    // ---------- snapshot ----------

    private fun snap(): StoreSnap = synchronized(LOCK) {
        cache ?: StoreSnap(
            parseLongMap(p.getString("ledger", "{}")),
            parseStringMap(p.getString("snap", "{}")),
            parseNested(p.getString("studyUse", "{}")),
            parseTasks(p.getString("tasks", "[]")),
            parseEntries(p.getString("entries", "[]")),
            parseStringMap(p.getString("distractDays", "{}"))
        ).also { cache = it }
    }

    private fun invalidate() {
        cache = null
    }

    /** the earliest day that has anything saved (or the install day); the Stats slider starts here */
    fun historyStart(): LocalDate {
        var first = installDate()
        val s = snap()
        for (k in s.snaps.keys + s.distract.keys + s.studyUse.keys) {
            val d = parseDate(k)
            if (d != null && d.isBefore(first)) first = d
        }
        return first
    }

    fun installDate(): LocalDate = synchronized(LOCK) {
        val s = p.getString("install", null)
        val parsed = try { if (s != null) LocalDate.parse(s) else null } catch (e: Exception) { null }
        parsed ?: LocalDate.now().also { p.edit().putString("install", it.toString()).commit() }
    }

    // ---------- routines ----------

    fun hasRoutines(): Boolean = p.contains("routine_wd") && p.contains("routine_we")

    fun routine(type: DayType): Routine {
        val key = if (type == DayType.WEEKDAY) "routine_wd" else "routine_we"
        return Routine.decode(p.getString(key, null))
            ?: if (type == DayType.WEEKDAY) Presets.weekday("Student") else Presets.weekend("Student")
    }

    fun weekendMask(): Int {
        val m = p.getInt("s_weekend", -1)
        return if (m in 0..127) m else defaultWeekendMask()
    }

    fun rhythmOn(): Boolean = p.getBoolean("s_rhythm", true)

    fun isWeekend(date: LocalDate): Boolean = ((weekendMask() shr (date.dayOfWeek.value - 1)) and 1) == 1

    fun dayType(date: LocalDate): DayType = if (isWeekend(date)) DayType.WEEKEND else DayType.WEEKDAY

    /** the routine the given day is measured against: its saved snapshot, or the current routine for that day type */
    fun targetsFor(date: LocalDate): Pair<DayType, Routine> {
        val enc = snap().snaps[date.toString()]
        if (enc != null) {
            val parsed = decodeSnap(enc)
            if (parsed != null) return parsed
        }
        val t = dayType(date)
        return Pair(t, routine(t))
    }

    /** writes today's targets once, so later routine edits never rewrite past days */
    fun ensureSnapshot(date: LocalDate) {
        synchronized(LOCK) {
            if (!snap().snaps.containsKey(date.toString())) writeSnapshotLocked(date)
        }
    }

    private fun writeSnapshotLocked(date: LocalDate) {
        val t = dayType(date)
        val m = HashMap(snap().snaps)
        m[date.toString()] = encodeSnap(t, routine(t))
        p.edit().putString("snap", stringMapJson(m).toString()).commit()
        invalidate()
    }

    /** saves both routines, the weekend days and the rhythm choice in one write; applies from today on */
    fun saveSetup(weekday: Routine, weekend: Routine, mask: Int, rhythm: Boolean) {
        synchronized(LOCK) {
            p.edit()
                .putString("routine_wd", weekday.clamped().encode())
                .putString("routine_we", weekend.clamped().encode())
                .putInt("s_weekend", mask and 127)
                .putBoolean("s_rhythm", rhythm)
                .commit()
            writeSnapshotLocked(LocalDate.now())
        }
    }

    fun applyPreset(name: String) {
        saveSetup(
            Presets.applyTo(routine(DayType.WEEKDAY), Presets.weekday(name)),
            Presets.applyTo(routine(DayType.WEEKEND), Presets.weekend(name)),
            weekendMask(),
            rhythmOn()
        )
    }

    // ---------- active session (wall-clock) ----------

    fun active(): ActiveSession? {
        val f = p.getString("act_f", "") ?: ""
        val t = p.getLong("act_t", 0L)
        return if (f in FACTORS && t > 0L) ActiveSession(f, t, p.getLong("act_task", 0L)) else null
    }

    /** the latest moment a session that began at [startMs] may count up to: bedtime when rhythm is on, else 18 hours */
    fun sessionCap(startMs: Long): Long {
        var cap = startMs + MAX_SESSION_MS
        if (rhythmOn()) {
            val sleep = targetsFor(dateOf(startMs)).second.sleepMin
            cap = minOf(cap, nextBoundary(startMs, sleep))
        }
        return cap
    }

    private fun liveEnd(a: ActiveSession, nowMs: Long): Long = maxOf(a.startMs, minOf(nowMs, sessionCap(a.startMs)))

    /** milliseconds the running session has counted so far */
    fun activeElapsedMs(nowMs: Long = System.currentTimeMillis()): Long {
        val a = active() ?: return 0L
        return liveEnd(a, nowMs) - a.startMs
    }

    /** adds [fromMs, toMs] to the ledger, split at every midnight; returns the milliseconds banked */
    private fun bankLocked(
        ledger: MutableMap<String, Long>,
        snaps: MutableMap<String, String>,
        factor: String,
        fromMs: Long,
        toMs: Long
    ): Long {
        if (toMs <= fromMs) return 0L
        var cur = fromMs
        while (cur < toMs) {
            val date = dateOf(cur)
            val nextMidnight = dayStartMs(date.plusDays(1))
            val seg = minOf(toMs, nextMidnight)
            val key = "$date|$factor"
            ledger[key] = (ledger[key] ?: 0L) + (seg - cur)
            if (!snaps.containsKey(date.toString())) {
                val t = dayType(date)
                snaps[date.toString()] = encodeSnap(t, routine(t))
            }
            cur = if (seg > cur) seg else toMs
        }
        return toMs - fromMs
    }

    /** adds banked session time to the task it was tracked for */
    private fun attribute(tasks: List<Task>, taskId: Long, ms: Long): List<Task> =
        if (taskId == 0L || ms <= 0L) tasks
        else tasks.map { if (it.id == taskId) it.copy(spentMs = it.spentMs + ms) else it }

    /**
     * One tap: finishes the running session (banking its time up to now, and onto its task if it had one)
     * and starts [factor], optionally tied to [taskId].
     * Pass null to just stop. Tapping the factor that is already running changes nothing,
     * unless a different task is given.
     */
    fun switchTo(factor: String?, nowMs: Long = System.currentTimeMillis(), taskId: Long? = null): SwitchResult =
        synchronized(LOCK) {
            val target = if (factor != null && factor in FACTORS) factor else null
            val a = active()
            if (a == null && target == null) {
                SwitchResult(null, 0L, null, false)
            } else if (a != null && a.factor == target && (taskId == null || taskId == a.taskId)) {
                SwitchResult(null, 0L, a.factor, false)
            } else {
                val s = snap()
                val ledger = HashMap(s.ledger)
                val snaps = HashMap(s.snaps)
                var tasks: List<Task> = s.tasks
                var banked = 0L
                if (a != null) {
                    banked = bankLocked(ledger, snaps, a.factor, a.startMs, liveEnd(a, nowMs))
                    tasks = attribute(tasks, a.taskId, banked)
                }
                val ed = p.edit()
                    .putString("ledger", longMapJson(ledger).toString())
                    .putString("snap", stringMapJson(snaps).toString())
                    .putString("tasks", tasksJson(tasks).toString())
                if (target != null) {
                    ed.putString("act_f", target).putLong("act_t", nowMs).putLong("act_task", taskId ?: 0L)
                } else {
                    ed.putString("act_f", "").putLong("act_t", 0L).putLong("act_task", 0L)
                }
                ed.commit()
                invalidate()
                SwitchResult(a?.factor, banked, target, true)
            }
        }

    /** closes a session that has run past bedtime or the 18-hour limit; returns what was closed (null if nothing) */
    fun enforceLimits(nowMs: Long = System.currentTimeMillis()): StopInfo? = synchronized(LOCK) {
        val a = active()
        if (a == null) {
            null
        } else {
            val cap = sessionCap(a.startMs)
            if (nowMs < cap) {
                null
            } else {
                val s = snap()
                val ledger = HashMap(s.ledger)
                val snaps = HashMap(s.snaps)
                val banked = bankLocked(ledger, snaps, a.factor, a.startMs, cap)
                val tasks = attribute(s.tasks, a.taskId, banked)
                p.edit()
                    .putString("ledger", longMapJson(ledger).toString())
                    .putString("snap", stringMapJson(snaps).toString())
                    .putString("tasks", tasksJson(tasks).toString())
                    .putString("act_f", "").putLong("act_t", 0L).putLong("act_task", 0L)
                    .commit()
                invalidate()
                val reason = if (cap < a.startMs + MAX_SESSION_MS) StopReason.BEDTIME else StopReason.MAX_LENGTH
                StopInfo(a.factor, banked, reason)
            }
        }
    }

    /** called from the service and when the app leaves the screen: keeps today's record and limits up to date */
    fun checkpoint(nowMs: Long = System.currentTimeMillis()): StopInfo? {
        if (hasRoutines()) ensureSnapshot(LocalDate.now())
        return enforceLimits(nowMs)
    }

    // ---------- totals ----------

    private fun liveOverlapMs(date: LocalDate, factor: String, nowMs: Long): Long {
        val a = active() ?: return 0L
        if (a.factor != factor) return 0L
        val start = dayStartMs(date)
        val end = dayStartMs(date.plusDays(1))
        return maxOf(0L, minOf(liveEnd(a, nowMs), end) - maxOf(a.startMs, start))
    }

    /** banked time plus the part of the running session that falls on [date] */
    fun factorMs(date: LocalDate, factor: String, nowMs: Long = System.currentTimeMillis()): Long =
        (snap().ledger["$date|$factor"] ?: 0L) + liveOverlapMs(date, factor, nowMs)

    fun dayMs(date: LocalDate, nowMs: Long = System.currentTimeMillis()): Map<String, Long> =
        FACTORS.associateWith { factorMs(date, it, nowMs) }

    /** how a day went against its routine; null for days that were never tracked */
    fun dayRecord(date: LocalDate, nowMs: Long = System.currentTimeMillis()): DayRecord? {
        val s = snap()
        val actual = dayMs(date, nowMs)
        val tracked = s.snaps.containsKey(date.toString()) || actual.values.any { it > 0L } || date == LocalDate.now()
        if (!tracked) return null
        val targets = targetsFor(date)
        val al = alignmentOf(targets.second, actual) ?: return null
        return DayRecord(date, targets.first, targets.second, actual, al)
    }

    /** consecutive days that reached the daily goal */
    fun streak(nowMs: Long = System.currentTimeMillis()): Int {
        val inst = installDate()
        val goal = goal()
        var d: LocalDate = LocalDate.now()
        var n = 0
        val today = dayRecord(d, nowMs)
        if (today == null || today.alignment < goal) d = d.minusDays(1)
        while (!d.isBefore(inst) && n < 1000) {
            val r = dayRecord(d, nowMs) ?: break
            if (r.alignment < goal) break
            n++
            d = d.minusDays(1)
        }
        return n
    }

    /** true when the phone is inside today's awake window (always true when rhythm is off) */
    fun isAwake(): Boolean {
        if (!rhythmOn()) return true
        val r = targetsFor(LocalDate.now()).second
        return !awakeInfo(r, nowMin()).asleep
    }

    // ---------- custom time entries (typed time, task credit) ----------

    /** adds [ms] to a day's ledger and records it as an entry that can be undone */
    private fun addEntryLocked(date: LocalDate, factor: String, ms: Long, taskId: Long, nowMs: Long): TimeEntry {
        val s = snap()
        val ledger = HashMap(s.ledger)
        val snaps = HashMap(s.snaps)
        val key = "$date|$factor"
        ledger[key] = (ledger[key] ?: 0L) + ms
        if (!snaps.containsKey(date.toString())) {
            val t = dayType(date)
            snaps[date.toString()] = encodeSnap(t, routine(t))
        }
        val id = maxOf(nowMs, (s.entries.maxOfOrNull { it.id } ?: 0L) + 1)
        val entry = TimeEntry(id, date, factor, ms, taskId)
        val entries = (s.entries + entry).takeLast(MAX_ENTRIES)
        val tasks = attribute(s.tasks, taskId, ms)
        p.edit()
            .putString("ledger", longMapJson(ledger).toString())
            .putString("snap", stringMapJson(snaps).toString())
            .putString("entries", entriesJson(entries).toString())
            .putString("tasks", tasksJson(tasks).toString())
            .commit()
        invalidate()
        return entry
    }

    /**
     * Adds typed time to a factor (and optionally an open task) for today or yesterday.
     * Always returns a result; bad input produces an error message, never an exception.
     */
    fun addManualTime(
        factor: String,
        minutes: Int,
        taskId: Long,
        daysAgo: Int,
        nowMs: Long = System.currentTimeMillis()
    ): AddTimeResult = synchronized(LOCK) {
        if (factor !in FACTORS) {
            AddTimeResult(null, "Choose a factor.")
        } else if (minutes < 1) {
            AddTimeResult(null, "Enter a duration greater than zero.")
        } else if (minutes > 1440) {
            AddTimeResult(null, "A single entry cannot be longer than 24 hours.")
        } else if (daysAgo < 0 || daysAgo > 1) {
            AddTimeResult(null, "Choose today or yesterday.")
        } else {
            val date = dateOf(nowMs).minusDays(daysAgo.toLong())
            val task = if (taskId != 0L) snap().tasks.firstOrNull { it.id == taskId && !it.isDone } else null
            if (taskId != 0L && task == null) {
                AddTimeResult(null, "That task is not available any more.")
            } else {
                val ms = minutes * 60_000L
                val dayTotal = FACTORS.sumOf { factorMs(date, it, nowMs) }
                if (dayTotal + ms > 24L * 3_600_000L) {
                    AddTimeResult(null, "That would put more than 24 hours on one day.")
                } else {
                    AddTimeResult(addEntryLocked(date, factor, ms, taskId, nowMs), null)
                }
            }
        }
    }

    /** rolls an entry back: removes its time from the ledger and from its task */
    fun removeEntry(id: Long): Boolean = synchronized(LOCK) {
        val s = snap()
        val e = s.entries.firstOrNull { it.id == id }
        if (e == null) {
            false
        } else {
            val ledger = HashMap(s.ledger)
            val key = "${e.date}|${e.factor}"
            val left = (ledger[key] ?: 0L) - e.ms
            if (left > 0L) ledger[key] = left else ledger.remove(key)
            val entries = s.entries.filter { it.id != id }
            val tasks = if (e.taskId != 0L) {
                s.tasks.map { if (it.id == e.taskId) it.copy(spentMs = maxOf(0L, it.spentMs - e.ms)) else it }
            } else {
                s.tasks
            }
            p.edit()
                .putString("ledger", longMapJson(ledger).toString())
                .putString("entries", entriesJson(entries).toString())
                .putString("tasks", tasksJson(tasks).toString())
                .commit()
            invalidate()
            true
        }
    }

    /** latest typed entries, newest first (completion credits are undone from their task instead) */
    fun recentEntries(limit: Int): List<TimeEntry> {
        val s = snap()
        val credits = s.tasks.filter { it.creditEntryId != 0L }.map { it.creditEntryId }.toSet()
        return s.entries.filter { it.id !in credits }.sortedByDescending { it.id }.take(limit)
    }

    // ---------- custom tasks (no limit on how many) ----------

    fun tasks(): List<Task> = snap().tasks

    fun taskById(id: Long): Task? = if (id == 0L) null else snap().tasks.firstOrNull { it.id == id }

    /** returns the new task, or null when the name is empty */
    fun addTask(name: String, factor: String, targetMin: Int, nowMs: Long = System.currentTimeMillis()): Task? =
        synchronized(LOCK) {
            val clean = name.trim().take(MAX_TASK_NAME)
            if (clean.isEmpty()) {
                null
            } else {
                val s = snap()
                val id = maxOf(nowMs, (s.tasks.maxOfOrNull { it.id } ?: 0L) + 1)
                val task = Task(
                    id = id,
                    name = clean,
                    factor = if (factor in FACTORS) factor else FACTORS.first(),
                    targetMin = targetMin.coerceIn(0, 1440),
                    spentMs = 0L,
                    createdOn = dateOf(nowMs),
                    doneOn = null,
                    doneAtMs = 0L,
                    creditEntryId = 0L
                )
                p.edit().putString("tasks", tasksJson(s.tasks + task).toString()).commit()
                invalidate()
                task
            }
        }

    fun removeTask(id: Long) {
        synchronized(LOCK) {
            val a = active()
            if (a != null && a.taskId == id) switchTo(null)
            val s = snap()
            p.edit().putString("tasks", tasksJson(s.tasks.filter { it.id != id }).toString()).commit()
            detachTaskFromBlocksLocked(id)
            invalidate()
        }
    }

    /**
     * Marks a task done (the hold-to-complete action). If it has a target, the part of the target not already
     * tracked is credited to its factor as a typed entry, so forgetting the timer costs nothing.
     * Safe to call twice: a task that is already done returns null.
     */
    fun completeTask(id: Long, nowMs: Long = System.currentTimeMillis()): CompleteResult? = synchronized(LOCK) {
        val a = active()
        if (a != null && a.taskId == id) switchTo(null, nowMs)
        val t = snap().tasks.firstOrNull { it.id == id }
        if (t == null || t.isDone) {
            null
        } else {
            val remaining = if (t.targetMin > 0) maxOf(0L, t.targetMin * 60_000L - t.spentMs) else 0L
            var entryId = 0L
            if (remaining > 0L) entryId = addEntryLocked(dateOf(nowMs), t.factor, remaining, t.id, nowMs).id
            val after = snap().tasks.map {
                if (it.id == id) it.copy(doneOn = dateOf(nowMs), doneAtMs = nowMs, creditEntryId = entryId) else it
            }
            p.edit().putString("tasks", tasksJson(after).toString()).commit()
            invalidate()
            CompleteResult(after.first { it.id == id }, remaining)
        }
    }

    /** undo for completeTask: reopens the task and rolls back the time that was credited */
    fun reopenTask(id: Long): Boolean = synchronized(LOCK) {
        val t = snap().tasks.firstOrNull { it.id == id }
        if (t == null || !t.isDone) {
            false
        } else {
            if (t.creditEntryId != 0L) removeEntry(t.creditEntryId)
            val after = snap().tasks.map {
                if (it.id == id) it.copy(doneOn = null, doneAtMs = 0L, creditEntryId = 0L) else it
            }
            p.edit().putString("tasks", tasksJson(after).toString()).commit()
            invalidate()
            true
        }
    }

    // ---------- factors (names, count, kind) ----------

    private fun loadFactors() {
        FactorRegistry.defs = FactorRegistry.decode(p.getString("factors", null))
    }

    fun factorDefs(): List<FactorDef> = FactorRegistry.defs

    private fun saveFactorsLocked(list: List<FactorDef>) {
        val safe = FactorRegistry.sanitize(list)
        p.edit().putString("factors", FactorRegistry.encode(safe)).commit()
        FactorRegistry.defs = safe
    }

    /** adds a factor; returns a message when it could not be added, null on success */
    fun addFactor(rawName: String, budget: Boolean): String? = synchronized(LOCK) {
        val name = FactorRegistry.clean(rawName)
        val current = FactorRegistry.defs
        when {
            name.isEmpty() -> "Enter a name for the factor."
            current.size >= FactorRegistry.MAX_FACTORS -> "You can have up to ${FactorRegistry.MAX_FACTORS} factors."
            current.any { it.name.equals(name, ignoreCase = true) } -> "A factor called \"$name\" already exists."
            else -> {
                saveFactorsLocked(current + FactorDef(name, budget, false))
                null
            }
        }
    }

    /** renames a factor everywhere (time, tasks, routines, schedule); returns a message on failure */
    fun renameFactor(old: String, rawName: String): String? = synchronized(LOCK) {
        val name = FactorRegistry.clean(rawName)
        val current = FactorRegistry.defs
        when {
            current.none { it.name == old } -> "That factor no longer exists."
            name.isEmpty() -> "Enter a name for the factor."
            name == old -> null
            current.any { it.name.equals(name, ignoreCase = true) && it.name != old } -> "A factor called \"$name\" already exists."
            else -> {
                renameEverywhereLocked(old, name)
                null
            }
        }
    }

    private fun renameInSnap(enc: String, old: String, new: String): String {
        val i = enc.indexOf('|')
        if (i <= 0) return enc
        val r = Routine.decode(enc.substring(i + 1)) ?: return enc
        return enc.substring(0, i + 1) + r.renamed(old, new).encode()
    }

    private fun renameEverywhereLocked(old: String, new: String) {
        val s = snap()
        val ledger = HashMap<String, Long>()
        for ((k, v) in s.ledger) {
            val nk = if (k.endsWith("|$old")) k.removeSuffix("|$old") + "|" + new else k
            ledger[nk] = (ledger[nk] ?: 0L) + v
        }
        val snaps = HashMap<String, String>()
        for ((k, v) in s.snaps) snaps[k] = renameInSnap(v, old, new)
        val tasks = s.tasks.map { if (it.factor == old) it.copy(factor = new) else it }
        val entries = s.entries.map { if (it.factor == old) it.copy(factor = new) else it }
        val blocks = scheduleBlocks().map { if (it.factor == old) it.copy(factor = new) else it }
        val defs = FactorRegistry.defs.map { if (it.name == old) it.copy(name = new) else it }
        val ed = p.edit()
            .putString("ledger", longMapJson(ledger).toString())
            .putString("snap", stringMapJson(snaps).toString())
            .putString("tasks", tasksJson(tasks).toString())
            .putString("entries", entriesJson(entries).toString())
            .putString("sched", scheduleJson(blocks).toString())
            .putString("factors", FactorRegistry.encode(defs))
        for (key in listOf("routine_wd", "routine_we")) {
            val r = Routine.decode(p.getString(key, null))
            if (r != null) ed.putString(key, r.renamed(old, new).encode())
        }
        if (p.getString("act_f", "") == old) ed.putString("act_f", new)
        ed.commit()
        FactorRegistry.defs = FactorRegistry.sanitize(defs)
        invalidate()
    }

    fun setFactorKind(name: String, budget: Boolean) {
        synchronized(LOCK) {
            saveFactorsLocked(FactorRegistry.defs.map { if (it.name == name) it.copy(budget = budget, guard = it.guard && !budget) else it })
        }
    }

    fun setFactorGuard(name: String, guard: Boolean) {
        synchronized(LOCK) {
            saveFactorsLocked(FactorRegistry.defs.map { if (it.name == name) it.copy(guard = guard && !it.budget) else it })
        }
    }

    /**
     * Removes a factor. Its past time stays in the saved history. Tasks and schedule blocks that used it move to the first
     * remaining factor. If every factor is removed the default ones come back. Returns a note to show, or null.
     */
    fun removeFactor(name: String): String? = synchronized(LOCK) {
        val current = FactorRegistry.defs
        if (current.none { it.name == name }) {
            "That factor no longer exists."
        } else {
            val a = active()
            if (a != null && a.factor == name) switchTo(null)
            val left = current.filter { it.name != name }
            val restored = left.isEmpty()
            val next = if (restored) FactorRegistry.DEFAULTS else left
            val fallback = next.first().name
            val tasks = snap().tasks.map { if (it.factor == name) it.copy(factor = fallback) else it }
            val blocks = scheduleBlocks().map { if (it.factor == name) it.copy(factor = fallback) else it }
            p.edit()
                .putString("tasks", tasksJson(tasks).toString())
                .putString("sched", scheduleJson(blocks).toString())
                .commit()
            saveFactorsLocked(next)
            invalidate()
            if (restored) "All factors were removed, so the default factors were restored." else null
        }
    }

    /**
     * The hold-to-complete action on a factor card: credits the part of today's target that is still missing,
     * as an entry that can be undone with [removeEntry]. Budget factors and reached targets credit nothing.
     */
    fun completeFactor(factor: String, nowMs: Long = System.currentTimeMillis()): FactorCompleteResult = synchronized(LOCK) {
        val def = FactorRegistry.find(factor)
        val date = dateOf(nowMs)
        if (def == null) {
            FactorCompleteResult(factor, 0L, 0L, "That factor no longer exists.")
        } else if (def.budget) {
            FactorCompleteResult(factor, 0L, 0L, "$factor is a budget to stay under, so there is nothing to complete.")
        } else {
            val target = targetsFor(date).second.targetMin(factor) * 60_000L
            val actual = factorMs(date, factor, nowMs)
            if (target <= 0L) {
                FactorCompleteResult(factor, 0L, 0L, "Set a $factor target in the Plan tab first.")
            } else if (actual >= target) {
                FactorCompleteResult(factor, 0L, 0L, "$factor already reached today's target.")
            } else {
                val dayTotal = FACTORS.sumOf { factorMs(date, it, nowMs) }
                val room = 24L * 3_600_000L - dayTotal
                val credit = minOf(target - actual, room)
                if (credit < 1_000L) {
                    FactorCompleteResult(factor, 0L, 0L, "There is no room left on today to credit.")
                } else {
                    val e = addEntryLocked(date, factor, credit, 0L, nowMs)
                    FactorCompleteResult(factor, credit, e.id, null)
                }
            }
        }
    }

    // ---------- schedule (time-of-day blocks) ----------

    fun scheduleBlocks(): List<ScheduleBlock> = parseSchedule(p.getString("sched", null))

    private fun slotChanges(): Map<String, Int> = parseSlotChanges(p.getString("schedEx", null))

    private fun writeSlotChangesLocked(m: Map<String, Int>) {
        p.edit().putString("schedEx", slotChangesJson(m, LocalDate.now().minusDays(14)).toString()).commit()
    }

    /** adds a block; returns a message when it was refused, null on success */
    fun addScheduleBlock(
        factor: String,
        taskId: Long,
        startMin: Int,
        durationMin: Int,
        daysMask: Int,
        date: LocalDate?,
        nowMs: Long = System.currentTimeMillis()
    ): String? = synchronized(LOCK) {
        val list = scheduleBlocks()
        when {
            factor !in FACTORS -> "Choose a factor."
            date == null && (daysMask and ALL_DAYS_MASK) == 0 -> "Choose at least one day."
            durationMin < MIN_BLOCK_MIN -> "A block must be at least $MIN_BLOCK_MIN minutes long."
            durationMin > MAX_BLOCK_MIN -> "A block cannot be longer than 12 hours."
            list.size >= 60 -> "You can have up to 60 schedule blocks."
            else -> {
                val id = maxOf(nowMs, (list.maxOfOrNull { it.id } ?: 0L) + 1)
                val task = if (taskId != 0L) taskById(taskId) else null
                val block = ScheduleBlock(
                    id, factor, task?.id ?: 0L, startMin.coerceIn(0, 1439), durationMin,
                    if (date == null) daysMask and ALL_DAYS_MASK else 0, date
                )
                p.edit().putString("sched", scheduleJson(list + block).toString()).commit()
                null
            }
        }
    }

    fun removeScheduleBlock(id: Long) {
        synchronized(LOCK) {
            val list = scheduleBlocks().filter { it.id != id }
            val changes = slotChanges().filterKeys { !it.startsWith("$id|") }
            p.edit()
                .putString("sched", scheduleJson(list).toString())
                .putString("schedEx", slotChangesJson(changes, LocalDate.of(2000, 1, 1)).toString())
                .commit()
        }
    }

    /** blocks that apply to [date], earliest first, with any "later today" and "skip today" changes applied */
    fun slotsFor(date: LocalDate): List<ScheduleSlot> {
        val changes = slotChanges()
        val bit = 1 shl (date.dayOfWeek.value - 1)
        return scheduleBlocks()
            .filter { b -> if (b.date != null) b.date == date else (b.daysMask and bit) != 0 }
            .map { b ->
                val c = changes[slotChangeKey(b.id, date)]
                ScheduleSlot(b, date, if (c != null && c >= 0) c else b.startMin, c == slotSkipValue(), c != null && c >= 0)
            }
            .sortedBy { it.startMin }
    }

    fun skipSlot(blockId: Long, date: LocalDate): Boolean = synchronized(LOCK) {
        if (scheduleBlocks().none { it.id == blockId }) {
            false
        } else {
            writeSlotChangesLocked(slotChanges() + (slotChangeKey(blockId, date) to slotSkipValue()))
            true
        }
    }

    /** moves one day's occurrence to a later time the same day; returns a message when that is not possible */
    fun moveSlotLater(blockId: Long, date: LocalDate, newStartMin: Int): String? = synchronized(LOCK) {
        when {
            scheduleBlocks().none { it.id == blockId } -> "That block no longer exists."
            newStartMin !in 0..1439 -> "There is no later time left today. Move it to another day or skip it."
            else -> {
                writeSlotChangesLocked(slotChanges() + (slotChangeKey(blockId, date) to newStartMin))
                null
            }
        }
    }

    /** moves one day's occurrence to another day (the original day is skipped); returns a message on failure */
    fun moveSlotToDay(blockId: Long, from: LocalDate, to: LocalDate, nowMs: Long = System.currentTimeMillis()): String? =
        synchronized(LOCK) {
            val slot = slotsFor(from).firstOrNull { it.block.id == blockId }
            if (slot == null) {
                "That block is not scheduled on that day."
            } else if (to == from) {
                "Choose a different day."
            } else {
                val list = scheduleBlocks()
                val b = slot.block
                if (b.date != null) {
                    val moved = list.map { if (it.id == b.id) it.copy(date = to, startMin = slot.startMin) else it }
                    p.edit().putString("sched", scheduleJson(moved).toString()).commit()
                    writeSlotChangesLocked(slotChanges().filterKeys { it != slotChangeKey(b.id, from) })
                } else {
                    val id = maxOf(nowMs, (list.maxOfOrNull { it.id } ?: 0L) + 1)
                    val copy = b.copy(id = id, daysMask = 0, date = to, startMin = slot.startMin)
                    p.edit().putString("sched", scheduleJson(list + copy).toString()).commit()
                    writeSlotChangesLocked(slotChanges() + (slotChangeKey(b.id, from) to slotSkipValue()))
                }
                null
            }
        }

    private fun detachTaskFromBlocksLocked(taskId: Long) {
        val list = scheduleBlocks()
        if (list.none { it.taskId == taskId }) return
        p.edit().putString("sched", scheduleJson(list.map { if (it.taskId == taskId) it.copy(taskId = 0L) else it }).toString()).commit()
    }

    // ---------- distraction history (saved for every day) ----------

    fun distractionDay(date: LocalDate): DistractionDay = DistractionDay.decode(snap().distract[date.toString()])

    private fun writeDistractionLocked(date: LocalDate, day: DistractionDay, durable: Boolean) {
        val m = HashMap(snap().distract)
        m[date.toString()] = day.encode()
        val ed = p.edit().putString("distractDays", stringMapJson(m).toString())
        if (durable) ed.commit() else ed.apply()
        invalidate()
    }

    /** adds time spent in a distracting app that PaceCheck watched; [duringTask] marks time while a guarded factor was running */
    fun addDistraction(date: LocalDate, ms: Long, newEvent: Boolean, duringTask: Boolean) {
        if (ms <= 0L && !newEvent) return
        synchronized(LOCK) {
            val cur = distractionDay(date)
            val add = maxOf(0L, ms)
            val next = cur.copy(
                trackedMs = cur.trackedMs + add,
                events = cur.events + (if (newEvent) 1 else 0),
                taskMs = cur.taskMs + (if (duringTask) add else 0L),
                taskEvents = cur.taskEvents + (if (newEvent && duringTask) 1 else 0)
            )
            writeDistractionLocked(date, next, false)
        }
    }

    /** saves the day's distracting-app time as reported by Android's usage numbers */
    fun saveDistractUsage(date: LocalDate, usageMs: Long) {
        synchronized(LOCK) {
            val cur = distractionDay(date)
            if (cur.usageMs == usageMs) return@synchronized
            writeDistractionLocked(date, cur.copy(usageMs = maxOf(0L, usageMs)), true)
        }
    }

    fun distractionTotal(from: LocalDate, to: LocalDate): DistractionDay {
        var total = DistractionDay()
        var d: LocalDate = from
        while (!d.isAfter(to)) {
            val day = distractionDay(d)
            total = DistractionDay(total.usageMs + day.usageMs, total.trackedMs + day.trackedMs, total.events + day.events,
                total.taskMs + day.taskMs, total.taskEvents + day.taskEvents)
            d = d.plusDays(1)
        }
        return total
    }

    // ---------- guard, reminders, tutorial ----------

    fun guardOn(): Boolean = getBool("guard", true)
    fun scheduleRemindersOn(): Boolean = getBool("schedRemind", true)
    fun tutorialSeen(): Boolean = getBool("tutorialSeen", false)
    fun markTutorialSeen() { setBool("tutorialSeen", true) }

    // ---------- appearance ----------

    fun appearance(): Appearance = Appearance(
        mode = getInt("themeMode", 0).coerceIn(0, 2),
        palette = p.getString("s_palette", "ocean") ?: "ocean",
        pureBlack = getBool("pureBlack", false)
    )

    fun saveAppearance(a: Appearance) {
        p.edit()
            .putInt("s_themeMode", a.mode.coerceIn(0, 2))
            .putString("s_palette", a.palette)
            .putBoolean("s_pureBlack", a.pureBlack)
            .commit()
    }

    // ---------- apps ----------

    fun studyApps(): Set<String> = p.getStringSet("studyApps", null)?.toSet() ?: DEFAULT_STUDY

    fun distracting(): Set<String> = p.getStringSet("distract", null)?.toSet() ?: DEFAULT_DISTRACTING

    fun roleOf(pkg: String): AppRole = when {
        pkg in studyApps() -> AppRole.STUDY
        pkg in distracting() -> AppRole.DISTRACTING
        else -> AppRole.NEUTRAL
    }

    fun setRole(pkg: String, role: AppRole) {
        synchronized(LOCK) {
            val study = studyApps().toMutableSet()
            val dist = distracting().toMutableSet()
            study.remove(pkg)
            dist.remove(pkg)
            if (role == AppRole.STUDY) study.add(pkg)
            if (role == AppRole.DISTRACTING) dist.add(pkg)
            p.edit()
                .putStringSet("studyApps", HashSet(study))
                .putStringSet("distract", HashSet(dist))
                .commit()
        }
    }

    /** per-app study time saved for a day (so it is still there after Android forgets old usage data) */
    fun studyUse(date: LocalDate): Map<String, Long> = snap().studyUse[date.toString()] ?: emptyMap()

    fun saveStudyUse(date: LocalDate, usage: Map<String, Long>) {
        synchronized(LOCK) {
            val key = date.toString()
            val s = snap()
            if (s.studyUse[key] == usage) return@synchronized
            val m = HashMap(s.studyUse)
            m[key] = HashMap(usage)
            val cutoff = date.minusDays(120).toString()
            m.keys.removeAll { it < cutoff }
            p.edit().putString("studyUse", nestedJson(m).toString()).commit()
            invalidate()
        }
    }

    fun studyUseTotal(from: LocalDate, to: LocalDate): Long {
        val s = snap().studyUse
        var d: LocalDate = from
        var total = 0L
        while (!d.isAfter(to)) {
            total += s[d.toString()]?.values?.sum() ?: 0L
            d = d.plusDays(1)
        }
        return total
    }

    // ---------- settings ----------

    fun getInt(key: String, def: Int): Int = p.getInt("s_$key", def)
    fun setInt(key: String, v: Int) { p.edit().putInt("s_$key", v).apply() }
    fun getBool(key: String, def: Boolean): Boolean = p.getBoolean("s_$key", def)
    fun setBool(key: String, v: Boolean) { p.edit().putBoolean("s_$key", v).apply() }

    fun loud(): Boolean = getBool("loud", true)
    fun popup(): Boolean = getBool("popup", true)
    fun cooldownSec(): Int = getInt("cooldown", 60)
    fun strict(): Boolean = getBool("strict", false)
    fun goal(): Int = getInt("goal", 80)

    /** minutes of continuous Idle before an alert; 0 = off */
    fun idleAlertMin(): Int = getInt("idleAlert", 30)
    fun checkIn(): Boolean = getBool("checkIn", true)

    // ---------- alert bookkeeping (keeps alerts from repeating) ----------

    fun snoozeUntil(): Long = p.getLong("snooze", 0L)

    fun snoozeFor(minutes: Int) {
        p.edit().putLong("snooze", System.currentTimeMillis() + minutes * 60_000L).apply()
    }

    fun lastNag(): Long = p.getLong("lastNag", 0L)
    fun markNag(atMs: Long) { p.edit().putLong("lastNag", atMs).apply() }

    fun lastIdleAlert(): Long = p.getLong("lastIdleAlert", 0L)
    fun markIdleAlert(atMs: Long) { p.edit().putLong("lastIdleAlert", atMs).apply() }

    fun lastSuggest(): Long = p.getLong("lastSuggest", 0L)
    fun markSuggest(atMs: Long) { p.edit().putLong("lastSuggest", atMs).apply() }

    /** true only the first time a key is seen on a given day, so each reminder fires once */
    fun markReminded(key: String): Boolean = synchronized(LOCK) {
        val set = (p.getStringSet("reminded", null) ?: emptySet<String>()).toMutableSet()
        if (key in set) {
            false
        } else {
            val today = LocalDate.now().toString()
            set.removeAll { !it.startsWith(today) }
            set.add(key)
            p.edit().putStringSet("reminded", HashSet(set)).apply()
            true
        }
    }

    // ---------- crash report ----------

    fun lastCrash(): String = p.getString("crash_last", "") ?: ""
    fun clearCrash() { p.edit().remove("crash_last").apply() }

    // ---------- data management ----------

    fun exportJson(): String {
        val s = snap()
        val root = JSONObject()
        root.put("app", "PaceCheck")
        root.put("version", 2)
        root.put("exportedOn", LocalDate.now().toString())
        root.put("install", installDate().toString())
        root.put("weekendMask", weekendMask())
        root.put("rhythm", rhythmOn())
        root.put("routineWeekday", routine(DayType.WEEKDAY).encode())
        root.put("routineWeekend", routine(DayType.WEEKEND).encode())
        root.put("ledger", longMapJson(s.ledger))
        root.put("snapshots", stringMapJson(s.snaps))
        root.put("studyUse", nestedJson(s.studyUse))
        root.put("tasks", tasksJson(s.tasks))
        root.put("entries", entriesJson(s.entries))
        root.put("factors", JSONArray(FactorRegistry.encode(FactorRegistry.defs)))
        root.put("schedule", scheduleJson(scheduleBlocks()))
        root.put("scheduleChanges", slotChangesJson(parseSlotChanges(p.getString("schedEx", null)), LocalDate.of(2000, 1, 1)))
        root.put("distractDays", stringMapJson(s.distract))
        val study = JSONArray()
        for (pkg in studyApps()) study.put(pkg)
        root.put("studyApps", study)
        val dist = JSONArray()
        for (pkg in distracting()) dist.put(pkg)
        root.put("distracting", dist)
        return root.toString(2)
    }

    fun importJson(text: String): ImportResult {
        try {
            val root = JSONObject(text.trim())
            if (root.optString("app") != "PaceCheck") {
                return ImportResult(false, "That text is not a PaceCheck backup.")
            }
            if (root.optInt("version", 0) != 2) {
                return ImportResult(false, "That backup is from an older version of PaceCheck and cannot be restored.")
            }
            val install = LocalDate.parse(root.getString("install"))
            val weekday = Routine.decode(root.optString("routineWeekday"))
                ?: return ImportResult(false, "The backup has no weekday routine.")
            val weekend = Routine.decode(root.optString("routineWeekend"))
                ?: return ImportResult(false, "The backup has no weekend routine.")
            val ledger = parseLongMap(root.optJSONObject("ledger")?.toString())
            val snaps = parseStringMap(root.optJSONObject("snapshots")?.toString())
            val studyUse = parseNested(root.optJSONObject("studyUse")?.toString())
            val tasks = parseTasks(root.optJSONArray("tasks")?.toString())
            val entries = parseEntries(root.optJSONArray("entries")?.toString())
            val factors = FactorRegistry.decode(root.optJSONArray("factors")?.toString())
            val schedule = parseSchedule(root.optJSONArray("schedule")?.toString())
            val changes = parseSlotChanges(root.optJSONObject("scheduleChanges")?.toString())
            val distract = parseStringMap(root.optJSONObject("distractDays")?.toString())
            val study = HashSet<String>()
            val sa = root.optJSONArray("studyApps")
            if (sa != null) for (i in 0 until sa.length()) study.add(sa.getString(i))
            val dist = HashSet<String>()
            val da = root.optJSONArray("distracting")
            if (da != null) for (i in 0 until da.length()) dist.add(da.getString(i))
            synchronized(LOCK) {
                p.edit()
                    .putString("install", install.toString())
                    .putString("routine_wd", weekday.encode())
                    .putString("routine_we", weekend.encode())
                    .putInt("s_weekend", root.optInt("weekendMask", defaultWeekendMask()) and 127)
                    .putBoolean("s_rhythm", root.optBoolean("rhythm", true))
                    .putString("ledger", longMapJson(ledger).toString())
                    .putString("snap", stringMapJson(snaps).toString())
                    .putString("studyUse", nestedJson(studyUse).toString())
                    .putString("tasks", tasksJson(tasks).toString())
                    .putString("entries", entriesJson(entries).toString())
                    .putString("factors", FactorRegistry.encode(factors))
                    .putString("sched", scheduleJson(schedule).toString())
                    .putString("schedEx", slotChangesJson(changes, LocalDate.of(2000, 1, 1)).toString())
                    .putString("distractDays", stringMapJson(distract).toString())
                    .putStringSet("studyApps", study)
                    .putStringSet("distract", dist)
                    .putString("act_f", "").putLong("act_t", 0L).putLong("act_task", 0L)
                    .commit()
                FactorRegistry.defs = factors
                invalidate()
            }
            return ImportResult(true, "Restored ${ledger.size} time entries, ${tasks.size} tasks and your routines.")
        } catch (e: Exception) {
            return ImportResult(false, "The clipboard does not contain a valid PaceCheck backup.")
        }
    }

    fun resetAll() {
        synchronized(LOCK) {
            p.edit().clear().putInt("schema", 2).commit()
            FactorRegistry.defs = FactorRegistry.DEFAULTS
            invalidate()
        }
    }
}
