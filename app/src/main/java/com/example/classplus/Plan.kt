package com.example.classplus

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.BasicTextField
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
data class PlanItem(val id: Long, val title: String, val pages: String, val solved: String, val exam: Boolean = false,
                    val daily: Map<String, String> = emptyMap())
data class Plan(val id: Long, val name: String, val items: List<PlanItem>, val perWeek: Int = 2,
                val khordad: Boolean = false,
                // 0: the same every week; 1 or 2: one and two sessions in turn, starting with that many
                val alt: Int = 0) {
    fun sessions(week: Int) = if (alt == 0) perWeek else if (week % 2 == 0) alt else 3 - alt
}

internal val MONTHS = listOf("مهر", "آبان", "آذر", "دی", "بهمن", "اسفند", "فروردین", "اردیبهشت", "خرداد")
internal const val MAX_SESSIONS = 4
// The session the class calendar asks the lesson plan page to open: its slot, and whether daily
internal var planTarget: Pair<Long, Boolean>? = null
// While a row is written in place, only the table is shown
internal var planTyping by mutableStateOf(false)
internal val SUBJECTS = listOf("فیزیک ۱", "فیزیک ۲", "فیزیک ۳")
internal val GRADES = listOf("دهم", "یازدهم", "دوازدهم")
private val FIELDS = listOf("ریاضی و فیزیک", "علوم تجربی", "علوم انسانی")
internal val WEEKS = listOf("اول", "دوم", "سوم", "چهارم")
private val ExamYellow = Color(0xFFFFEB3B)
internal fun slot(month: Int, week: Int, session: Int) = (month * 100 + week * 10 + session + 1).toLong()

// A negative number is the form of one and two sessions in turn
private fun sampleAsset(n: Int) = if (n > 0) "plan-$n.xlsx" else "plan-alt${-n}.xlsx"

fun planOfKey(school: String, className: String) = "planOf:$school\u001F$className"
fun planDoneKey(school: String, className: String) = "planDone:$school\u001F$className"

fun planFromJson(p: JSONObject): Plan {
    val items = p.getJSONArray("items")
    return Plan(p.getLong("id"), p.getString("name"), List(items.length()) { j ->
        val o = items.getJSONObject(j)
        // Plans of version 1.36 were plain lists: they fill the table in order
        val id = o.getLong("id").let { if (it < 10000) it else slot(j / 8, j / 2 % 4, j % 2) }
        PlanItem(id, o.getString("t"), o.getString("p"), o.getString("s"), o.optBoolean("e"),
            o.optJSONObject("d")?.let { d -> d.keys().asSequence().associateWith { d.getString(it) } } ?: emptyMap())
    }, p.optInt("w", 2), p.optBoolean("k"), p.optInt("x"))
}

fun planToJson(p: Plan): JSONObject {
    val items = JSONArray()
    p.items.forEach { items.put(JSONObject().put("id", it.id).put("t", it.title).put("p", it.pages).put("s", it.solved).put("e", it.exam)
        .put("d", JSONObject(it.daily))) }
    return JSONObject().put("id", p.id).put("name", p.name).put("items", items).put("w", p.perWeek).put("k", p.khordad).put("x", p.alt)
}

fun loadPlans(c: Context): List<Plan> {
    val a = JSONArray(store(c).getString("plans", "[]"))
    return List(a.length()) { planFromJson(a.getJSONObject(it)) }
}

internal fun savePlans(c: Context, plans: List<Plan>) {
    val a = JSONArray()
    plans.forEach { a.put(planToJson(it)) }
    store(c).edit().putString("plans", a.toString()).apply()
}

fun planOf(c: Context, school: String, className: String): Plan? {
    val id = store(c).getString(planOfKey(school, className), null) ?: return null
    return loadPlans(c).find { it.id.toString() == id }
}

// Ticks are kept per school year, so a class of the same name starts the next year clean:
// {"1405": [ids]}. The plain list of earlier versions is taken as this year's and rewritten once.
private fun allDone(c: Context, school: String, className: String): org.json.JSONObject {
    val key = planDoneKey(school, className)
    val saved = store(c).getString(key, null) ?: return org.json.JSONObject()
    if (!saved.startsWith("[")) return org.json.JSONObject(saved)
    val all = org.json.JSONObject().put(yearOfDate(todayDate()).toString(), JSONArray(saved))
    store(c).edit().putString(key, all.toString()).apply()
    return all
}

fun planDone(c: Context, school: String, className: String, year: Int = yearOfDate(todayDate())): Set<Long> {
    val a = allDone(c, school, className).optJSONArray(year.toString()) ?: return emptySet()
    return List(a.length()) { a.getLong(it) }.toSet()
}

fun setPlanDone(c: Context, school: String, className: String, done: Set<Long>,
                year: Int = yearOfDate(todayDate())) {
    val all = allDone(c, school, className).put(year.toString(), JSONArray(done.toList()))
    store(c).edit().putString(planDoneKey(school, className), all.toString()).apply()
}

// Keeps the plan's ticks in step with one saved session. `before` and `after` are its titles
// before and after saving; `recorded` has the titles of every session of this school year.
// A lesson repeated in several slots gets one tick per session. Ticks set by hand count too,
// so they are never doubled.
fun tickPlan(c: Context, school: String, className: String,
             before: List<String>, after: List<String>, recorded: List<List<String>>, year: Int) {
    val plan = planOf(c, school, className)?.withEarly(c, year) ?: return
    fun names(titles: List<String>) = titles.map { normalizeName(it) }.filter { it.isNotEmpty() }.toSet()
    val old = names(before)
    val new = names(after)
    val sessions = recorded.map { names(it) }
    var done = planDone(c, school, className, year)
    val items = plan.items.sortedBy { it.id }
    ((new - old) + (old - new)).forEach { name ->
        val same = items.filter { normalizeName(it.title) == name }
        val ticked = same.count { it.id in done }
        val count = sessions.count { name in it }
        if (name in new && ticked < count) same.firstOrNull { it.id !in done }?.let { done = done + it.id }
        if (name !in new && ticked > count) same.lastOrNull { it.id in done }?.let { done = done - it.id }
    }
    setPlanDone(c, school, className, done, year)
}

// A box of ready choices that opens in place, shaped like the school and class boxes of the class calendar.
// Each choice has a pencil and a bin, and the edited list is remembered.
@Composable
// back is the color behind the box, which the hint on its border has to cover
internal fun ChoiceField(label: String, value: String, defaults: List<String>, back: Color = PageBg,
                         change: (String) -> Unit) {
    val context = LocalContext.current
    var choices by remember {
        val saved = store(context).getString("planChoices:$label", null)?.let { JSONArray(it) }
        mutableStateOf(if (saved == null) defaults else List(saved.length()) { saved.getString(it) })
    }
    var editing by remember { mutableStateOf(-1) }
    var removing by remember { mutableStateOf(-1) }
    var text by remember { mutableStateOf("") }
    val me = remember { Any() }
    val open = OpenPicker.current === me
    fun collapse() { OpenPicker.current = null }
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
    Column(Modifier.fillMaxWidth().clip(shape).border(0.5.dp, SoftLine, shape)) {
        val focus = LocalFocusManager.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Typed text is the value itself; a tap in the box opens the list along with the keyboard
            val taps = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            LaunchedEffect(taps) {
                taps.interactions.collect {
                    if (it is androidx.compose.foundation.interaction.PressInteraction.Release) OpenPicker.current = me
                }
            }
            BasicTextField(
                value, change,
                Modifier.weight(1f),
                interactionSource = taps,
                singleLine = true,
                textStyle = TextStyle(color = Ink, fontFamily = Vazir, fontSize = 15.sp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                cursorBrush = SolidColor(Accent),
                decorationBox = { field ->
                    Box(Modifier.padding(14.dp)) {
                        field()
                    }
                }
            )
            T(if (open) "▲" else "▼",
                Modifier.clickable { focus.clearFocus(); if (open) collapse() else OpenPicker.current = me }.padding(14.dp),
                11, Accent)
        }
        if (open) {
            HorizontalDivider(thickness = 0.5.dp, color = SoftLine)
            // The window itself scrolls, so this list needs no scrolling of its own
            choices.forEachIndexed { i, c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(c, Modifier.weight(1f).clickable { focus.clearFocus(); change(c); collapse() }.padding(14.dp), color = Ink)
                    EditButton { editing = i; text = c; collapse() }
                    TrashButton { removing = i; collapse() }
                }
            }
            // One past the last row means a new choice
            AddButton("افزودن $label") { editing = choices.size; text = ""; collapse() }
        }
    }
    FloatingHint(label, back)
    }
    // ConfirmDialog closes itself before it runs the action, so the row number is kept here
    val row = removing
    if (row >= 0) ConfirmDialog("«${choices[row]}» از فهرست حذف شود؟", { removing = -1 }) {
        val left = choices.filterIndexed { i, _ -> i != row }
        choices = left
        store(context).edit().putString("planChoices:$label", JSONArray(left).toString()).apply()
    }
    if (editing >= 0) AlertDialog(
        onDismissRequest = { editing = -1 },
        title = { T(if (editing == choices.size) "افزودن $label" else "ویرایش $label", size = 17) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true) },
        confirmButton = {
            TextButton({
                val new = text.trim()
                val adding = editing == choices.size
                // A new choice is selected right away, and so is a renamed one that was selected
                if (adding || value == choices[editing]) change(new)
                choices = if (adding) (choices + new).distinct() else choices.mapIndexed { i, c -> if (i == editing) new else c }
                store(context).edit().putString("planChoices:$label", JSONArray(choices).toString()).apply()
                editing = -1
            }, enabled = text.isNotBlank()) { T("ثبت") }
        },
        dismissButton = { CancelButton { editing = -1 } }
    )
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
fun LessonPlan(drafts: MutableMap<String, ClassList>, history: History, backToCalendar: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val selection = remember { Selection(context, drafts, history) }
    val school = selection.school
    val className = selection.className
    val ready = school.isNotEmpty() && className.isNotEmpty()
    var changes by remember { mutableStateOf(0) }
    val plans = remember(changes) { loadPlans(context) }
    val target = remember { planTarget.also { planTarget = null } }
    // Coming from a day of the calendar, the page shows that day's school year
    val year = remember { target?.let { calendarDate?.let { d -> yearOfDate(d) } } ?: planPageYear() }
    val early = earlyWeeks(year)
    val plan = remember(school, className, changes, history.version) {
        if (ready) planOf(context, school, className)?.withEarly(context, year) else null
    }
    val done = remember(school, className, changes, history.version) {
        if (ready) planDone(context, school, className, year) else emptySet()
    }
    var choosing by remember { mutableStateOf(false) }
    var editing by remember {
        mutableStateOf<PlanItem?>(target?.takeUnless { it.second }?.let { t ->
            plan?.items?.find { it.id == t.first } ?: PlanItem(t.first, "", "", "")
        })
    }
    // The row of the yearly table being written in place, and the box that was tapped
    var openRow by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }
    var removing by remember { mutableStateOf<Long?>(null) }
    var dailyOpen by remember { mutableStateOf(target?.takeIf { it.second }?.first) }
    var deleting by remember { mutableStateOf(false) }
    var shelving by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var helping by remember { mutableStateOf(false) }
    var clearingKhordad by remember { mutableStateOf(false) }

    fun use(id: Long) { store(context).edit().putString(planOfKey(school, className), id.toString()).apply() }
    fun update(p: Plan) {
        saveEarly(context, p, year)
        val kept = p.copy(items = p.items.filter { it.id > 0 })
        savePlans(context, loadPlans(context).map { if (it.id == p.id) kept else it })
        refreshMade(context, p, year)
        changes++
    }
    val xlsx = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    // Asks whether the sample form is shared or saved; the value is the sessions per week
    var sample by remember { mutableStateOf<Int?>(null) }
    // Kept while the system window for saving is open, also if the screen is rebuilt
    var saving by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(2) }
    val saveSample = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(xlsx)) { uri: Uri? ->
        if (uri != null) {
            val saved = runCatching {
                context.assets.open(sampleAsset(saving)).use { input ->
                    context.contentResolver.openOutputStream(uri)!!.use { input.copyTo(it) }
                }
            }.isSuccess
            android.widget.Toast.makeText(context, if (saved) "فایل ذخیره شد." else "فایل ذخیره نشد.",
                android.widget.Toast.LENGTH_LONG).show()
        }
    }
    // Size of the text in the yearly table: 0 small, 1 normal, 2 large
    var textSize by remember { mutableStateOf(store(context).getString("planTextSize", null)?.toIntOrNull() ?: 1) }
    val cellSize = listOf(9, 11, 14)[textSize.coerceIn(0, 2)]
    // Asks whether the PDF of the plan is saved or shared, like the sample form
    var pdf by remember { mutableStateOf<Plan?>(null) }
    // Only the id is kept while the system window for saving is open, also if the screen is rebuilt
    var pdfId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0L) }
    // Whether the Shahrivar table goes into the PDF; asked only for a year that has one
    var pdfEarly by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var askEarly by remember { mutableStateOf(false) }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri != null) {
            val saved = runCatching {
                val stored = loadPlans(context).first { it.id == pdfId }
                val file = makePlanPdf(context, if (pdfEarly) stored.withEarly(context, year) else stored, school,
                    if (pdfEarly) early else IntRange.EMPTY)
                context.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            }.isSuccess
            android.widget.Toast.makeText(context, if (saved) "فایل ذخیره شد." else "فایل ذخیره نشد.",
                android.widget.Toast.LENGTH_LONG).show()
        }
    }
    // The name and sessions per week chosen in the dialog, kept while the file picker is open
    var importing by remember { mutableStateOf(Triple("", 2, 0)) }
    val scope = rememberCoroutineScope()
    val pickExcel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val read = runCatching { withContext(Dispatchers.IO) { readExcelPlan(context, uri) } }.getOrNull()
            val message = if (read == null)
                "فایل خوانده نشد. فایل xlsx با ستون‌های «ماه»، «هفته» و «عناوین درس» انتخاب کنید."
            else if (read.items.isEmpty()) "هیچ جلسه‌ای در فایل پیدا نشد."
            else {
                val (name, chosen, turns) = importing
                val items = if (turns == 0) read.items else read.items.filter {
                    sessionOf(it.id) <= if ((it.id / 10 % 10) % 2 == 0L) turns else 3 - turns
                }
                val skipped = read.skipped + read.items.size - items.size
                val sessions = if (turns != 0) 2 else maxOf(chosen, items.maxOf { (it.id % 10).toInt() })
                val p = Plan(System.currentTimeMillis(), name, items, sessions,
                    items.any { it.id / 100 == MONTHS.lastIndex.toLong() }, turns)
                savePlans(context, loadPlans(context) + p)
                archiveMade(context, p, school, className, year)
                use(p.id); changes++
                "${faNumber(items.size)} جلسه وارد شد." +
                    if (skipped > 0) " ${faNumber(skipped)} سطر جا نگرفت." else ""
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    var daily by remember { mutableStateOf(target?.second == true) }

    val typing = openRow != null && !daily && plan != null
    SideEffect { planTyping = typing }
    DisposableEffect(Unit) { onDispose { planTyping = false } }
    // Here and not in the row, so it also works after the row is scrolled out of sight
    BackHandler(typing) { openRow = null }

    Column(Modifier.fillMaxSize()) {
        if (!typing) PageHeader(if (school.isEmpty()) "طرح درس" else "طرح درس/ " + shortSchool(school), selection, history)
        // At the left corner (the end in RTL); reachable also without a class or a plan
        var archive by remember { mutableStateOf(false) }
        if (!typing) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Alignment.CenterEnd) {
            TextButton({ archive = true }) { T("آرشیو طرح درس", size = 13, color = Accent) }
        }
        if (archive) PlanArchive(plan, { changes++ }) { archive = false }
        if (ready && plans.isEmpty()) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            // Without any plan: a compact solid button with a plus, in the middle
            val back = if (Look.light) Color.White else Color.Black
            Button({ choosing = true }, Modifier.align(Alignment.Center).height(48.dp),
                colors = solidButtonColors()) {
                T("＋  افزودن طرح درس", color = back)
            }
        }
        // The list of plans opens in place, shaped like the school and class boxes
        else if (ready && !typing) {
            val me = remember { Any() }
            val open = OpenPicker.current === me
            fun collapse() { OpenPicker.current = null }
            val shape = RoundedCornerShape(16.dp)
            BackHandler(open) { collapse() }
            val hint = "انتخاب یا افزودن طرح درس"
            val raised = open || plan != null
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 8.dp)) {
            Column(Modifier.fillMaxWidth()
                .clip(shape).border(0.5.dp, SoftLine, shape)) {
                Row(Modifier.fillMaxWidth().clickable { if (open) collapse() else OpenPicker.current = me }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    T(plan?.name ?: if (raised) "" else hint, Modifier.weight(1f))
                    T(if (open) "▲" else "▼", size = 11, color = Accent)
                }
                if (open) {
                    HorizontalDivider(thickness = 0.5.dp, color = SoftLine)
                    val scroll = rememberScrollState()
                    Column(Modifier.heightIn(max = 192.dp).scrollBar(scroll, Accent).verticalScroll(scroll)) {
                        plans.forEach { p ->
                            val current = p.id == plan?.id
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T(if (current) "✓ ${p.name}" else p.name,
                                    Modifier.weight(1f).clickable { use(p.id); changes++; collapse() }.padding(14.dp))
                                // The current plan carries its rename, archive and delete icons
                                if (current) {
                                    EditButton { collapse(); renaming = p.name }
                                    ArchiveButton { collapse(); shelving = true }
                                    TrashButton { collapse(); deleting = true }
                                }
                            }
                        }
                    }
                    // The same solid button as before the first plan, in the middle of the box
                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) {
                        val back = if (Look.light) Color.White else Color.Black
                        Button({ collapse(); choosing = true }, Modifier.height(48.dp), colors = solidButtonColors()) {
                            T("＋  افزودن طرح درس", color = back)
                        }
                    }
                }
            }
            if (raised) FloatingHint(hint)
            }
        }
        if (plan != null && !typing) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "سالانه", true to "روزانه").forEach { (value, label) ->
                // Both are solid like the main buttons; the one not chosen is faded
                val colors = solidButtonColors()
                Button({ daily = value }, Modifier.weight(1f).height(48.dp),
                    colors = if (daily == value) colors else ButtonDefaults.buttonColors(
                        containerColor = Ink.copy(alpha = 0.5f), contentColor = colors.contentColor)) {
                    T(label)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (plan == null) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T(if (ready) "برای این کلاس هنوز طرح درسی انتخاب نشده است." else "ابتدا مدرسه و کلاس را انتخاب کنید.", color = Accent)
            } else if (daily) {
                DailyPlans(plan, dailyOpen, { dailyOpen = null }, { if (target != null) backToCalendar() }) { new -> update(plan.copy(items = plan.items.map { if (it.id == new.id) new else it })) }
            } else {
                // Opens at the current month
                val month = remember {
                    val m = SimpleDateFormat("M", ULocale("en_US@calendar=persian")).format(Date()).toInt()
                    ((m + 5) % 12).let { if (it < MONTHS.size) it else 0 }
                }
                val bySlot = plan.items.associateBy { it.id }
                val extra = if (early.isEmpty()) 0 else 1
                fun tableOf(id: Long) = if (id < 0) 0 else (id / 100).toInt() + extra
                val summer = remember {
                    SimpleDateFormat("M", ULocale("en_US@calendar=persian")).format(Date()).toInt() <= 6
                }
                val list = rememberLazyListState(target?.let { tableOf(it.first) }
                    ?: if (extra == 1 && summer) 0 else month + extra)
                val scope = rememberCoroutineScope()
                // Goes on to the session after this one; after the last one, writing ends
                fun next(from: Long) {
                    val khordad = plan.khordad || plan.items.any { it.id / 100 == MONTHS.lastIndex.toLong() }
                    val slots = early.flatMap { w -> (0 until plan.sessions(w)).map { earlyId(w, it) } } +
                        (0 until if (khordad) MONTHS.size else MONTHS.lastIndex).flatMap { m ->
                        WEEKS.indices.flatMap { w -> (0 until plan.sessions(w)).map { slot(m, w, it) } }
                    }
                    val to = slots.firstOrNull { it > from }
                    openRow = to?.let { it to false }
                    if (to != null && tableOf(to) != tableOf(from)) scope.launch { list.scrollToItem(tableOf(to)) }
                }
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), state = list) {
                    items(MONTHS.size + extra) { index ->
                        // -1 is the Shahrivar table
                        val m = index - extra
                        Column(Modifier.padding(bottom = 12.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Line, RoundedCornerShape(12.dp))) {
                            T(if (m < 0) "شهریور ${faNumber(shownYear(year))}" else MONTHS[m], Modifier.fillMaxWidth().background(ButtonFill).padding(6.dp).wrapContentWidth(), 17)
                            // The last month is normally only exams; the table comes back if classes are held
                            val last = m == MONTHS.lastIndex
                            val unused = last && plan.items.none { it.id / 100 == m.toLong() }
                            if (unused && !plan.khordad) {
                                T("آزمون‌های پایان سال", Modifier.fillMaxWidth().background(ExamYellow).padding(12.dp)
                                    .wrapContentWidth(), 14, Color.Black)
                                Box(Modifier.fillMaxWidth()) {
                                    TextButton({ update(plan.copy(khordad = true)) }, Modifier.fillMaxWidth()) {
                                        T("در خرداد کلاس تشکیل می‌شود.", size = 13)
                                    }
                                    // At the left corner (the end in RTL): opens the table and starts
                                    // typing in its first box
                                    IconButton({
                                                update(plan.copy(khordad = true))
                                                openRow = slot(m, 0, 0) to false
                                                scope.launch { list.scrollToItem(m + extra) }
                                            },
                                            Modifier.align(Alignment.CenterEnd)
                                                .semantics { contentDescription = "نوشتن جلسه‌های خرداد" },
                                            colors = IconButtonDefaults.iconButtonColors(contentColor = Accent)) {
                                        WriteIcon()
                                    }
                                }
                            } else {
                                Row {
                                    TableCell(Modifier.width(48.dp)) { T("هفته", size = 11) }
                                    TableCell(Modifier.weight(1f)) { T("صفحات/ فصل‌ها", size = 11) }
                                    TableCell(Modifier.weight(1.2f)) { T("عناوین درس", size = 11) }
                                    // The tick column is left out while writing, so the column line
                                    // falls exactly between the two boxes
                                    if (!typing) Spacer(Modifier.width(36.dp))
                                }
                                WEEKS.withIndex().filter { m >= 0 || it.index in early }.forEach { (w, week) ->
                                    Row(Modifier.border(0.5.dp, Line).height(IntrinsicSize.Min)) {
                                        TableCell(Modifier.width(48.dp).fillMaxHeight()) { T(week, size = 12) }
                                        Column(Modifier.weight(1f)) {
                                            repeat(plan.sessions(w)) { n ->
                                                val id = if (m < 0) earlyId(w, n) else slot(m, w, n)
                                                val item = bySlot[id]
                                                val yellow = item?.exam == true
                                                val ink = if (yellow) Color.Black else Ink
                                                val tickBox: @Composable () -> Unit = {
                                                    Box(Modifier.width(36.dp).heightIn(min = 40.dp).clickable(enabled = item != null) {
                                                        setPlanDone(context, school, className, if (id in done) done - id else done + id, year)
                                                        changes++
                                                    }, Alignment.Center) { if (item != null) TickBox(id in done) }
                                                }
                                                if (openRow?.first == id) key(plan.id, id) {
                                                    InlineRow(item ?: PlanItem(id, "", "", ""), openRow?.second == true,
                                                        save = { new ->
                                                            // Read again: typing is faster than the screen is rebuilt
                                                            val p = loadPlans(context).find { it.id == plan.id }?.withEarly(context, year) ?: plan
                                                            val others = p.items.filter { it.id != new.id }
                                                            val empty = !new.exam && new.title.isBlank() && new.pages.isBlank() &&
                                                                new.solved.isBlank() && new.daily.isEmpty()
                                                            // An existing session keeps its place in the list
                                                            update(p.copy(items = when {
                                                                empty -> others
                                                                others.size == p.items.size -> others + new
                                                                else -> p.items.map { if (it.id == new.id) new else it }
                                                            }))
                                                        },
                                                        remove = if (item != null) ({ removing = id }) else null,
                                                        next = { next(id) },
                                                        size = cellSize + 1,
                                                        tooLong = { pages, title -> tinyInPdf(context, plan, pages, title) },
                                                        // Dey is for the first term exams, so its first box offers to jump to Bahman
                                                        skip = if (id == slot(3, 0, 0)) ({ next(slot(3, WEEKS.lastIndex, plan.sessions(WEEKS.lastIndex) - 1)) }) else null,
                                                        close = { openRow = null })
                                                } else Row(Modifier.height(IntrinsicSize.Min)) {
                                                    Row(Modifier.weight(1f).background(if (yellow) ExamYellow else Color.Transparent)) {
                                                        TableCell(Modifier.weight(1f).clickable { openRow = id to false }) {
                                                            T(item?.pages?.ifBlank { null } ?: "…", size = cellSize, color = ink)
                                                        }
                                                        TableCell(Modifier.weight(1.2f).clickable { openRow = id to true }) {
                                                            T(item?.title?.ifBlank { null } ?: "…", size = cellSize, color = ink)
                                                        }
                                                    }
                                                    if (!typing) tickBox()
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
            Pill(if (daily) "PDF سالانه" else "خروجی PDF", Modifier.weight(1f), enabled = plan != null, padding = PaddingValues(horizontal = 4.dp)) {
                if (!early.isEmpty()) askEarly = true
                else { pdfEarly = false; pdf = plan }
            }
            if (!daily) TextSizeMenu(textSize, plan != null, Modifier.weight(1f)) {
                textSize = it
                store(context).edit().putString("planTextSize", it.toString()).apply()
            }
            // While writing in the table it only ends the writing, like the back key
            Pill("بستن", Modifier.weight(1f)) { if (typing) openRow = null else close() }
        }
    }

    if (choosing) {
        var subject by remember { mutableStateOf("") }
        var grade by remember { mutableStateOf("") }
        var field by remember { mutableStateOf("") }
        var perWeek by remember { mutableStateOf(2) }
        var alt by remember { mutableStateOf(0) }
        // Only 1 and 2 show at first; each tap on the plus reveals and selects the next number
        var shown by remember { mutableStateOf(2) }
        val name = listOf(subject, grade, field).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        fun create(items: List<PlanItem>, sessions: Int, khordad: Boolean = false) {
            val p = Plan(System.currentTimeMillis(), name, items, sessions, khordad, alt)
            savePlans(context, loadPlans(context) + p)
            archiveMade(context, p, school, className, year)
            use(p.id); changes++; choosing = false
        }
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { T("افزودن طرح درس", size = 17) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ChoiceField("درس", subject, SUBJECTS, AlertDialogDefaults.containerColor) { subject = it }
                    ChoiceField("پایه", grade, GRADES, AlertDialogDefaults.containerColor) { grade = it }
                    ChoiceField("رشته", field, FIELDS, AlertDialogDefaults.containerColor) { field = it }
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        T("جلسه در هفته:", size = 13)
                        (1..shown).forEach { n ->
                            // The chosen number has a frame, so it stands out in both themes
                            TextButton({ alt = 0; perWeek = n; if (n <= 2) shown = 2 },
                                Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
                                // The frame is smaller than the button, and as thin as the frame of the windows
                                Box(Modifier.size(32.dp)
                                    .border(1.dp, if (alt == 0 && n == perWeek) Ink else Color.Transparent, RoundedCornerShape(8.dp)),
                                    Alignment.Center) { T(faNumber(n), color = if (alt == 0 && n == perWeek) Ink else Color.Gray) }
                            }
                        }
                        if (shown < MAX_SESSIONS)
                            TextButton({ alt = 0; shown++; perWeek = shown }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
                                T("＋", color = Ink)
                            }
                    }
                    // Three hours a week: one period in one week and two in the next
                    T("۳ ساعت در هفته (یک‌درمیان):", size = 13)
                    listOf(1 to "هفتهٔ اول تک‌جلسه", 2 to "هفتهٔ اول دوجلسه").forEach { (value, label) ->
                        Row(Modifier.fillMaxWidth().clickable { alt = value; perWeek = 2; shown = 2 },
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioDot(alt == value) { alt = value; perWeek = 2; shown = 2 }
                            T(label, size = 13)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    // The main way in comes first, solid like the button that opens this window
                    Button({ create(emptyList(), perWeek) }, Modifier.fillMaxWidth().height(48.dp),
                        enabled = subject.isNotBlank(),
                        colors = solidButtonColors()) {
                        // On this right-to-left screen the first item of the row is on the right
                        WriteIcon()
                        Spacer(Modifier.width(6.dp))
                        T("پر کردن فرم")
                    }
                    Spacer(Modifier.height(8.dp))
                    // The two Excel buttons are secondary: outline only
                    // Ready-made form with one row per session, for the chosen number of sessions
                    OutlinedButton({ sample = if (alt == 0) perWeek else -alt
                    }, Modifier.fillMaxWidth().height(48.dp),
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, SoftLine),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)) {
                        TrayIcon(up = false)
                        Spacer(Modifier.width(6.dp))
                        T("دریافت نمونه فایل اکسل")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton({
                        importing = Triple(name, perWeek, alt)
                        choosing = false
                        pickExcel.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/octet-stream"))
                    }, Modifier.fillMaxWidth().height(48.dp), enabled = subject.isNotBlank(),
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, SoftLine),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)) {
                        TrayIcon(up = true)
                        Spacer(Modifier.width(6.dp))
                        T("بارگذاری از فایل اکسل", color = if (subject.isNotBlank()) Ink else Color.Gray)
                    }
                }
            },
            confirmButton = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ helping = true }) { T("راهنما", size = 13) }
                    Spacer(Modifier.weight(1f))
                    TextButton({ choosing = false }) { T("لغو") }
                }
            }
        )
    }
    sample?.let { sessions ->
        AlertDialog(
            onDismissRequest = { sample = null },
            title = { T("دریافت نمونه فایل اکسل", size = 17) },
            text = {
                Column {
                    // The system window lists internal storage, the SD card and other places
                    Pill("ذخیره در گوشی/ کارت حافظه", Modifier.fillMaxWidth()) {
                        sample = null
                        saving = sessions
                        saveSample.launch("lesson-" + sampleAsset(sessions))
                    }
                    Spacer(Modifier.height(8.dp))
                    Pill("اشتراک‌گذاری", Modifier.fillMaxWidth()) {
                        sample = null
                        val file = java.io.File(java.io.File(context.cacheDir, "share").apply { mkdirs() },
                            "lesson-" + sampleAsset(sessions))
                        context.assets.open(sampleAsset(sessions)).use { input -> file.outputStream().use { input.copyTo(it) } }
                        sendFile(context, file, xlsx, "دریافت نمونه فایل اکسل")
                    }
                }
            },
            confirmButton = { CancelButton { sample = null } }
        )
    }
    var pdfHelp by remember { mutableStateOf(false) }
    if (askEarly && plan != null) {
        fun answer(with: Boolean) {
            askEarly = false
            pdfEarly = with
            pdf = if (with) plan else plan.copy(items = plan.items.filter { it.id > 0 })
        }
        AlertDialog(
            onDismissRequest = { askEarly = false },
            title = { T("خروجی PDF", size = 17) },
            text = {
                Column {
                    T("جدول «شهریور» هم در خروجی باشد؟")
                    Spacer(Modifier.height(12.dp))
                    Pill("بله، همراه با شهریور", Modifier.fillMaxWidth()) { answer(true) }
                    Spacer(Modifier.height(8.dp))
                    Pill("خیر، فقط از مهر", Modifier.fillMaxWidth()) { answer(false) }
                }
            },
            confirmButton = { CancelButton { askEarly = false } }
        )
    }
    pdf?.let { chosen ->
        AlertDialog(
            onDismissRequest = { pdf = null },
            title = { T("خروجی PDF", size = 17) },
            text = {
                Column {
                    // Only a part of the screen's height, so the two buttons below stay in view
                    val height = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
                    FontPicker(Modifier.heightIn(max = (height * 0.28f).dp))
                    Spacer(Modifier.height(8.dp))
                    // The main action, so it is the solid one
                    Button({
                        pdf = null
                        pdfId = chosen.id
                        savePdf.launch("lesson-plan.pdf")
                    }, Modifier.fillMaxWidth().height(48.dp), colors = solidButtonColors(),
                        contentPadding = PaddingValues(horizontal = 8.dp)) {
                        SaveIcon()
                        Spacer(Modifier.width(8.dp))
                        T("ذخیره در گوشی/ کارت حافظه")
                    }
                    Spacer(Modifier.height(8.dp))
                    Button({
                        pdf = null
                        sendFile(context, makePlanPdf(context, chosen, school, if (pdfEarly) early else IntRange.EMPTY),
                            "application/pdf", "اشتراک‌گذاری طرح درس")
                    }, Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ButtonFill, contentColor = Ink)) {
                        ShareIcon()
                        Spacer(Modifier.width(8.dp))
                        T("اشتراک‌گذاری")
                    }
                }
            },
            confirmButton = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ pdfHelp = true }) { T("راهنما", size = 13) }
                    Spacer(Modifier.weight(1f))
                    TextButton({ pdf = null }) { T("تأیید") }
                }
            }
        )
    }
    if (pdfHelp) AlertDialog(
        onDismissRequest = { pdfHelp = false },
        title = { T("راهنمای خروجی PDF", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                listOf(
                    "آیتمی که می‌خواهید فونتش را تغییر دهید، از منوی بالای پنجره، انتخاب کنید.",
                    "«متن»، «عنوان اصلی» و «سرستون‌ها» فونت جداگانه دارند؛ قسمت رنگی شکل، جای هر کدام را نشان می‌دهد.",
                    "برای دیدن فونت‌های بیشتر، فهرست را بالا و پایین بکشید.",
                    "در «عنوان اصلی» و «سرستون‌ها»، گزینهٔ «همان فونت متن» (ابتدای فهرست) فونت آن را با متن یکی می‌کند.",
                    "با «＋ افزودن فونت از گوشی» (انتهای فهرست) فایل ttf یا otf اضافه کنید. فونت اضافه‌شده با آیکون سطل حذف می‌شود.",
                    "انتخاب‌ها خودکار ذخیره می‌شوند و دفعهٔ بعد هم می‌مانند.",
                    "«ذخیره در گوشی/ کارت حافظه» فایل PDF را نگه می‌دارد و «اشتراک‌گذاری» آن را می‌فرستد.",
                    "متن طولانیِ خانه‌ها در PDF ریزتر چاپ می‌شود تا جا شود."
                ).forEach { T("● $it", size = 13) }
            }
        },
        confirmButton = { CancelButton { pdfHelp = false } }
    )
    if (helping) AlertDialog(
        onDismissRequest = { helping = false },
        title = { T("راهنمای بارگذاری از فایل اکسل", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                listOf(
                    "ابتدا نام درس را بنویسید، سپس «بارگذاری از فایل اکسل» را بزنید و فایل را انتخاب کنید.",
                    "اگر با لپ‌تاپ/ PC کار می‌کنید، ابتدا فایل اکسل را دریافت کنید و پس از پر کردن، دوباره بارگذاری کنید.",
                    "برای بیش از دو جلسه در هفته «＋» را بزنید (حداکثر چهار جلسه). طرح درس و نمونه فایل اکسل با همان تعداد ساخته می‌شوند. با انتخاب عدد ۲ به حالت قبل برمی‌گردید.",
                    "فقط فایل xlsx و برگهٔ اول آن خوانده می‌شود.",
                    "ستون‌های «ماه»، «هفته» و «عناوین درس» لازم‌اند و «صفحات/ فصل‌ها» اختیاری است.",
                    "فرم دو ستونه (هفتهٔ اول و دوم کنار هم) هم خوانده می‌شود.",
                    "هر سطر یک جلسه است؛ هر هفته حداکثر چهار جلسه.",
                    "اگر در یک خانه فقط «...» باشد، آن خانه خالی حساب می‌شود.",
                    "جلسه‌ای که با «آزمون» شروع شود، آزمون (زرد) ثبت می‌شود.",
                    "طرح جدیدی ساخته می‌شود و طرح‌های قبلی تغییر نمی‌کنند."
                ).forEach { T("● $it", size = 13) }
            }
        },
        confirmButton = { CancelButton { helping = false } }
    )
    val newName = renaming
    if (newName != null && plan != null) AlertDialog(
        onDismissRequest = { renaming = null },
        title = { T("تغییر نام طرح", size = 17) },
        text = { OutlinedTextField(newName, { renaming = it }, singleLine = true) },
        confirmButton = {
            TextButton({ update(plan.copy(name = newName.trim())); renaming = null }, enabled = newName.isNotBlank()) { T("ثبت") }
        },
        dismissButton = { CancelButton { renaming = null } }
    )
    if (shelving && plan != null) ConfirmDialog("طرح «${plan.name}» به آرشیو برود؟ کلاس‌هایی که از آن استفاده می‌کنند تا برگرداندنش بدون طرح می‌شوند.", { shelving = false }) {
        shelvePlan(context, plan.id)
        shelving = false; changes++
    }
    if (deleting && plan != null) ConfirmDialog("طرح «${plan.name}» برای همهٔ کلاس‌ها حذف شود؟", { deleting = false }) {
        savePlans(context, loadPlans(context).filter { it.id != plan.id })
        deleting = false; changes++
    }
    if (clearingKhordad && plan != null) ConfirmDialog("جلسه‌های خرداد طرح «${plan.name}» برای همهٔ کلاس‌ها حذف شود؟", { clearingKhordad = false }) {
        update(plan.copy(items = plan.items.filter { it.id / 100 != MONTHS.lastIndex.toLong() }, khordad = false))
        clearingKhordad = false
    }
    removing?.let { id ->
        if (plan != null) ConfirmDialog("این جلسه حذف شود؟", { removing = null }) {
            openRow = null
            update(plan.copy(items = plan.items.filter { it.id != id }))
            removing = null
        }
    }
    // A form opened from the class calendar goes back there when it closes
    fun closeEditor() { editing = null; if (target != null) backToCalendar() }
    if (plan != null) editing?.let { item ->
        var title by remember(item.id) { mutableStateOf(item.title) }
        var pages by remember(item.id) { mutableStateOf(item.pages) }
        var solved by remember(item.id) { mutableStateOf(item.solved) }
        var exam by remember(item.id) { mutableStateOf(item.exam) }
        val exists = plan.items.any { it.id == item.id }
        AlertDialog(
            onDismissRequest = { closeEditor() },
            title = { T("جلسهٔ طرح درس", size = 17) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    T(whenText(item), size = 12, color = Accent)
                    OutlinedTextField(title, { title = it }, label = { T("عنوان درس") })
                    Row(Modifier.clickable { exam = !exam }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TickBox(exam)
                        Spacer(Modifier.width(6.dp))
                        T("آزمون", size = 13)
                    }
                    OutlinedTextField(pages, { pages = it }, label = { T("صفحات/ فصل‌ها") })
                    OutlinedTextField(solved, { solved = it }, label = { T("مثال‌ها، فعالیت‌ها و تمرین‌ها") })
                    if (exists) TextButton({ update(plan.copy(items = plan.items.filter { it.id != item.id })); closeEditor() }) {
                        T("حذف این جلسه", size = 13)
                    }
                }
            },
            confirmButton = {
                SaveButton(title.isNotBlank() || exam) {
                    val new = PlanItem(item.id, title.trim().ifEmpty { "آزمون" }, pages.trim(), solved.trim(), exam, item.daily)
                    update(plan.copy(items = if (exists) plan.items.map { if (it.id == item.id) new else it } else plan.items + new))
                    closeEditor()
                }
            },
            dismissButton = { CancelButton { closeEditor() } }
        )
    }
}

// One session written right in the table. Every change is saved at once
@Composable
private fun InlineRow(item: PlanItem, titleFirst: Boolean,
                      save: (PlanItem) -> Unit, remove: (() -> Unit)?, next: () -> Unit, skip: (() -> Unit)?, close: () -> Unit,
                      size: Int, tooLong: (String, String) -> Boolean) {
    // A session marked only as an exam is stored with the word for exam as its title
    var title by remember { mutableStateOf(if (item.exam && item.title == "آزمون") "" else item.title) }
    var pages by remember { mutableStateOf(item.pages) }
    var solved by remember { mutableStateOf(item.solved) }
    var exam by remember { mutableStateOf(item.exam) }
    var more by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    val second = remember { FocusRequester() }
    // Whether the cursor is in the pages box, which comes before the title box
    var inPages by remember { mutableStateOf(!titleFirst) }
    LaunchedEffect(Unit) { first.requestFocus() }
    val pagesBox = if (titleFirst) second else first
    val titleBox = if (titleFirst) first else second
    fun forward() { if (inPages) titleBox.requestFocus() else next() }
    fun store() = save(item.copy(title = title.trim().ifEmpty { if (exam) "آزمون" else "" },
        pages = pages.trim(), solved = solved.trim(), exam = exam))

    @Composable
    fun Field(value: String, change: (String) -> Unit, modifier: Modifier, action: ImeAction, hint: String = "") {
        // Only the box being typed in has the full frame; the others are faint
        var focused by remember { mutableStateOf(false) }
        BasicTextField(value, change,
            modifier.onFocusChanged { focused = it.isFocused }.padding(2.dp)
                .border(1.5.dp, if (focused) Accent else Accent.copy(alpha = 0.4f), RoundedCornerShape(6.dp)).padding(6.dp),
            textStyle = TextStyle(color = Ink, fontSize = size.sp, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(Ink),
            keyboardOptions = KeyboardOptions(imeAction = action),
            keyboardActions = KeyboardActions(onNext = { forward() }, onDone = { close() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    if (value.isEmpty() && hint.isNotEmpty()) T(hint, size = 11, color = Color.Gray)
                    inner()
                }
            })
    }

    Column(Modifier.fillMaxWidth().background(ButtonFill).border(0.5.dp, SoftLine)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(pages, { pages = it; store() },
                Modifier.weight(1f).focusRequester(pagesBox).onFocusChanged { if (it.isFocused) inPages = true }, ImeAction.Next)
            Field(title, { title = it; store() },
                Modifier.weight(1.2f).focusRequester(titleBox).onFocusChanged { if (it.isFocused) inPages = false }, ImeAction.Next)
        }
        // Only a note; typing goes on
        if (tooLong(pages, title)) T("متن طولانی است و در PDF ریز چاپ می‌شود.",
            Modifier.fillMaxWidth().wrapContentWidth(), size = 11, color = Accent)
        // The same two shares as the boxes above, so the buttons are exactly as wide as the title box
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // The jump button is offered only while the box is still empty
            val offer = skip != null && !exam && title.isBlank() && pages.isBlank() &&
                solved.isBlank() && item.daily.isEmpty()
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.clickable { exam = !exam; store() }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    // The row is filled, so the empty box needs a clear outline to look as big as the ticked one
                    TickBox(exam, off = Ink.copy(alpha = 0.55f))
                    Spacer(Modifier.width(6.dp))
                    T("آزمون", size = 12)
                }
                TextButton({ more = !more }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    T(if (more) "تمرین‌ها ▲" else "تمرین‌ها ▼", size = 12, color = Ink)
                }
            }
            Row(Modifier.weight(1.2f).padding(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                if (offer && skip != null) Button(skip, Modifier.weight(0.6f), contentPadding = PaddingValues(horizontal = 2.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD13B3B), contentColor = Color.White)) {
                    T("از دی رد شو!", size = 12, color = Color.White, lines = 1)
                }
                // Without the jump button its place holds the trash, so the next button never changes size
                else Box(Modifier.weight(0.6f), Alignment.CenterEnd) { if (remove != null) TrashButton(onClick = remove) }
                Button({ forward() }, Modifier.weight(0.4f), contentPadding = PaddingValues(horizontal = 2.dp),
                        colors = solidButtonColors()) {
                    T("بعدی", size = 12, color = if (Look.light) Color.White else Color.Black, lines = 1)
                }
            }
        }
        if (more) Field(solved, { solved = it; store() }, Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            ImeAction.Done, "مثال‌ها، فعالیت‌ها و تمرین‌ها")
    }
}

// A sheet with a pencil over its corner, in the color of the button text
@Composable
private fun WriteIcon() {
    val color = androidx.compose.material3.LocalContentColor.current
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val u = size.width / 24f
        val line = androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx(),
            cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        val sheet = androidx.compose.ui.graphics.Path().apply {
            moveTo(11f * u, 4f * u)
            lineTo(6f * u, 4f * u)
            quadraticBezierTo(3f * u, 4f * u, 3f * u, 7f * u)
            lineTo(3f * u, 18f * u)
            quadraticBezierTo(3f * u, 21f * u, 6f * u, 21f * u)
            lineTo(17f * u, 21f * u)
            quadraticBezierTo(20f * u, 21f * u, 20f * u, 18f * u)
            lineTo(20f * u, 13f * u)
        }
        val pencil = androidx.compose.ui.graphics.Path().apply {
            moveTo(17.5f * u, 3f * u)
            quadraticBezierTo(19f * u, 1.5f * u, 20.5f * u, 3f * u)
            quadraticBezierTo(22.5f * u, 4.5f * u, 21f * u, 6.5f * u)
            lineTo(12.5f * u, 15f * u)
            lineTo(8.5f * u, 16f * u)
            lineTo(9.5f * u, 12f * u)
            close()
        }
        drawPath(sheet, color, style = line)
        drawPath(pencil, color, style = line)
    }
}

// A floppy disk, drawn on a 20 x 20 grid
@Composable
private fun SaveIcon() {
    val color = androidx.compose.material3.LocalContentColor.current
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val u = size.width / 20f
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color,
            androidx.compose.ui.geometry.Offset(x1 * u, y1 * u), androidx.compose.ui.geometry.Offset(x2 * u, y2 * u),
            1.8f * u, androidx.compose.ui.graphics.StrokeCap.Round)
        // The body with its cut corner
        line(3f, 3f, 14f, 3f); line(14f, 3f, 17f, 6f); line(17f, 6f, 17f, 17f); line(17f, 17f, 3f, 17f); line(3f, 17f, 3f, 3f)
        // The shutter and the label
        line(7f, 3f, 7f, 7f); line(7f, 7f, 13f, 7f); line(13f, 7f, 13f, 3f)
        line(6f, 17f, 6f, 11f); line(6f, 11f, 14f, 11f); line(14f, 11f, 14f, 17f)
    }
}

// Three joined dots
@Composable
private fun ShareIcon() {
    val color = androidx.compose.material3.LocalContentColor.current
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val u = size.width / 20f
        val left = androidx.compose.ui.geometry.Offset(5f * u, 10f * u)
        val top = androidx.compose.ui.geometry.Offset(15f * u, 4.5f * u)
        val bottom = androidx.compose.ui.geometry.Offset(15f * u, 15.5f * u)
        drawLine(color, left, top, 1.8f * u)
        drawLine(color, left, bottom, 1.8f * u)
        listOf(left, top, bottom).forEach { drawCircle(color, 2.8f * u, it) }
    }
}

// An arrow going up out of a tray (load a file) or down to a flat line (get a file), in the color of the button text
@Composable
private fun TrayIcon(up: Boolean) {
    val color = androidx.compose.material3.LocalContentColor.current
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val u = size.width / 24f
        // Both icons are measured from pictures and have the same line width
        val line = androidx.compose.ui.graphics.drawscope.Stroke(1.6f * u,
            cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        val shape = androidx.compose.ui.graphics.Path().apply {
            if (up) {
                moveTo(12f * u, 14.8f * u)
                lineTo(12f * u, 4.1f * u)
                moveTo(7.4f * u, 8.5f * u)
                lineTo(12f * u, 4.1f * u)
                lineTo(16.6f * u, 8.5f * u)
                // The tray, with a gap between its sides and the arrow
                moveTo(4f * u, 15.6f * u)
                lineTo(4f * u, 17.6f * u)
                quadraticBezierTo(4f * u, 20f * u, 6.4f * u, 20f * u)
                lineTo(17.6f * u, 20f * u)
                quadraticBezierTo(20f * u, 20f * u, 20f * u, 17.6f * u)
                lineTo(20f * u, 15.6f * u)
            } else {
                moveTo(12f * u, 3.9f * u)
                lineTo(12f * u, 15.8f * u)
                moveTo(7.2f * u, 11.1f * u)
                lineTo(12f * u, 15.8f * u)
                lineTo(16.8f * u, 11.1f * u)
                moveTo(4f * u, 20.1f * u)
                lineTo(20f * u, 20.1f * u)
            }
        }
        drawPath(shape, color, style = line)
    }
}

// The button itself grows upwards into the list of sizes: same width, only taller
@Composable
private fun TextSizeMenu(chosen: Int, enabled: Boolean, modifier: Modifier, choose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var width by remember { mutableStateOf(0) }
    Box(modifier.onSizeChanged { width = it.width }) {
        Pill("اندازهٔ متن", Modifier.fillMaxWidth(), enabled = enabled, padding = PaddingValues(horizontal = 4.dp)) { open = true }
        // Its foot lies on the button; a tap outside or the back key closes it. It never takes the
        // focus, so the keyboard stays while a box of the table is being written
        BackHandler(open) { open = false }
        if (open) Popup(Alignment.BottomCenter, onDismissRequest = { open = false },
                properties = PopupProperties(focusable = false)) {
            // Looks like the other menus of the app: framed, and the chosen row filled and ticked
            val shape = RoundedCornerShape(26.dp)
            val accent = Accent
            Column(Modifier.width(with(LocalDensity.current) { width.toDp() }).clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, frameColor, shape)
                    .padding(top = 6.dp)) {
                listOf("کوچک", "معمولی", "بزرگ").forEachIndexed { i, label ->
                    val on = i == chosen
                    Row(Modifier.padding(horizontal = 6.dp).fillMaxWidth().height(48.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (on) accent.copy(alpha = 0.16f) else Color.Transparent)
                            .selectable(on, role = Role.RadioButton) { choose(i); open = false }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        T(label, Modifier.weight(1f), size = 14, color = if (on) accent else Ink, lines = 1)
                        if (on) TickMark(accent, Modifier.size(16.dp))
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = SoftLine)
                Box(Modifier.fillMaxWidth().height(48.dp).clickable { open = false }, Alignment.Center) {
                    T("اندازهٔ متن", color = Ink)
                }
            }
        }
    }
}
