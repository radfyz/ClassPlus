package com.example.classplus

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.sp
import android.content.Context
import android.icu.util.Calendar
import android.icu.util.ULocale
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// One file of the question bank; year is the Persian year in which the school year starts
internal data class BankItem(val id: Long, val title: String, val kind: ExamFileKind, val year: Int,
                             val school: String, val subject: String, val grade: String, val chapter: String,
                             val cls: String = "")

// A line of the page: a file added here, or one attached to an exam (item is null)
private class BankRow(val title: String, val kind: ExamFileKind, val year: Int, val school: String,
                    val subject: String, val grade: String, val chapter: String, val file: File, val item: BankItem?,
                    val cls: String, val exam: ExamRow? = null)

internal fun bankFiles(c: Context): List<File> = File(c.filesDir, "bankfiles").listFiles()?.toList() ?: emptyList()
private fun bankFile(c: Context, id: Long) = bankFiles(c).find { it.name.substringBeforeLast('.') == "$id" }

private fun loadBank(c: Context): List<BankItem> {
    val a = JSONArray(store(c).getString("bank", "[]"))
    return List(a.length()) { i ->
        val o = a.getJSONObject(i)
        BankItem(o.getLong("id"), o.getString("t"),
            if (o.getString("k") == ExamFileKind.KEY.code) ExamFileKind.KEY else ExamFileKind.QUESTIONS,
            o.getInt("y"), o.getString("s"), o.getString("u"), o.getString("g"), o.getString("c"),
            o.optString("l"))
    }
}

private fun saveBank(c: Context, list: List<BankItem>) {
    val a = JSONArray()
    list.forEach {
        a.put(JSONObject().put("id", it.id).put("t", it.title).put("k", it.kind.code).put("y", it.year)
            .put("s", it.school).put("u", it.subject).put("g", it.grade).put("c", it.chapter).put("l", it.cls))
    }
    store(c).edit().putString("bank", a.toString()).apply()
}

// A renamed school keeps its files
internal fun renameBankSchool(c: Context, old: String, new: String) {
    val list = loadBank(c)
    if (list.any { it.school == old }) saveBank(c, list.map { if (it.school == old) it.copy(school = new) else it })
}

// A renamed class keeps its files
internal fun renameBankClass(c: Context, school: String, old: String, new: String) {
    val list = loadBank(c)
    fun match(b: BankItem) = b.school == school && b.cls == old
    if (list.any(::match)) saveBank(c, list.map { if (match(it)) it.copy(cls = new) else it })
}

private fun entries(c: Context): List<BankRow> {
    val own = loadBank(c).mapNotNull { b ->
        bankFile(c, b.id)?.let { BankRow(b.title, b.kind, b.year, b.school, b.subject, b.grade, b.chapter, it, b, b.cls) }
    }
    val exams = ClassDb.get(c).dao().allExams().flatMap { e ->
        ExamFileKind.values().mapNotNull { kind ->
            examFile(c, e.id, kind)?.let { BankRow(e.title, kind, yearOfDate(e.date), e.school, e.subject, "", "", it, null, e.cls, e) }
        }
    }
    return (own + exams).sortedWith(compareByDescending<BankRow> { it.year }.thenByDescending { it.file.lastModified() })
}

private fun thisSchoolYear(): Int {
    val c = Calendar.getInstance(ULocale("fa_IR@calendar=persian"))
    return schoolYear(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
}

private fun yearName(year: Int) = "${faNumber(shownYear(year))} تا ${faNumber(shownYear(year) + 1)}"

// Question cards: a card with a question mark, another behind it
@Composable
internal fun BankIcon(color: Color = Ink) {
    Canvas(Modifier.size(22.dp)) {
        val cards = PathParser().parsePathString(
            "M8 3h11a2 2 0 0 1 2 2v11M5 7h10a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z" +
            "M7.7 11a2.4 2.4 0 1 1 3.4 2.2c-0.8 0.4-1.1 0.9-1.1 1.8M10 17.600v0.1"
        ).toPath()
        scale(size.width / 24f, pivot = Offset.Zero) {
            drawPath(cards, color, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

// A rounded button showing one choice, with its menu
@Composable
private fun <V> BankChoice(label: String, value: V?, options: List<V>, name: (V) -> String,
                       modifier: Modifier = Modifier, none: String = "همه", change: (V?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton({ open = true }, Modifier.fillMaxWidth().border(1.dp, Line, RoundedCornerShape(16.dp))) {
            T(if (value == null) "$label ▼" else "${name(value)} ▼", size = 13, color = if (value == null) Accent else Ink)
        }
        DropdownMenu(open, { open = false }) {
            MenuItem(text = { T(none) }, selected = value == null, onClick = { open = false; change(null) })
            options.forEach { option ->
                MenuItem(text = { T(name(option)) }, selected = option == value,
                    onClick = { open = false; change(option) })
            }
        }
    }
}

@Composable
internal fun QuestionBank(close: () -> Unit) {
    val context = LocalContext.current
    var changes by remember { mutableStateOf(0) }
    val all = remember(changes) { entries(context) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<BankItem?>(null) }
    var deleting by remember { mutableStateOf<BankRow?>(null) }
    var changingExam by remember { mutableStateOf<Exam?>(null) }
    var query by remember { mutableStateOf("") }
    var year by remember { mutableStateOf<Int?>(null) }
    var school by remember { mutableStateOf<String?>(null) }
    var cls by remember { mutableStateOf<String?>(null) }
    var subject by remember { mutableStateOf<String?>(null) }
    var grade by remember { mutableStateOf<String?>(null) }
    var chapter by remember { mutableStateOf<String?>(null) }
    var filtering by remember { mutableStateOf(false) }

    if (adding || editing != null) {
        BankForm(editing) { adding = false; editing = null; changes++ }
        return
    }
    // The pencil of an exam's file opens the exam's own form
    changingExam?.let { old ->
        NewExam(old, cancel = { changingExam = null }) { new ->
            if (new != old) editExam(context, new)
            changingExam = null
            changes++
        }
        return
    }
    val q = normalizeName(query)
    val shown = all.filter { e ->
        (year == null || e.year == year) && (school == null || e.school == school) &&
        (cls == null || e.cls == cls) && (subject == null || e.subject == subject) && (grade == null || e.grade == grade) &&
        (chapter == null || e.chapter == chapter) &&
        (q.isEmpty() || normalizeName("${e.title} ${e.subject} ${e.chapter}").contains(q))
    }
    fun values(of: (BankRow) -> String) = all.map(of).filter { it.isNotEmpty() }.distinct().sorted()

    Column(Modifier.fillMaxSize()) {
        T("بانک سوال", Modifier.padding(16.dp), 19)
        // The filter and the new-file button live inside the search box; the filters open inside it too
        val filtered = listOf(year, school, cls, subject, grade, chapter).any { it != null }
        SearchBox(query, "جستجوی عنوان، درس یا فصل", height = 48, trailing = {
            Box {
                IconButton({ filtering = !filtering }) {
                    // Smaller than the touch area, so the circle stays inside the search box
                    Box(Modifier.size(36.dp).background(if (filtering) Accent else Color.Transparent, CircleShape),
                            Alignment.Center) {
                        SortIcon("فیلتر", if (filtering) PageBg else Accent)
                    }
                }
                // A dot shows that a filter is on, even while the filters are closed
                if (filtered && !filtering)
                    Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(7.dp).background(Accent, CircleShape))
            }
            IconButton({ adding = true }) {
                val color = Accent
                Canvas(Modifier.size(22.dp).semantics { contentDescription = "فایل جدید" }) {
                    val w = 1.8.dp.toPx()
                    drawLine(color, Offset(size.width * 0.5f, size.height * 0.15f),
                        Offset(size.width * 0.5f, size.height * 0.85f), w, StrokeCap.Round)
                    drawLine(color, Offset(size.width * 0.15f, size.height * 0.5f),
                        Offset(size.width * 0.85f, size.height * 0.5f), w, StrokeCap.Round)
                }
            }
        }, below = {
            if (filtering) Column(Modifier.fillMaxWidth().padding(8.dp), Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BankChoice("سال تحصیلی", year, all.map { it.year }.filter { it > 0 }.distinct(), ::yearName,
                        Modifier.weight(1f)) { year = it }
                    BankChoice("مدرسه", school, values { it.school }, { it }, Modifier.weight(1f)) { school = it; cls = null }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BankChoice("پایه", grade, values { it.grade }, { it }, Modifier.weight(1f)) { grade = it }
                    // Only the classes of the chosen school, when there is one
                    BankChoice("کلاس", cls, all.filter { school == null || it.school == school }.map { it.cls }
                        .filter { it.isNotEmpty() }.distinct().sorted(), { it }, Modifier.weight(1f)) { cls = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BankChoice("درس", subject, values { it.subject }, { it }, Modifier.weight(1f)) { subject = it }
                    BankChoice("فصل", chapter, values { it.chapter }, { it }, Modifier.weight(1f)) { chapter = it }
                }
            }
        }) { query = it }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (shown.isEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T(if (all.isEmpty()) "هنوز فایلی در بانک نیست. با ＋ اضافه کنید." else "فایلی با این مشخصات پیدا نشد.", color = Accent)
            } else LazyColumn {
                items(shown) { e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { openFile(context, e.file, "${e.title} - ${e.kind.title}") }
                                .padding(16.dp)) {
                            T(e.title)
                            T((listOf("${e.kind.title} (${e.file.extension.uppercase()})", e.subject, e.grade, e.chapter)
                                .filter { it.isNotEmpty() }).joinToString("، "), size = 12, color = Accent)
                            T(listOfNotNull(e.school.ifEmpty { null }, e.cls.ifEmpty { null }, if (e.year > 0) yearName(e.year) else null,
                                if (e.item == null) "از دفتر نمره" else null).joinToString("، "), size = 11, color = Color.Gray)
                        }
                        ShareButton { shareFile(context, e.file, "${e.title} - ${e.kind.title}") }
                        // Files of exams are changed in the exam form, and can't be deleted from here
                        EditButton {
                            val x = e.exam
                            if (x == null) editing = e.item
                            else changingExam = Exam(x.id, x.title, x.subject, x.date, x.max,
                                ClassDb.get(context).dao().scores(x.id).associate { it.code to it.value })
                        }
                        TrashButton(e.item != null) { deleting = e }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = SoftLine)
                }
            }
        }
    }
    deleting?.let { e ->
        ConfirmDialog("فایل «${e.title}» از بانک سوال حذف شود؟", { deleting = null }) {
            saveBank(context, loadBank(context).filter { it.id != e.item?.id })
            e.file.delete()
            changes++
        }
    }
}

// A box for typing with its hint always on the border, shaped like the boxes of subject and grade
@Composable
private fun HintField(label: String, value: String, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        BasicTextField(
            value, change,
            Modifier.fillMaxWidth().border(0.5.dp, SoftLine, shape).semantics { contentDescription = label }.padding(14.dp),
            singleLine = true,
            textStyle = TextStyle(color = Ink, fontFamily = Vazir, fontSize = 15.sp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            cursorBrush = SolidColor(Accent)
        )
        FloatingHint(label)
    }
}

@Composable
private fun BankForm(old: BankItem?, done: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(old?.title ?: "") }
    var kind by remember { mutableStateOf(old?.kind ?: ExamFileKind.QUESTIONS) }
    var year by remember { mutableStateOf(old?.year ?: thisSchoolYear()) }
    var school by remember { mutableStateOf(old?.school ?: "") }
    var cls by remember { mutableStateOf(old?.cls ?: "") }
    var subject by remember { mutableStateOf(old?.subject ?: "") }
    var grade by remember { mutableStateOf(old?.grade ?: "") }
    var chapter by remember { mutableStateOf(old?.chapter ?: "") }
    // A newly chosen file waits in the cache until the form is confirmed
    var chosen by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    val current = chosen ?: old?.let { bankFile(context, it.id) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            busy = true
            val file = runCatching { withContext(Dispatchers.IO) { copyPicked(context, uri) } }.getOrNull()
            if (file != null) chosen = file
            else Toast.makeText(context, "فایل خوانده نشد. PDF، عکس، پاورپوینت یا Word انتخاب کنید.", Toast.LENGTH_LONG).show()
            busy = false
        }
    }
    BackHandler { done() }
    Column(Modifier.fillMaxSize().padding(12.dp), Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            T(if (old == null) "فایل جدید" else "ویرایش فایل", size = 19)
            // The solid button, like the one that opens the form of a new plan
            Button({ pick.launch(PICKER_TYPES) }, Modifier.fillMaxWidth().height(48.dp), enabled = !busy,
                    colors = solidButtonColors()) {
                T(if (current == null) "انتخاب فایل" else "فایل ${current.extension.uppercase()} انتخاب شد؛ تعویض",
                    color = if (Look.light) Color.White else Color.Black)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                ExamFileKind.values().forEach { k ->
                    Row(Modifier.clickable { kind = k }, verticalAlignment = Alignment.CenterVertically) {
                        RadioDot(kind == k) { kind = k }
                        T(k.title)
                    }
                }
            }
            HintField("عنوان", title) { title = it }
            val thisYear = remember { thisSchoolYear() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BankChoice("سال تحصیلی", year, (thisYear downTo thisYear - 9).toList(), ::yearName, Modifier.weight(1f), "سال جاری") {
                    year = it ?: thisYear
                }
                BankChoice("مدرسه", school.ifEmpty { null }, loadNames(context, "schools"), { it }, Modifier.weight(1f), "بدون مدرسه") {
                    if (school != (it ?: "")) cls = ""
                    school = it ?: ""
                }
                BankChoice("کلاس", cls.ifEmpty { null },
                    if (school.isEmpty()) emptyList() else loadNames(context, "classes:$school"), { it }, Modifier.weight(1f), "بدون کلاس") {
                    cls = it ?: ""
                }
            }
            ChoiceField("درس", subject, SUBJECTS) { subject = it }
            ChoiceField("پایه", grade, GRADES) { grade = it }
            HintField("فصل", chapter) { chapter = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconPill(false, Modifier.weight(1f), onClick = done)
            IconPill(true, Modifier.weight(1f), title.isNotBlank() && current != null && !busy) {
                val id = old?.id ?: System.currentTimeMillis()
                val saved = runCatching {
                    chosen?.let { source ->
                        val folder = File(context.filesDir, "bankfiles").apply { mkdirs() }
                        // The old file goes only after the new one is safely written
                        val previous = bankFile(context, id)
                        val temp = source.copyTo(File(folder, "new.tmp"), overwrite = true)
                        previous?.delete()
                        check(temp.renameTo(File(folder, "$id.${source.extension}")))
                    }
                }.isSuccess
                if (saved) {
                    val item = BankItem(id, title.trim(), kind, year, school, subject.trim(), grade.trim(), chapter.trim(), cls)
                    val list = loadBank(context)
                    saveBank(context, if (old == null) list + item else list.map { if (it.id == id) item else it })
                    done()
                } else Toast.makeText(context, "فایل ذخیره نشد.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
