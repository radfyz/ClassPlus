package com.example.classplus

import android.content.Context
import android.icu.util.ULocale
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
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

private val Days = listOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه")
private const val DEFAULT_PERIODS = 4
private const val MAX_PERIODS = 8
private const val EARLY_MINUTES = 15
private const val SEP = "\u001F"

// The school year is named by the Persian year it starts in; from Shahrivar on it is the new one
fun schoolYear(year: Int, month: Int) = if (month >= 6) year else year - 1

private fun currentSchoolYear(): Int {
    val c = android.icu.util.Calendar.getInstance(ULocale("fa_IR@calendar=persian"))
    return schoolYear(c.get(android.icu.util.Calendar.YEAR), c.get(android.icu.util.Calendar.MONTH) + 1)
}

private fun prefs(c: Context) = c.getSharedPreferences("class", 0)
private fun weekKey(year: Int, school: String) = "week:$year$SEP$school"
private fun bellKey(year: Int, school: String) = "bells:$year$SEP$school"
private fun loadWeek(c: Context, key: String) = JSONObject(prefs(c).getString(key, "{}") ?: "{}")
private fun saveWeek(c: Context, key: String, week: JSONObject) =
    prefs(c).edit().putString(key, week.toString()).apply()

private fun periodCount(week: JSONObject, day: Int) = week.optInt("n$day", DEFAULT_PERIODS)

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
        week.keys().asSequence().toList().filter { it.startsWith("c") && week.optString(it) == from }.forEach {
            if (to == null) week.remove(it) else week.put(it, to)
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
            val className = week.optString("c${day}_$i")
            if (className.isEmpty()) return@forEachIndexed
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
    var bellsOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        PageHeader("برنامه کلاسی", selection, history, editable = true)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ year-- }) { T("▶", color = Accent) }
            Box(Modifier.weight(1f), Alignment.Center) { T("سال تحصیلی $year تا ${year + 1}") }
            TextButton({ year++ }) { T("◀", color = Accent) }
        }
        val school = selection.school
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (school.isEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T("ابتدا دبیرستان را انتخاب کنید", color = Accent)
            } else key(year, school) { Timetable(year, school, selection.classes, history) }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("ساعت زنگ‌ها", Modifier.weight(1f), enabled = school.isNotEmpty()) { bellsOpen = true }
            Pill("بستن", Modifier.weight(1f), onClick = close)
        }
        if (bellsOpen && school.isNotEmpty()) Bells(year, school) { bellsOpen = false }
    }
}

// Days are rows; in RTL the day name is on the right and the + column on the left
@Composable
private fun Timetable(year: Int, school: String, classes: List<String>, history: History) {
    val context = LocalContext.current
    val key = weekKey(year, school)
    var changes by remember { mutableStateOf(0) }
    var picking by remember { mutableStateOf<Pair<Int, Int>?>(null) }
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

    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        Row(Modifier.height(40.dp)) {
            Cell(1.3f) { T("روز", size = 12, color = Accent) }
            for (i in 1..columns) Cell(1f) { T("زنگ $i", size = 11, color = Accent) }
            Cell(0.8f) {}
        }
        Days.forEachIndexed { day, name ->
            Row(Modifier.height(58.dp)) {
                Cell(1.3f) { T(name, size = 12) }
                for (i in 0 until columns) {
                    if (i < periodCount(week, day)) Cell(1f) {
                        Box(Modifier.fillMaxSize().clickable { picking = day to i }, Alignment.Center) {
                            T(week.optString("c${day}_$i"), size = 11)
                        }
                    } else Spacer(Modifier.weight(1f))
                }
                Cell(0.8f) {
                    if (periodCount(week, day) < MAX_PERIODS) AddButton("افزودن زنگ $name") { addPeriod(day) }
                }
            }
        }
        if (canCopy) Pill("کپی برنامه و ساعت‌های سال قبل", Modifier.fillMaxWidth().padding(top = 12.dp)) {
            saveWeek(context, key, loadWeek(context, previous))
            saveBells(context, bellKey(year, school), loadBells(context, bellKey(year - 1, school)))
            changes++
        }
    }

    picking?.let { (day, i) ->
        fun choose(className: String) {
            val w = loadWeek(context, key)
            if (className.isEmpty()) w.remove("c${day}_$i") else w.put("c${day}_$i", className)
            saveWeek(context, key, w)
            changes++
            picking = null
        }
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { T("${Days[day]}، زنگ ${i + 1}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (classes.isEmpty()) T("اول از بالای همین صفحه کلاس بسازید")
                    classes.forEach { TextButton({ choose(it) }, Modifier.fillMaxWidth()) { T(it) } }
                    TextButton({ choose("") }, Modifier.fillMaxWidth()) { T("بدون کلاس", color = Accent) }
                }
            },
            confirmButton = { TextButton({ picking = null }) { T("انصراف") } }
        )
    }
}

@Composable
private fun Field(label: String, value: String, change: (String) -> Unit) = OutlinedTextField(
    value, change, Modifier.fillMaxWidth(), label = { T(label, size = 12) }, singleLine = true,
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
                Pill("محاسبه همه زنگ‌ها", Modifier.fillMaxWidth().padding(vertical = 8.dp), enabled = valid) {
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
                        Checkbox(shift, { shift = it })
                        T("زنگ‌های بعدی هم جابه‌جا شوند", size = 13)
                    }
                }
            },
            confirmButton = {
                TextButton({
                    val delta = e!! - bells[i].second
                    store(bells.mapIndexed { j, b ->
                        when {
                            j == i -> s!! to e
                            j > i && shift -> b.first + delta to b.second + delta
                            else -> b
                        }
                    })
                    editing = null
                }, enabled = s != null && e != null && e > s) { T("ثبت") }
            },
            dismissButton = { TextButton({ editing = null }) { T("انصراف") } }
        )
    }
}
