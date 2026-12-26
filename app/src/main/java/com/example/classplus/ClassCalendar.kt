package com.example.classplus

import android.icu.util.Calendar
import android.icu.util.ULocale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val PersianNames = listOf("فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
    "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند")
private val GregorianNames = listOf("ژانویه", "فوریه", "مارس", "آوریل", "مه", "ژوئن",
    "ژوئیه", "اوت", "سپتامبر", "اکتبر", "نوامبر", "دسامبر")
private val PlannedExam = Color(0xFFFFEB3B)
// Soft green for class days: see-through, so it suits both themes
private val ClassDay = Color(0x5966BB6A)

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp)) { drawCircle(color) }
        Spacer(Modifier.width(6.dp))
        T(label, size = 12)
    }
}

// How the class stands against the yearly plan, under the month: a red warning triangle when it
// is behind, a green dot when it is ahead or level
@Composable
private fun PlanPace(behind: Int) {
    val late = behind > 0
    // The green of the class days, solid so it can be read; darker on the light theme
    val color = if (late) Color(0xFFD13B3B) else if (Look.light) Color(0xFF2E7D32) else Color(0xFF66BB6A)
    Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (late) Canvas(Modifier.size(20.dp)) {
            // Drawn on a 20 x 20 grid; the wide outline rounds the corners
            val u = size.width / 20f
            val triangle = androidx.compose.ui.graphics.Path().apply {
                moveTo(10f * u, 2.2f * u)
                lineTo(18.6f * u, 17.4f * u)
                lineTo(1.4f * u, 17.4f * u)
                close()
            }
            drawPath(triangle, color)
            drawPath(triangle, color, style = Stroke(2f * u, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            drawLine(Color.White, Offset(10f * u, 7.2f * u), Offset(10f * u, 12f * u), 2.4f * u,
                androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(Color.White, 1.45f * u, Offset(10f * u, 15.2f * u))
        } else Box(Modifier.size(20.dp), Alignment.Center) {
            Canvas(Modifier.size(8.dp)) { drawCircle(color) }
        }
        Spacer(Modifier.width(6.dp))
        T(if (late) "${faNumber(behind)} جلسه عقب‌تر از طرح درس"
            else if (behind < 0) "${faNumber(-behind)} جلسه جلوتر از طرح درس"
            else "مطابق طرح درس", size = 13, color = color)
    }
}

@Composable
internal fun CalendarIcon(color: Color = Ink) = Canvas(Modifier.size(22.dp)) {
    val w = 1.6.dp.toPx()
    drawRect(color, Offset(size.width * 0.12f, size.height * 0.18f), Size(size.width * 0.76f, size.height * 0.68f), style = Stroke(w))
    drawLine(color, Offset(size.width * 0.12f, size.height * 0.4f), Offset(size.width * 0.88f, size.height * 0.4f), w)
    listOf(0.32f, 0.68f).forEach {
        drawLine(color, Offset(size.width * it, size.height * 0.08f), Offset(size.width * it, size.height * 0.28f), w)
    }
}

// The lesson the yearly plan puts on a date: month and week of the Persian date, and the
// session is the place of the day among the class's days of that week. A plan with one and two
// sessions in turn fills the month's rows in order instead, whichever week the turns fall in.
internal fun plannedSlot(date: String, days: ClassDays, plan: Plan?): Long? {
    earlySlot(date, days, plan)?.let { return it }
    val time = parseDate(date) ?: return null
    val c = Calendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { this.time = time }
    val month = (c.get(Calendar.MONTH) + 6) % 12 // Mehr is 0
    val day = c.get(Calendar.DAY_OF_MONTH)
    if (month >= MONTHS.size || !days.has(date)) return null
    val week = minOf((day - 1) / 7, 3)
    val inTurns = plan != null && plan.alt != 0
    var session = (if (inTurns) 1 until day else week * 7 + 1 until day).count {
        c.set(Calendar.DAY_OF_MONTH, it)
        days.has(storedDate(c.time))
    }
    if (plan == null || !inTurns) return slot(month, week, session)
    for (w in WEEKS.indices) {
        if (session < plan.sessions(w)) return slot(month, w, session)
        session -= plan.sessions(w)
    }
    // Beyond the form: a session with no row
    return slot(month, 3, 2)
}

private fun plannedItem(plan: Plan, date: String, days: ClassDays): PlanItem? {
    val id = plannedSlot(date, days, plan) ?: return null
    // Sessions beyond the plan's number per week have no row
    if (id > 0 && sessionOf(id) > plan.perWeek) return null
    return plan.items.find { it.id == id }
}

// Friday is the weekly holiday: a date falling on it moves back to the Thursday before
private fun skipFriday(date: String): String {
    val time = parseDate(date) ?: return date
    val day = java.util.Calendar.getInstance().apply { this.time = time }
    if (day.get(java.util.Calendar.DAY_OF_WEEK) != java.util.Calendar.FRIDAY) return date
    day.add(java.util.Calendar.DAY_OF_YEAR, -1)
    return storedDate(day.time)
}

// A draft made by the yellow button can be dropped again while nothing has been put in it
private fun untouched(context: android.content.Context, exam: Exam) =
    exam.scores.values.all { it.isBlank() } &&
        (examFiles(context) + photoFiles(context)).none { photoExam(it) == exam.id }

// The date to show again on coming back from the lesson plan
internal var calendarDate: String? = null

@Composable
fun ClassCalendar(drafts: MutableMap<String, ClassList>, history: History, openPlan: () -> Unit, openAttendance: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val selection = remember { Selection(context, drafts, history) }
    val school = selection.school
    val className = selection.className
    val ready = school.isNotEmpty() && className.isNotEmpty()
    var changes by remember { mutableStateOf(0) }
    var picked by remember { mutableStateOf(calendarDate.also { calendarDate = null } ?: skipFriday(todayDate())) }
    var moving by remember { mutableStateOf(false) }

    fun parts(date: String) = shownCalendar().apply { time = parseDate(date) ?: java.util.Date() }
        .let { it.get(Calendar.YEAR) * 12 + it.get(Calendar.MONTH) }
    // Months counted from year 0, so the arrows can step across years
    var shown by remember { mutableStateOf(parts(picked)) }
    val year = shown / 12
    val month = shown % 12
    fun dateOf(day: Int) = storedDate(shownCalendar().apply { clear(); set(year, month, day, 12, 0) }.time)
    val first = shownCalendar().apply { clear(); set(year, month, 1, 12, 0) }
    val blanks = first.get(Calendar.DAY_OF_WEEK) % 7 // Saturday = 0
    val length = first.getActualMaximum(Calendar.DAY_OF_MONTH)

    val marked = remember(school, className, changes, history.version) {
        if (ready) loadMarkedExamDays(context, school, className) else emptySet()
    }
    val graded = remember(school, className, changes, history.version) {
        if (ready) gradebookExamDays(context, school, className) else emptyMap()
    }
    // With the Shahrivar rows of the chosen day's school year
    val plan = remember(school, className, changes, history.version, yearOfDate(picked)) {
        if (ready) planOf(context, school, className)?.withEarly(context, yearOfDate(picked)) else null
    }
    val timetables = remember(school, className, changes, history.version) { mutableMapOf<Int, ClassDays>() }
    fun daysFor(date: String) = yearOfDate(date).let { y ->
        timetables.getOrPut(y) { classDays(context, y, school, className) }
    }
    fun lesson(date: String) = plan?.let { plannedItem(it, date, daysFor(date)) }

    // The date of a planned exam whose new-exam page is open
    var entering by remember(school, className) { mutableStateOf<String?>(null) }
    entering?.let { date ->
        val key = "exams:$school\u001F$className"
        val draft = loadExams(context, key).firstOrNull { it.date == date }
        NewExam(old = draft, start = date, name = examTitle(context, school, className, date), cancel = { entering = null }) { new ->
            val all = loadExams(context, key)
            saveExams(context, key, if (all.any { it.id == new.id }) all.map { if (it.id == new.id) new else it } else all + new)
            setExamDay(context, school, className, date, false)
            picked = new.date
            shown = parts(new.date)
            changes++
            entering = null
        }
        return
    }

    // Days that have at least one absent student get a dot
    val absentDays = remember(school, className, history.version) {
        if (!ready) emptySet<String>() else {
            val all = loadAttendance(context, "attendance:$school\u001F$className")
            all.keys().asSequence().filter { d ->
                val day = all.getJSONObject(d)
                day.keys().asSequence().any { day.optString(it) == "a" }
            }.toSet()
        }
    }
    // Lessons the yearly plan puts before today, against the ticked ones
    val behind = remember(school, className, changes, history.version) {
        val p = (if (ready) planOf(context, school, className) else null)
            ?.withEarly(context, yearOfDate(todayDate())) ?: return@remember null
        val day = java.util.Calendar.getInstance()
        var last: Long? = null
        // Looks back over holidays and the summer for the latest class day
        for (i in 1..120) {
            day.add(java.util.Calendar.DAY_OF_YEAR, -1)
            val date = storedDate(day.time)
            if (yearOfDate(date) != yearOfDate(todayDate())) break
            last = plannedSlot(date, daysFor(date), p)
            if (last != null) break
        }
        val until = last ?: return@remember null
        val lessons = p.items.filter { !it.exam && it.title.isNotBlank() }
        val done = planDone(context, school, className)
        lessons.count { it.id <= until } - lessons.count { it.id in done }
    }

    fun toggleExam() {
        val key = "exams:$school\u001F$className"
        val all = loadExams(context, key)
        val here = all.filter { it.date == picked }
        if (here.isEmpty() && picked !in marked) {
            val planned = lesson(picked)?.takeIf { it.exam }?.title.orEmpty()
            val title = examTitle(context, school, className, picked).ifEmpty { planned.ifBlank { "آزمون" } }
            saveExams(context, key, all + Exam(System.currentTimeMillis(), title, "", picked, 20.0))
        } else if (here.all { untouched(context, it) }) {
            saveExams(context, key, all - here.toSet())
        } else {
            android.widget.Toast.makeText(context, "این آزمون نمره یا فایل دارد؛ برای حذف به دفتر نمره بروید.",
                android.widget.Toast.LENGTH_LONG).show()
            return
        }
        setExamDay(context, school, className, picked, false)
        changes++
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(if (school.isEmpty()) "تقویم درسی" else "تقویم درسی/ " + shortSchool(school), selection, history)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            if (!ready) T("ابتدا مدرسه و کلاس را انتخاب کنید.", Modifier.padding(24.dp), color = Accent)
            else {
                // Above the frame at the left (the end in RTL), as on the other pages
                Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) {
                    ThemedShareButton { dark, svg ->
                        val names = if (CalendarChoice.gregorian) GregorianNames else PersianNames
                        val days = (1..length).map { day ->
                            val date = dateOf(day)
                            val exam = date in marked || date in graded
                            SharedDay(faNumber(day), daysFor(date).has(date), exam,
                                !exam && lesson(date)?.exam == true)
                        }
                        shareCalendar(context, listOf("تقویم درسی ${names[month]} ${faNumber(year)}",
                            "$school، $className"), blanks, days, dark, svg)
                    }
                }
                // The month is framed like the cards under it
                Column(Modifier.fillMaxWidth().border(1.dp, Line, RoundedCornerShape(12.dp)).padding(8.dp)) {
                    // In RTL the first button is on the right: previous month
                    // A header like the months of the lesson plan; tapping its title picks the calendar
                    Row(Modifier.fillMaxWidth().background(ButtonFill, RoundedCornerShape(8.dp)),
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ shown-- }) { T("▶", color = Accent) }
                        Box(Modifier.weight(1f), Alignment.Center) {
                            var menu by remember { mutableStateOf(false) }
                            val names = if (CalendarChoice.gregorian) GregorianNames else PersianNames
                            Row(Modifier.fillMaxWidth().height(48.dp).clickable { menu = true },
                                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                T("${names[month]} ${faNumber(year)}", size = 17)
                                Spacer(Modifier.width(8.dp))
                                T("▼", size = 12, color = Accent)
                            }
                            DropdownMenu(menu, { menu = false }) {
                                listOf(false to "شمسی", true to "میلادی").forEach { (value, label) ->
                                    MenuItem(selected = CalendarChoice.gregorian == value, text = { T(label) }, onClick = {
                                        menu = false
                                        CalendarChoice.choose(context, value)
                                        // The month that holds the chosen day, in the new calendar
                                        shown = parts(picked)
                                    })
                                }
                            }
                        }
                        TextButton({ shown++ }) { T("◀", color = Accent) }
                    }
                    Row {
                        listOf("ش", "ی", "د", "س", "چ", "پ", "ج").forEach {
                            Box(Modifier.weight(1f), Alignment.Center) { T(it, size = 12, color = Accent) }
                        }
                    }
                    // A dot: someone was absent. Filled: a class day. Yellow: an exam. Yellow frame: an exam of the yearly plan
                    for (week in 0 until 6) Row(Modifier.height(40.dp)) {
                        for (column in 0 until 7) {
                            val day = week * 7 + column - blanks + 1
                            Box(Modifier.weight(1f).fillMaxHeight().padding(2.dp), Alignment.Center) {
                                if (day in 1..length) {
                                    val date = dateOf(day)
                                    val exam = date in marked || date in graded
                                    val suggested = !exam && lesson(date)?.exam == true
                                    val isClass = daysFor(date).has(date)
                                    val shape = RoundedCornerShape(8.dp)
                                    // Fridays are faint and closed, unless an exam is already recorded there
                                    val holiday = column == 6 && !exam
                                    Box(Modifier.fillMaxSize()
                                        .background(if (exam) PlannedExam else if (isClass) ClassDay else Color.Transparent, shape)
                                        .border(2.dp, if (date == picked) Ink else if (suggested) PlannedExam else Color.Transparent, shape)
                                        .clickable(enabled = !holiday) { picked = date }, Alignment.Center) {
                                        // Today is underlined, so its color never clashes with the fill
                                        val ink = if (exam) Color.Black else if (holiday) Ink.copy(alpha = 0.35f) else Ink
                                        val today = date == todayDate()
                                        T(faNumber(day), if (!today) Modifier else Modifier.drawBehind {
                                            val y = size.height - 3.dp.toPx()
                                            val half = 7.dp.toPx()
                                            drawLine(ink, Offset(size.width / 2 - half, y),
                                                Offset(size.width / 2 + half, y), 2.dp.toPx())
                                        }, size = 13, color = ink)
                                        if (date in absentDays) Box(Modifier.align(Alignment.BottomCenter)
                                            .padding(bottom = 3.dp).size(5.dp)
                                            .background(Color(0xFFE53935), RoundedCornerShape(3.dp)))
                                    }
                                }
                            }
                        }
                    }
                    // What the two colors of the days mean, at the bottom right
                    Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        LegendDot(Color(0xFF66BB6A), "کلاس درس")
                        Spacer(Modifier.width(24.dp))
                        // Tapping it turns the chosen day yellow (an exam), or back
                        val on = picked in marked || picked in graded
                        val shape = RoundedCornerShape(18.dp)
                        Box(Modifier.height(36.dp)
                            .background(if (on) PlannedExam.copy(alpha = 0.3f) else Color.Transparent, shape)
                            .border(1.5.dp, PlannedExam, shape)
                            .clickable(enabled = parts(picked) == shown) { toggleExam() }
                            .padding(horizontal = 14.dp), Alignment.Center) {
                            LegendDot(PlannedExam, "آزمون")
                        }
                    }
                    // The pace against the plan has its own row at the foot of the frame
                    if (behind != null) {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), thickness = 1.dp, color = Line)
                        PlanPace(behind)
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = SoftLine)
                T(longDate(picked))
                // For a class with every-other-week periods: swaps the turns from this week on
                var shifting by remember(picked) { mutableStateOf(false) }
                turnShifted(context, yearOfDate(picked), school, className, picked)?.let { shifted ->
                    val label = if (shifted) "برداشتن جابه‌جایی نوبت این هفته"
                        else "جابه‌جایی نوبت یک‌درمیان از این هفته"
                    TextButton({ shifting = true }, Modifier.fillMaxWidth()) { T(label, size = 13, color = Accent) }
                    if (shifting) ConfirmDialog("$label؟ نوبت‌ها از این هفته به بعد تغییر می‌کنند.", { shifting = false }) {
                        shiftTurns(context, yearOfDate(picked), school, className, picked)
                        shifting = false
                        changes++
                    }
                }
                val item = lesson(picked)
                val session = plannedSlot(picked, daysFor(picked), plan)
                SessionCards(school, className, picked, plan, item, session != null, history.version to changes) {
                    // Only for days the class has in the weekly timetable
                    if (session != null && plan != null && session > 0 && sessionOf(session) > plan.perWeek)
                        T("این جلسه در طرح درس سالانه ردیفی ندارد.", size = 12, color = Accent)
                    else if (session != null) Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), Alignment.Center) {
                        var menu by remember(picked) { mutableStateOf(false) }
                        val back = if (Look.light) Color.White else Color.Black
                        fun go(daily: Boolean) {
                            menu = false
                            if (plan != null) {
                                // A daily plan belongs to a lesson already written in the yearly plan
                                val written = item != null && !item.exam && item.title.isNotBlank()
                                if (daily && !written) android.widget.Toast.makeText(context,
                                    "طرح روزانه برای درسی است که در طرح سالانه ثبت شده (غیر از آزمون).",
                                    android.widget.Toast.LENGTH_LONG).show()
                                planTarget = session to (daily && written)
                                calendarDate = picked
                            }
                            openPlan()
                        }
                        // White only while there is still something to add
                        val yearly = item != null && item.title.isNotBlank()
                        val daily = yearly && item?.daily?.isNotEmpty() == true
                        if (yearly) Pill("ویرایش طرح درس این جلسه") { menu = true }
                        else Button({ menu = true }, Modifier.height(48.dp),
                            colors = solidButtonColors()) {
                            T("＋  افزودن طرح درس برای این جلسه", color = back)
                        }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { T((if (yearly) "✓  " else "＋  ") + "طرح درس سالانه") }, onClick = { go(false) })
                            // An exam session has no daily plan
                            if (item?.exam != true) DropdownMenuItem(
                                text = { T((if (daily) "✓  " else "＋  ") + "طرح درس روزانه") }, onClick = { go(true) })
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                val titles = graded[picked]
                val yellow = titles != null || picked in marked
                if (titles != null)
                    T("آزمون ثبت‌شده در دفتر نمره: " + titles.joinToString("، "), size = 13)
                // Faint until the day is yellow
                val back = if (Look.light) Color.White else Color.Black
                Button({ entering = picked }, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).height(48.dp),
                    enabled = yellow, colors = solidButtonColors()) {
                    T("＋  افزودن آزمون به این روز", color = back)
                }
                if (yellow) Pill("تغییر تاریخ", Modifier.fillMaxWidth().padding(top = 8.dp)) { moving = true }

                AttendanceCard(school, className, picked, history.version to changes,
                    if (session == null) null else ({
                        attendanceDate = picked
                        openAttendance()
                    }))
                Spacer(Modifier.height(8.dp))
            }
        }
        Pill("بستن", Modifier.fillMaxWidth().padding(12.dp), onClick = close)
    }

    if (moving) ExamDatePicker(picked, { moving = false }, closedFriday = true) { to ->
        if (to != picked) {
            val key = "exams:$school\u001F$className"
            saveExams(context, key, loadExams(context, key).map { if (it.date == picked) it.copy(date = to) else it })
            if (picked in marked) {
                val title = examTitle(context, school, className, picked)
                setExamDay(context, school, className, picked, false)
                setExamDay(context, school, className, to, true)
                setExamTitle(context, school, className, to, title)
            }
            picked = to
            shown = parts(to)
            changes++
        }
        moving = false
    }
}
