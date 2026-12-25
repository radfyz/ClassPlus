package com.example.classplus

import android.content.Context
import android.icu.util.Calendar
import android.icu.util.ULocale
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// One file of the question bank; year is the Persian year in which the school year starts
internal data class BankItem(val id: Long, val title: String, val kind: ExamFileKind, val year: Int,
                             val school: String, val subject: String, val grade: String, val chapter: String)

// A line of the page: a file added here, or one attached to an exam (item is null)
private class BankRow(val title: String, val kind: ExamFileKind, val year: Int, val school: String,
                    val subject: String, val grade: String, val chapter: String, val file: File, val item: BankItem?)

internal fun bankFiles(c: Context): List<File> = File(c.filesDir, "bankfiles").listFiles()?.toList() ?: emptyList()
private fun bankFile(c: Context, id: Long) = bankFiles(c).find { it.name.substringBeforeLast('.') == "$id" }

private fun loadBank(c: Context): List<BankItem> {
    val a = JSONArray(store(c).getString("bank", "[]"))
    return List(a.length()) { i ->
        val o = a.getJSONObject(i)
        BankItem(o.getLong("id"), o.getString("t"),
            if (o.getString("k") == ExamFileKind.KEY.code) ExamFileKind.KEY else ExamFileKind.QUESTIONS,
            o.getInt("y"), o.getString("s"), o.getString("u"), o.getString("g"), o.getString("c"))
    }
}

private fun saveBank(c: Context, list: List<BankItem>) {
    val a = JSONArray()
    list.forEach {
        a.put(JSONObject().put("id", it.id).put("t", it.title).put("k", it.kind.code).put("y", it.year)
            .put("s", it.school).put("u", it.subject).put("g", it.grade).put("c", it.chapter))
    }
    store(c).edit().putString("bank", a.toString()).apply()
}

// A renamed school keeps its files
internal fun renameBankSchool(c: Context, old: String, new: String) {
    val list = loadBank(c)
    if (list.any { it.school == old }) saveBank(c, list.map { if (it.school == old) it.copy(school = new) else it })
}

private fun entries(c: Context): List<BankRow> {
    val own = loadBank(c).mapNotNull { b ->
        bankFile(c, b.id)?.let { BankRow(b.title, b.kind, b.year, b.school, b.subject, b.grade, b.chapter, it, b) }
    }
    val exams = ClassDb.get(c).dao().allExams().flatMap { e ->
        ExamFileKind.values().mapNotNull { kind ->
            examFile(c, e.id, kind)?.let { BankRow(e.title, kind, yearOfDate(e.date), e.school, e.subject, "", "", it, null) }
        }
    }
    return (own + exams).sortedWith(compareByDescending<BankRow> { it.year }.thenByDescending { it.file.lastModified() })
}

private fun thisSchoolYear(): Int {
    val c = Calendar.getInstance(ULocale("fa_IR@calendar=persian"))
    return schoolYear(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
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
                       none: String = "همه", change: (V?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }, Modifier.border(1.dp, Line, RoundedCornerShape(16.dp))) {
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
    var query by remember { mutableStateOf("") }
    var year by remember { mutableStateOf<Int?>(null) }
    var school by remember { mutableStateOf<String?>(null) }
    var subject by remember { mutableStateOf<String?>(null) }
    var grade by remember { mutableStateOf<String?>(null) }
    var chapter by remember { mutableStateOf<String?>(null) }

    if (adding || editing != null) {
        BankForm(editing) { adding = false; editing = null; changes++ }
        return
    }
    val q = normalizeName(query)
    val shown = all.filter { e ->
        (year == null || e.year == year) && (school == null || e.school == school) &&
        (subject == null || e.subject == subject) && (grade == null || e.grade == grade) &&
        (chapter == null || e.chapter == chapter) &&
        (q.isEmpty() || normalizeName("${e.title} ${e.subject} ${e.chapter}").contains(q))
    }
    fun values(of: (BankRow) -> String) = all.map(of).filter { it.isNotEmpty() }.distinct().sorted()

    Column(Modifier.fillMaxSize()) {
        T("بانک سوال", Modifier.padding(16.dp), 19)
        SearchBox(query, "جستجوی عنوان، درس یا فصل") { query = it }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                Arrangement.spacedBy(8.dp)) {
            BankChoice("سال تحصیلی", year, all.map { it.year }.filter { it > 0 }.distinct(), ::yearName) { year = it }
            BankChoice("مدرسه", school, values { it.school }, { it }) { school = it }
            BankChoice("درس", subject, values { it.subject }, { it }) { subject = it }
            BankChoice("پایه", grade, values { it.grade }, { it }) { grade = it }
            BankChoice("فصل", chapter, values { it.chapter }, { it }) { chapter = it }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (shown.isEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T(if (all.isEmpty()) "هنوز فایلی در بانک نیست." else "فایلی با این مشخصات پیدا نشد.", color = Accent)
            } else LazyColumn {
                items(shown) { e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { openFile(context, e.file, "${e.title} - ${e.kind.title}") }
                                .padding(16.dp)) {
                            T(e.title)
                            T((listOf("${e.kind.title} (${e.file.extension.uppercase()})", e.subject, e.grade, e.chapter)
                                .filter { it.isNotEmpty() }).joinToString("، "), size = 12, color = Accent)
                            T(listOfNotNull(e.school.ifEmpty { null }, if (e.year > 0) yearName(e.year) else null,
                                if (e.item == null) "از دفتر نمره" else null).joinToString("، "), size = 11, color = Color.Gray)
                        }
                        TextButton({ shareFile(context, e.file, "${e.title} - ${e.kind.title}") }) { T("ارسال", size = 12) }
                        // Files of exams are changed from the exam itself
                        e.item?.let { item ->
                            EditButton { editing = item }
                            TrashButton { deleting = e }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = SoftLine)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(10.dp)) {
            Pill("بستن", Modifier.weight(1f), onClick = close)
            Pill("فایل جدید", Modifier.weight(1f)) { adding = true }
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

@Composable
private fun BankForm(old: BankItem?, done: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(old?.title ?: "") }
    var kind by remember { mutableStateOf(old?.kind ?: ExamFileKind.QUESTIONS) }
    var year by remember { mutableStateOf(old?.year ?: thisSchoolYear()) }
    var school by remember { mutableStateOf(old?.school ?: "") }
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
            Pill(if (current == null) "انتخاب فایل" else "فایل ${current.extension.uppercase()} انتخاب شد؛ تعویض",
                Modifier.fillMaxWidth(), !busy) { pick.launch(PICKER_TYPES) }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                ExamFileKind.values().forEach { k ->
                    Row(Modifier.clickable { kind = k }, verticalAlignment = Alignment.CenterVertically) {
                        RadioDot(kind == k) { kind = k }
                        T(k.title)
                    }
                }
            }
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { T("عنوان") }, singleLine = true)
            val thisYear = remember { thisSchoolYear() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BankChoice("سال تحصیلی", year, (thisYear downTo thisYear - 9).toList(), ::yearName, "سال جاری") {
                    year = it ?: thisYear
                }
                BankChoice("مدرسه", school.ifEmpty { null }, loadNames(context, "schools"), { it }, "بدون مدرسه") {
                    school = it ?: ""
                }
            }
            OutlinedTextField(subject, { subject = it }, Modifier.fillMaxWidth(), label = { T("درس") }, singleLine = true)
            OutlinedTextField(grade, { grade = it }, Modifier.fillMaxWidth(), label = { T("پایه") }, singleLine = true)
            OutlinedTextField(chapter, { chapter = it }, Modifier.fillMaxWidth(), label = { T("فصل") }, singleLine = true)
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
                    val item = BankItem(id, title.trim(), kind, year, school, subject.trim(), grade.trim(), chapter.trim())
                    val list = loadBank(context)
                    saveBank(context, if (old == null) list + item else list.map { if (it.id == id) item else it })
                    done()
                } else Toast.makeText(context, "فایل ذخیره نشد.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
