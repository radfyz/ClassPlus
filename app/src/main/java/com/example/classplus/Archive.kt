package com.example.classplus

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// A kept copy of a lesson plan: of one class and school year, or a plan put aside by hand.
// It holds everything itself, so later changes to the plan do not touch it.
private data class Archived(val id: String, val shelved: Boolean, val year: Int, val school: String,
                            val className: String, val plan: Plan, val done: Set<Long>)

private const val ARCHIVE = "archive"
private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

private fun loadArchive(c: Context): List<Archived> {
    val a = JSONArray(store(c).getString(ARCHIVE, "[]") ?: "[]")
    return List(a.length()) { i ->
        val o = a.getJSONObject(i)
        val done = o.getJSONArray("done")
        Archived(o.getString("id"), o.getBoolean("shelved"), o.getInt("year"), o.getString("school"),
            o.getString("class"), planFromJson(o.getJSONObject("plan")),
            List(done.length()) { done.getLong(it) }.toSet())
    }
}

private fun saveArchive(c: Context, list: List<Archived>) {
    val a = JSONArray()
    list.forEach {
        a.put(JSONObject().put("id", it.id).put("shelved", it.shelved).put("year", it.year).put("school", it.school)
            .put("class", it.className).put("plan", planToJson(it.plan)).put("done", JSONArray(it.done.toList())))
    }
    store(c).edit().putString(ARCHIVE, a.toString()).apply()
}

private fun yearly(c: Context, year: Int, school: String, className: String): Archived? {
    val plan = planOf(c, school, className)?.withEarly(c, year) ?: return null
    return Archived("$year\u001F$school\u001F$className", false, year, school, className, plan,
        planDone(c, school, className, year))
}

private fun classes(c: Context) = loadNames(c, "schools").flatMap { school ->
    loadNames(c, "classes:$school").map { school to it }
}

// Copies last year's plans once, for the classes that have ticks in that year
fun archiveLastYear(c: Context) {
    val year = yearOfDate(todayDate()) - 1
    val old = loadArchive(c)
    val ids = old.map { it.id }.toSet()
    val added = classes(c).filter { (school, cls) -> planDone(c, school, cls, year).isNotEmpty() }
        .mapNotNull { (school, cls) -> yearly(c, year, school, cls) }.filter { it.id !in ids }
    if (added.isNotEmpty()) saveArchive(c, old + added)
}

// Copies this year's plans of all classes, replacing an earlier copy of this year
private fun archiveNow(c: Context): Int {
    val year = yearOfDate(todayDate())
    val added = classes(c).mapNotNull { (school, cls) -> yearly(c, year, school, cls) }
    val ids = added.map { it.id }.toSet()
    saveArchive(c, loadArchive(c).filter { it.id !in ids } + added)
    return added.size
}

// Every newly made yearly plan gets its own copy in the archive, where its Excel file can be taken
internal fun archiveMade(c: Context, plan: Plan, school: String, className: String, year: Int) {
    val entry = Archived("made${plan.id}", false, year, school, className, plan, emptySet())
    saveArchive(c, loadArchive(c).filter { it.id != entry.id } + entry)
}

// A new plan is filled in after it is made, so its copy follows the edits of that school year.
// A copy that was deleted from the archive stays deleted.
internal fun refreshMade(c: Context, plan: Plan, year: Int) {
    val all = loadArchive(c)
    val id = "made${plan.id}"
    if (all.none { it.id == id && it.year == year }) return
    saveArchive(c, all.map {
        if (it.id == id) it.copy(plan = plan, done = planDone(c, it.school, it.className, year)) else it
    })
}

// Takes a plan out of the list and keeps it; classes that use it have no plan until it is brought back
internal fun shelvePlan(c: Context, id: Long) {
    val plan = loadPlans(c).find { it.id == id } ?: return
    val entry = Archived("shelf$id", true, yearOfDate(todayDate()), "", "", plan, emptySet())
    saveArchive(c, loadArchive(c).filter { it.id != entry.id } + entry)
    savePlans(c, loadPlans(c).filter { it.id != id })
}

@Composable
internal fun ArchiveButton(onClick: () -> Unit) =
    IconButton(onClick, Modifier.semantics { contentDescription = "انتقال به آرشیو" }) {
        // A box with a lid and a handle slot
        Canvas(Modifier.size(20.dp)) {
            val u = size.width / 24f
            val style = Stroke(2.1f * u, cap = StrokeCap.Round)
            drawRect(Accent, Offset(3f * u, 4f * u), Size(18f * u, 5f * u), style = style)
            drawRect(Accent, Offset(4.5f * u, 9f * u), Size(15f * u, 11f * u), style = style)
            drawLine(Accent, Offset(9.5f * u, 13f * u), Offset(14.5f * u, 13f * u), 2.1f * u, StrokeCap.Round)
        }
    }

private fun hours(p: Plan) = if (p.alt != 0) "۳ ساعت (یک‌درمیان)" else "${faNumber(p.perWeek)} جلسه در هفته"

private fun progress(a: Archived): Int {
    val lessons = a.plan.items.filter { !it.exam && it.title.isNotBlank() }
    return if (lessons.isEmpty()) 0 else lessons.count { it.id in a.done } * 100 / lessons.size
}

private fun earlyOf(p: Plan): IntRange =
    p.items.filter { it.id < 0 }.minOfOrNull { earlyWeekOf(it.id) }?.let { it..3 } ?: IntRange.EMPTY

// The same columns the import reads, so the file can be loaded again as a new plan
private fun planExcel(c: Context, a: Archived): File {
    val p = a.plan
    val items = p.items.associateBy { it.id }
    val rows = mutableListOf(listOf("ماه", "هفته", "جلسه", "صفحات/ فصل‌ها", "عناوین درس", "مثال/ تمرین", "آزمون", "تدریس‌شده"))
    fun add(month: String, week: Int, n: Int, id: Long) {
        val item = items[id]
        rows.add(listOf(month, WEEKS[week], "${n + 1}", item?.pages ?: "", item?.title ?: "", item?.solved ?: "",
            if (item?.exam == true) "بله" else "", if (id in a.done) "✓" else ""))
    }
    for (w in earlyOf(p)) for (n in 0 until p.sessions(w)) add("شهریور", w, n, earlyId(w, n))
    MONTHS.forEachIndexed { m, month ->
        if (m < MONTHS.lastIndex || p.khordad || p.items.any { it.id / 100 == m.toLong() })
            for (w in WEEKS.indices) for (n in 0 until p.sessions(w)) add(month, w, n, slot(m, w, n))
    }
    fun safe(s: String) = s.filter { it >= ' ' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    val data = rows.joinToString("") { row ->
        "<row>" + row.joinToString("") { "<c t=\"inlineStr\"><is><t>${safe(it)}</t></is></c>" } + "</row>"
    }
    val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    val pack = "http://schemas.openxmlformats.org/package/2006"
    val type = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    val parts = mapOf(
        "[Content_Types].xml" to "<Types xmlns=\"$pack/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"$type.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"$type.worksheet+xml\"/></Types>",
        "_rels/.rels" to "<Relationships xmlns=\"$pack/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
        "xl/workbook.xml" to "<workbook xmlns=\"$main\" xmlns:r=\"$rel\"><sheets><sheet name=\"Plan\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
        "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"$pack/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
        "xl/worksheets/sheet1.xml" to "<worksheet xmlns=\"$main\"><sheetViews><sheetView workbookViewId=\"0\" rightToLeft=\"1\"/></sheetViews><cols><col min=\"4\" max=\"6\" width=\"28\" customWidth=\"1\"/></cols><sheetData>$data</sheetData></worksheet>")
    val file = File(File(c.cacheDir, "share").apply { mkdirs() }, "lesson-plan.xlsx")
    ZipOutputStream(file.outputStream()).use { zip ->
        parts.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) }
    }
    return file
}

private fun export(c: Context, a: Archived, excel: Boolean) =
    if (excel) planExcel(c, a) else makePlanPdf(c, a.plan, a.school, earlyOf(a.plan))

@Composable
private fun Chips(labels: List<String>, chosen: String?, choose: (String?) -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (listOf<String?>(null) + labels).forEach { label ->
            Box(Modifier.clip(RoundedCornerShape(10.dp))
                .background(if (label == chosen) ButtonFill else Color.Transparent)
                .border(1.dp, if (label == chosen) Ink else Line, RoundedCornerShape(10.dp))
                .clickable { choose(label) }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                T(label ?: "همه", size = 12)
            }
        }
    }

// `current` is the plan of the chosen class, which can be put aside from here
@Composable
internal fun PlanArchive(current: Plan?, changed: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val all = remember(version) { loadArchive(context) }
    var shelved by remember { mutableStateOf(false) }
    var year by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf<Archived?>(null) }
    var deleting by remember { mutableStateOf<Archived?>(null) }
    var shelving by remember { mutableStateOf(false) }
    // The entry and format being exported; kept while the system window for saving is open
    var chosen by rememberSaveable { mutableStateOf("") }
    var excel by rememberSaveable { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    fun say(text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_LONG).show()
    fun write(uri: Uri?) {
        if (uri == null) return
        val done = runCatching {
            val file = export(context, loadArchive(context).first { it.id == chosen }, excel)
            context.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        }.isSuccess
        say(if (done) "فایل ذخیره شد." else "فایل ذخیره نشد.")
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { write(it) }
    val saveExcel = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(XLSX)) { write(it) }

    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = PageBg, contentColor = Ink) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                T("آرشیو طرح درس", Modifier.fillMaxWidth().padding(bottom = 8.dp).wrapContentWidth(), 19)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "سال‌ها", true to "کنار گذاشته‌ها").forEach { (value, label) ->
                        Pill((if (shelved == value) "● " else "") + label, Modifier.weight(1f)) {
                            shelved = value; year = null; name = null
                        }
                    }
                }
                val kind = all.filter { it.shelved == shelved }
                fun yearName(y: Int) = "${faNumber(shownYear(y))}–${faNumber(shownYear(y) + 1)}"
                if (kind.isNotEmpty()) {
                    Chips(kind.map { yearName(it.year) }.distinct(), year) { year = it }
                    Chips(kind.map { it.plan.name }.distinct(), name) { name = it }
                }
                val list = kind.filter { (year == null || yearName(it.year) == year) && (name == null || it.plan.name == name) }
                    .sortedByDescending { it.year }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    if (list.isEmpty()) T("هنوز چیزی در این بخش نیست.", Modifier.padding(24.dp), color = Accent)
                    list.forEach { a ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            .border(1.dp, Line, RoundedCornerShape(12.dp)).padding(10.dp)) {
                            T(a.plan.name, size = 15)
                            T("سال ${yearName(a.year)}، ${hours(a.plan)}", size = 12, color = Accent)
                            if (!shelved && a.school.isNotEmpty()) T("${shortSchool(a.school)}، ${a.className}، پیشرفت ${faNumber(progress(a))}٪",
                                size = 12, color = Accent)
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                TextButton({ viewing = a }) { T("مشاهده", size = 13) }
                                TextButton({ chosen = a.id; excel = false; asking = true }) { T("PDF", size = 13) }
                                TextButton({ chosen = a.id; excel = true; asking = true }) { T("xlsx", size = 13) }
                                TextButton({
                                    savePlans(context, loadPlans(context) + a.plan.copy(id = System.currentTimeMillis(),
                                        name = a.plan.name + " (کپی)", items = a.plan.items.filter { it.id > 0 }))
                                    changed()
                                    say("کپی به فهرست طرح‌ها اضافه شد.")
                                }) { T("کپی برای امسال", size = 13) }
                                if (shelved) TextButton({
                                    savePlans(context, loadPlans(context) + a.plan)
                                    saveArchive(context, all.filter { it.id != a.id })
                                    version++
                                    changed()
                                }) { T("برگرداندن", size = 13) }
                                TextButton({ deleting = a }) { T("حذف", size = 13, color = Color.Red) }
                            }
                        }
                    }
                }
                if (!shelved) Pill("بایگانی همین حالا (همهٔ کلاس‌ها)", Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    val count = archiveNow(context)
                    version++
                    say(if (count == 0) "کلاسی با طرح درس پیدا نشد." else "طرح درس ${faNumber(count)} کلاس بایگانی شد.")
                } else if (current != null) Pill("انتقال «${current.name}» به آرشیو",
                    Modifier.fillMaxWidth().padding(vertical = 4.dp)) { shelving = true }
                Pill("بستن", Modifier.fillMaxWidth(), onClick = close)
            }
        }
    }

    if (shelving && current != null) ConfirmDialog("«${current.name}» از فهرست طرح‌ها به آرشیو برود؟", { shelving = false }) {
        shelvePlan(context, current.id)
        shelving = false
        version++
        changed()
    }
    deleting?.let { a ->
        ConfirmDialog("«${a.plan.name}» برای همیشه از آرشیو حذف شود؟", { deleting = null }) {
            saveArchive(context, all.filter { it.id != a.id })
            deleting = null
            version++
        }
    }
    viewing?.let { a ->
        AlertDialog(
            onDismissRequest = { viewing = null },
            title = { T(a.plan.name, size = 17) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (a.plan.items.isEmpty()) T("این طرح خالی است.")
                    a.plan.items.sortedBy { it.id }.forEach {
                        T(whenText(it) + if (it.id in a.done) " ✓" else "", size = 11, color = Accent)
                        T(listOf(it.title, it.pages).filter(String::isNotBlank).joinToString("، "),
                            Modifier.padding(bottom = 8.dp), 13)
                    }
                }
            },
            confirmButton = { CancelButton { viewing = null } }
        )
    }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { T(if (excel) "خروجی اکسل" else "خروجی PDF", size = 17) },
        text = {
            Column {
                Pill("ذخیره در گوشی/ کارت حافظه", Modifier.fillMaxWidth()) {
                    asking = false
                    if (excel) saveExcel.launch("lesson-plan.xlsx") else savePdf.launch("lesson-plan.pdf")
                }
                Spacer(Modifier.height(8.dp))
                Pill("اشتراک‌گذاری", Modifier.fillMaxWidth()) {
                    asking = false
                    all.find { it.id == chosen }?.let {
                        sendFile(context, export(context, it, excel), if (excel) XLSX else "application/pdf", "اشتراک‌گذاری طرح درس")
                    }
                }
            }
        },
        confirmButton = { CancelButton { asking = false } }
    )
}
