package com.example.classplus

import android.content.Context
import android.icu.util.Calendar
import android.icu.util.ULocale
import androidx.compose.foundation.layout.*
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

// The day each school year starts: 1 Mehr unless the teacher moved it for that year.
// A day is kept as month * 100 + day of the Persian calendar.
object YearStart {
    const val USUAL = 701
    // 1 Shahrivar to 15 Mehr
    val choices = (1..31).map { 600 + it } + (1..15).map { 700 + it }

    private var moved by mutableStateOf(mapOf<Int, Int>())

    fun of(year: Int) = moved[year] ?: USUAL

    fun load(c: Context) {
        val all = org.json.JSONObject(store(c).getString("yearStarts", "{}") ?: "{}")
        moved = all.keys().asSequence().associate { it.toInt() to all.getInt(it) }
    }

    fun choose(c: Context, year: Int, day: Int) {
        moved = if (day == USUAL) moved - year else moved + (year to day)
        val all = org.json.JSONObject()
        moved.forEach { (y, d) -> all.put(y.toString(), d) }
        store(c).edit().putString("yearStarts", all.toString()).apply()
    }
}

// The part of the settings window that moves the start of one school year
@Composable
internal fun YearStartSetting() {
    val context = LocalContext.current
    // The coming year is the one that is usually set
    var year by remember {
        val c = Calendar.getInstance(ULocale("fa_IR@calendar=persian"))
        mutableStateOf(schoolYear(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)) + 1)
    }
    val day = YearStart.of(year)
    val at = YearStart.choices.indexOf(day)

    T("شروع سال تحصیلی", size = 13, color = Accent)
    // In RTL the first button is on the right: previous
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton({ year-- }) { T("▶", color = Accent) }
        Box(Modifier.weight(1f), Alignment.Center) {
            T("سال ${faNumber(shownYear(year))} تا ${faNumber(shownYear(year) + 1)}", size = 14)
        }
        TextButton({ year++ }) { T("◀", color = Accent) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton({ YearStart.choose(context, year, YearStart.choices[at - 1]) }, enabled = at > 0) {
            T("▶", color = Accent)
        }
        Box(Modifier.weight(1f), Alignment.Center) {
            T("${faNumber(day % 100)} ${if (day / 100 == 6) "شهریور" else "مهر"}")
        }
        TextButton({ YearStart.choose(context, year, YearStart.choices[at + 1]) },
            enabled = at < YearStart.choices.lastIndex) { T("◀", color = Accent) }
    }
}
