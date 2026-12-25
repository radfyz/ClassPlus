package com.example.classplus

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.ClickableText
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.shape.CircleShape
import java.text.Collator
import java.util.Locale

internal const val ABSENT = "غ"

private enum class Sort(val title: String) {
    FAMILY("نام خانوادگی"), HIGH("نمره، زیاد به کم"), LOW("نمره، کم به زیاد"), LIST("ترتیب لیست کلاسی"), CODE("کد ملی")
}

data class Exam(val id: Long, val title: String, val subject: String, val date: String,
                val max: Double, val scores: Map<String, String> = emptyMap())

private fun cleanScore(s: String): String {
    val t = latinDigits(s).map { if (it in "٫/,،") '.' else it }.filter { it in '0'..'9' || it == '.' }.joinToString("")
    return if (t.count { it == '.' } > 1) t.dropLast(1) else t.take(5)
}

private fun show(value: String) =
    value.map { if (it in '0'..'9') '۰' + (it - '0') else if (it == '.') '٫' else it }.joinToString("")

private fun format(n: Double) = show(String.format(Locale.US, "%.2f", n).trimEnd('0').trimEnd('.'))

private fun plain(n: Double) = String.format(Locale.US, "%.2f", n).trimEnd('0').trimEnd('.')

@Composable
fun Gradebook(drafts: MutableMap<String, ClassList>, history: History, openRoster: () -> Unit,
              target: Recent?, targetShown: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val selection = remember { Selection(context, drafts, history) }
    var changing by remember { mutableStateOf<Exam?>(null) }
    var deleting by remember { mutableStateOf<Exam?>(null) }
    var stats by remember { mutableStateOf<Exam?>(null) }
    var sort by remember { mutableStateOf(Sort.FAMILY) }
    var showCode by remember { mutableStateOf(false) }
    val school = selection.school
    val className = selection.className
    val ready = school.isNotEmpty() && className.isNotEmpty()
    val examsKey = "exams:$school\u001F$className"
    val students = remember(school, className) {
        if (ready) openClass(context, studentsKey(school, className)) else emptyList()
    }
    var progress by remember(school, className) { mutableStateOf<String?>(null) }   // the subject shown
    var exams by remember(school, className, history.version) { mutableStateOf(if (ready) loadExams(context, examsKey) else emptyList()) }
    var tab by remember { mutableStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    // The date of a calendar exam whose scores are about to be entered, or which is to be removed
    var fromCalendar by remember(school, className) { mutableStateOf<String?>(null) }
    var dropping by remember(school, className) { mutableStateOf<String?>(null) }
    var planned by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf(exams.find { target?.page == "exam" && it.id == target.exam }) }
    var student by remember { mutableStateOf(students.find { target?.page == "student" && it.code == target.code }) }

    // The list counts as opened only when it is what the page shows first
    LaunchedEffect(school, className) {
        if (editing == null && student == null) addRecent(context, Recent("grades", school, className))
    }
    LaunchedEffect(editing?.id, student?.code) {
        // A new exam is listed once it is saved
        editing?.let { e ->
            if (exams.any { it.id == e.id }) addRecent(context, Recent("exam", school, className, exam = e.id))
        }
        student?.let { addRecent(context, Recent("student", school, className, code = it.code)) }
        targetShown()
    }

    fun store(list: List<Exam>) {
        exams = list
        saveExams(context, examsKey, list)
    }
    deleting?.let { e ->
        ConfirmDialog("این آزمون، نمره‌ها و فایل‌هایش حذف شود؟", { deleting = null }) {
            history.clear()
            dropExamPhotos(context, e.id)
            dropExamFiles(context, e.id)
            store(exams.filterNot { it.id == e.id })
        }
    }
    val heading = "${shortSchool(school)}/ $className"
    stats?.let { StatsDialog(it, students) { stats = null } }

    val exam = editing
    val shown = student
    if (exam != null) {
        // A fresh sheet for each exam, so nothing typed or searched carries over
        key(exam.id) { ScoreSheet(exams, { editing = it }, heading, sort, { sort = it }, showCode, { showCode = it }, exam, students, exams.any { it.id == exam.id },
            save = { saved ->
                exams = if (exams.any { it.id == saved.id }) exams.map { if (it.id == saved.id) saved else it }
                        else exams + saved
                saveExams(context, examsKey, exams)
                addRecent(context, Recent("exam", school, className, exam = saved.id))
                editing = null
            },
            close = {
                // A new exam that is left unsaved takes its files with it
                if (exams.none { it.id == exam.id }) dropExamFiles(context, exam.id)
                editing = null
            }) }
        return
    }
    changing?.let { old ->
        NewExam(old, cancel = { changing = null }) { new ->
            if (new != old && editExam(context, new)) {
                history.add { _, forward -> editExam(context, if (forward) new else old) }
                exams = loadExams(context, examsKey)
            }
            changing = null
        }
        return
    }
    fromCalendar?.let { date ->
        NewExam(start = date, name = examTitle(context, school, className, date), cancel = { fromCalendar = null }) {
            store(exams + it)
            setExamDay(context, school, className, date, false)
            fromCalendar = null
        }
        return
    }
    dropping?.let { date ->
        ConfirmDialog("آزمون ${showDate(date)} از تقویم حذف شود؟", { dropping = null }) {
            setExamDay(context, school, className, date, false)
            planned++
        }
    }
    if (creating) {
        NewExam(cancel = { creating = false }) { creating = false; editing = it }
        return
    }
    progress?.let { subject ->
        ProgressScreen(heading, subject, exams, students) { progress = null }
        return
    }
    if (shown != null) {
        StudentGrades(heading, shown, exams) { student = null }
        return
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("دفتر نمره", Modifier.weight(1f).padding(16.dp), 19)
        }
        PickerBox(selection.schools, school, "نام مدرسه", "افزودن مدرسه...",
            selection::renameSchool, selection::deleteSchool) { selection.chooseSchool(it) }
        if (school.isNotEmpty()) key(school) {
            PickerBox(selection.classes, className, "نام کلاس", "افزودن کلاس...",
                selection::renameClass, selection::deleteClass) { selection.chooseClass(it) }
        }
        TabRow(tab) {
            listOf("آزمون‌ها", "دانش‌آموزان").forEachIndexed { i, title ->
                Tab(tab == i, { tab = i }, text = { T(title) })
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (!ready) Message("ابتدا مدرسه و کلاس را انتخاب کنید.")
            else if (students.isEmpty()) RosterHint(openRoster)
            else if (tab == 0) {
                val pending = remember(school, className, exams, planned, history.version) {
                    val year = yearOfDate(todayDate())
                    val entered = exams.map { it.date }.toSet()
                    loadMarkedExamDays(context, school, className)
                        .filter { it !in entered && yearOfDate(it) == year }.sorted()
                }
                if (exams.isEmpty() && pending.isEmpty()) Message("هنوز آزمونی ثبت نشده.")
                else {
                  LazyColumn {
                    items(pending) { date ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable { fromCalendar = date }.padding(16.dp)) {
                                T(examTitle(context, school, className, date).ifEmpty { "آزمون" })
                                T("${showDate(date)}  |  " +
                                    if (date < todayDate()) "برگزار نشده؟" else "در انتظار نمره", size = 12, color = Accent)
                            }
                            TrashButton { dropping = date }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = SoftLine)
                    }
                    items(exams.reversed()) { e ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable { editing = e }.padding(16.dp)) {
                                T(listOf(e.title, e.subject).filter { it.isNotEmpty() }.joinToString("/ "))
                                T("${showDate(e.date)}  |  از ${format(e.max)}", size = 12, color = Accent)
                            }
                            IconButton({ progress = e.subject }) { ProgressIcon() }
                            IconButton({ stats = e }) { StatsIcon() }
                            ExamFilesButton(e.id, e.title)
                            EditButton { changing = e }
                            TrashButton { deleting = e }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = SoftLine)
                    }
                  }
                }
            } else LazyColumn {
                items(students) { s ->
                    T("${s.first} ${s.last}", Modifier.fillMaxWidth().clickable { student = s }.padding(16.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = SoftLine)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(10.dp)) {
            Pill("بستن", Modifier.weight(1f), onClick = close)
            Pill("آزمون جدید", Modifier.weight(1f), ready && students.isNotEmpty()) { creating = true }
        }
    }
}

@Composable
private fun Message(text: String) =
    Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) { T(text, color = Accent) }

// The empty-class message; only the words "class list" are a link to that page
@Composable
internal fun RosterHint(open: () -> Unit) {
    val link = "لیست کلاسی"
    val message = "ابتدا در «$link» دانش‌آموزان این کلاس را ثبت کنید."
    val start = message.indexOf(link)
    val text = buildAnnotatedString {
        append(message)
        addStyle(SpanStyle(color = Color(0xFF5B9BF0), textDecoration = TextDecoration.Underline), start, start + link.length)
    }
    Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
        ClickableText(text, style = TextStyle(color = Accent, fontSize = 15.sp, fontFamily = Vazir, textAlign = TextAlign.Center)) {
            if (it in start until start + link.length) open()
        }
    }
}

@Composable
internal fun NewExam(old: Exam? = null, start: String? = null, name: String = "", cancel: () -> Unit,
                     done: (Exam) -> Unit) {
    var title by remember { mutableStateOf(old?.title ?: name) }
    var subject by remember { mutableStateOf(old?.subject ?: "") }
    var date by remember { mutableStateOf(old?.date ?: start ?: todayDate()) }
    var max by remember { mutableStateOf(old?.let { plain(it.max) } ?: "20") }
    val top = max.toDoubleOrNull() ?: 0.0
    // The highest score already saved; the new maximum can't be below it
    val best = old?.scores?.values?.mapNotNull { it.toDoubleOrNull() }?.maxOrNull() ?: 0.0
    val context = LocalContext.current
    // Fixed for the life of the form, so the files are stored under the id the exam gets
    val id = remember { old?.id ?: System.currentTimeMillis() }
    val files = remember { ExamFileChanges() }
    BackHandler { cancel() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), Arrangement.spacedBy(10.dp)) {
      // The fields scroll, the buttons stay at the bottom
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
        T(if (old == null) "آزمون جدید" else "ویرایش آزمون", size = 19)
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { T("عنوان آزمون") }, singleLine = true)
        OutlinedTextField(subject, { subject = it }, Modifier.fillMaxWidth(), label = { T("نام درس (اختیاری)") }, singleLine = true)
        // The field only shows the date; a tap anywhere on it opens the calendar
        var picking by remember { mutableStateOf(false) }
        Box {
            OutlinedTextField(showDate(date), {}, Modifier.fillMaxWidth(), readOnly = true, label = { T("تاریخ") }, singleLine = true)
            Box(Modifier.matchParentSize().clickable { picking = true })
        }
        if (picking) ExamDatePicker(date, { picking = false }) { date = it; picking = false }
        ExamFileRows(id, title, files)
        OutlinedTextField(show(max), { max = cleanScore(it) }, Modifier.fillMaxWidth(), label = { T("سقف نمره") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        if (top > 0 && top < best) T("سقف نمره نمی‌تواند کمتر از بالاترین نمرهٔ ثبت‌شده (${format(best)}) باشد.", size = 12, color = Accent)
      }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconPill(false, Modifier.weight(1f), onClick = cancel)
            val valid = title.isNotBlank() && top > 0 && top >= best && !files.busy
            fun finish() {
                files.save(context, id)
                done(Exam(id, title.trim(), subject.trim(), date.trim(), top, old?.scores ?: emptyMap()))
            }
            if (old == null && start == null) Pill("ادامه", Modifier.weight(1f), valid) { finish() }
            else IconPill(true, Modifier.weight(1f), valid) { finish() }
        }
    }
}

// Hides the score column on screen only; shared pictures and pages always keep the scores.
// Stays as chosen while the app is running.
private var hideScores by mutableStateOf(false)

// A small box for the app's password, checked by its round tick or the keyboard's done key
@Composable
private fun PasswordBox(modifier: Modifier, right: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun check() {
        val problem = AppLock.check(context, text)
        if (problem == null) right() else {
            Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
            text = ""
        }
    }
    BasicTextField(
        text, { text = it },
        modifier.width(110.dp).height(38.dp).onFocusChanged { focused = it.isFocused }
            .focusRequester(focus),
        singleLine = true,
        textStyle = TextStyle(color = Ink, fontSize = 15.sp, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(Accent),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { check() }),
        decorationBox = { field ->
            // While in use the hint sits on the top right of the border, as in an outlined box.
            // The border is a layer of its own so that it does not cross the hint.
            val raised = focused || text.isNotEmpty()
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Box(Modifier.matchParentSize().border(1.dp, Line, shape))
                // Room is kept at the end (the left side in RTL) for the tick
                Box(Modifier.fillMaxWidth().padding(start = 8.dp, end = 38.dp), Alignment.Center) {
                    if (!raised) T("رمز رو بزن.", size = 13, color = Accent)
                    field()
                }
                Box(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).size(30.dp).clip(CircleShape)
                        .background(ButtonFill).clickable(enabled = text.isNotEmpty()) { check() }
                        .semantics { contentDescription = "تأیید رمز" }, Alignment.Center) {
                    val color = if (text.isEmpty()) Color.DarkGray else Accent
                    Canvas(Modifier.size(18.dp)) {
                        val w = 2.dp.toPx()
                        drawLine(color, Offset(size.width * 0.2f, size.height * 0.52f),
                            Offset(size.width * 0.4f, size.height * 0.72f), w, StrokeCap.Round)
                        drawLine(color, Offset(size.width * 0.4f, size.height * 0.72f),
                            Offset(size.width * 0.8f, size.height * 0.3f), w, StrokeCap.Round)
                    }
                }
                if (raised) T("رمز رو بزن.", Modifier.align(Alignment.TopStart).padding(start = 8.dp)
                    .layout { m, c ->
                        val label = m.measure(c.copy(minWidth = 0, minHeight = 0))
                        layout(label.width, label.height) { label.place(0, -label.height / 2) }
                    }.background(PageBg).padding(horizontal = 4.dp), 11, Accent)
            }
        }
    )
}

// Three centred lines, each shorter than the one above
@Composable
internal fun SortIcon(description: String = "مرتب‌سازی", color: Color = Accent) {
    Canvas(Modifier.size(22.dp).semantics { contentDescription = description }) {
        listOf(0.25f to 0.9f, 0.5f to 0.6f, 0.75f to 0.3f).forEach { (y, length) ->
            drawLine(color, Offset(size.width * (1 - length) / 2, size.height * y),
                Offset(size.width * (1 + length) / 2, size.height * y), 1.8.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun EyeIcon(closed: Boolean) =
    Canvas(Modifier.size(22.dp).semantics { contentDescription = if (closed) "نمایش نمره‌ها" else "پنهان کردن نمره‌ها" }) {
        val w = size.width
        val h = size.height
        val line = 1.8.dp.toPx()
        val shape = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, h / 2)
            quadraticBezierTo(w / 2, h * 0.05f, w, h / 2)
            quadraticBezierTo(w / 2, h * 0.95f, 0f, h / 2)
            close()
        }
        drawPath(shape, Accent, style = Stroke(line))
        drawCircle(Accent, w * 0.13f)
        if (closed) drawLine(Accent, Offset(w * 0.12f, h * 0.88f), Offset(w * 0.88f, h * 0.12f), line, StrokeCap.Round)
    }

@Composable
private fun ScoreSheet(exams: List<Exam>, open: (Exam) -> Unit, heading: String, chosenSort: Sort, setSort: (Sort) -> Unit,
                       codeChecked: Boolean, setShowCode: (Boolean) -> Unit, exam: Exam, students: List<Student>, exists: Boolean,
                       save: (Exam) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scores = remember(exam.id) { mutableStateMapOf<String, String>().apply { putAll(exam.scores) } }
    var ask by remember { mutableStateOf<String?>(null) }
    fun filled() = scores.filterValues { it.isNotEmpty() }
    fun wrong(v: String) = v.isNotEmpty() && v != ABSENT && (v.toDoubleOrNull()?.let { it > exam.max } ?: true)
    fun leave() { if (!exists || filled() != exam.scores) ask = "leave" else close() }
    BackHandler { leave() }
    // The page tabs ask this before leaving, so typed scores are not lost silently
    SideEffect { unsavedScores = { !exists || filled() != exam.scores } }
    DisposableEffect(Unit) { onDispose { unsavedScores = null } }
    var target by remember { mutableStateOf<Exam?>(null) }
    var paper by remember { mutableStateOf<Student?>(null) }
    paper?.let { s ->
        val v = scores[s.code] ?: ""
        PaperScreen(exam.id, s.code, "${s.first} ${s.last}", v, exam.max) { result ->
            if (result != null) scores[s.code] = result
            paper = null
        }
    }
    var examMenu by remember { mutableStateOf(false) }
    fun go(other: Exam) {
        if (other.id == exam.id) return
        if (!exists || filled() != exam.scores) { target = other; ask = "switch" } else open(other)
    }
    // Exams are kept oldest first; a new, unsaved one comes after all of them
    val index = exams.indexOfFirst { it.id == exam.id }.let { if (it < 0) exams.size else it }
    val previous = exams.getOrNull(index - 1)
    val next = exams.getOrNull(index + 1)
    // National codes are offered only for an exam that has been saved
    val showCode = exists && codeChecked
    val sort = if (chosenSort == Sort.CODE && !showCode) Sort.FAMILY else chosenSort

    // The order is worked out only when a sort is picked, so rows do not jump while typing
    var round by remember { mutableStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    val list = remember(sort, round, students) {
        val collator = Collator.getInstance(Locale("fa"))
        val byName = Comparator<Student> { a, b ->
            val family = collator.compare(a.last, b.last)
            if (family != 0) family else collator.compare(a.first, b.first)
        }
        fun score(s: Student) = scores[s.code]?.toDoubleOrNull()
        when (sort) {
            Sort.LIST -> students
            Sort.FAMILY -> students.sortedWith(byName)
            Sort.CODE -> students.sortedWith(compareBy<Student> { it.nationalCode.isBlank() }.thenBy { it.nationalCode })
            // Absent and empty scores always go last
            Sort.HIGH, Sort.LOW -> students.sortedWith(
                compareBy<Student> { score(it) == null }
                    .thenBy { s -> (score(s) ?: 0.0).let { if (sort == Sort.HIGH) -it else it } }
                    .then(byName)
            )
        }
    }
    // Matches are worked out when the search text changes, so a row stays while its score is edited
    var query by remember { mutableStateOf("") }
    val found = remember(query, list) {
        val q = normalizeName(query)
        val number = latinDigits(q).replace('٫', '.').replace('/', '.').toDoubleOrNull()
        // Each student keeps the row number of the full list
        list.withIndex().filter { (_, s) ->
            when {
                q.isEmpty() -> true
                number != null -> scores[s.code]?.toDoubleOrNull() == number
                else -> nameMatches(s, q)
            }
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(sort, round, query) { listState.scrollToItem(0) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        T(heading, Modifier.fillMaxWidth().padding(16.dp), 19)
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                T("${exam.title} (از ${format(exam.max)}) ▼",
                    Modifier.fillMaxWidth().clickable { examMenu = true }.padding(vertical = 16.dp), 17)
                DropdownMenu(examMenu, { examMenu = false }) {
                    exams.reversed().forEach { e ->
                        MenuItem(
                            selected = e.id == exam.id,
                            text = {
                                Column {
                                    T(listOf(e.title, e.subject).filter { it.isNotEmpty() }.joinToString("/ "),
                                        color = if (e.id == exam.id) Accent else Color.Unspecified)
                                    T(showDate(e.date), size = 11, color = Accent)
                                }
                            },
                            onClick = { examMenu = false; go(e) })
                    }
                }
            }
            ExamFilesButton(exam.id, exam.title)
            if (exists) ThemedShareButton(allowed = {
                val bad = scores.values.any { wrong(it) }
                if (bad) Toast.makeText(context, "نمره‌های قرمز بیشتر از سقف یا نادرست هستند.", Toast.LENGTH_LONG).show()
                !bad
            }, web = {
                shareGradePage(context,
                    listOf(heading, listOf(exam.title, exam.subject).filter { it.isNotEmpty() }.joinToString("/ "),
                        "${showDate(exam.date)}  |  نمره از ${format(exam.max)}"),
                    list.map { s ->
                        val v = scores[s.code] ?: ""
                        Triple(s.nationalCode, "${s.first} ${s.last}",
                            if (v == ABSENT) "غایب" else if (v.isEmpty()) "ثبت نشده" else show(v))
                    })
            }) { dark ->
                shareScores(context,
                    listOf(heading, listOf(exam.title, exam.subject).filter { it.isNotEmpty() }.joinToString("/ "),
                        "${showDate(exam.date)}  |  نمره از ${format(exam.max)}"),
                    if (showCode) "کد ملی" else "نام و نام خانوادگی",
                    // Every student, in the chosen order, whatever the search box shows
                    list.map { s ->
                        val v = scores[s.code] ?: ""
                        // Same as the screen: the national code takes the place of the name
                        (if (showCode && s.nationalCode.isNotBlank()) s.nationalCode else "${s.first} ${s.last}") to if (v == ABSENT) "غایب" else if (v.isEmpty()) "-" else show(v)
                    }, dark)
            }
        }
        SearchBox(query) { query = it }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(48.dp)) {
          // Middle of the score column, measured from the left edge: the same weights as the table below
          val scoreCentre = maxWidth * ((0.8f + 1f / 2) / (0.5f + 2f + 1f + 0.8f))
          // Start is the right side in RTL
          Box(Modifier.align(Alignment.CenterStart)) {
            IconButton({ menu = true }) { SortIcon() }
            DropdownMenu(menu, { menu = false }) {
                Sort.values().filter { it != Sort.CODE || showCode }.forEach { option ->
                    MenuItem(selected = option == sort, text = { T(option.title) },
                        onClick = { menu = false; setSort(option); round++ })
                }
            }
          }
          // The button is 48 dp wide, so its middle is 24 dp in from its edge
          val lockContext = LocalContext.current
          var asking by remember { mutableStateOf(false) }
          // Hiding is free; showing the scores again asks for the app's password, if one is set
          IconButton({
              focus.clearFocus()
              if (hideScores && AppLock.enabled(lockContext)) asking = !asking
              else { hideScores = !hideScores; asking = false }
          }, Modifier.align(Alignment.CenterEnd).padding(end = scoreCentre - 24.dp)) { EyeIcon(hideScores) }
          // Right of the eye (the start side of its place in RTL)
          if (asking) PasswordBox(Modifier.align(Alignment.CenterEnd).padding(end = scoreCentre + 24.dp)) {
              hideScores = false
              asking = false
          }
          if (exists) Row(Modifier.align(Alignment.CenterEnd).height(48.dp).toggleable(codeChecked, role = Role.Checkbox, onValueChange = setShowCode)
              .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              TickBox(codeChecked)
              Spacer(Modifier.width(8.dp))
              T("کد ملی", size = 13)
          }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp), state = listState) {
            items(found, key = { it.value.code }) { (i, s) ->
                val value = scores[s.code] ?: ""
                val absent = value == ABSENT
                Row(Modifier.height(52.dp).tableCorners(s.code == found.first().value.code, s.code == found.last().value.code)) {
                    Cell(0.5f) { T(faNumber(i + 1)) }
                    Cell(2f) {
                        // A tap on the name opens the score keys and the camera
                        Box(Modifier.fillMaxSize().clickable(enabled = !hideScores) { paper = s }, Alignment.Center) {
                        // The national code takes the place of the name; a student without one keeps the name
                        T(if (showCode && s.nationalCode.isNotBlank()) s.nationalCode else "${s.first} ${s.last}", size = 13)
                        }
                    }
                    Cell(1f) {
                        if (hideScores) {
                            // Blur needs Android 12; older phones get dots instead
                            if (android.os.Build.VERSION.SDK_INT >= 31)
                                T(if (absent) "غایب" else show(value),
                                    Modifier.blur(8.dp, BlurredEdgeTreatment.Unbounded))
                            else T("•••", color = Accent)
                        }
                        else if (absent) T("غایب", color = Accent)
                        else BasicTextField(
                            show(value), { scores[s.code] = cleanScore(it) },
                            Modifier.fillMaxWidth(), singleLine = true,
                            textStyle = TextStyle(color = if (wrong(value)) Color.Red else Ink,
                                fontFamily = Vazir, fontSize = 16.sp, textAlign = TextAlign.Center),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                            cursorBrush = SolidColor(Accent)
                        )
                    }
                    Cell(0.8f) {
                        Box(Modifier.fillMaxSize().background(if (absent) ButtonFill else Color.Transparent)
                            .clickable(enabled = !hideScores) { scores[s.code] = if (absent) "" else ABSENT }, Alignment.Center) {
                            T("غایب", size = 11, color = if (absent) Ink else Accent)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(10.dp)) {
            // In RTL the first button is on the right: previous exam
            RoundButton("▶", previous != null) { previous?.let { go(it) } }
            Pill("بستن", Modifier.weight(1f)) { leave() }
            IconPill(true, Modifier.weight(1f)) {
                if (scores.values.any { wrong(it) })
                    Toast.makeText(context, "نمره‌های قرمز بیشتر از سقف یا نادرست هستند.", Toast.LENGTH_LONG).show()
                else save(exam.copy(scores = filled()))
            }
            RoundButton("◀", next != null) { next?.let { go(it) } }
        }
    }
    ask?.let { what ->
        AlertDialog(
            onDismissRequest = { ask = null },
            text = { T(if (what == "switch") "نمره‌ها ثبت نشده‌اند. بدون ثبت به آزمون دیگر می‌روید؟"
                else "نمره‌ها ثبت نشده‌اند. خارج می‌شوید؟") },
            confirmButton = { SaveButton(label = "بله") { ask = null; when (what) {
                "switch" -> target?.let(open)
                else -> close()
            } } },
            dismissButton = { CancelButton { ask = null } }
        )
    }
}

@Composable
private fun RoundButton(arrow: String, enabled: Boolean, onClick: () -> Unit) =
    Button(onClick, Modifier.size(48.dp), enabled = enabled, shape = CircleShape, contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ButtonFill, contentColor = Ink)) { T(arrow) }

// Rounded, thin-bordered search field with a magnifier at its start
@Composable
internal fun SearchBox(query: String, hint: String = "جستجوی نمره، نام یا نام خانوادگی",
                       trailing: @Composable () -> Unit = {}, below: @Composable () -> Unit = {},
                       height: Int = 42, change: (String) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .background(HeaderFill, shape).border(1.dp, Line, shape)) {
    Row(Modifier.fillMaxWidth().height(height.dp).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(20.dp)) {
            val w = 2.dp.toPx()
            drawCircle(Accent, size.width * 0.36f, Offset(size.width * 0.42f, size.height * 0.42f), style = Stroke(w))
            drawLine(Accent, Offset(size.width * 0.68f, size.height * 0.68f),
                Offset(size.width * 0.94f, size.height * 0.94f), w, StrokeCap.Round)
        }
        BasicTextField(
            query, change, Modifier.weight(1f).padding(start = 14.dp), singleLine = true,
            textStyle = TextStyle(color = Ink, fontFamily = Vazir, fontSize = 14.sp),
            cursorBrush = SolidColor(Accent),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) T(hint, size = 14, color = Accent)
                    field()
                }
            }
        )
        if (query.isNotEmpty()) CancelButton { change("") }
        trailing()
    }
    below()
    }
}

@Composable
private fun StudentGrades(heading: String, s: Student, exams: List<Exam>, close: () -> Unit) {
    BackHandler { close() }
    // Averages are scaled to 20; absences and empty scores are left out
    fun average(list: List<Exam>): String {
        val values = list.mapNotNull { e -> e.scores[s.code]?.toDoubleOrNull()?.let { it / e.max * 20 } }
        return if (values.isEmpty()) "-" else format(values.average())
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        T(heading, Modifier.fillMaxWidth().padding(16.dp), 19)
        T("${s.first} ${s.last}", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), 17)
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            exams.groupBy { it.subject }.forEach { (subject, list) ->
                item {
                    T("${subject.ifEmpty { "بدون نام درس" }}/ میانگین از ۲۰: ${average(list)}",
                        Modifier.padding(top = 16.dp, bottom = 8.dp), color = Accent)
                    ProgressChart(s.code, list)
                }
                items(list) { e ->
                    val v = e.scores[s.code]
                    val text = if (v == null) "-" else if (v == ABSENT) "غایب" else "${show(v)} از ${format(e.max)}"
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        T("${e.title} (${showDate(e.date)})", Modifier.weight(1f), 13)
                        T(text)
                    }
                    val compare = compareToClass(e, s.code)
                    if (compare.isNotEmpty()) T(compare, size = 11, color = Accent)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp)) { Pill("بستن", Modifier.weight(1f), onClick = close) }
    }
}

// Three bars on a base line
@Composable
private fun StatsIcon() = Canvas(Modifier.size(22.dp).semantics { contentDescription = "آمار" }) {
    val u = size.width / 24f
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(Accent, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), 1.4f * u, StrokeCap.Round)
    line(3f, 21f, 21f, 21f)
    listOf(4f to 13f, 10.25f to 4f, 16.5f to 9f).forEach { (x, top) ->
        line(x, 21f, x, top); line(x, top, x + 3.5f, top); line(x + 3.5f, top, x + 3.5f, 21f)
    }
}
