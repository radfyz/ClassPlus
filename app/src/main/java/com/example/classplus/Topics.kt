package com.example.classplus

import android.content.Context
import android.icu.util.Calendar
import android.icu.util.ULocale
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.ui.window.PopupProperties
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

// Saves one session and updates the ticks of the lesson plan
private fun commitLog(c: Context, school: String, className: String, date: String, topics: List<Topic>) {
    fun mine() = loadLogs(c).filter { it.school == school && it.className == className && it.year == yearOfDate(date) }
    val before = mine().find { it.date == date }?.topics?.map { it.title } ?: emptyList()
    saveLog(c, school, className, date, topics)
    tickPlan(c, school, className, before, topics.map { it.title }, mine().map { log -> log.topics.map { it.title } },
        yearOfDate(date))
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

// Persian year, month and week of the month
private fun weekOf(date: String): Triple<Int, Int, Int>? {
    val time = parseDate(date) ?: return null
    val c = Calendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { this.time = time }
    return Triple(c.get(Calendar.YEAR), c.get(Calendar.MONTH), minOf((c.get(Calendar.DAY_OF_MONTH) - 1) / 7, 3))
}

// Lessons to offer for one session. "This session" follows the class's progress: the first
// unticked lesson, or the lesson already recorded for this date. The lesson the plan puts on
// this Persian month and week is added when it differs. `earlier` is the number of sessions
// already recorded in that week, `saved` the titles already recorded for this date.
private fun planSuggestions(plan: Plan, done: Set<Long>, saved: List<String>, date: String,
                            earlier: Int): List<Pair<String, PlanItem>> {
    val items = plan.items.filter { it.title.isNotBlank() }.sortedBy { it.id }
    if (items.isEmpty()) return emptyList()
    fun name(item: PlanItem) = normalizeName(item.title)
    val recorded = saved.map { normalizeName(it) }.toSet()
    val now = items.indexOfLast { it.id in done && name(it) in recorded }.takeIf { it >= 0 }
        ?: items.indexOfFirst { it.id !in done }.takeIf { it >= 0 }
        ?: items.lastIndex
    val current = items[now]

    val byDate = parseDate(date)?.let { time ->
        val c = Calendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { this.time = time }
        val month = (c.get(Calendar.MONTH) + 6) % 12 // Mehr is 0
        val week = minOf((c.get(Calendar.DAY_OF_MONTH) - 1) / 7, 3)
        // Month 11 is Shahrivar, whose rows come before Mehr
        val first = if (month == 11 && !earlyWeeks(yearOfDate(date)).isEmpty()) earlyId(week, 0) else slot(month, week, 0)
        val thisWeek = items.filter { it.id >= first && it.id < first + 10 }
        thisWeek.getOrNull(minOf(earlier, thisWeek.lastIndex))
            ?: items.firstOrNull { it.id >= first } ?: items.last()
    }?.takeIf { name(it) != name(current) }

    // A lesson that takes several sessions is offered once
    val before = items.take(now).lastOrNull { name(it) != name(current) }
    val after = items.drop(now + 1).firstOrNull { name(it) != name(current) }
    fun label(base: String, item: PlanItem) =
        if (byDate != null && name(item) == name(byDate)) "$base، طبق برنامه" else base

    val list = mutableListOf("این جلسه" to current)
    if (byDate != null && listOfNotNull(before, after).none { name(it) == name(byDate) })
        list.add("طبق برنامه" to byDate)
    before?.let { list.add(label("جلسهٔ قبل", it) to it) }
    after?.let { list.add(label("جلسهٔ بعد", it) to it) }
    return list
}

// A free text field that offers the plan's lessons when tapped; choosing one is optional
@Composable
private fun TitleEntry(value: String, suggestions: List<Pair<String, PlanItem>>,
                       change: (String) -> Unit, pick: (PlanItem) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { if (it is PressInteraction.Release) open = true }
    }
    Box {
        OutlinedTextField(
            value, { open = false; change(it) }, Modifier.fillMaxWidth(), label = { T("عنوان درس", size = 12) },
            textStyle = TextStyle(fontFamily = Vazir, fontSize = 14.sp), interactionSource = interaction
        )
        // Not focusable, so the keyboard stays and the user can simply type
        DropdownMenu(open && suggestions.isNotEmpty(), { open = false },
                properties = PopupProperties(focusable = false)) {
            suggestions.forEach { (label, item) ->
                MenuItem(
                    text = { Column { T(label, size = 11, color = Accent); T(item.title, size = 14) } },
                    onClick = { open = false; pick(item) })
            }
        }
    }
}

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

    val suggestions = remember {
        planOf(context, school, className)?.withEarly(context, yearOfDate(date))?.let { plan ->
            val week = weekOf(date)
            planSuggestions(plan, planDone(context, school, className, yearOfDate(date)), saved.map { it.title }, date, mine.count { it.date < date && weekOf(it.date) == week })
        } ?: emptyList()
    }

    fun change(i: Int, topic: Topic) { topics = topics.mapIndexed { j, old -> if (j == i) topic else old } }

    AlertDialog(
        onDismissRequest = close,
        // A tap outside must not throw away what was typed
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { T("عناوین تدریس‌شده ${showDate(date)}", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (previous != null) {
                    T("جلسهٔ قبل (${showDate(previous.date)}):", size = 12, color = Accent)
                    previous.topics.forEach { TopicText(it) }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
                topics.forEachIndexed { i, topic ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    TitleEntry(topic.title, suggestions, { change(i, topic.copy(title = it)) }) { item ->
                        change(i, topic.copy(title = item.title))
                    }
                    val typed = normalizeName(topic.title)
                    if (typed.isNotEmpty() && topic.title !in known)
                        known.filter { typed in normalizeName(it) }.take(3).forEach { name ->
                            TextButton({ change(i, topic.copy(title = name)) }) { T(name, size = 13, color = Accent) }
                        }
                    Entry("صفحهٔ کتاب یا جزوه", topic.pages) { change(i, topic.copy(pages = it)) }
                    Entry("مثال‌ها، فعالیت‌ها و تمرین‌ها", topic.solved) { change(i, topic.copy(solved = it)) }
                }
                if (topics.size < 2) TextButton({ topics = topics + Topic() }) { T("+ عنوان دوم", size = 13, color = Accent) }
                TextButton({ listOpen = true }) { T("همهٔ جلسات", size = 13, color = Accent) }
            }
        },
        confirmButton = { SaveButton { commitLog(context, school, className, date, topics); close() } },
        dismissButton = { CancelButton(close) }
    )

    if (listOpen) AllSessions(logs.filter { it.school == school }, className, yearOfDate(date), classes, { log ->
        // Leaving for another session must not throw away what was typed
        if (topics != saved) commitLog(context, school, className, date, topics)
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
                    Box(Modifier.weight(1f), Alignment.Center) { T(faText("سال ${shownYear(year)} تا ${shownYear(year) + 1}"), size = 14) }
                    TextButton({ year++ }) { T("◀", color = Accent) }
                }
                Box {
                    TextButton({ menu = true }) { T("کلاس: $className ▼", size = 13) }
                    DropdownMenu(menu, { menu = false }) {
                        recorded.forEach {
                            MenuItem(selected = it == className, text = { T(it) }, onClick = { className = it; menu = false })
                        }
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (shown.isEmpty()) T("چیزی ثبت نشده است.", color = Accent)
                    shown.forEachIndexed { i, log ->
                        // Sessions of a deleted class can be read but not opened
                        val exists = log.className in classes
                        Column(Modifier.fillMaxWidth().clickable(enabled = exists) { open(log) }) {
                            T("جلسهٔ ${faNumber(i + 1)}  (${showDate(log.date)})" + if (exists) " ◂" else "",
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
                    T(showDate(date), size = 12, color = Accent)
                    val log = logs.find { it.date == date }
                    if (log == null) T("عنوانی ثبت نشده.", size = 13) else log.topics.forEach { TopicText(it) }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
            }
        },
        confirmButton = { TextButton(close) { T("بستن") } }
    )
}
