package com.example.classplus

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
data class PlanItem(val id: Long, val title: String, val pages: String, val solved: String)
data class Plan(val id: Long, val name: String, val items: List<PlanItem>)

fun planOfKey(school: String, className: String) = "planOf:$school\u001F$className"
fun planDoneKey(school: String, className: String) = "planDone:$school\u001F$className"

fun loadPlans(c: Context): List<Plan> {
    val a = JSONArray(store(c).getString("plans", "[]"))
    return List(a.length()) { i ->
        val p = a.getJSONObject(i)
        val items = p.getJSONArray("items")
        Plan(p.getLong("id"), p.getString("name"), List(items.length()) { j ->
            val o = items.getJSONObject(j)
            PlanItem(o.getLong("id"), o.getString("t"), o.getString("p"), o.getString("s"))
        })
    }
}

private fun savePlans(c: Context, plans: List<Plan>) {
    val a = JSONArray()
    plans.forEach { p ->
        val items = JSONArray()
        p.items.forEach { items.put(JSONObject().put("id", it.id).put("t", it.title).put("p", it.pages).put("s", it.solved)) }
        a.put(JSONObject().put("id", p.id).put("name", p.name).put("items", items))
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

// Saving the topics of a session ticks the plan sessions with the same title
fun tickPlan(c: Context, school: String, className: String, titles: List<String>) {
    val plan = planOf(c, school, className) ?: return
    val names = titles.map { normalizeName(it) }.filter { it.isNotEmpty() }.toSet()
    val taught = plan.items.filter { normalizeName(it.title) in names }.map { it.id }
    setPlanDone(c, school, className, planDone(c, school, className) + taught)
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

    fun use(id: Long) { store(context).edit().putString(planOfKey(school, className), id.toString()).apply() }
    fun update(p: Plan) { savePlans(context, loadPlans(context).map { if (it.id == p.id) p else it }); changes++ }

    Column(Modifier.fillMaxSize()) {
        PageHeader("طرح درس سالانه", selection, history)
        if (ready) Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Pill(plan?.name ?: "انتخاب یا ساخت طرح درس", Modifier.fillMaxWidth()) { choosing = true }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (plan == null) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T(if (ready) "برای این کلاس هنوز طرح درسی انتخاب نشده است" else "ابتدا مدرسه و کلاس را انتخاب کنید", color = Accent)
            } else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                itemsIndexed(plan.items, key = { _, it -> it.id }) { i, item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { editing = item }) {
                            T("جلسه ${faNumber(i + 1)}: ${item.title}")
                            if (item.pages.isNotBlank()) T("صفحه: ${item.pages}", size = 12, color = Accent)
                        }
                        Box(Modifier.size(44.dp).clickable {
                            setPlanDone(context, school, className, if (item.id in done) done - item.id else done + item.id)
                            changes++
                        }, Alignment.Center) { TickBox(item.id in done) }
                    }
                    HorizontalDivider(color = SoftLine)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("+ جلسه", Modifier.weight(1f), enabled = plan != null) {
                editing = PlanItem(System.currentTimeMillis(), "", "", "")
            }
            Pill("بستن", Modifier.weight(1f), onClick = close)
        }
    }

    if (choosing) {
        var name by remember { mutableStateOf("") }
        fun create(items: List<PlanItem>) {
            val p = Plan(System.currentTimeMillis(), name.trim(), items)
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
                    OutlinedTextField(name, { name = it }, label = { T("نام طرح جدید") }, singleLine = true)
                    TextButton({ create(emptyList()) }, enabled = name.isNotBlank()) { T("ساخت طرح خالی", size = 13) }
                    if (plan != null) {
                        TextButton({ create(plan.items) }, enabled = name.isNotBlank()) { T("کپی از طرح فعلی", size = 13) }
                        TextButton({ update(plan.copy(name = name.trim())); choosing = false }, enabled = name.isNotBlank()) { T("تغییر نام طرح فعلی", size = 13) }
                        TextButton({ choosing = false; deleting = true }) { T("حذف طرح فعلی", size = 13) }
                    }
                }
            },
            confirmButton = { CancelButton { choosing = false } }
        )
    }
    if (deleting && plan != null) ConfirmDialog("طرح «${plan.name}» برای همهٔ کلاس‌ها حذف شود؟", { deleting = false }) {
        savePlans(context, loadPlans(context).filter { it.id != plan.id })
        deleting = false; changes++
    }
    if (plan != null) editing?.let { item ->
        var title by remember(item.id) { mutableStateOf(item.title) }
        var pages by remember(item.id) { mutableStateOf(item.pages) }
        var solved by remember(item.id) { mutableStateOf(item.solved) }
        val exists = plan.items.any { it.id == item.id }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { T("جلسهٔ طرح درس", size = 17) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(title, { title = it }, label = { T("مبحث") })
                    OutlinedTextField(pages, { pages = it }, label = { T("صفحهٔ کتاب یا جزوه") })
                    OutlinedTextField(solved, { solved = it }, label = { T("مثال‌ها، فعالیت‌ها و تمرین‌ها") })
                    if (exists) TextButton({ update(plan.copy(items = plan.items.filter { it.id != item.id })); editing = null }) {
                        T("حذف این جلسه", size = 13)
                    }
                }
            },
            confirmButton = {
                SaveButton(title.isNotBlank()) {
                    val new = PlanItem(item.id, title.trim(), pages.trim(), solved.trim())
                    update(plan.copy(items = if (exists) plan.items.map { if (it.id == item.id) new else it } else plan.items + new))
                    editing = null
                }
            },
            dismissButton = { CancelButton { editing = null } }
        )
    }
}
