package com.example.classplus

import androidx.compose.ui.graphics.Color
import android.content.Context
import android.icu.util.ULocale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

private val Days = listOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه")
private const val DEFAULT_PERIODS = 4
private const val MAX_PERIODS = 8
private const val EARLY_MINUTES = 15
private const val SEP = "\u001F"
private const val SCHOOL_FIRST = "allSchoolsSchoolFirst"
private const val SCHOOL_ONLY = "allSchoolsSchoolOnly"

// The school year is named by the Persian year it starts in; from Shahrivar on it is the new one
private fun subjectKey(year: Int, school: String, className: String) = "subject:$year$SEP$school$SEP$className"
private fun loadSubject(c: Context, year: Int, school: String, className: String) =
    prefs(c).getString(subjectKey(year, school, className), "") ?: ""

// Lesson names of version 1.12 had no year; they belong to the current one
fun migrateSubjects(c: Context) {
    val editor = prefs(c).edit()
    prefs(c).all.forEach { (key, value) ->
        val parts = key.removePrefix("subject:").split(SEP)
        if (key.startsWith("subject:") && parts.size == 2) {
            editor.putString(subjectKey(currentSchoolYear(), parts[0], parts[1]), value as String).remove(key)
        }
    }
    editor.apply()
}

// Moves a class's lesson names of all years, or removes them when toSchool is null
fun moveSubjects(c: Context, school: String, from: String, toSchool: String?, to: String) {
    val editor = prefs(c).edit()
    prefs(c).all.forEach { (key, value) ->
        val parts = key.removePrefix("subject:").split(SEP)
        if (key.startsWith("subject:") && parts.size == 3 && parts[1] == school && parts[2] == from) {
            editor.remove(key)
            if (toSchool != null) editor.putString(subjectKey(parts[0].toInt(), toSchool, to), value as String)
        }
    }
    editor.apply()
}

// Takes last year's lesson names, keeping any already entered for this year
private fun copySubjects(c: Context, year: Int, school: String, classes: List<String>) {
    classes.forEach {
        val old = loadSubject(c, year - 1, school, it)
        if (old.isNotEmpty() && loadSubject(c, year, school, it).isEmpty())
            prefs(c).edit().putString(subjectKey(year, school, it), old).apply()
    }
}

// Optional lesson name of the chosen class
@Composable
private fun SubjectButton(year: Int, school: String, className: String, changed: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf<String?>(null) }
    val subject = loadSubject(context, year, school, className)
    TextButton({ text = subject }, Modifier.fillMaxWidth()) {
        T(if (subject.isEmpty()) "افزودن نام درس (اختیاری)" else "درس: $subject", size = 13, color = Accent)
    }
    text?.let { value ->
        AlertDialog(
            onDismissRequest = { text = null },
            title = { T("نام درس $className", size = 17) },
            text = { Field("نام درس (خالی یعنی بدون درس)", value) { text = it } },
            confirmButton = {
                SaveButton {
                    prefs(context).edit().putString(subjectKey(year, school, className), value.trim()).apply()
                    text = null
                    changed()
                }
            },
            dismissButton = { CancelButton { text = null } }
        )
    }
}

fun schoolYear(year: Int, month: Int) = if (month >= 6) year else year - 1

private fun currentSchoolYear(): Int {
    val c = android.icu.util.Calendar.getInstance(ULocale("fa_IR@calendar=persian"))
    return schoolYear(c.get(android.icu.util.Calendar.YEAR), c.get(android.icu.util.Calendar.MONTH) + 1)
}

private fun prefs(c: Context) = store(c)
private fun weekKey(year: Int, school: String) = "week:$year$SEP$school"
private fun bellKey(year: Int, school: String) = "bells:$year$SEP$school"
private fun loadWeek(c: Context, key: String) = JSONObject(prefs(c).getString(key, "{}") ?: "{}")
private fun saveWeek(c: Context, key: String, week: JSONObject) =
    prefs(c).edit().putString(key, week.toString()).apply()

private fun periodCount(week: JSONObject, day: Int) = week.optInt("n$day", DEFAULT_PERIODS)

// Fortnightly periods: "a" is one week in which the period's class ("c", "s") is held,
// and "oc", "os" are the class and lesson name of the weeks in between, if any.
// Weeks run from Saturday and are counted from 1970 (day 2 was a Saturday).
private fun weekNumber(now: Calendar) = Math.floorDiv(
    Math.floorDiv(now.timeInMillis + now.get(Calendar.ZONE_OFFSET) + now.get(Calendar.DST_OFFSET), 86_400_000L) - 2, 7L)

private fun isWeekend(now: Calendar) = now.get(Calendar.DAY_OF_WEEK) % 7 >= Days.size

// The week the tables show: at the weekend, the coming one
private fun shownWeek(now: Calendar = Calendar.getInstance()) = weekNumber(now) + if (isWeekend(now)) 1 else 0

private data class Entry(val className: String, val own: String, val fortnightly: Boolean, val held: Boolean)

// What a period holds, with the class of the given week first
private fun entries(week: JSONObject, day: Int, i: Int, number: Long): List<Entry> {
    val at = "${day}_$i"
    val fortnightly = week.has("a$at")
    val first = !fortnightly || Math.floorMod(number - week.optLong("a$at"), 2L) == 0L
    val main = Entry(week.optString("c$at"), week.optString("s$at"), fortnightly, first)
    val other = Entry(week.optString("oc$at"), week.optString("os$at"), true, !first)
    return (if (first) listOf(main, other) else listOf(other, main)).filter { it.className.isNotEmpty() }
}

private fun shownName(e: Entry) = if (e.fortnightly) "⇄ ${e.className}" else e.className

// Each period is a start and end, in minutes after midnight
private fun loadBells(c: Context, key: String): List<Pair<Int, Int>> {
    val a = JSONArray(prefs(c).getString(key, "[]"))
    return List(a.length()) { a.getJSONArray(it).run { getInt(0) to getInt(1) } }
}

private fun saveBells(c: Context, key: String, bells: List<Pair<Int, Int>>) {
    val a = JSONArray()
    bells.forEach { a.put(JSONArray().put(it.first).put(it.second)) }
    prefs(c).edit().putString(key, a.toString()).apply()
}

private fun clock(minutes: Int) = String.format(Locale.US, "%d:%02d", minutes / 60, minutes % 60)

private fun parseClock(text: String): Int? {
    val parts = latinDigits(text.trim()).split(':')
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return if (h in 0..23 && m in 0..59) h * 60 + m else null
}

// Keeps the timetables of all years in step when a class is renamed (to) or deleted (null)
fun renameInWeeks(c: Context, school: String, from: String, to: String?) {
    prefs(c).all.keys.filter { it.startsWith("week:") && it.substringAfter(SEP) == school }.forEach { key ->
        val week = loadWeek(c, key)
        week.keys().asSequence().toList()
            .filter { (it.startsWith("c") || it.startsWith("oc")) && week.optString(it) == from }.forEach {
                if (to != null) week.put(it, to)
                else if (it.startsWith("oc")) {
                    week.remove(it)
                    week.remove("os" + it.drop(2))
                } else {
                    val at = it.drop(1)
                    // The class of the other weeks stays, in its own weeks
                    val other = week.optString("oc$at")
                    if (other.isNotEmpty() && other != from) {
                        week.put(it, other).put("s$at", week.optString("os$at")).put("a$at", week.optLong("a$at") + 1)
                    } else {
                        week.remove(it)
                        week.remove("s$at")
                        week.remove("a$at")
                    }
                    week.remove("oc$at")
                    week.remove("os$at")
                }
            }
        saveWeek(c, key, week)
    }
}

// Moves a school's timetables and bell times when it is renamed (to) or deleted (null)
fun moveSchoolSchedules(c: Context, from: String, to: String?) {
    val editor = prefs(c).edit()
    prefs(c).all.forEach { (key, value) ->
        if ((key.startsWith("week:") || key.startsWith("bells:")) && key.substringAfter(SEP) == from) {
            editor.remove(key)
            if (to != null) editor.putString(key.substringBefore(SEP) + SEP + to, value as String)
        }
    }
    editor.apply()
}

// Tells whether the class has a lesson on a date, by that year's timetable
fun lessonDays(c: Context, year: Int, school: String, className: String): (Calendar) -> Boolean {
    val week = loadWeek(c, weekKey(year, school))
    return { date ->
        val day = date.get(Calendar.DAY_OF_WEEK) % 7   // Saturday = 0
        day < Days.size && (0 until periodCount(week, day)).any { i ->
            entries(week, day, i, weekNumber(date)).any { it.held && it.className == className }
        }
    }
}

data class Lesson(val school: String, val className: String, val id: String)

// The lesson going on now, or else the one starting within a few minutes
fun currentLesson(c: Context): Lesson? {
    val now = Calendar.getInstance()
    val day = now.get(Calendar.DAY_OF_WEEK) % 7   // Saturday = 0
    if (day >= Days.size) return null
    val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val year = currentSchoolYear()
    val date = "${now.get(Calendar.YEAR)}-${now.get(Calendar.DAY_OF_YEAR)}"
    var next: Lesson? = null
    var nextStart = Int.MAX_VALUE
    for (school in loadNames(c, "schools")) {
        val week = loadWeek(c, weekKey(year, school))
        loadBells(c, bellKey(year, school)).take(periodCount(week, day)).forEachIndexed { i, (start, end) ->
            val className = entries(week, day, i, weekNumber(now)).firstOrNull { it.held }?.className
                ?: return@forEachIndexed
            val lesson = Lesson(school, className, "$date/$school/$i")
            if (minute >= start && minute < end) return lesson
            if (minute < start && start - minute <= EARLY_MINUTES && start < nextStart) {
                next = lesson
                nextStart = start
            }
        }
    }
    return next
}

@Composable
fun Schedule(drafts: MutableMap<String, ClassList>, history: History, close: () -> Unit) {
    val context = LocalContext.current
    val selection = remember { Selection(context, drafts, history) }
    var year by remember { mutableStateOf(currentSchoolYear()) }
    var subjects by remember { mutableStateOf(0) }
    var bellsOpen by remember { mutableStateOf(false) }
    var allSchools by remember { mutableStateOf(false) }
    // How the all-schools table writes a lesson; remembered for the next visit
    var schoolFirst by remember { mutableStateOf(prefs(context).getString(SCHOOL_FIRST, "") == "1") }
    var schoolOnly by remember { mutableStateOf(prefs(context).getString(SCHOOL_ONLY, "") == "1") }
    fun keep(key: String, on: Boolean) = prefs(context).edit().putString(key, if (on) "1" else "").apply()
    LaunchedEffect(selection.school) { addRecent(context, Recent("schedule", selection.school)) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        if (allSchools) T("برنامهٔ هفتگی/ همهٔ مدارس", Modifier.padding(horizontal = 8.dp, vertical = 16.dp), 19)
        else PageHeader("برنامهٔ هفتگی", selection, history, editable = true)
        Row(Modifier.fillMaxWidth().padding(horizontal = if (allSchools) 8.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val label = "سال تحصیلی ${shownYear(year)} تا ${shownYear(year) + 1}"
            if (allSchools) {
                // Packed against the right edge, without the empty space a button keeps around it
                T("▶", Modifier.clickable { year-- }.padding(top = 12.dp, bottom = 12.dp, end = 12.dp), color = Accent)
                T(label)
                T("◀", Modifier.clickable { year++ }.padding(12.dp), color = Accent)
            } else {
                TextButton({ year-- }) { T("▶", color = Accent) }
                Box(Modifier.weight(1f), Alignment.Center) { T(label) }
                TextButton({ year++ }) { T("◀", color = Accent) }
            }
            val ready = if (allSchools) selection.schools.isNotEmpty() else selection.school.isNotEmpty()
            if (ready) ThemedShareButton { dark ->
                shareWeek(context, year, if (allSchools) selection.schools else listOf(selection.school), allSchools, dark,
                    schoolFirst, schoolOnly)
            }
        }
        val school = selection.school
        val className = selection.className
        if (!allSchools && school.isNotEmpty() && className.isNotEmpty()) key(year, school, className, subjects) {
            SubjectButton(year, school, className) { subjects++ }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (allSchools) AllSchoolsTimetable(year, selection.schools, schoolFirst, schoolOnly) {
                Option("نام مدرسه بزرگ و نام کلاس کوچک", schoolFirst) { schoolFirst = it; keep(SCHOOL_FIRST, it) }
                Option("فقط نام مدرسه (بدون نام کلاس)", schoolOnly) { schoolOnly = it; keep(SCHOOL_ONLY, it) }
            }
            else if (school.isEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T("ابتدا مدرسه را انتخاب کنید.", color = Accent)
            } else key(year, school, subjects) { Timetable(year, school, selection.classes, history) }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Three buttons share the width, so less side padding keeps each label whole
            val padding = PaddingValues(horizontal = 6.dp)
            if (!allSchools) Pill("ساعت زنگ‌ها", Modifier.weight(1f), school.isNotEmpty(), padding) { bellsOpen = true }
            Pill(if (allSchools) "یک مدرسه" else "همهٔ مدارس", Modifier.weight(1f),
                enabled = selection.schools.isNotEmpty(), padding = padding) { allSchools = !allSchools }
            Pill("بستن", Modifier.weight(1f), padding = padding, onClick = close)
        }
        if (bellsOpen && school.isNotEmpty()) Bells(year, school) { bellsOpen = false }
    }
}

@Composable
private fun Option(label: String, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().height(48.dp).alpha(if (enabled) 1f else 0.4f)
        .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = change),
    verticalAlignment = Alignment.CenterVertically
) {
    TickBox(checked)
    Spacer(Modifier.width(10.dp))
    T(label, size = 13)
}

// The lines of one lesson in the all-schools table, top to bottom; true marks a small line
private fun allSchoolsLines(className: String, subject: String, school: String,
                            schoolFirst: Boolean, schoolOnly: Boolean): List<Pair<String, Boolean>> {
    val lesson = if (subject.isEmpty()) null else subject to true
    return when {
        schoolOnly -> listOfNotNull(school to false, lesson)
        schoolFirst -> listOfNotNull(school to false, lesson, className to true)
        else -> listOfNotNull(className to false, lesson, school to true)
    }
}

// School names are saved with their type in front; the shared picture shows the name alone
private fun shortSchool(school: String) = school.removePrefix("دبیرستان ").removePrefix("هنرستان ")

// One school's timetable, or every school's in one table, as a picture
private fun shareWeek(context: Context, year: Int, schools: List<String>, all: Boolean, dark: Boolean,
                      schoolFirst: Boolean, schoolOnly: Boolean) {
    val weeks = schools.map { it to loadWeek(context, weekKey(year, it)) }
    val columns = weeks.maxOfOrNull { (_, week) -> Days.indices.maxOf { periodCount(week, it) } } ?: DEFAULT_PERIODS
    val cells = Days.indices.map { day ->
        List(columns) { i ->
            weeks.flatMap { (school, week) ->
                val held = if (i < periodCount(week, day)) entries(week, day, i, shownWeek()) else emptyList()
                held.flatMap { e ->
                    val subject = e.own.ifEmpty { loadSubject(context, year, school, e.className) }
                    if (all) allSchoolsLines(shownName(e), subject, shortSchool(school), schoolFirst, schoolOnly)
                        .map { (text, small) -> CellLine(text, small) }
                    else listOfNotNull(
                        CellLine(shownName(e), false),
                        if (subject.isEmpty()) null else CellLine(subject, true))
                }
            }
        }
    }
    // Highlights and their labels appear on the all-schools picture only
    val marks = if (all) loadMarks(context, year) else null
    val shown = marks?.cells.orEmpty().filterKeys { key ->
        val (day, period) = key.split('_').map { it.toInt() }
        day in Days.indices && period < columns
    }
    val fills = shown.entries.associate { (key, mark) ->
        val (day, period) = key.split('_').map { it.toInt() }
        (day to period) to markColor(mark, dark).toInt()
    }
    val legend = shown.values.distinct().sorted().map { markColor(it, dark).toInt() to marks!!.labels[it - 1] }
    shareTimetable(context,
        listOf("برنامهٔ هفتگی/ " + if (all) "همهٔ مدارس" else shortSchool(schools.first()),
            "سال تحصیلی ${faNumber(shownYear(year))} تا ${faNumber(shownYear(year) + 1)}"),
        Days, cells, dark, shadeEmpty = all, fills = fills, legend = legend)
}

// The same table holding every school's lessons, for viewing only
@Composable
private fun AllSchoolsTimetable(year: Int, schools: List<String>, schoolFirst: Boolean, schoolOnly: Boolean,
                                options: @Composable ColumnScope.() -> Unit) {
    val context = LocalContext.current
    val weeks = remember(year, schools) { schools.map { it to loadWeek(context, weekKey(year, it)) } }
    val columns = weeks.maxOfOrNull { (_, week) -> Days.indices.maxOf { periodCount(week, it) } } ?: DEFAULT_PERIODS
    var marks by remember(year) { mutableStateOf(loadMarks(context, year)) }
    var pen by remember { mutableStateOf(0) }
    fun keep(new: Marks) { marks = new; saveMarks(context, year, new) }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
      ProvideTextStyle(TextStyle(textAlign = TextAlign.Right)) {
        Row(Modifier.height(40.dp)) {
            Cell(1.3f) { T("روز", Modifier.fillMaxWidth(), 12, Accent) }
            for (i in 1..columns) Cell(1f) { T("زنگ $i", Modifier.fillMaxWidth(), 11, Accent) }
        }
        Days.forEachIndexed { day, name ->
            // A row grows when two schools use the same period
            Row(Modifier.height(IntrinsicSize.Min).heightIn(min = 58.dp)) {
                Cell(1.3f) { T(name, Modifier.fillMaxWidth(), 12) }
                for (i in 0 until columns) {
                  // A period with no class in any school is shaded
                  val empty = weeks.all { (_, week) ->
                      i >= periodCount(week, day) || week.optString("c${day}_$i").isEmpty()
                  }
                  val key = markKey(day, i)
                  val mark = marks.cells[key]
                  val fill = when {
                      mark != null -> Color(markColor(mark, !Look.light))
                      empty -> ButtonFill
                      else -> Color.Transparent
                  }
                  // Cells react only while a pen or the eraser is chosen
                  val tap = if (pen == 0) Modifier else Modifier.clickable { keep(marks.tapped(key, pen)) }
                  Cell(1f, fill, tap) {
                    // Long school names wrap, so every line is aligned right
                    ProvideTextStyle(TextStyle(textAlign = TextAlign.Right)) {
                        Column(Modifier.fillMaxWidth()) {
                            weeks.forEach { (school, week) ->
                                val held = if (i < periodCount(week, day)) entries(week, day, i, shownWeek()) else emptyList()
                                held.forEach { e ->
                                    val subject = e.own.ifEmpty { loadSubject(context, year, school, e.className) }
                                    // Faded in the week it is not held
                                    Column(Modifier.fillMaxWidth().alpha(if (e.held) 1f else 0.4f)) {
                                        allSchoolsLines(shownName(e), subject, shortSchool(school), schoolFirst, schoolOnly).forEach { (text, small) ->
                                            if (small) T(text, Modifier.fillMaxWidth(), 9, if (mark == null) Accent else Ink)
                                            else T(text, Modifier.fillMaxWidth(), 11)
                                        }
                                    }
                                }
                            }
                        }
                    }
                  }
                }
            }
        }
        // Right under the table, within easy reach
        Spacer(Modifier.height(8.dp))
        MarkBar(marks, pen, { pen = it }) { which, label ->
            keep(marks.copy(labels = marks.labels.toMutableList().also { it[which - 1] = label }))
        }
        options()
      }
    }
}

// Days are rows; in RTL the day name is on the right and the + column on the left
@Composable
private fun Timetable(year: Int, school: String, classes: List<String>, history: History) {
    val context = LocalContext.current
    val key = weekKey(year, school)
    var changes by remember { mutableStateOf(0) }
    var picking by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var removing by remember { mutableStateOf<Int?>(null) }
    val week = remember(changes, history.version, classes) { loadWeek(context, key) }
    val columns = Days.indices.maxOf { periodCount(week, it) }
    val previous = weekKey(year - 1, school)
    val canCopy = week.length() == 0 && prefs(context).contains(previous)

    fun addPeriod(day: Int) {
        val old = periodCount(week, day)
        fun set(k: String, count: Int) = saveWeek(context, k, loadWeek(context, k).put("n$day", count))
        set(key, old + 1)
        history.add { s, forward ->
            set(weekKey(year, s.school), if (forward) old + 1 else old)
            true
        }
        changes++
    }

    // Removes the last period of a day together with its lesson; undo brings both back
    fun removePeriod(day: Int) {
        val old = periodCount(week, day)
        val at = "${day}_${old - 1}"
        val keys = listOf("c", "s", "a", "oc", "os").map { it + at }
        val saved = keys.mapNotNull { k -> week.opt(k)?.let { k to it } }
        fun apply(k: String, classes: List<String>, restore: Boolean): Boolean {
            val w = loadWeek(context, k)
            if (periodCount(w, day) != if (restore) old - 1 else old) return false
            w.put("n$day", if (restore) old else old - 1)
            keys.forEach { w.remove(it) }
            // A class deleted in the meantime is not brought back
            if (restore && week.optString("c$at") in classes) {
                saved.forEach { (name, value) -> if (name != "oc$at" || value.toString() in classes) w.put(name, value) }
            }
            saveWeek(context, k, w)
            return true
        }
        if (!apply(key, classes, false)) return
        history.add { sel, forward -> apply(weekKey(year, sel.school), sel.classes, !forward) }
        changes++
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        // Shown only when some day has an added period
        val removable = columns > DEFAULT_PERIODS
        Row(Modifier.height(40.dp)) {
            if (removable) Cell(0.8f) {}
            Cell(1.3f) { T("روز", size = 12, color = Accent) }
            for (i in 1..columns) Cell(1f) { T("زنگ $i", size = 11, color = Accent) }
            Cell(0.8f) {}
        }
        Days.forEachIndexed { day, name ->
            Row(Modifier.height(58.dp)) {
                if (removable) Cell(0.8f) {
                    val count = periodCount(week, day)
                    if (count > DEFAULT_PERIODS) RemoveButton("حذف آخرین زنگ $name") {
                        // A period with a lesson asks first
                        if (week.optString("c${day}_${count - 1}").isEmpty()) removePeriod(day) else removing = day
                    }
                }
                Cell(1.3f) { T(name, size = 12) }
                for (i in 0 until columns) {
                    if (i < periodCount(week, day)) Cell(1f) {
                        Box(Modifier.fillMaxSize().clickable { picking = day to i }, Alignment.Center) {
                            // This week's class; faded when the period is free this week
                            entries(week, day, i, shownWeek()).firstOrNull()?.let { e ->
                                // A lesson's own name wins over the class's
                                val subject = e.own.ifEmpty { loadSubject(context, year, school, e.className) }
                                Column(Modifier.alpha(if (e.held) 1f else 0.4f),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    T(shownName(e), size = 11)
                                    if (subject.isNotEmpty()) T(subject, size = 9, color = Accent)
                                }
                            }
                        }
                    } else Spacer(Modifier.weight(1f))
                }
                Cell(0.8f) {
                    if (periodCount(week, day) < MAX_PERIODS) AddButton("افزودن زنگ $name") { addPeriod(day) }
                }
            }
        }
        if (week.keys().asSequence().any { it.startsWith("a") }) {
            val coming = if (isWeekend(Calendar.getInstance())) "هفتهٔ پیش رو" else "این هفته"
            T("⇄ یک هفته در میان؛ جدول $coming را نشان می‌دهد.", Modifier.padding(top = 12.dp), 11, Accent)
            // For when holidays shift the turns
            Pill("جابه‌جا کردن نوبت", Modifier.fillMaxWidth().padding(top = 8.dp)) {
                val w = loadWeek(context, key)
                w.keys().asSequence().toList().filter { it.startsWith("a") }.forEach { w.put(it, w.optLong(it) + 1) }
                saveWeek(context, key, w)
                changes++
            }
        }
        if (canCopy) Pill("کپی برنامه و ساعت‌های سال قبل", Modifier.fillMaxWidth().padding(top = 12.dp)) {
            saveWeek(context, key, loadWeek(context, previous))
            saveBells(context, bellKey(year, school), loadBells(context, bellKey(year - 1, school)))
            copySubjects(context, year, school, classes)
            changes++
        }
    }

    removing?.let { day ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { T("حذف زنگ ${periodCount(week, day)} ${Days[day]}", size = 17) },
            text = { T("درس ثبت‌شده در این زنگ هم پاک می‌شود.") },
            confirmButton = { TextButton({ removePeriod(day); removing = null }) { T("حذف") } },
            dismissButton = { CancelButton { removing = null } }
        )
    }

    picking?.let { (day, i) ->
        var chosen by remember(day, i) { mutableStateOf(week.optString("c${day}_$i")) }
        var own by remember(day, i) { mutableStateOf(week.optString("s${day}_$i")) }
        val at = "${day}_$i"
        var fortnightly by remember(day, i) { mutableStateOf(week.has("a$at")) }
        var thisWeek by remember(day, i) {
            mutableStateOf(!week.has("a$at") || Math.floorMod(shownWeek() - week.optLong("a$at"), 2L) == 0L)
        }
        var other by remember(day, i) { mutableStateOf(week.optString("oc$at")) }
        var otherOwn by remember(day, i) { mutableStateOf(week.optString("os$at")) }
        val coming = if (isWeekend(Calendar.getInstance())) "هفتهٔ پیش رو" else "این هفته"
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { T("${Days[day]}، زنگ ${i + 1}", size = 17) },
            text = {
                // A set height, so the dialog never changes size; the rest scrolls inside it
                Column(Modifier.height(420.dp).verticalScroll(rememberScrollState())) {
                    if (classes.isEmpty()) T("اول از بالای همین صفحه کلاس بسازید.")
                    (classes + "").forEach {
                        Row(Modifier.fillMaxWidth().clickable { chosen = it }, verticalAlignment = Alignment.CenterVertically) {
                            RadioDot(chosen == it) { chosen = it }
                            T(it.ifEmpty { "بدون کلاس" })
                        }
                    }
                    // Always shown, so the dialog keeps its height
                    Field("درس این زنگ (اختیاری)", own, chosen.isNotEmpty()) { own = it }
                    val enabled = chosen.isNotEmpty()
                    Option("یک هفته در میان", fortnightly, enabled) { fortnightly = it }
                    if (fortnightly) Column(Modifier.alpha(if (enabled) 1f else 0.4f)) {
                        T("$coming برگزار می‌شود؟", size = 13, color = Accent)
                        listOf(true to "بله", false to "نه، هفتهٔ بعدش").forEach { (value, label) ->
                            Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { thisWeek = value },
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioDot(thisWeek == value) { if (enabled) thisWeek = value }
                                T(label)
                            }
                        }
                        T("هفتهٔ دیگر در این زنگ", size = 13, color = Accent)
                        (listOf("") + classes).forEach {
                            Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { other = it },
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioDot(other == it) { if (enabled) other = it }
                                T(it.ifEmpty { "بدون کلاس" })
                            }
                        }
                        Field("درس هفتهٔ دیگر (اختیاری)", otherOwn, enabled && other.isNotEmpty()) { otherOwn = it }
                    }
                }
            },
            confirmButton = {
                SaveButton {
                    val w = loadWeek(context, key)
                    if (chosen.isEmpty()) w.remove("c${day}_$i") else w.put("c${day}_$i", chosen)
                    if (chosen.isEmpty() || own.isBlank()) w.remove("s${day}_$i") else w.put("s${day}_$i", own.trim())
                    listOf("a", "oc", "os").forEach { w.remove(it + at) }
                    if (chosen.isNotEmpty() && fortnightly) {
                        w.put("a$at", shownWeek() + if (thisWeek) 0 else 1)
                        if (other.isNotEmpty()) {
                            w.put("oc$at", other)
                            if (otherOwn.isNotBlank()) w.put("os$at", otherOwn.trim())
                        }
                    }
                    saveWeek(context, key, w)
                    changes++
                    picking = null
                }
            },
            dismissButton = { CancelButton { picking = null } }
        )
    }
}

@Composable
private fun Field(label: String, value: String, enabled: Boolean = true, change: (String) -> Unit) = OutlinedTextField(
    value, change, Modifier.fillMaxWidth(), enabled = enabled, label = { T(label, size = 12) }, singleLine = true,
    textStyle = TextStyle(fontFamily = Vazir, fontSize = 15.sp)
)

// Bell times of one school in one year
@Composable
private fun Bells(year: Int, school: String, close: () -> Unit) {
    val context = LocalContext.current
    val key = bellKey(year, school)
    var bells by remember { mutableStateOf(loadBells(context, key)) }
    var first by remember { mutableStateOf(bells.firstOrNull()?.let { clock(it.first) } ?: "7:30") }
    var length by remember { mutableStateOf(bells.firstOrNull()?.let { "${it.second - it.first}" } ?: "90") }
    var pause by remember { mutableStateOf(if (bells.size > 1) "${bells[1].first - bells[0].second}" else "15") }
    var editing by remember { mutableStateOf<Int?>(null) }

    fun store(list: List<Pair<Int, Int>>) { bells = list; saveBells(context, key, list) }

    AlertDialog(
        onDismissRequest = close,
        title = { T("ساعت زنگ‌ها", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Field("شروع زنگ اول (مثل 7:30)", first) { first = it }
                Field("طول هر زنگ (دقیقه)", length) { length = it }
                Field("زنگ تفریح (دقیقه)", pause) { pause = it }
                val start = parseClock(first)
                val len = latinDigits(length).toIntOrNull()
                val gap = latinDigits(pause).toIntOrNull()
                val valid = start != null && len != null && len in 1..240 && gap != null && gap in 0..120
                Pill("محاسبهٔ همهٔ زنگ‌ها", Modifier.fillMaxWidth().padding(vertical = 8.dp), enabled = valid) {
                    store(List(MAX_PERIODS) { val s = start!! + it * (len!! + gap!!); s to s + len })
                }
                bells.forEachIndexed { i, (s, e) ->
                    TextButton({ editing = i }, Modifier.fillMaxWidth()) {
                        T("زنگ ${i + 1}:  ${clock(s)} تا ${clock(e)}")
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { T("بستن") } }
    )

    editing?.let { i ->
        var from by remember(i) { mutableStateOf(clock(bells[i].first)) }
        var to by remember(i) { mutableStateOf(clock(bells[i].second)) }
        var shift by remember(i) { mutableStateOf(true) }
        val s = parseClock(from)
        val e = parseClock(to)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { T("زنگ ${i + 1}", size = 17) },
            text = {
                Column {
                    Field("شروع", from) { from = it }
                    Field("پایان", to) { to = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CheckTick(shift) { shift = it }
                        T("زنگ‌های بعدی هم جابه‌جا شوند", size = 13)
                    }
                }
            },
            confirmButton = {
                SaveButton(s != null && e != null && e > s) {
                    val delta = e!! - bells[i].second
                    store(bells.mapIndexed { j, b ->
                        when {
                            j == i -> s!! to e
                            j > i && shift -> b.first + delta to b.second + delta
                            else -> b
                        }
                    })
                    editing = null
                }
            },
            dismissButton = { CancelButton { editing = null } }
        )
    }
}
