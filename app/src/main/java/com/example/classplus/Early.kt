package com.example.classplus

import android.content.Context
import android.icu.util.Calendar
import android.icu.util.ULocale
import org.json.JSONArray
import org.json.JSONObject

// A school year that starts in Shahrivar gets extra rows before Mehr. They belong to one plan and
// one year, so they are stored apart from the plan. Their ids are negative: they sort before Mehr.
private const val EARLY = -1000L

fun earlyId(week: Int, session: Int) = EARLY + week * 10 + session + 1
fun sessionOf(id: Long) = id.mod(10L).toInt()
fun earlyWeekOf(id: Long) = ((id - EARLY) / 10).toInt()

// The weeks of Shahrivar that the school year uses; empty when it starts in Mehr
fun earlyWeeks(year: Int): IntRange {
    val start = YearStart.of(year)
    return if (start / 100 != 6) IntRange.EMPTY else minOf((start % 100 - 1) / 7, 3)..3
}

private fun earlyKey(plan: Long, year: Int) = "early:$plan:$year"

private fun loadEarly(c: Context, plan: Long, year: Int): List<PlanItem> {
    val a = JSONArray(store(c).getString(earlyKey(plan, year), "[]") ?: "[]")
    return List(a.length()) { i ->
        val o = a.getJSONObject(i)
        PlanItem(o.getLong("id"), o.getString("t"), o.getString("p"), o.getString("s"), o.optBoolean("e"),
            o.optJSONObject("d")?.let { d -> d.keys().asSequence().associateWith { d.getString(it) } } ?: emptyMap())
    }
}

// The plan as one school year sees it
fun Plan.withEarly(c: Context, year: Int): Plan {
    val weeks = earlyWeeks(year)
    return copy(items = loadEarly(c, id, year).filter { earlyWeekOf(it.id) in weeks } + items.filter { it.id > 0 })
}

// Keeps the Shahrivar rows of `plan` for the year; rows hidden by a later start date are not lost
fun saveEarly(c: Context, plan: Plan, year: Int) {
    val weeks = earlyWeeks(year)
    if (weeks.isEmpty()) return
    val all = loadEarly(c, plan.id, year).filter { earlyWeekOf(it.id) !in weeks } + plan.items.filter { it.id < 0 }
    val a = JSONArray()
    all.forEach { a.put(JSONObject().put("id", it.id).put("t", it.title).put("p", it.pages).put("s", it.solved)
        .put("e", it.exam).put("d", JSONObject(it.daily))) }
    store(c).edit().putString(earlyKey(plan.id, year), a.toString()).apply()
}

// The year whose plan the lesson-plan page shows: the coming one once it has an early start
fun planPageYear(): Int {
    val now = yearOfDate(todayDate())
    val month = Calendar.getInstance(ULocale("fa_IR@calendar=persian")).get(Calendar.MONTH) + 1
    return if (!earlyWeeks(now + 1).isEmpty() && (earlyWeeks(now).isEmpty() || month <= 6)) now + 1 else now
}

// The row of a date in Shahrivar of a year that has started by then; null for any other date
fun earlySlot(date: String, days: ClassDays, plan: Plan?): Long? {
    val time = parseDate(date) ?: return null
    val c = Calendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { this.time = time }
    val day = c.get(Calendar.DAY_OF_MONTH)
    val year = c.get(Calendar.YEAR)
    val start = YearStart.of(year)
    if (c.get(Calendar.MONTH) + 1 != 6 || 600 + day < start || !days.has(date)) return null
    val week = minOf((day - 1) / 7, 3)
    // Class days before this one: from the start of the year for turns, else from the start of the week
    val inTurns = plan != null && plan.alt != 0
    val from = if (inTurns) start % 100 else maxOf(week * 7 + 1, start % 100)
    var session = (from until day).count {
        c.set(Calendar.DAY_OF_MONTH, it)
        days.has(storedDate(c.time))
    }
    if (plan == null || !inTurns) return earlyId(week, session)
    for (w in earlyWeeks(year)) {
        if (session < plan.sessions(w)) return earlyId(w, session)
        session -= plan.sessions(w)
    }
    // Beyond the form: a session with no row
    return earlyId(3, 2)
}
