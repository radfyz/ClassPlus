package com.example.classplus

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// Sessions the teacher marked as exam sessions, one list per class
fun examDaysKey(school: String, className: String) = "examDays:$school\u001F$className"

fun loadMarkedExamDays(c: Context, school: String, className: String): Set<String> {
    val a = JSONArray(store(c).getString(examDaysKey(school, className), "[]"))
    return List(a.length()) { a.getString(it) }.toSet()
}

fun setExamDay(c: Context, school: String, className: String, date: String, exam: Boolean) {
    val days = loadMarkedExamDays(c, school, className).let { if (exam) it + date else it - date }
    store(c).edit().putString(examDaysKey(school, className), JSONArray(days.sorted()).toString()).apply()
    if (!exam) setExamTitle(c, school, className, date, "")
}

// Titles of the exams planned in the class calendar, by date
fun examTitlesKey(school: String, className: String) = "examTitles:$school\u001F$className"

private fun examTitles(c: Context, school: String, className: String) =
    JSONObject(store(c).getString(examTitlesKey(school, className), "{}") ?: "{}")

fun examTitle(c: Context, school: String, className: String, date: String): String =
    examTitles(c, school, className).optString(date)

fun setExamTitle(c: Context, school: String, className: String, date: String, title: String) {
    val all = examTitles(c, school, className)
    if (title.isBlank()) all.remove(date) else all.put(date, title.trim())
    store(c).edit().putString(examTitlesKey(school, className), all.toString()).apply()
}

// Exams of the gradebook by date, so those sessions count without being marked again
fun gradebookExamDays(c: Context, school: String, className: String): Map<String, List<String>> =
    loadExams(c, "exams:$school\u001F$className")
        .map { it.date to it.title }
        .filter { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it.first) }
        .groupBy({ it.first }, { it.second })
