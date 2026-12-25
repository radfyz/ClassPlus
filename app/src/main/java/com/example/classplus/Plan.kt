package com.example.classplus

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.rememberLazyListState
import java.util.Date
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

// A yearly lesson plan stands on its own; several classes, even of different schools, can use it
// The id of an item is its place in the yearly table: month, week, session
data class PlanItem(val id: Long, val title: String, val pages: String, val solved: String, val exam: Boolean = false)
data class Plan(val id: Long, val name: String, val items: List<PlanItem>, val perWeek: Int = 2,
                val khordad: Boolean = false)

internal val MONTHS = listOf("مهر", "آبان", "آذر", "دی", "بهمن", "اسفند", "فروردین", "اردیبهشت", "خرداد")
internal val WEEKS = listOf("اول", "دوم", "سوم", "چهارم")
private val ExamYellow = Color(0xFFFFEB3B)
internal fun slot(month: Int, week: Int, session: Int) = (month * 100 + week * 10 + session + 1).toLong()

fun planOfKey(school: String, className: String) = "planOf:$school\u001F$className"
fun planDoneKey(school: String, className: String) = "planDone:$school\u001F$className"

fun loadPlans(c: Context): List<Plan> {
    val a = JSONArray(store(c).getString("plans", "[]"))
    return List(a.length()) { i ->
        val p = a.getJSONObject(i)
        val items = p.getJSONArray("items")
        Plan(p.getLong("id"), p.getString("name"), List(items.length()) { j ->
            val o = items.getJSONObject(j)
            // Plans of version 1.36 were plain lists: they fill the table in order
            val id = o.getLong("id").let { if (it < 10000) it else slot(j / 8, j / 2 % 4, j % 2) }
            PlanItem(id, o.getString("t"), o.getString("p"), o.getString("s"), o.optBoolean("e"))
        }, p.optInt("w", 2), p.optBoolean("k"))
    }
}

private fun savePlans(c: Context, plans: List<Plan>) {
    val a = JSONArray()
    plans.forEach { p ->
        val items = JSONArray()
        p.items.forEach { items.put(JSONObject().put("id", it.id).put("t", it.title).put("p", it.pages).put("s", it.solved).put("e", it.exam)) }
        a.put(JSONObject().put("id", p.id).put("name", p.name).put("items", items).put("w", p.perWeek).put("k", p.khordad))
    }
    store(c).edit().putString("plans", a.toString()).apply()
}

fun planOf(c: Context, school: String, className: String): Plan? {
    val id = store(c).getString(planOfKey(school, className), null) ?: return null
    return loadPlans(c).find { it.id.toString() == id }
}

fun planDone(c: Context, school: String, className: String): Set<Long> {
    val a = JSONArray(store(c).getString(planDoneKey(school, className), "[]"))
    return List(a.length()) { a.getLong(it) }.toSet()
}

fun setPlanDone(c: Context, school: String, className: String, done: Set<Long>) =
    store(c).edit().putString(planDoneKey(school, className), JSONArray(done.toList()).toString()).apply()

// Keeps the plan's ticks in step with one saved session. `before` and `after` are its titles
// before and after saving; `recorded` has the titles of every session of this school year.
// A lesson repeated in several slots gets one tick per session. Ticks set by hand count too,
// so they are never doubled.
fun tickPlan(c: Context, school: String, className: String,
             before: List<String>, after: List<String>, recorded: List<List<String>>) {
    val plan = planOf(c, school, className) ?: return
    fun names(titles: List<String>) = titles.map { normalizeName(it) }.filter { it.isNotEmpty() }.toSet()
    val old = names(before)
    val new = names(after)
    val sessions = recorded.map { names(it) }
    var done = planDone(c, school, className)
    val items = plan.items.sortedBy { it.id }
    ((new - old) + (old - new)).forEach { name ->
        val same = items.filter { normalizeName(it.title) == name }
        val ticked = same.count { it.id in done }
        val count = sessions.count { name in it }
        if (name in new && ticked < count) same.firstOrNull { it.id !in done }?.let { done = done + it.id }
        if (name !in new && ticked > count) same.lastOrNull { it.id in done }?.let { done = done - it.id }
    }
    setPlanDone(c, school, className, done)
}

@Composable
internal fun PlanIcon(color: Color = Ink) = Canvas(Modifier.size(22.dp)) {
    val w = 1.6.dp.toPx()
    drawRect(color, Offset(size.width * 0.18f, size.height * 0.08f),
        androidx.compose.ui.geometry.Size(size.width * 0.64f, size.height * 0.84f), style = Stroke(w))
    listOf(0.32f, 0.5f, 0.68f).forEach {
        drawLine(color, Offset(size.width * 0.32f, size.height * it), Offset(size.width * 0.68f, size.height * it), w)
    }
}

@Composable
private fun TableCell(modifier: Modifier, content: @Composable () -> Unit) =
    Box(modifier.border(0.5.dp, SoftLine).heightIn(min = 40.dp).padding(3.dp), Alignment.Center) { ProvideTextStyle(TextStyle(textAlign = TextAlign.Center)) { content() } }

@Composable
fun LessonPlan(drafts: MutableMap<String, ClassList>, history: History, close: () -> Unit) {
    val context = LocalContext.current
    val selection = remember { Selection(context, drafts, history) }
    val school = selection.school
    val className = selection.className
    val ready = school.isNotEmpty() && className.isNotEmpty()
    var changes by remember { mutableStateOf(0) }
    val plans = remember(changes) { loadPlans(context) }
    val plan = remember(school, className, changes, history.version) {
        if (ready) planOf(context, school, className) else null
    }
    val done = remember(school, className, changes, history.version) {
        if (ready) planDone(context, school, className) else emptySet()
    }
    var choosing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PlanItem?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var helping by remember { mutableStateOf(false) }
    var clearingKhordad by remember { mutableStateOf(false) }

    fun use(id: Long) { store(context).edit().putString(planOfKey(school, className), id.toString()).apply() }
    fun update(p: Plan) { savePlans(context, loadPlans(context).map { if (it.id == p.id) p else it }); changes++ }
    // The name and sessions per week chosen in the dialog, kept while the file picker is open
    var importing by remember { mutableStateOf("" to 2) }
    val scope = rememberCoroutineScope()
    val pickExcel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val read = runCatching { withContext(Dispatchers.IO) { readExcelPlan(context, uri) } }.getOrNull()
            val message = if (read == null)
                "فایل خوانده نشد. فایل xlsx با ستون‌های «ماه»، «هفته» و «عناوین درس» انتخاب کنید."
            else if (read.items.isEmpty()) "هیچ جلسه‌ای در فایل پیدا نشد."
            else {
                val (name, chosen) = importing
                val sessions = maxOf(chosen, read.items.maxOf { (it.id % 10).toInt() })
                val p = Plan(System.currentTimeMillis(), name, read.items, sessions,
                    read.items.any { it.id / 100 == MONTHS.lastIndex.toLong() })
                savePlans(context, loadPlans(context) + p)
                use(p.id); changes++
                "${faNumber(read.items.size)} جلسه وارد شد." +
                    if (read.skipped > 0) " ${faNumber(read.skipped)} سطر جا نگرفت." else ""
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader("طرح درس سالانه", selection, history)
        if (ready) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (plan != null) Pill(plan.name, Modifier.fillMaxWidth()) { choosing = true }
            // Without a plan: a compact solid button with a plus, in the middle
            else {
                val back = if (Look.light) Color.White else Color.Black
                Button({ choosing = true }, Modifier.align(Alignment.Center).height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = back)) {
                    T("＋  انتخاب یا ساخت طرح درس", color = back)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (plan == null) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T(if (ready) "برای این کلاس هنوز طرح درسی انتخاب نشده است." else "ابتدا مدرسه و کلاس را انتخاب کنید.", color = Accent)
            } else {
                // Opens at the current month
                val month = remember {
                    val m = SimpleDateFormat("M", ULocale("en_US@calendar=persian")).format(Date()).toInt()
                    ((m + 5) % 12).let { if (it < MONTHS.size) it else 0 }
                }
                val bySlot = plan.items.associateBy { it.id }
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        state = rememberLazyListState(month)) {
                    items(MONTHS.size) { m ->
                        Column(Modifier.padding(bottom = 12.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Line, RoundedCornerShape(12.dp))) {
                            T(MONTHS[m], Modifier.fillMaxWidth().background(ButtonFill).padding(6.dp).wrapContentWidth(), 17)
                            // The last month is normally only exams; the table comes back if classes are held
                            val last = m == MONTHS.lastIndex
                            val unused = last && plan.items.none { it.id / 100 == m.toLong() }
                            if (unused && !plan.khordad) {
                                T("آزمون‌های پایان سال", Modifier.fillMaxWidth().background(ExamYellow).padding(12.dp)
                                    .wrapContentWidth(), 14, Color.Black)
                                TextButton({ update(plan.copy(khordad = true)) }, Modifier.fillMaxWidth()) {
                                    T("در خرداد کلاس تشکیل می‌شود.", size = 13)
                                }
                            } else {
                                Row {
                                    TableCell(Modifier.width(48.dp)) { T("هفته", size = 11) }
                                    TableCell(Modifier.weight(1f)) { T("صفحات/فصل‌ها", size = 11) }
                                    TableCell(Modifier.weight(1.2f)) { T("عناوین درس", size = 11) }
                                    Spacer(Modifier.width(36.dp))
                                }
                                WEEKS.forEachIndexed { w, week ->
                                    Row(Modifier.border(0.5.dp, Line).height(IntrinsicSize.Min)) {
                                        TableCell(Modifier.width(48.dp).fillMaxHeight()) { T(week, size = 12) }
                                        Column(Modifier.weight(1f)) {
                                            repeat(plan.perWeek) { n ->
                                                val id = slot(m, w, n)
                                                val item = bySlot[id]
                                                val yellow = item?.exam == true
                                                val ink = if (yellow) Color.Black else Ink
                                                Row(Modifier.height(IntrinsicSize.Min)) {
                                                    Row(Modifier.weight(1f).background(if (yellow) ExamYellow else Color.Transparent)
                                                            .clickable { editing = item ?: PlanItem(id, "", "", "") }) {
                                                        TableCell(Modifier.weight(1f)) { T(item?.pages?.ifBlank { null } ?: "…", size = 11, color = ink) }
                                                        TableCell(Modifier.weight(1.2f)) { T(item?.title ?: "…", size = 11, color = ink) }
                                                    }
                                                    Box(Modifier.width(36.dp).heightIn(min = 40.dp).clickable(enabled = item != null) {
                                                        setPlanDone(context, school, className, if (id in done) done - id else done + id)
                                                        changes++
                                                    }, Alignment.Center) { if (item != null) TickBox(id in done) }
                                                }
                                            }
                                        }
                                    }
                                }
                                // Back to exams only; written sessions are deleted after a question
                                if (last) Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) {
                                    TrashButton {
                                        if (unused) update(plan.copy(khordad = false)) else clearingKhordad = true
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("خروجی PDF", Modifier.weight(1f), enabled = plan != null) { plan?.let { sharePlanPdf(context, it) } }
            Pill("بستن", Modifier.weight(1f), onClick = close)
        }
    }

    if (choosing) {
        var subject by remember { mutableStateOf("") }
        var grade by remember { mutableStateOf("") }
        var field by remember { mutableStateOf("") }
        var perWeek by remember { mutableStateOf(2) }
        val name = listOf(subject, grade, field).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        fun create(items: List<PlanItem>, sessions: Int, khordad: Boolean = false) {
            val p = Plan(System.currentTimeMillis(), name, items, sessions, khordad)
            savePlans(context, loadPlans(context) + p)
            use(p.id); changes++; choosing = false
        }
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { T("طرح درس‌ها", size = 17) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    plans.forEach { p ->
                        TextButton({ use(p.id); changes++; choosing = false }) { T(if (p.id == plan?.id) "✓ ${p.name}" else p.name) }
                    }
                    OutlinedTextField(subject, { subject = it }, label = { T("درس") }, singleLine = true)
                    OutlinedTextField(grade, { grade = it }, label = { T("پایه") }, singleLine = true)
                    OutlinedTextField(field, { field = it }, label = { T("رشته") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T("جلسه در هفته:", size = 13)
                        (1..3).forEach { n ->
                            TextButton({ perWeek = n }) { T(faNumber(n), color = if (n == perWeek) Ink else Color.DarkGray) }
                        }
                    }
                    TextButton({ create(emptyList(), perWeek) }, enabled = subject.isNotBlank()) { T("ساخت طرح خالی", size = 13) }
                    TextButton({
                        importing = name to perWeek
                        choosing = false
                        pickExcel.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/octet-stream"))
                    }, enabled = subject.isNotBlank()) { T("ورود از اکسل", size = 13) }
                    TextButton({ helping = true }) { T("راهنما", size = 13) }
                    if (plan != null) {
                        TextButton({ create(plan.items, plan.perWeek, plan.khordad) }, enabled = subject.isNotBlank()) { T("کپی از طرح فعلی", size = 13) }
                        TextButton({ update(plan.copy(name = name)); choosing = false }, enabled = subject.isNotBlank()) { T("تغییر نام طرح فعلی", size = 13) }
                        TextButton({ choosing = false; deleting = true }) { T("حذف طرح فعلی", size = 13) }
                    }
                }
            },
            confirmButton = { CancelButton { choosing = false } }
        )
    }
    if (helping) AlertDialog(
        onDismissRequest = { helping = false },
        title = { T("راهنمای ورود از اکسل", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                listOf(
                    "ابتدا نام درس را بنویسید، سپس «ورود از اکسل» را بزنید و فایل را انتخاب کنید.",
                    "فقط فایل xlsx و برگهٔ اول آن خوانده می‌شود.",
                    "ستون‌های «ماه»، «هفته» و «عناوین درس» لازم‌اند و «صفحات/فصل‌ها» اختیاری است.",
                    "فرم دو ستونه (هفتهٔ اول و دوم کنار هم) هم خوانده می‌شود.",
                    "هر سطر یک جلسه است؛ هر هفته حداکثر سه جلسه.",
                    "اگر در یک خانه فقط «...» باشد، آن خانه خالی حساب می‌شود.",
                    "جلسه‌ای که با «آزمون» شروع شود، آزمون (زرد) ثبت می‌شود.",
                    "طرح جدیدی ساخته می‌شود و طرح‌های قبلی تغییر نمی‌کنند."
                ).forEach { T("● $it", size = 13) }
            }
        },
        confirmButton = { CancelButton { helping = false } }
    )
    if (deleting && plan != null) ConfirmDialog("طرح «${plan.name}» برای همهٔ کلاس‌ها حذف شود؟", { deleting = false }) {
        savePlans(context, loadPlans(context).filter { it.id != plan.id })
        deleting = false; changes++
    }
    if (clearingKhordad && plan != null) ConfirmDialog("جلسه‌های خرداد طرح «${plan.name}» برای همهٔ کلاس‌ها حذف شود؟", { clearingKhordad = false }) {
        update(plan.copy(items = plan.items.filter { it.id / 100 != MONTHS.lastIndex.toLong() }, khordad = false))
        clearingKhordad = false
    }
    if (plan != null) editing?.let { item ->
        var title by remember(item.id) { mutableStateOf(item.title) }
        var pages by remember(item.id) { mutableStateOf(item.pages) }
        var solved by remember(item.id) { mutableStateOf(item.solved) }
        var exam by remember(item.id) { mutableStateOf(item.exam) }
        val exists = plan.items.any { it.id == item.id }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { T("جلسهٔ طرح درس", size = 17) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(title, { title = it }, label = { T("عنوان درس") })
                    Row(Modifier.clickable { exam = !exam }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TickBox(exam)
                        Spacer(Modifier.width(6.dp))
                        T("آزمون", size = 13)
                    }
                    OutlinedTextField(pages, { pages = it }, label = { T("صفحات/فصل‌ها") })
                    OutlinedTextField(solved, { solved = it }, label = { T("مثال‌ها، فعالیت‌ها و تمرین‌ها") })
                    if (exists) TextButton({ update(plan.copy(items = plan.items.filter { it.id != item.id })); editing = null }) {
                        T("حذف این جلسه", size = 13)
                    }
                }
            },
            confirmButton = {
                SaveButton(title.isNotBlank() || exam) {
                    val new = PlanItem(item.id, title.trim().ifEmpty { "آزمون" }, pages.trim(), solved.trim(), exam)
                    update(plan.copy(items = if (exists) plan.items.map { if (it.id == item.id) new else it } else plan.items + new))
                    editing = null
                }
            },
            dismissButton = { CancelButton { editing = null } }
        )
    }
}
