package com.example.classplus

import android.content.Context
import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.ULocale
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Date

// All date work lives here. Dates are stored as Gregorian "yyyy-MM-dd" in Latin digits;
// the chosen calendar only changes what is shown. The school year stays Persian either way.
object CalendarChoice {
    var gregorian by mutableStateOf(false)
        private set

    fun load(c: Context) { gregorian = store(c).getString("calendar", "") == "gregorian" }

    fun choose(c: Context, value: Boolean) {
        gregorian = value
        store(c).edit().putString("calendar", if (value) "gregorian" else "persian").apply()
    }
}

private const val STORED = "yyyy-MM-dd"
private const val GREGORIAN = "en_US@calendar=gregorian"

fun shownCalendar(): Calendar = Calendar.getInstance(
    ULocale(if (CalendarChoice.gregorian) GREGORIAN else "fa_IR@calendar=persian"))

private fun faDigits(s: String) = s.map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

fun storedDate(time: Date): String = SimpleDateFormat(STORED, ULocale(GREGORIAN)).format(time)

fun todayDate() = storedDate(Date())

// null when the text is not a stored date
fun parseDate(date: String): Date? =
    if (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(date)) null
    else SimpleDateFormat(STORED, ULocale(GREGORIAN)).parse(date)

// "yyyy/MM/dd" in the chosen calendar, Persian digits
fun showDate(date: String): String {
    val time = parseDate(date) ?: return date
    val c = shownCalendar().apply { this.time = time }
    return faDigits("%d/%02d/%02d".format(java.util.Locale.US,
        c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)))
}

// With the weekday and the month's name
fun longDate(date: String): String {
    val time = parseDate(date) ?: return date
    val calendar = if (CalendarChoice.gregorian) "gregorian" else "persian"
    return SimpleDateFormat("EEEE d MMMM yyyy", ULocale("fa_IR@calendar=$calendar")).format(time)
}

fun yearOfDate(date: String): Int {
    val time = parseDate(date) ?: return 0
    val c = Calendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { this.time = time }
    return schoolYear(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
}

// The number shown for the school year that starts in Persian year `year`
fun shownYear(year: Int) = if (CalendarChoice.gregorian) year + 621 else year
