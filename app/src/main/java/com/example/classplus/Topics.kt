package com.example.classplus

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import org.json.JSONObject

// What was taught in one session
data class Topic(val title: String = "", val pages: String = "", val solved: String = "") {
    val blank get() = title.isBlank() && pages.isBlank() && solved.isBlank()
}

data class SessionLog(val school: String, val className: String, val date: String, val topics: List<Topic>) {
    val year get() = yearOfDate(date)
}

private const val PREFIX = "topics:"
private const val SEP = "\u001F"

fun yearOfDate(date: String) = schoolYear(date.substring(0, 4).toInt(), date.substring(5, 7).toInt())
private fun faText(s: String) = s.map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")
private fun logKey(school: String, className: String, date: String) = "$PREFIX$school$SEP$className$SEP$date"

private fun decode(value: String): List<Topic> {
    val a = JSONArray(value)
    return List(a.length()) { a.getJSONObject(it).run { Topic(optString("t"), optString("p"), optString("s")) } }
}

private fun encode(topics: List<Topic>): String {
    val a = JSONArray()
    topics.forEach { a.put(JSONObject().put("t", it.title).put("p", it.pages).put("s", it.solved)) }
    return a.toString()
}

// All records of all classes and years, oldest first
fun loadLogs(c: Context): List<SessionLog> = store(c).all.mapNotNull { (key, value) ->
    val parts = key.removePrefix(PREFIX).split(SEP)
    if (!key.startsWith(PREFIX) || parts.size != 3) null
    else SessionLog(parts[0], parts[1], parts[2], decode(value))
}.sortedBy { it.date }

private fun saveLog(c: Context, school: String, className: String, date: String, topics: List<Topic>) {
    val kept = topics.filter { !it.blank }
    val key = logKey(school, className, date)
    val editor = store(c).edit()
    if (kept.isEmpty()) editor.remove(key) else editor.putString(key, encode(kept))
    editor.apply()
}

// Records follow a renamed class or school (from == null means every class of the school).
// Deleting a class keeps them, so that later years can still be compared with this one.
fun moveLogs(c: Context, school: String, from: String?, toSchool: String, to: String?) {
    val logs = loadLogs(c)
    val editor = store(c).edit()
    logs.filter { it.school == school && (from == null || it.className == from) }.forEach { log ->
        val className = to ?: log.className
        val existing = logs.find { it.school == toSchool && it.className == className && it.date == log.date }
        val topics = ((existing?.topics ?: emptyList()) + log.topics).distinct()
        editor.remove(logKey(log.school, log.className, log.date))
            .putString(logKey(toSchool, className, log.date), encode(topics))
    }
    editor.apply()
}

@Composable
private fun TopicText(topic: Topic) = Column(Modifier.padding(bottom = 6.dp)) {
    T(topic.title.ifBlank { "بدون عنوان" }, size = 14)
    if (topic.pages.isNotBlank()) T("صفحه: ${topic.pages}", size = 12, color = Accent)
    if (topic.solved.isNotBlank()) T("حل‌شده: ${topic.solved}", size = 12, color = Accent)
}

@Composable
private fun Entry(label: String, value: String, change: (String) -> Unit) = OutlinedTextField(
    value, change, Modifier.fillMaxWidth(), label = { T(label, size = 12) },
    textStyle = TextStyle(fontFamily = Vazir, fontSize = 14.sp)
)

// Entering the topics of one session
@Composable
internal fun TopicsDialog(school: String, className: String, date: String, classes: List<String>,
                          open: (String, String) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val logs = remember { loadLogs(context) }
    val mine = logs.filter { it.school == school && it.className == className }
    val saved = mine.find { it.date == date }?.topics ?: listOf(Topic())
    var topics by remember { mutableStateOf(saved) }
    var listOpen by remember { mutableStateOf(false) }
    val previous = mine.lastOrNull { it.date < date && it.year == yearOfDate(date) }
    // Titles used before, newest first, so the same topic keeps the same name every year
    val known = remember { logs.asReversed().flatMap { it.topics }.map { it.title }.filter { it.isNotBlank() }.distinct() }

    fun change(i: Int, topic: Topic) { topics = topics.mapIndexed { j, old -> if (j == i) topic else old } }

    AlertDialog(
        onDismissRequest = close,
        // A tap outside must not throw away what was typed
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { T("مباحث جلسه ${faText(date)}", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (previous != null) {
                    T("جلسهٔ قبل (${faText(previous.date)}):", size = 12, color = Accent)
                    previous.topics.forEach { TopicText(it) }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
                val next = remember {
                    val taughtIds = planDone(context, school, className)
                    planOf(context, school, className)?.items?.firstOrNull { it.id !in taughtIds }
                }
                if (next != null && topics.all { it.title.isBlank() })
                    TextButton({ topics = listOf(Topic(title = next.title, pages = next.pages, solved = next.solved)) }) {
                        T("از طرح درس: ${next.title}", size = 13, color = Accent)
                    }
                topics.forEachIndexed { i, topic ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Entry("مبحث", topic.title) { change(i, topic.copy(title = it)) }
                    val typed = normalizeName(topic.title)
                    if (typed.isNotEmpty() && topic.title !in known)
                        known.filter { typed in normalizeName(it) }.take(3).forEach { name ->
                            TextButton({ change(i, topic.copy(title = name)) }) { T(name, size = 13, color = Accent) }
                        }
                    Entry("صفحهٔ کتاب یا جزوه", topic.pages) { change(i, topic.copy(pages = it)) }
                    Entry("مثال‌ها، فعالیت‌ها و تمرین‌ها", topic.solved) { change(i, topic.copy(solved = it)) }
                }
                if (topics.size < 2) TextButton({ topics = topics + Topic() }) { T("+ مبحث دوم", size = 13, color = Accent) }
                TextButton({ listOpen = true }) { T("همهٔ جلسات", size = 13, color = Accent) }
            }
        },
        confirmButton = { SaveButton { saveLog(context, school, className, date, topics); tickPlan(context, school, className, topics.map { it.title }); close() } },
        dismissButton = { CancelButton(close) }
    )

    if (listOpen) AllSessions(logs.filter { it.school == school }, className, yearOfDate(date), classes, { log ->
        // Leaving for another session must not throw away what was typed
        if (topics != saved) saveLog(context, school, className, date, topics)
        open(log.className, log.date)
    }) { listOpen = false }
}

// Recorded sessions of one class in one year; other years and classes can be picked to compare
@Composable
private fun AllSessions(logs: List<SessionLog>, startClass: String, startYear: Int, classes: List<String>,
                        open: (SessionLog) -> Unit, close: () -> Unit) {
    var year by remember { mutableStateOf(startYear) }
    var className by remember { mutableStateOf(startClass) }
    var menu by remember { mutableStateOf(false) }
    val recorded = logs.filter { it.year == year }.map { it.className }.distinct()
    val shown = logs.filter { it.year == year && it.className == className }

    AlertDialog(
        onDismissRequest = close,
        title = { T("همهٔ جلسات", size = 17) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ year-- }) { T("▶", color = Accent) }
                    Box(Modifier.weight(1f), Alignment.Center) { T(faText("سال $year تا ${year + 1}"), size = 14) }
                    TextButton({ year++ }) { T("◀", color = Accent) }
                }
                Box {
                    TextButton({ menu = true }) { T("کلاس: $className ▼", size = 13) }
                    DropdownMenu(menu, { menu = false }) {
                        recorded.forEach {
                            DropdownMenuItem(text = { T(it) }, onClick = { className = it; menu = false })
                        }
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (shown.isEmpty()) T("چیزی ثبت نشده است", color = Accent)
                    shown.forEachIndexed { i, log ->
                        // Sessions of a deleted class can be read but not opened
                        val exists = log.className in classes
                        Column(Modifier.fillMaxWidth().clickable(enabled = exists) { open(log) }) {
                            T("جلسهٔ ${faNumber(i + 1)}  (${faText(log.date)})" + if (exists) " ◂" else "",
                                size = 12, color = Accent)
                            log.topics.forEach { TopicText(it) }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { T("بستن") } }
    )
}

// What was taught on the days a student was absent, newest first
@Composable
internal fun AbsenceDialog(name: String, school: String, className: String, dates: List<String>, close: () -> Unit) {
    val context = LocalContext.current
    val logs = remember { loadLogs(context).filter { it.school == school && it.className == className } }
    AlertDialog(
        onDismissRequest = close,
        title = { T("غیبت‌های $name", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                dates.sortedDescending().forEach { date ->
                    T(faText(date), size = 12, color = Accent)
                    val log = logs.find { it.date == date }
                    if (log == null) T("مبحثی ثبت نشده", size = 13) else log.topics.forEach { TopicText(it) }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
            }
        },
        confirmButton = { TextButton(close) { T("بستن") } }
    )
}
