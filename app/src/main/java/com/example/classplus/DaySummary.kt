package com.example.classplus

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// A framed block of the day under the class calendar
@Composable
private fun DayCard(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)
        .border(1.dp, Line, RoundedCornerShape(12.dp)).padding(12.dp), content = content)

@Composable
private fun Lesson(title: String, item: PlanItem) {
    T(title, size = 12, color = Accent)
    T(item.title, size = 14)
    if (item.pages.isNotBlank()) T(item.pages, size = 12)
}

// The picked session (its lesson under the button that writes its plan), then the lesson that
// comes after it by the class's progress
@Composable
internal fun SessionCards(school: String, className: String, date: String, plan: Plan?, planned: PlanItem?,
                          isSession: Boolean, version: Any, button: @Composable () -> Unit) {
    val context = LocalContext.current
    val taught = remember(school, className, date, version) {
        loadLogs(context).find { it.school == school && it.className == className && it.date == date }?.topics
            ?.filter { it.title.isNotBlank() } ?: emptyList()
    }
    val done = remember(school, className, date, version) { planDone(context, school, className, yearOfDate(date)) }
    val lessons = plan?.items?.filter { !it.exam && it.title.isNotBlank() }?.sortedBy { it.id } ?: emptyList()
    // The yearly plan's lesson for the date; without one, the first lesson that has no tick yet
    val byDate = planned?.takeIf { it.title.isNotBlank() }
    val byProgress = if (isSession && byDate == null && taught.isEmpty())
        lessons.firstOrNull { it.id !in done } else null

    DayCard {
        Box(Modifier.fillMaxWidth(), Alignment.Center) { button() }
        if (taught.isNotEmpty()) {
            T("درس تدریس‌شده", size = 12, color = Accent)
            taught.forEach { topic ->
                T("✓ " + listOf(topic.title, topic.pages).filter { it.isNotBlank() }.joinToString(" — "), size = 13)
            }
        }
        if (plan == null) T("برای این کلاس طرح درسی انتخاب نشده است.", size = 12, color = Accent)
        else if (byDate != null) Lesson(if (byDate.exam) "آزمون طبق طرح درس" else "درس این جلسه طبق طرح درس", byDate)
        else if (byProgress != null) Lesson("درس این جلسه طبق پیشرفت کلاس", byProgress)
        else if (taught.isEmpty()) T("طرح درس برای این روز موردی ندارد.", size = 12, color = Accent)
    }

    if (lessons.isNotEmpty()) DayCard {
        // Not the lesson of the card above again, also when it takes several rows of the plan
        val used = (taught.map { it.title } + listOfNotNull((byDate ?: byProgress)?.title))
            .map { normalizeName(it) }.toSet()
        val next = lessons.firstOrNull { it.id !in done && normalizeName(it.title) !in used }
        if (next != null) Lesson("درس جلسهٔ بعد طبق پیشرفت کلاس", next)
        else T("درس دیگری بدون تیک در طرح نمانده است.", size = 13)
        T("پیشرفت: ${faNumber(lessons.count { it.id in done })} از ${faNumber(lessons.size)} جلسهٔ طرح", size = 12)
    }
}

// Absentees and late students of the picked session, with the way to record them
@Composable
internal fun AttendanceCard(school: String, className: String, date: String, version: Any,
                            record: (() -> Unit)?) {
    val context = LocalContext.current
    // Names in the order of the class list
    val absences = remember(school, className, date, version) {
        val day = loadAttendance(context, "attendance:$school\u001F$className").optJSONObject(date)
        val students = openClass(context, studentsKey(school, className))
        fun names(status: String) = students.filter { day?.optString(it.code) == status }
            .map { "${it.first} ${it.last}" }
        names("a") to names("l")
    }
    // A future session has no attendance yet
    if (date <= todayDate()) DayCard {
        val (absent, late) = absences
        T("حضور و غیاب", size = 12, color = Accent)
        if (absent.isEmpty() && late.isEmpty()) T("غیبت یا تأخیری ثبت نشده است.", size = 13)
        if (absent.isNotEmpty()) T("غایبین (${faNumber(absent.size)}): " + absent.joinToString("، "), size = 13)
        if (late.isNotEmpty()) T("تأخیر (${faNumber(late.size)}): " + late.joinToString("، "), size = 13)
        if (record != null) Pill("ثبت حضور و غیاب و درس این جلسه", Modifier.fillMaxWidth().padding(top = 8.dp),
            onClick = record)
    }
}
