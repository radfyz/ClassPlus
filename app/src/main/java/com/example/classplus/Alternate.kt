package com.example.classplus

import java.util.Calendar
import java.util.TimeZone

// A period held every other week is saved as "first date,shift date,…". Weeks start on Saturday.
private fun utc(date: String) = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
    val (y, m, d) = date.split('-').map { it.toInt() }
    clear()
    set(y, m - 1, d)
}

fun weekNumber(date: String) = Math.floorDiv(Math.floorDiv(utc(date).timeInMillis, 86_400_000L) - 2, 7L)

// Saturday = 0
fun weekdayOf(date: String) = utc(date).get(Calendar.DAY_OF_WEEK) % 7

// Each shift date swaps the turns from its week on
fun alternateHeld(value: String, date: String): Boolean {
    val parts = value.split(',')
    val week = weekNumber(date)
    val shifts = parts.drop(1).count { weekNumber(it) <= week }
    return Math.floorMod(week - weekNumber(parts[0]) + shifts, 2L) == 0L
}

// The days a class is held: every week, or every other week
class ClassDays(private val weekly: Set<Int>, private val alternate: List<Pair<Int, String>>) {
    fun has(date: String): Boolean {
        val day = weekdayOf(date)
        return day in weekly || alternate.any { it.first == day && alternateHeld(it.second, date) }
    }
}
