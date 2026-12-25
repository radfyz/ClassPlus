package com.example.classplus

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

// Title, undo/redo, then the school and class boxes
@Composable
internal fun PageHeader(title: String, selection: Selection, history: History, editable: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(title, Modifier.weight(1f).padding(16.dp), 19)
        if (editable) UndoRedo(history, selection)
    }
    PickerBox(selection.schools, selection.school, "نام مدرسه", "افزودن مدرسه",
        selection::renameSchool, selection::deleteSchool, editable,
        listOf("دبیرستان", "هنرستان")) { selection.chooseSchool(it) }
    if (selection.school.isNotEmpty()) key(selection.school) {
        PickerBox(selection.classes, selection.className, "نام کلاس", "افزودن کلاس",
            selection::renameClass, selection::deleteClass, editable) { selection.chooseClass(it) }
    }
}

private const val MAX_DAYS_BACK = 5 * 366

// A student with this many absences in the school year counts as often absent
private const val OFTEN_ABSENT = 3

private enum class RowFilter { ALL, ABSENT, LATE, OFTEN, LAST_ABSENT }

private enum class RowSort(val label: String, val first: String?) {
    ROSTER("ترتیب دفتر کلاس", null), ABSENT("غایبین اول", "a"), LATE("تأخیرها اول", "l"), PRESENT("حاضرین اول", "")
}

@Composable
private fun FilterChip(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.clip(shape).background(if (selected) ButtonFill else Color.Transparent)
            .border(0.5.dp, if (selected) Ink else SoftLine, shape)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp)) {
        T("$label: ${faNumber(count)}", size = 12, color = if (selected) Ink else Accent)
    }
}

// Three lines, each shorter than the one above; starts from the right in RTL
@Composable
private fun SortButton(current: RowSort, onPick: (RowSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val color = Accent
    Box {
        IconButton({ open = true }) {
            Canvas(Modifier.size(20.dp)) {
                listOf(1f, 0.66f, 0.33f).forEachIndexed { i, part ->
                    val y = size.height * (0.2f + 0.3f * i)
                    drawLine(color, androidx.compose.ui.geometry.Offset(size.width, y),
                        androidx.compose.ui.geometry.Offset(size.width * (1 - part), y), 2.dp.toPx())
                }
            }
        }
        DropdownMenu(open, { open = false }) {
            RowSort.values().forEach { sort ->
                DropdownMenuItem({ T(if (sort == current) "✓ ${sort.label}" else sort.label, size = 13) },
                    { open = false; onPick(sort) })
            }
        }
    }
}

// The days the arrows stop at, as days before today (newest first): the class's timetable days,
// plus any day that already has a record. Empty if the timetable never has this class.
private fun sessionDays(c: Context, school: String, className: String, storeKey: String): List<Int> {
    val records = loadAttendance(c, storeKey)
    val weekdays = mutableMapOf<Int, Set<Int>>()
    val taught = loadLogs(c).filter { it.school == school && it.className == className }.map { it.date }.toSet()
    val exams = loadMarkedExamDays(c, school, className) + gradebookExamDays(c, school, className).keys
    val day = Calendar.getInstance()
    val days = mutableListOf<Int>()
    var scheduled = false
    for (back in 0..MAX_DAYS_BACK) {
        val date = storedDate(day.time)
        val year = yearOfDate(date)
        val inTimetable = day.get(Calendar.DAY_OF_WEEK) % 7 in
            weekdays.getOrPut(year) { classWeekdays(c, year, school, className) }
        if (inTimetable) scheduled = true
        if (inTimetable || date in taught || date in exams || (records.optJSONObject(date)?.length() ?: 0) > 0) days.add(back)
        day.add(Calendar.DAY_OF_YEAR, -1)
    }
    return if (scheduled) days else emptyList()
}

// How many days before today a stored date is; null for a future date
private fun daysBackOf(date: String): Int? {
    val day = Calendar.getInstance()
    for (back in 0..MAX_DAYS_BACK) {
        if (storedDate(day.time) == date) return back
        day.add(Calendar.DAY_OF_YEAR, -1)
    }
    return null
}

@Composable
private fun ExamTick(label: String, checked: Boolean, enabled: Boolean = true, onClick: () -> Unit) =
    Row(Modifier.clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        TickBox(checked)
        Spacer(Modifier.width(6.dp))
        T(label, size = 13)
    }

// The date the class calendar asks the attendance page to open
internal var attendanceDate: String? = null

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Attendance(drafts: MutableMap<String, ClassList>, history: History, openRoster: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val selection = remember { Selection(context, drafts, history) }
    val school = selection.school
    val className = selection.className
    val ready = school.isNotEmpty() && className.isNotEmpty()
    val students = remember(school, className, history.version) {
        if (ready) openClass(context, studentsKey(school, className)) else emptyList()
    }
    LaunchedEffect(school, className) { addRecent(context, Recent("attendance", school, className)) }
    val storeKey = "attendance:$school\u001F$className"
    // A session of another class that was tapped in the list: its class key and day
    var jump by remember {
        val back = attendanceDate?.let { daysBackOf(it) }
        attendanceDate = null
        mutableStateOf(back?.let { "attendance:${selection.school}\u001F${selection.className}" to it })
    }
    // Each class starts from its latest session, unless a session was tapped
    var picked by remember(storeKey) { mutableStateOf(jump?.takeIf { it.first == storeKey }?.second ?: 0) }
    LaunchedEffect(storeKey) { jump = null }
    var changes by remember { mutableStateOf(0) }
    val today = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
    val sessions = remember(storeKey, history.version, today) {
        if (ready) sessionDays(context, school, className, storeKey) else emptyList()
    }
    // With no timetable for this class, every day is shown
    val days = sessions.ifEmpty { (0..MAX_DAYS_BACK).toList() }
    val daysBack = days.firstOrNull { it >= picked } ?: days.last()
    val older = days.firstOrNull { it > daysBack }
    val newer = days.lastOrNull { it < daysBack }
    val time = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysBack) }.time
    val date = storedDate(time)
    val shownDate = longDate(date)
    val all = remember(storeKey, changes, history.version) { loadAttendance(context, storeKey) }
    val day = all.optJSONObject(date) ?: JSONObject()

    var query by remember(storeKey) { mutableStateOf("") }
    // Each student keeps the row number of the full list
    val q = normalizeName(query)
    var filter by remember(storeKey) { mutableStateOf(RowFilter.ALL) }
    var sort by remember(storeKey) { mutableStateOf(RowSort.ROSTER) }
    // Goes up on every choice, so tapping the same filter or sort again refreshes the list
    var picks by remember { mutableStateOf(0) }
    val listState = rememberLazyListState()
    LaunchedEffect(q, picks) { listState.scrollToItem(0) }

    var examsOnly by remember(storeKey) { mutableStateOf(false) }
    val marked = remember(storeKey, changes, history.version) {
        if (ready) loadMarkedExamDays(context, school, className) else emptySet()
    }
    val graded = remember(storeKey, changes, history.version) {
        if (ready) gradebookExamDays(context, school, className) else emptyMap()
    }

    var topicsOpen by remember { mutableStateOf(false) }
    // The session date a gradebook exam is being added for
    var newExamDate by remember(storeKey) { mutableStateOf<String?>(null) }
    var absent by remember { mutableStateOf<Student?>(null) }
    var saves by remember { mutableStateOf(0) }
    val taught = remember(storeKey, date, saves, history.version) {
        loadLogs(context).any { it.school == school && it.className == className && it.date == date }
    }

    fun mark(code: String, status: String) {
        if (status.isEmpty()) day.remove(code) else day.put(code, status)
        all.put(date, day)
        setAttendance(context, storeKey, date, code, status)
        changes++
    }
    fun yearOf(d: String) = yearOfDate(d)
    fun total(code: String, status: String) =
        all.keys().asSequence().count { yearOf(it) == yearOf(date) && all.getJSONObject(it).optString(code) == status }

    // The session before the shown one. Without a timetable, it is the latest earlier day with a record
    val previousDate = if (sessions.isNotEmpty()) older?.let {
        storedDate(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -it) }.time)
    } else all.keys().asSequence().filter { it < date && all.getJSONObject(it).length() > 0 }.maxOrNull()
    val previous = previousDate?.let { all.optJSONObject(it) }
    fun passes(f: RowFilter, code: String) = when (f) {
        RowFilter.ALL -> true
        RowFilter.ABSENT -> day.optString(code) == "a"
        RowFilter.LATE -> day.optString(code) == "l"
        RowFilter.OFTEN -> total(code, "a") >= OFTEN_ABSENT
        RowFilter.LAST_ABSENT -> previous?.optString(code) == "a"
    }
    // Rows are chosen and ordered only when the filter, sort, day or class changes, not on each mark,
    // so a row never moves or disappears under the finger
    val arranged = remember(students, storeKey, date, filter, sort, picks, history.version) {
        val rows = students.withIndex().filter { passes(filter, it.value.code) }
        sort.first?.let { first -> rows.sortedBy { if (day.optString(it.value.code) == first) 0 else 1 } } ?: rows
    }
    val found = arranged.filter { nameMatches(it.value, q) }

    newExamDate?.let { examDate ->
        NewExam(start = examDate, name = examTitle(context, school, className, examDate), cancel = { newExamDate = null }) { exam ->
            val key = "exams:$school\u001F$className"
            saveExams(context, key, loadExams(context, key) + exam)
            // From now on the tick follows the gradebook exam, also if it is moved or deleted
            setExamDay(context, school, className, examDate, false)
            changes++
            newExamDate = null
        }
        return
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        PageHeader("حضور و غیاب", selection, history)
        if (ready) {
            Spacer(Modifier.height(8.dp))
            SearchBox(query, "جستجوی نام یا نام خانوادگی") { query = it }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Alignment.Center) {
            // In RTL the first button is on the right: previous day
            val arrow = Modifier.width(40.dp)
            val tight = PaddingValues(0.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ older?.let { picked = it } }, arrow, older != null, contentPadding = tight) {
                    T("▶", color = if (older != null) Accent else Color.DarkGray)
                }
                T(shownDate, Modifier.padding(horizontal = 4.dp))
                TextButton({ newer?.let { picked = it } }, arrow, newer != null, contentPadding = tight) {
                    T("◀", color = if (newer != null) Accent else Color.DarkGray)
                }
            }
        }
        if (ready && sessions.isEmpty()) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Alignment.CenterStart) {
            T("این کلاس در برنامهٔ هفتگی نیست؛ همهٔ روزها نمایش داده می‌شوند.", size = 11, color = Accent)
        }
        // A marked session with no exam in the gradebook yet
        val canRecord = ready && !examsOnly && students.isNotEmpty() && date in marked && date !in graded
        val share: @Composable () -> Unit = {
            if (students.isNotEmpty()) Box {
                ShareButton {
                    shareScores(context, listOf("حضور و غیاب", "${shortSchool(school)}/ $className", shownDate),
                        "نام و نام خانوادگی",
                        students.map { s ->
                            "${s.first} ${s.last}" to when (day.optString(s.code)) {
                                "a" -> "غایب"
                                "l" -> "تأخیر"
                                else -> "حاضر"
                            }
                        },
                        dark = false, valueHeader = "وضعیت", chooser = "اشتراک‌گذاری حضور و غیاب")
                }
            }
        }
        // The share button faces the ticks, at the left edge (the end in RTL)
        if (ready) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            // With large text the second tick moves to the next line instead of being cut
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val fromGradebook = date in graded
                ExamTick(if (fromGradebook) "جلسهٔ آزمون (دفتر نمره)" else "جلسهٔ آزمون",
                    fromGradebook || date in marked, enabled = !fromGradebook) {
                    setExamDay(context, school, className, date, date !in marked)
                    changes++
                }
                ExamTick("همهٔ آزمون‌ها", examsOnly) { examsOnly = !examsOnly }
            }
            if (!canRecord) share()
        }
        val plannedTitle = remember(storeKey, date, changes, history.version) {
            if (ready) examTitle(context, school, className, date) else ""
        }
        if (ready && date in marked && date !in graded && plannedTitle.isNotEmpty())
            T("آزمون: $plannedTitle", Modifier.padding(horizontal = 16.dp), 13, Accent)
        // The share button comes down to face this action; the low row keeps it close to the ticks
        if (canRecord) Row(Modifier.fillMaxWidth().height(32.dp).padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            T("ثبت در دفتر نمره", Modifier.clickable { newExamDate = date }.padding(vertical = 6.dp), 13, Accent)
            Spacer(Modifier.weight(1f))
            share()
        }
        if (ready && !examsOnly && students.isNotEmpty())
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(RowFilter.ALL to "همه", RowFilter.ABSENT to "غایب", RowFilter.LATE to "تأخیر",
                        RowFilter.OFTEN to "پرغیبت", RowFilter.LAST_ABSENT to "غایب جلسهٔ قبل").forEach { (f, label) ->
                        FilterChip(label, students.count { passes(f, it.code) }, filter == f) { filter = f; picks++ }
                    }
                }
                SortButton(sort) { sort = it; picks++ }
            }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (ready && examsOnly) {
                // Newest first, within the school year of the shown day
                val examDates = (marked + graded.keys).filter { yearOf(it) == yearOf(date) }.sortedDescending()
                if (examDates.isEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                    T("در این سال تحصیلی جلسهٔ آزمونی ثبت نشده است.", color = Accent)
                } else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    items(examDates, key = { it }) { d ->
                        val back = daysBackOf(d)
                        val absentCount = all.optJSONObject(d)?.let { o ->
                            o.keys().asSequence().count { o.optString(it) == "a" }
                        } ?: 0
                        Column(Modifier.fillMaxWidth()
                                .clickable(enabled = back != null) { back?.let { picked = it; examsOnly = false } }
                                .padding(vertical = 10.dp)) {
                            T(longDate(d))
                            val titles = graded[d]?.filter { it.isNotBlank() }?.joinToString("، ") ?: ""
                            if (titles.isNotEmpty()) T(titles, size = 12, color = Accent)
                            T("غایب: ${faNumber(absentCount)}", size = 11, color = Accent)
                        }
                        HorizontalDivider(color = SoftLine)
                    }
                }
            } else if (ready && students.isEmpty()) RosterHint(openRoster)
            else if (!ready) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T("ابتدا مدرسه و کلاس را انتخاب کنید.", color = Accent)
            } else if (arranged.isEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T("دانش‌آموزی در این فیلتر نیست.", color = Accent)
            } else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), state = listState) {
                items(found, key = { it.value.code }) { (i, s) ->
                    val status = day.optString(s.code)
                    Row(Modifier.height(58.dp).tableCorners(s.code == found.first().value.code, s.code == found.last().value.code)) {
                        Cell(0.5f) { T(faNumber(i + 1)) }
                        Cell(2f) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                T("${s.first} ${s.last}", size = 13)
                                val absences = total(s.code, "a")
                                if (absences > 0) T("غیبت: ${faNumber(absences)} ◂", Modifier.clickable { absent = s }, 11, Accent)
                            }
                        }
                        listOf("" to "حاضر", "a" to "غایب", "l" to "تأخیر").forEach { (value, label) ->
                            Cell(0.7f) {
                                Box(Modifier.fillMaxSize()
                                    .background(if (status == value) ButtonFill else Color.Transparent)
                                    .clickable { mark(s.code, value) }, Alignment.Center) {
                                    T(label, size = 11, color = if (status == value) Ink else Accent)
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (taught) "عناوین تدریس‌شده ✓" else "عناوین تدریس‌شده", Modifier.weight(1f), enabled = ready,
                padding = PaddingValues(horizontal = 6.dp)) { topicsOpen = true }
            Pill("بستن", Modifier.weight(1f), onClick = close)
        }
        if (topicsOpen && ready) TopicsDialog(school, className, date, selection.classes, { target, targetDate ->
            daysBackOf(targetDate)?.let { back ->
                if (target == className) picked = back
                else {
                    jump = "attendance:$school\u001F$target" to back
                    selection.chooseClass(target)
                }
                topicsOpen = false
                saves++
            }
        }) { topicsOpen = false; saves++ }
        absent?.let { s ->
            val dates = all.keys().asSequence()
                .filter { yearOf(it) == yearOf(date) && all.getJSONObject(it).optString(s.code) == "a" }.toList()
            AbsenceDialog("${s.first} ${s.last}", school, className, dates) { absent = null }
        }
    }
}
