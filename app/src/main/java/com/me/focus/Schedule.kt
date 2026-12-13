package com.me.focus

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * One planned slot in the day: do [factor] (optionally on [taskId]) from [startMin] for [durationMin] minutes.
 * A block either repeats on the weekdays in [daysMask] (bit 0 = Monday ... bit 6 = Sunday)
 * or, when [date] is set, happens once on that day.
 */
data class ScheduleBlock(
    val id: Long,
    val factor: String,
    val taskId: Long,
    val startMin: Int,
    val durationMin: Int,
    val daysMask: Int,
    val date: LocalDate?
) {
    val endMin: Int get() = startMin + durationMin
}

/** a block as it applies to one date, after any "later today" move or "skip today" */
data class ScheduleSlot(
    val block: ScheduleBlock,
    val date: LocalDate,
    val startMin: Int,
    val skipped: Boolean,
    val moved: Boolean
) {
    val endMin: Int get() = startMin + block.durationMin
}

const val MAX_BLOCK_MIN = 720
const val MIN_BLOCK_MIN = 5
const val ALL_DAYS_MASK = 127
private const val SKIP = -1

fun parseSchedule(raw: String?): List<ScheduleBlock> {
    val arr = try { JSONArray(raw ?: "[]") } catch (e: Exception) { JSONArray() }
    val out = ArrayList<ScheduleBlock>()
    val seen = HashSet<Long>()
    for (i in 0 until arr.length()) {
        try {
            val o = arr.getJSONObject(i)
            val id = o.getLong("id")
            if (!seen.add(id)) continue
            val factor = o.optString("factor", "")
            if (factor.isEmpty()) continue
            val date = try {
                val d = o.optString("date", "")
                if (d.isEmpty()) null else LocalDate.parse(d)
            } catch (e: Exception) {
                null
            }
            out.add(
                ScheduleBlock(
                    id = id,
                    factor = factor,
                    taskId = o.optLong("task", 0L),
                    startMin = o.optInt("start", 0).coerceIn(0, 1439),
                    durationMin = o.optInt("dur", 30).coerceIn(MIN_BLOCK_MIN, MAX_BLOCK_MIN),
                    daysMask = o.optInt("days", 0) and ALL_DAYS_MASK,
                    date = date
                )
            )
        } catch (e: Exception) {
            // skip a damaged block
        }
    }
    return out
}

fun scheduleJson(list: List<ScheduleBlock>): JSONArray {
    val arr = JSONArray()
    for (b in list) {
        val o = JSONObject()
            .put("id", b.id).put("factor", b.factor).put("task", b.taskId)
            .put("start", b.startMin).put("dur", b.durationMin).put("days", b.daysMask)
        val d = b.date
        if (d != null) o.put("date", d.toString())
        arr.put(o)
    }
    return arr
}

/** "blockId|date" -> -1 (skipped that day) or the new start minute (moved later that day) */
fun parseSlotChanges(raw: String?): Map<String, Int> {
    val out = HashMap<String, Int>()
    try {
        val o = JSONObject(raw ?: "{}")
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = o.optInt(k, SKIP).coerceIn(SKIP, 1439)
        }
    } catch (e: Exception) {
        // damaged data is treated as empty
    }
    return out
}

fun slotChangesJson(m: Map<String, Int>, keepFrom: LocalDate): JSONObject {
    val o = JSONObject()
    val cutoff = keepFrom.toString()
    for ((k, v) in m) if (k.substringAfter('|') >= cutoff) o.put(k, v)
    return o
}

fun slotChangeKey(blockId: Long, date: LocalDate): String = "$blockId|$date"

fun slotSkipValue(): Int = SKIP

/** short weekday names for a repeat mask, e.g. "Mon, Wed, Fri"; "Every day" when all are set */
fun daysText(mask: Int): String {
    if ((mask and ALL_DAYS_MASK) == ALL_DAYS_MASK) return "Every day"
    val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val picked = names.filterIndexed { i, _ -> ((mask shr i) and 1) == 1 }
    return if (picked.isEmpty()) "No days" else picked.joinToString(", ")
}
