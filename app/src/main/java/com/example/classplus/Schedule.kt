package com.example.classplus

import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import android.content.Context
import android.icu.util.ULocale
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

// Saturday = 0. The first five are always shown; the others are added per school and year
private val Days = listOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه")
private const val FIXED_DAYS = 5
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

fun schoolYear(year: Int, month: Int, day: Int) = if (month * 100 + day >= YearStart.of(year)) year else year - 1

internal fun currentSchoolYear(): Int {
    val c = android.icu.util.Calendar.getInstance(ULocale("fa_IR@calendar=persian"))
    return schoolYear(c.get(android.icu.util.Calendar.YEAR), c.get(android.icu.util.Calendar.MONTH) + 1,
        c.get(android.icu.util.Calendar.DAY_OF_MONTH))
}

private fun prefs(c: Context) = store(c)
private fun weekKey(year: Int, school: String) = "week:$year$SEP$school"
private fun bellKey(year: Int, school: String) = "bells:$year$SEP$school"
private fun loadWeek(c: Context, key: String) = JSONObject(prefs(c).getString(key, "{}") ?: "{}")
private fun saveWeek(c: Context, key: String, week: JSONObject) =
    prefs(c).edit().putString(key, week.toString()).apply()

private fun periodCount(week: JSONObject, day: Int) = week.optInt("n$day", DEFAULT_PERIODS)

private fun shownDays(week: JSONObject) = Days.indices.filter { it < FIXED_DAYS || week.optBoolean("d$it") }

private fun shownDays(weeks: List<Pair<String, JSONObject>>) =
    Days.indices.filter { day -> day < FIXED_DAYS || weeks.any { it.second.optBoolean("d$day") } }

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

// A lesson of another school at the same time as a period of this one
private data class Busy(val school: String, val className: String, val period: Int)

// Every school's timetable and bell times in one year, to find lessons that collide
private class Weeks(c: Context, year: Int, schools: List<String>) {
    private val weeks = schools.associateWith { loadWeek(c, weekKey(year, it)) }
    private val bells = schools.associateWith { loadBells(c, bellKey(year, it)) }

    // Bell times decide when both schools have them, otherwise the period numbers do
    fun clashes(school: String, day: Int, i: Int): List<Busy> {
        val own = bells[school]?.getOrNull(i)
        return weeks.filterKeys { it != school }.flatMap { (other, week) ->
            (0 until periodCount(week, day)).mapNotNull { j ->
                val className = week.optString("c${day}_$j")
                val time = bells[other]?.getOrNull(j)
                val together = if (own != null && time != null) own.first < time.second && time.first < own.second
                    else i == j
                if (className.isEmpty() || !together) null else Busy(other, className, j)
            }
        }
    }
}

// Keeps the timetables of all years in step when a class is renamed (to) or deleted (null)
fun renameInWeeks(c: Context, school: String, from: String, to: String?) {
    prefs(c).all.keys.filter { it.startsWith("week:") && it.substringAfter(SEP) == school }.forEach { key ->
        val week = loadWeek(c, key)
        week.keys().asSequence().toList().filter { it.startsWith("c") && week.optString(it) == from }.forEach {
            if (to == null) {
                week.remove(it)
                week.remove("s" + it.drop(1))
                week.remove("a" + it.drop(1))
            } else week.put(it, to)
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

// Weekdays (Saturday = 0) on which the class has a lesson in that year's timetable
fun classDays(c: Context, year: Int, school: String, className: String): ClassDays {
    val week = loadWeek(c, weekKey(year, school))
    val weekly = mutableSetOf<Int>()
    val alternate = mutableListOf<Pair<Int, String>>()
    Days.indices.forEach { day ->
        (0 until periodCount(week, day)).filter { week.optString("c${day}_$it") == className }.forEach {
            val turns = week.optString("a${day}_$it")
            if (turns.isEmpty()) weekly.add(day) else alternate.add(day to turns)
        }
    }
    return ClassDays(weekly, alternate)
}

private fun alternateKeys(week: JSONObject, className: String) = week.keys().asSequence().toList()
    .filter { it.startsWith("a") && week.optString("c" + it.drop(1)) == className }

// Whether the turns are shifted in the week of `date`; null when the class has no every-other-week period
fun turnShifted(c: Context, year: Int, school: String, className: String, date: String): Boolean? {
    val week = loadWeek(c, weekKey(year, school))
    val keys = alternateKeys(week, className)
    if (keys.isEmpty()) return null
    return keys.any { key -> week.optString(key).split(',').drop(1).any { weekNumber(it) == weekNumber(date) } }
}

// Shifts the turns from the week of `date` on, or takes that shift back
fun shiftTurns(c: Context, year: Int, school: String, className: String, date: String) {
    val shifted = turnShifted(c, year, school, className, date) ?: return
    val key = weekKey(year, school)
    val week = loadWeek(c, key)
    alternateKeys(week, className).forEach { name ->
        val parts = week.optString(name).split(',')
        val others = parts.drop(1).filter { weekNumber(it) != weekNumber(date) }
        week.put(name, (listOf(parts[0]) + others + if (shifted) emptyList() else listOf(date)).joinToString(","))
    }
    saveWeek(c, key, week)
}

data class Lesson(val school: String, val className: String, val id: String)

// The lesson going on now, or else the one starting within a few minutes
fun currentLesson(c: Context): Lesson? {
    val now = Calendar.getInstance()
    val day = now.get(Calendar.DAY_OF_WEEK) % 7   // Saturday = 0
    val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val year = currentSchoolYear()
    val date = "${now.get(Calendar.YEAR)}-${now.get(Calendar.DAY_OF_YEAR)}"
    var next: Lesson? = null
    var nextStart = Int.MAX_VALUE
    for (school in loadNames(c, "schools")) {
        val week = loadWeek(c, weekKey(year, school))
        loadBells(c, bellKey(year, school)).take(periodCount(week, day)).forEachIndexed { i, (start, end) ->
            val className = week.optString("c${day}_$i")
            if (className.isEmpty()) return@forEachIndexed
            val turns = week.optString("a${day}_$i")
            if (turns.isNotEmpty() && !alternateHeld(turns, todayDate())) return@forEachIndexed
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
        if (allSchools) T("برنامهٔ هفتگی/ همهٔ مدارس",
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp).wrapContentWidth(Alignment.CenterHorizontally), 19)
        else PageHeader(if (selection.school.isEmpty()) "برنامهٔ هفتگی" else "برنامهٔ هفتگی/ " + shortSchool(selection.school),
            selection, history, editable = true)
        val label = "سال تحصیلی ${shownYear(year)} تا ${shownYear(year) + 1}"
        val ready = if (allSchools) selection.schools.isNotEmpty() else selection.school.isNotEmpty()
        val share: @Composable () -> Unit = {
            if (ready) ThemedShareButton(TableKind.TIMETABLE) { dark, pdf ->
                shareWeek(context, year, if (allSchools) selection.schools else listOf(selection.school), allSchools, dark,
                    schoolFirst, schoolOnly, pdf)
            }
        }
        // One row for both views, so the arrows stand at the same places
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // The same width as the share slot on the other side, so the year is centred
            Spacer(Modifier.width(48.dp))
            T("▶", Modifier.clickable { year-- }.padding(12.dp), color = Accent)
            Box(Modifier.weight(1f), Alignment.Center) { T(label) }
            T("◀", Modifier.clickable { year++ }.padding(12.dp), color = Accent)
            // With one school the share button is one row down; its width stays so the arrows do not move
            Box(Modifier.width(48.dp), Alignment.Center) { if (allSchools) share() }
        }
        val school = selection.school
        val className = selection.className
        // The share button faces the lesson name, at the left edge (the end in RTL)
        if (!allSchools && school.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            if (className.isNotEmpty()) Box(Modifier.align(Alignment.Center).padding(horizontal = 48.dp)) {
                key(year, school, className, subjects) { SubjectButton(year, school, className) { subjects++ } }
            }
            Box(Modifier.align(Alignment.CenterEnd)) { share() }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (allSchools) AllSchoolsTimetable(year, selection.schools, schoolFirst, schoolOnly) {
                // Has no effect while only the school name is shown
                Option("نام مدرسه بزرگ و نام کلاس کوچک", schoolFirst, enabled = !schoolOnly) { schoolFirst = it; keep(SCHOOL_FIRST, it) }
                Option("فقط نام مدرسه (بدون نام کلاس)", schoolOnly) { schoolOnly = it; keep(SCHOOL_ONLY, it) }
            }
            else if (school.isEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T("ابتدا مدرسه را انتخاب کنید.", color = Accent)
            } else key(year, school, subjects) { Timetable(year, school, selection.schools, bellsOpen, selection.classes, history) }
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
    Modifier.fillMaxWidth().height(48.dp).alpha(if (enabled) 1f else 0.38f)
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
internal fun shortSchool(school: String) = school.removePrefix("دبیرستان ").removePrefix("هنرستان ")

// One school's timetable, or every school's in one table, as a picture
private fun shareWeek(context: Context, year: Int, schools: List<String>, all: Boolean, dark: Boolean,
                      schoolFirst: Boolean, schoolOnly: Boolean, pdf: Boolean) {
    val weeks = schools.map { it to loadWeek(context, weekKey(year, it)) }
    val columns = weeks.maxOfOrNull { (_, week) -> Days.indices.maxOf { periodCount(week, it) } } ?: DEFAULT_PERIODS
    val days = shownDays(weeks)
    val cells = days.map { day ->
        List(columns) { i ->
            weeks.flatMap { (school, week) ->
                val className = if (i < periodCount(week, day)) week.optString("c${day}_$i") else ""
                if (className.isEmpty()) emptyList() else {
                    val subject = week.optString("s${day}_$i").ifEmpty { loadSubject(context, year, school, className) }
                    if (all) allSchoolsLines(className, subject, shortSchool(school), schoolFirst, schoolOnly)
                        .map { (text, small) -> CellLine(text, small) }
                    else listOfNotNull(
                        CellLine(className, false),
                        if (subject.isEmpty()) null else CellLine(subject, true),
                        if (week.optString("a${day}_$i").isEmpty()) null else CellLine("یک‌درمیان", true))
                }
            }
        }
    }
    // Highlights and their labels appear on the all-schools picture only
    val marks = if (all) loadMarks(context, year) else null
    val shown = marks?.cells.orEmpty().filterKeys { key ->
        val (day, period) = key.split('_').map { it.toInt() }
        day in days && period < columns
    }
    val fills = shown.entries.associate { (key, mark) ->
        val (day, period) = key.split('_').map { it.toInt() }
        (days.indexOf(day) to period) to markColor(marks!!.colors[mark - 1], dark).toInt()
    }
    val legend = shown.values.distinct().sorted().map { markColor(marks!!.colors[it - 1], dark).toInt() to marks!!.labels[it - 1] }
    shareTimetable(context,
        listOf("برنامهٔ هفتگی/ " + if (all) "همهٔ مدارس" else shortSchool(schools.first()),
            "سال تحصیلی ${faNumber(shownYear(year))} تا ${faNumber(shownYear(year) + 1)}"),
        days.map { Days[it] }, cells, dark, shadeEmpty = all, fills = fills, legend = legend, pdf = pdf)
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
    val all = remember(year, schools) { Weeks(context, year, schools) }
    fun keep(new: Marks) { marks = new; saveMarks(context, year, new) }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
      ProvideTextStyle(TextStyle(textAlign = TextAlign.Center)) {
        Row(Modifier.height(40.dp).tableCorners(true, false)) {
            Cell(1.3f) { T("روز", Modifier.fillMaxWidth(), 12, Accent) }
            for (i in 1..columns) Cell(1f) { T("زنگ $i", Modifier.fillMaxWidth(), 11, Accent) }
        }
        val days = shownDays(weeks)
        days.forEach { day ->
            val name = Days[day]
            // A row grows when two schools use the same period
            Row(Modifier.height(IntrinsicSize.Min).heightIn(min = 58.dp).tableCorners(false, day == days.last())) {
                Cell(1.3f) { T(name, Modifier.fillMaxWidth(), 12, Accent) }
                for (i in 0 until columns) {
                  // A period with no class in any school is shaded
                  val empty = weeks.all { (_, week) ->
                      i >= periodCount(week, day) || week.optString("c${day}_$i").isEmpty()
                  }
                  val key = markKey(day, i)
                  val mark = marks.cells[key]
                  val fill = when {
                      mark != null -> Color(markColor(marks.colors[mark - 1], !Look.light))
                      empty -> ButtonFill
                      else -> Color.Transparent
                  }
                  // Cells react only while a pen or the eraser is chosen
                  val tap = if (pen == 0) Modifier else Modifier.clickable { keep(marks.tapped(key, pen)) }
                  val clash = weeks.any { (school, week) ->
                      i < periodCount(week, day) && week.optString("c${day}_$i").isNotEmpty() &&
                          all.clashes(school, day, i).isNotEmpty()
                  }
                  val frame = if (clash) Modifier.border(2.dp, Color.Red) else Modifier
                  Cell(1f, fill, tap.then(frame)) {
                    // Long school names wrap, so every line is centred
                    ProvideTextStyle(TextStyle(textAlign = TextAlign.Center)) {
                        Column(Modifier.fillMaxWidth()) {
                            if (clash) T("⚠", Modifier.fillMaxWidth(), 11, Color.Red)
                            weeks.forEach { (school, week) ->
                                val className = if (i < periodCount(week, day)) week.optString("c${day}_$i") else ""
                                if (className.isNotEmpty()) {
                                    val subject = week.optString("s${day}_$i")
                                        .ifEmpty { loadSubject(context, year, school, className) }
                                    allSchoolsLines(className, subject, shortSchool(school), schoolFirst, schoolOnly).forEach { (text, small) ->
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
        // Right under the table, within easy reach
        Spacer(Modifier.height(8.dp))
        MarkBar(marks, pen, { pen = it }) { which, label, color ->
            keep(marks.copy(labels = marks.labels.toMutableList().also { it[which - 1] = label },
                colors = marks.colors.toMutableList().also { it[which - 1] = color }))
        }
        options()
      }
    }
}

// Days are rows; in RTL the day name is on the right and the + column on the left
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Timetable(year: Int, school: String, schools: List<String>, bellsOpen: Boolean,
                      classes: List<String>, history: History) {
    val context = LocalContext.current
    val key = weekKey(year, school)
    var changes by remember { mutableStateOf(0) }
    var picking by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var removing by remember { mutableStateOf<Int?>(null) }
    var removingDay by remember { mutableStateOf<Int?>(null) }
    // The question asked before a lesson that collides with another school is saved
    var warning by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    // Read again after the bell times dialog closes
    val all = remember(year, schools, bellsOpen, history.version) { Weeks(context, year, schools) }
    val week = remember(changes, history.version, classes) { loadWeek(context, key) }
    val columns = Days.indices.maxOf { periodCount(week, it) }
    val previous = weekKey(year - 1, school)
    val canCopy = week.keys().asSequence().all { it.startsWith("d") } && prefs(context).contains(previous)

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
        val c = "c${day}_${old - 1}"
        val s = "s${day}_${old - 1}"
        val className = week.optString(c)
        val own = week.optString(s)
        val a = "a${day}_${old - 1}"
        val turns = week.optString(a)
        fun apply(k: String, classes: List<String>, restore: Boolean): Boolean {
            val w = loadWeek(context, k)
            if (periodCount(w, day) != if (restore) old - 1 else old) return false
            w.put("n$day", if (restore) old else old - 1)
            w.remove(c)
            w.remove(s)
            w.remove(a)
            // A class deleted in the meantime is not brought back
            if (restore && className in classes) {
                w.put(c, className)
                if (own.isNotEmpty()) w.put(s, own)
                if (turns.isNotEmpty()) w.put(a, turns)
            }
            saveWeek(context, k, w)
            return true
        }
        if (!apply(key, classes, false)) return
        history.add { sel, forward -> apply(weekKey(year, sel.school), sel.classes, !forward) }
        changes++
    }

    // Adds or removes an extra day with all it holds; undo brings both back
    fun setDay(day: Int, on: Boolean) {
        val keys = listOf("d$day", "n$day") + (0 until MAX_PERIODS).flatMap { listOf("c${day}_$it", "s${day}_$it", "a${day}_$it") }
        val before = keys.associateWith { week.opt(it) }
        val after: Map<String, Any?> = keys.associateWith { if (on && it == "d$day") true else null }
        fun write(k: String, values: Map<String, Any?>, classes: List<String>) {
            val w = loadWeek(context, k)
            values.forEach { (name, value) ->
                // A class deleted in the meantime is not brought back
                if (value == null || (name.startsWith("c") && value.toString() !in classes)) w.remove(name)
                else w.put(name, value)
            }
            saveWeek(context, k, w)
        }
        write(key, after, classes)
        history.add { sel, forward ->
            write(weekKey(year, sel.school), if (forward) after else before, sel.classes)
            true
        }
        changes++
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        // Shown only when some day has an added period
        val removable = columns > DEFAULT_PERIODS
        Row(Modifier.height(40.dp).tableCorners(true, false)) {
            if (removable) Cell(0.8f) {}
            Cell(1.3f) { T("روز", size = 12, color = Accent) }
            for (i in 1..columns) Cell(1f) { T("زنگ $i", size = 11, color = Accent) }
            Cell(0.8f) {}
        }
        val days = shownDays(week)
        days.forEach { day ->
            val name = Days[day]
            Row(Modifier.height(58.dp).tableCorners(false, day == days.last())) {
                if (removable) Cell(0.8f) {
                    val count = periodCount(week, day)
                    if (count > DEFAULT_PERIODS) RemoveButton("حذف آخرین زنگ $name") {
                        // A period with a lesson asks first
                        if (week.optString("c${day}_${count - 1}").isEmpty()) removePeriod(day) else removing = day
                    }
                }
                Cell(1.3f) {
                    // An added day is removed by holding its name
                    val hold = if (day < FIXED_DAYS) Modifier
                        else Modifier.combinedClickable(onLongClick = { removingDay = day }, onClick = {})
                    Box(Modifier.fillMaxSize().then(hold), Alignment.Center) { T(name, size = 12, color = Accent) }
                }
                for (i in 0 until columns) {
                    val clashes = all.clashes(school, day, i)
                    val frame = if (clashes.isNotEmpty() && i < periodCount(week, day) &&
                        week.optString("c${day}_$i").isNotEmpty()) Modifier.border(2.dp, Color.Red) else Modifier
                    if (i < periodCount(week, day)) Cell(1f, modifier = frame) {
                        Box(Modifier.fillMaxSize().clickable { picking = day to i }, Alignment.Center) {
                            val className = week.optString("c${day}_$i")
                            // A lesson's own name wins over the class's
                            val subject = if (className.isEmpty()) "" else week.optString("s${day}_$i")
                                .ifEmpty { loadSubject(context, year, school, className) }
                            ProvideTextStyle(TextStyle(textAlign = TextAlign.Center)) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    // An empty line here would push the faded lines below the middle
                                    if (className.isNotEmpty()) T(className, size = 11)
                                    if (subject.isNotEmpty()) T(subject, size = 9, color = Accent)
                                    if (week.optString("a${day}_$i").isNotEmpty()) T("یک‌درمیان", size = 8, color = Accent)
                                    // An empty period shows, faded, who already has this time
                                    if (className.isEmpty()) clashes.firstOrNull()?.let { busy ->
                                        Column(Modifier.alpha(0.4f), horizontalAlignment = Alignment.CenterHorizontally) {
                                            T(shortSchool(busy.school), size = 10, lines = 1)
                                            T(busy.className + if (clashes.size > 1) " …" else "", size = 9, lines = 1)
                                        }
                                    }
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
        (Days.indices - days.toSet()).forEach { day ->
            Pill("افزودن ${Days[day]}", Modifier.fillMaxWidth().padding(top = 12.dp)) { setDay(day, true) }
        }
        if (canCopy) Pill("کپی برنامه و ساعت‌های سال قبل", Modifier.fillMaxWidth().padding(top = 12.dp)) {
            // The first dates of every-other-week periods belong to last year, so they are not copied
            val copied = loadWeek(context, previous)
            copied.keys().asSequence().toList().filter { it.startsWith("a") }.forEach { copied.remove(it) }
            saveWeek(context, key, copied)
            saveBells(context, bellKey(year, school), loadBells(context, bellKey(year - 1, school)))
            copySubjects(context, year, school, classes)
            changes++
        }
    }

    removingDay?.let { day ->
        ConfirmDialog("${Days[day]} و درس‌های ثبت‌شده در آن حذف شود؟", { removingDay = null }) {
            setDay(day, false)
            removingDay = null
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
        val savedTurns = week.optString("a${day}_$i")
        var first by remember(day, i) { mutableStateOf(savedTurns.substringBefore(',')) }
        var dating by remember(day, i) { mutableStateOf(false) }
        if (dating) ExamDatePicker(first, { dating = false }, title = "اولین جلسه") {
            if (weekdayOf(it) == day) { first = it; dating = false }
            else android.widget.Toast.makeText(context, "تاریخی از روز ${Days[day]} انتخاب کنید.",
                android.widget.Toast.LENGTH_SHORT).show()
        }
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { T("${Days[day]}، زنگ ${i + 1}", size = 17) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (classes.isEmpty()) T("اول از بالای همین صفحه کلاس بسازید.")
                    (classes + "").forEach {
                        Row(Modifier.fillMaxWidth().clickable { chosen = it }, verticalAlignment = Alignment.CenterVertically) {
                            RadioDot(chosen == it) { chosen = it }
                            T(it.ifEmpty { "بدون کلاس" })
                        }
                    }
                    // Always shown, so the dialog keeps its height
                    Field("درس این زنگ (اختیاری)", own, chosen.isNotEmpty()) { own = it }
                    Option("یک‌درمیان (دو هفته یک‌بار)", first.isNotEmpty(), enabled = chosen.isNotEmpty()) { on ->
                        // The coming date of this weekday, until another is chosen
                        first = if (!on) "" else {
                            val c = Calendar.getInstance()
                            while (c.get(Calendar.DAY_OF_WEEK) % 7 != day) c.add(Calendar.DAY_OF_YEAR, 1)
                            storedDate(c.time)
                        }
                    }
                    if (first.isNotEmpty()) TextButton({ dating = true }, Modifier.fillMaxWidth()) {
                        T("اولین جلسه: ${showDate(first)}", size = 13, color = Accent)
                    }
                }
            },
            confirmButton = {
                SaveButton {
                    val c = "c${day}_$i"
                    val l = "s${day}_$i"
                    val t = "a${day}_$i"
                    val old = Triple(week.optString(c), week.optString(l), week.optString(t))
                    // An unchanged first date keeps its shifts
                    val turns = if (chosen.isEmpty()) "" else if (first == old.third.substringBefore(',')) old.third else first
                    val new = Triple(chosen, if (chosen.isEmpty()) "" else own.trim(), turns)
                    // Writes the period only if it still holds what is being replaced
                    fun write(from: Triple<String, String, String>, to: Triple<String, String, String>): Boolean {
                        val w = loadWeek(context, key)
                        if (Triple(w.optString(c), w.optString(l), w.optString(t)) != from) return false
                        listOf(c to to.first, l to to.second, t to to.third).forEach { (name, value) ->
                            if (value.isEmpty()) w.remove(name) else w.put(name, value)
                        }
                        saveWeek(context, key, w)
                        return true
                    }
                    fun save() {
                        if (old != new && write(old, new)) {
                            history.add { _, forward -> if (forward) write(old, new) else write(new, old) }
                        }
                        changes++
                        picking = null
                    }
                    // Only a newly chosen class is asked about, not a change of its lesson's name
                    val clashes = if (new.first.isEmpty() || new.first == old.first) emptyList()
                        else all.clashes(school, day, i)
                    if (clashes.isEmpty()) save() else {
                        val others = clashes.joinToString(" و ") {
                            "${shortSchool(it.school)} (${it.className}، زنگ ${it.period + 1})"
                        }
                        warning = "${Days[day]}، زنگ ${i + 1} هم‌زمان در $others کلاس دارید. ثبت شود؟" to ::save
                    }
                }
            },
            dismissButton = { CancelButton { picking = null } }
        )
    }

    // Cancelling goes back to the class picker
    warning?.let { (text, save) -> ConfirmDialog(text, { warning = null }, save) }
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
