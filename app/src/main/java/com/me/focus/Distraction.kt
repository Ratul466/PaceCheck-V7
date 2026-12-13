package com.me.focus

/**
 * What distracting apps cost on one day.
 * [usageMs] comes from Android's app usage numbers; [trackedMs] is what PaceCheck saw while watching.
 * The "during task" numbers count only the time a guarded factor was running.
 */
data class DistractionDay(
    val usageMs: Long = 0L,
    val trackedMs: Long = 0L,
    val events: Int = 0,
    val taskMs: Long = 0L,
    val taskEvents: Int = 0
) {
    /** the larger of the two sources, so nothing is under-counted when one of them was unavailable */
    val totalMs: Long get() = maxOf(usageMs, trackedMs)

    fun plus(o: DistractionDay): DistractionDay = DistractionDay(
        usageMs + o.usageMs, trackedMs + o.trackedMs, events + o.events, taskMs + o.taskMs, taskEvents + o.taskEvents
    )

    fun encode(): String = "$usageMs,$trackedMs,$events,$taskMs,$taskEvents"

    companion object {
        fun decode(s: String?): DistractionDay {
            if (s.isNullOrBlank()) return DistractionDay()
            val p = s.split(',')
            if (p.size != 5) return DistractionDay()
            return try {
                DistractionDay(
                    maxOf(0L, p[0].toLong()), maxOf(0L, p[1].toLong()), maxOf(0, p[2].toInt()),
                    maxOf(0L, p[3].toLong()), maxOf(0, p[4].toInt())
                )
            } catch (e: NumberFormatException) {
                DistractionDay()
            }
        }
    }
}
