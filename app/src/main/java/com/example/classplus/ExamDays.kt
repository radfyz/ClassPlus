package com.example.classplus

import android.content.Context
import org.json.JSONArray

// Sessions the teacher marked as exam sessions, one list per class
fun examDaysKey(school: String, className: String) = "examDays:$school\u001F$className"

fun loadMarkedExamDays(c: Context, school: String, className: String): Set<String> {
    val a = JSONArray(store(c).getString(examDaysKey(school, className), "[]"))
    return List(a.length()) { a.getString(it) }.toSet()
}

fun setExamDay(c: Context, school: String, className: String, date: String, exam: Boolean) {
    val days = loadMarkedExamDays(c, school, className).let { if (exam) it + date else it - date }
    store(c).edit().putString(examDaysKey(school, className), JSONArray(days.sorted()).toString()).apply()
}

// Exams of the gradebook by date, so those sessions count without being marked again
fun gradebookExamDays(c: Context, school: String, className: String): Map<String, List<String>> =
    loadExams(c, "exams:$school\u001F$className")
        .map { latinDigits(it.date.trim()) to it.title }
        .filter { Regex("\\d{4}/\\d{2}/\\d{2}").matches(it.first) }
        .groupBy({ it.first }, { it.second })
