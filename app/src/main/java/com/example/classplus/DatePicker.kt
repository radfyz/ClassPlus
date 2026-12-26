package com.example.classplus

import android.icu.util.Calendar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Months = listOf("فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
    "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند")

private val GregorianMonths = listOf("ژانویه", "فوریه", "مارس", "آوریل", "مه", "ژوئن",
    "ژوئیه", "اوت", "سپتامبر", "اکتبر", "نوامبر", "دسامبر")
private fun persianDigits(s: String) = s.map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

// The chosen calendar as a dialog. It takes and returns stored dates.
@Composable
internal fun ExamDatePicker(selected: String, dismiss: () -> Unit, closedFriday: Boolean = false,
                            title: String = "تاریخ آزمون",
                            pick: (String) -> Unit) {
    val months = if (CalendarChoice.gregorian) GregorianMonths else Months
    fun parts(time: java.util.Date) = shownCalendar().apply { this.time = time }
        .run { Triple(get(Calendar.YEAR), get(Calendar.MONTH), get(Calendar.DAY_OF_MONTH)) }
    val today = remember { parts(java.util.Date()) }
    val start = remember { parseDate(selected)?.let { parts(it) } ?: today }
    // Months counted from year 0, so the arrows can step across years
    var shown by remember { mutableStateOf(start.first * 12 + start.second) }
    val year = shown / 12
    val month = shown % 12
    val first = shownCalendar().apply { clear(); set(year, month, 1, 12, 0) }
    val blanks = first.get(Calendar.DAY_OF_WEEK) % 7   // Saturday = 0
    val length = first.getActualMaximum(Calendar.DAY_OF_MONTH)

    AlertDialog(
        onDismissRequest = dismiss,
        title = { T(title, size = 17) },
        text = {
            Column {
                // In RTL the first button is on the right: previous month
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ shown-- }) { T("▶", color = Accent) }
                    Box(Modifier.weight(1f), Alignment.Center) { T(persianDigits("${months[month]} $year")) }
                    TextButton({ shown++ }) { T("◀", color = Accent) }
                }
                Row {
                    listOf("ش", "ی", "د", "س", "چ", "پ", "ج").forEach {
                        Box(Modifier.weight(1f), Alignment.Center) { T(it, size = 12, color = Accent) }
                    }
                }
                // Always six rows, so the dialog keeps its height
                for (week in 0 until 6) Row(Modifier.height(40.dp)) {
                    for (column in 0 until 7) {
                        val day = week * 7 + column - blanks + 1
                        Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) {
                            if (day in 1..length) {
                                val date = Triple(year, month, day)
                                Box(Modifier.fillMaxSize()
                                    .background(if (date == start) ButtonFill else Color.Transparent)
                                    .clickable(enabled = !(closedFriday && column == 6)) {
                                        pick(storedDate(shownCalendar().apply { clear(); set(year, month, day, 12, 0) }.time))
                                    }, Alignment.Center) {
                                    T(persianDigits("$day"), size = 13,
                                        color = if (closedFriday && column == 6) Ink.copy(alpha = 0.35f)
                                            else if (date == start) Ink else if (date == today) Accent else Color.Unspecified)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ shown = today.first * 12 + today.second }) { T("ماه جاری") } },
        dismissButton = { CancelButton(dismiss) }
    )
}
