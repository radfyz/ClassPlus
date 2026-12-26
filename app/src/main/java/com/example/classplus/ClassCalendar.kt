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
    val mark = if (Look.light) Color.White else Color.Black
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(14.dp)) {
            val u = size.width / 14f
            if (late) {
                val triangle = androidx.compose.ui.graphics.Path().apply {
                    moveTo(7f * u, 1f * u)
                    lineTo(13.5f * u, 12.5f * u)
                    lineTo(0.5f * u, 12.5f * u)
                    close()
                }
                drawPath(triangle, color)
                drawRect(mark, Offset(6.3f * u, 4.8f * u), Size(1.4f * u, 4.2f * u))
                drawRect(mark, Offset(6.3f * u, 10f * u), Size(1.4f * u, 1.4f * u))
            } else drawCircle(color, 4f * u)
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
// session is the place of the day among the class's timetable days of that week
internal fun plannedSlot(date: String, weekdays: Set<Int>): Long? {
    val time = parseDate(date) ?: return null
    val c = Calendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { this.time = time }
    val month = (c.get(Calendar.MONTH) + 6) % 12 // Mehr is 0
    val day = c.get(Calendar.DAY_OF_MONTH)
    if (month >= MONTHS.size || c.get(Calendar.DAY_OF_WEEK) % 7 !in weekdays) return null
    val week = minOf((day - 1) / 7, 3)
    var session = 0
    for (earlier in week * 7 + 1 until day) {
        c.set(Calendar.DAY_OF_MONTH, earlier)
        if (c.get(Calendar.DAY_OF_WEEK) % 7 in weekdays) session++
    }
    return slot(month, week, session)
}

private fun plannedItem(plan: Plan, date: String, weekdays: Set<Int>): PlanItem? {
    val id = plannedSlot(date, weekdays) ?: return null
    // Sessions beyond the plan's number per week have no row
    if ((id % 10).toInt() > plan.perWeek) return null
    return plan.items.find { it.id == id }
}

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
    var picked by remember { mutableStateOf(calendarDate.also { calendarDate = null } ?: todayDate()) }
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
    val plan = remember(school, className, changes, history.version) {
        if (ready) planOf(context, school, className) else null
    }
    val weekdays = remember(school, className, history.version) { mutableMapOf<Int, Set<Int>>() }
    fun classDays(date: String) = yearOfDate(date).let { y ->
        weekdays.getOrPut(y) { classWeekdays(context, y, school, className) }
    }
    fun lesson(date: String) = plan?.let { plannedItem(it, date, classDays(date)) }

    // The date of a planned exam whose new-exam page is open
    var entering by remember(school, className) { mutableStateOf<String?>(null) }
    entering?.let { date ->
        NewExam(start = date, name = examTitle(context, school, className, date), cancel = { entering = null }) { new ->
            val key = "exams:$school\u001F$className"
            saveExams(context, key, loadExams(context, key) + new)
            setExamDay(context, school, className, date, false)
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
        val p = plan ?: return@remember null
        val day = java.util.Calendar.getInstance()
        var last: Long? = null
        // Looks back over holidays and the summer for the latest class day
        for (i in 1..120) {
            day.add(java.util.Calendar.DAY_OF_YEAR, -1)
            val date = storedDate(day.time)
            if (yearOfDate(date) != yearOfDate(todayDate())) break
            last = plannedSlot(date, classDays(date))
            if (last != null) break
        }
        val until = last ?: return@remember null
        val lessons = p.items.filter { !it.exam && it.title.isNotBlank() }
        val done = planDone(context, school, className)
        lessons.count { it.id <= until } - lessons.count { it.id in done }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader("تقویم درسی", selection, history)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            if (!ready) T("ابتدا مدرسه و کلاس را انتخاب کنید.", Modifier.padding(24.dp), color = Accent)
            else {
                // The month is framed like the cards under it
                Column(Modifier.fillMaxWidth().border(1.dp, Line, RoundedCornerShape(12.dp)).padding(8.dp)) {
                    // At the top left corner (the end in RTL)
                    Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) {
                        ShareButton {
                            val names = if (CalendarChoice.gregorian) GregorianNames else PersianNames
                            val days = (1..length).map { day ->
                                val date = dateOf(day)
                                val exam = date in marked || date in graded
                                SharedDay(faNumber(day), (blanks + day - 1) % 7 in classDays(date), exam,
                                    !exam && lesson(date)?.exam == true)
                            }
                            shareCalendar(context, listOf("تقویم درسی ${names[month]} ${faNumber(year)}",
                                "$school، $className"), blanks, days, !Look.light)
                        }
                    }
                    // In RTL the first button is on the right: previous month
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ shown-- }) { T("▶", color = Accent) }
                        Box(Modifier.weight(1f), Alignment.Center) {
                            val names = if (CalendarChoice.gregorian) GregorianNames else PersianNames
                            T("${names[month]} ${faNumber(year)}")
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
                                    val isClass = column in classDays(date)
                                    val shape = RoundedCornerShape(8.dp)
                                    Box(Modifier.fillMaxSize()
                                        .background(if (exam) PlannedExam else if (isClass) ClassDay else Color.Transparent, shape)
                                        .border(2.dp, if (date == picked) Ink else if (suggested) PlannedExam else Color.Transparent, shape)
                                        .clickable { picked = date }, Alignment.Center) {
                                        T(faNumber(day), size = 13,
                                            color = if (exam) Color.Black else if (date == todayDate()) Accent else Ink)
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
                        LegendDot(PlannedExam, "آزمون")
                    }
                }
                if (behind != null) PlanPace(behind)

                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = SoftLine)
                T(longDate(picked))
                val item = lesson(picked)
                if (plan == null) T("برای این کلاس طرح درسی انتخاب نشده است.", size = 12, color = Accent)
                else if (item != null && item.title.isNotBlank()) {
                    T((if (item.exam) "آزمون طبق طرح درس: " else "درس طبق طرح درس: ") + item.title, size = 13)
                    if (item.pages.isNotBlank()) T(item.pages, size = 12, color = Accent)
                } else T("طرح درس برای این روز موردی ندارد.", size = 12, color = Accent)

                DaySummary(school, className, picked, plan, history.version to changes)

                val session = plannedSlot(picked, classDays(picked))
                if (picked <= todayDate() && session != null)
                    Pill("ثبت حضور و غیاب و درس این جلسه", Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        attendanceDate = picked
                        openAttendance()
                    }

                // Only for days the class has in the weekly timetable
                if (session != null && plan != null && (session % 10).toInt() > plan.perWeek)
                    T("این جلسه در طرح درس سالانه ردیفی ندارد.", size = 12, color = Accent)
                else if (session != null) Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.Center) {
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

                Spacer(Modifier.height(8.dp))
                val titles = graded[picked]
                if (titles != null)
                    T("آزمون ثبت‌شده در دفتر نمره: " + titles.joinToString("، "), size = 13)
                else {
                    var title by remember(school, className, picked, changes) {
                        mutableStateOf(examTitle(context, school, className, picked).ifEmpty {
                            if (item?.exam == true) item.title else ""
                        })
                    }
                    if (picked in marked) {
                        // Solid, like the button that adds a lesson plan
                        val back = if (Look.light) Color.White else Color.Black
                        Button({
                            setExamTitle(context, school, className, picked, title)
                            entering = picked
                        }, Modifier.align(Alignment.CenterHorizontally).height(48.dp),
                            colors = solidButtonColors()) {
                            T("＋  ورود به آزمون جدید", color = back)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { T("عنوان آزمون") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    fun register() {
                        setExamDay(context, school, className, picked, true)
                        setExamTitle(context, school, className, picked, title)
                        changes++
                    }
                    if (picked in marked) Pill("ثبت تغییر عنوان", Modifier.fillMaxWidth()) { register() }
                    else {
                        val back = if (Look.light) Color.White else Color.Black
                        Button({ register() }, Modifier.align(Alignment.CenterHorizontally).height(48.dp),
                            colors = solidButtonColors()) {
                            T("＋  ثبت آزمون در این روز", color = back)
                        }
                    }
                    if (picked in marked) Row(Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("تغییر تاریخ", Modifier.weight(1f)) { moving = true }
                        Pill("حذف آزمون", Modifier.weight(1f)) {
                            setExamDay(context, school, className, picked, false)
                            changes++
                        }
                    }
                }
            }
        }
        Pill("بستن", Modifier.fillMaxWidth().padding(12.dp), onClick = close)
    }

    if (moving) ExamDatePicker(picked, { moving = false }) { to ->
        if (to != picked) {
            val title = examTitle(context, school, className, picked)
            setExamDay(context, school, className, picked, false)
            setExamDay(context, school, className, to, true)
            setExamTitle(context, school, className, to, title)
            picked = to
            shown = parts(to)
            changes++
        }
        moving = false
    }
}
