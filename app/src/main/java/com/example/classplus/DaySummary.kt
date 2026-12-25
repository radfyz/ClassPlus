package com.example.classplus

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// What happened in the picked session (lessons taught, absentees) and what comes next in the plan
@Composable
internal fun DaySummary(school: String, className: String, date: String, plan: Plan?, version: Any) {
    val context = LocalContext.current
    val taught = remember(school, className, date, version) {
        loadLogs(context).find { it.school == school && it.className == className && it.date == date }?.topics
            ?: emptyList()
    }
    // Names of the absent and of the late, in the order of the class list
    val absences = remember(school, className, date, version) {
        val day = loadAttendance(context, "attendance:$school\u001F$className").optJSONObject(date)
        val students = openClass(context, studentsKey(school, className))
        fun names(status: String) = students.filter { day?.optString(it.code) == status }
            .map { "${it.first} ${it.last}" }
        names("a") to names("l")
    }
    // The first lesson of the yearly plan that has no tick yet
    val done = remember(school, className, version) { planDone(context, school, className) }
    val lessons = plan?.items?.filter { !it.exam && it.title.isNotBlank() }?.sortedBy { it.id } ?: emptyList()
    val next = lessons.firstOrNull { it.id !in done }

    @Composable
    fun part(title: String, content: @Composable () -> Unit) =
        Column(Modifier.fillMaxWidth().padding(top = 8.dp)
                .border(1.dp, Line, RoundedCornerShape(12.dp)).padding(12.dp)) {
            T(title, size = 12, color = Accent)
            content()
        }

    if (taught.isNotEmpty()) part("درس تدریس‌شده") {
        taught.forEach { topic ->
            T("✓ " + listOf(topic.title, topic.pages).filter { it.isNotBlank() }.joinToString(" — "), size = 13)
        }
    }
    // A future session has no attendance yet
    if (date <= todayDate()) part("حضور و غیاب") {
        val (absent, late) = absences
        if (absent.isEmpty() && late.isEmpty()) T("غیبت یا تأخیری ثبت نشده است.", size = 13)
        if (absent.isNotEmpty()) T("غایبین (${faNumber(absent.size)}): " + absent.joinToString("، "), size = 13)
        if (late.isNotEmpty()) T("تأخیر (${faNumber(late.size)}): " + late.joinToString("، "), size = 13)
    }
    if (lessons.isNotEmpty()) part("درس بعدی طبق پیشرفت کلاس") {
        if (next == null) T("همهٔ درس‌های طرح تیک خورده‌اند.", size = 13)
        else {
            T(next.title, size = 14)
            if (next.pages.isNotBlank()) T(next.pages, size = 12)
        }
        T("پیشرفت: ${faNumber(lessons.count { it.id in done })} از ${faNumber(lessons.size)} جلسهٔ طرح", size = 12)
    }
}
