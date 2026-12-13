package com.me.focus

import org.json.JSONArray
import org.json.JSONObject

/**
 * One way a day's time can be split (Study, Rest, Idle, or anything the user adds).
 * A goal factor is reached (more is better); a budget factor is stayed under.
 * [guard] turns on the distracting-app block while this factor is running.
 */
data class FactorDef(val name: String, val budget: Boolean, val guard: Boolean)

/** The current list of factors. Kept in memory so every screen and the background service read the same thing. */
object FactorRegistry {
    const val MAX_FACTORS = 12
    const val MAX_NAME = 24

    val DEFAULTS: List<FactorDef> = listOf(
        FactorDef("Study", budget = false, guard = true),
        FactorDef("Rest", budget = false, guard = false),
        FactorDef("Idle", budget = true, guard = false)
    )

    @Volatile
    var defs: List<FactorDef> = DEFAULTS

    val names: List<String> get() = defs.map { it.name }

    fun find(name: String): FactorDef? = defs.firstOrNull { it.name == name }

    fun isBudget(name: String): Boolean = find(name)?.budget ?: false

    fun guards(name: String): Boolean = find(name)?.guard ?: false

    /** the first goal factor: its target drives the headline, the check-in and the idle suggestion */
    fun focus(): FactorDef? = defs.firstOrNull { !it.budget }

    /** a name that is safe to store: no separators or control characters, collapsed spaces, limited length */
    fun clean(raw: String): String =
        raw.replace(Regex("[|\"\\n\\r\\t]"), " ").replace(Regex("\\s+"), " ").trim().take(MAX_NAME).trim()

    /** drops empty and duplicate names and guarantees at least one factor */
    fun sanitize(list: List<FactorDef>): List<FactorDef> {
        val seen = HashSet<String>()
        val out = ArrayList<FactorDef>()
        for (d in list) {
            val n = clean(d.name)
            if (n.isEmpty() || !seen.add(n.lowercase())) continue
            out.add(d.copy(name = n))
            if (out.size >= MAX_FACTORS) break
        }
        return if (out.isEmpty()) DEFAULTS else out
    }

    fun encode(list: List<FactorDef>): String {
        val arr = JSONArray()
        for (d in list) arr.put(JSONObject().put("n", d.name).put("b", d.budget).put("g", d.guard))
        return arr.toString()
    }

    fun decode(raw: String?): List<FactorDef> {
        if (raw.isNullOrBlank()) return DEFAULTS
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<FactorDef>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(FactorDef(o.optString("n", ""), o.optBoolean("b", false), o.optBoolean("g", false)))
            }
            sanitize(out)
        } catch (e: Exception) {
            DEFAULTS
        }
    }
}

/** every factor name, in display order */
val FACTORS: List<String> get() = FactorRegistry.names

/** the outcome of holding a factor card until it filled: [entryId] is 0 when nothing was credited (see [message]) */
data class FactorCompleteResult(val factor: String, val creditedMs: Long, val entryId: Long, val message: String?)
