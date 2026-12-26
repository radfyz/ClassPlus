package com.example.classplus

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import java.io.File

// Official score allocation of the physics books, school year 1404-1405.
// A row is "chapter;theory;activity;note". In a table without the two parts, theory is the whole score.
private class BaremExam(val title: String, val split: Boolean, val rows: List<List<String>>)
private class BaremBook(val grade: Int, val field: Int, val exams: List<BaremExam>, val notice: String = "")

private val BaremGrades = listOf("دهم", "یازدهم", "دوازدهم")
private val BaremFields = listOf("ریاضی و فیزیک", "علوم تجربی")
private const val BAREM_YEAR = "۱۴۰۴–۱۴۰۵"
private const val FIRST = "نوبت اول"
private const val FINAL = "نوبت دوم (امتحان نهایی)"
private const val LOCAL = "نوبت دوم (غیر امتحان نهایی)"

private fun exam(title: String, split: Boolean, vararg rows: String) =
    BaremExam(title, split, rows.map { r -> r.split(';').let { p -> List(4) { p.getOrElse(it) { "" } } } })

private val Books = listOf(
    BaremBook(0, 0, listOf(
        exam(FIRST, true, "1;3.5;1.5", "2;6;2", "3;6.5;0.5;تا پایان فصل ۳"),
        exam(FINAL, true, "1;2.5;0.5", "2;3;1", "3;3.5;0.5", "4;4.5;1.5", "5;2.5;0.5"),
        exam(LOCAL, false, "1;1.25", "2;3", "3;3.25", "4;8.5", "5;4")),
        "در سال تحصیلی ۱۴۰۴–۱۴۰۵ امتحان فیزیک نوبت دوم دهم ریاضی و فیزیک غیرنهایی است."),
    BaremBook(0, 1, listOf(
        exam(FIRST, true, "1;5;1.5", "2;8;2.5", "3;3;0;فصل سوم تا ابتدای بخش ۳-۳، صفحه ۶۱"),
        exam(FINAL, true, "1;3;0.5", "2;3.75;1.25", "3;4.5;0.5", "4;4.75;1.75"),
        exam(LOCAL, false, "1;2", "2;3.5", "3;5.5", "4;9")),
        "در سال تحصیلی ۱۴۰۴–۱۴۰۵ امتحان فیزیک نوبت دوم دهم علوم تجربی غیرنهایی است."),
    BaremBook(1, 0, listOf(
        exam(FIRST, true, "1;10.5;2.5", "2;5.5;1.5;فصل دوم تا صفحه ۶۷، ابتدای توان در مدارهای الکتریکی"),
        exam(FINAL, true, "1;5.5;1.25", "2;4.75;1", "3;3;1", "4;2.75;0.75"))),
    BaremBook(1, 1, listOf(
        exam(FIRST, true, "1;11.5;2.5", "2;5;1;فصل دوم تا صفحه ۵۳، ابتدای ۲-۵ توان در مدارهای الکتریکی"),
        exam(FINAL, true, "1;6;1.25", "2;4;1", "3;6;1.75"),
        exam(LOCAL, false, "1;5", "2;2.5;;تا صفحه ۵۳، ابتدای توان", "2;3.5;;از صفحه ۵۳ تا آخر فصل", "3;9")),
        "در سال تحصیلی ۱۴۰۴–۱۴۰۵ امتحان فیزیک نوبت دوم یازدهم علوم تجربی نهایی است."),
    BaremBook(2, 0, listOf(
        exam(FIRST, false, "1;7.5", "2;8", "3;4.5;;فصل سوم تا صفحه ۷۷ (سر موج طولی) و تمرین‌های مربوطه از آخر فصل"),
        exam(FINAL, false, "1;3.75", "2;4", "3;3.75", "4;3.25", "5;2.75", "6;2.5"))),
    BaremBook(2, 1, listOf(
        exam(FIRST, false, "1;8", "2;8.5", "3;3.5;;فصل سوم تا صفحه ۶۲ (ابتدای ۳-۶ مشخصه‌های موج) و تمرین‌های مربوط از آخر فصل"),
        exam(FINAL, false, "1;4.25", "2;4.5", "3;6.5", "4;4.75")))
)

private val BaremBook.key get() = "barem:$grade$field"
private val BaremBook.title get() = "بارم‌بندی فیزیک ${BaremGrades[grade]} ${BaremFields[field]} $BAREM_YEAR"

// Scores per exam and row: theory and activity. Edited ones are saved; otherwise the official ones
private fun loadScores(c: Context, book: BaremBook): List<List<Pair<String, String>>> {
    val saved = store(c).getString(book.key, null)?.let { JSONArray(it) }
    return book.exams.mapIndexed { e, exam ->
        exam.rows.mapIndexed { r, row ->
            val v = saved?.optJSONArray(e)?.optJSONArray(r)
            if (v == null) row[1] to row[2] else v.getString(0) to v.getString(1)
        }
    }
}

private fun saveScores(c: Context, book: BaremBook, scores: List<List<Pair<String, String>>>) {
    val a = JSONArray()
    scores.forEach { exam -> a.put(JSONArray().also { out -> exam.forEach { out.put(JSONArray().put(it.first).put(it.second)) } }) }
    store(c).edit().putString(book.key, a.toString()).apply()
}

private fun number(s: String) = s.toDoubleOrNull() ?: 0.0
private fun sum(values: List<String>) = values.sumOf { number(it) }

// 3.5 is written ۳/۵
private fun score(value: Double): String {
    val plain = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    return plain.map { if (it in '0'..'9') '۰' + (it - '0') else if (it == '.') '/' else it }.joinToString("")
}
private fun score(value: String) = if (value.isEmpty()) "" else score(number(value))

private fun headers(split: Boolean) =
    if (split) listOf("فصل", "محتوای نظری", "فعالیت و آزمایش", "جمع") else listOf("فصل", "بارم")

private fun cells(exam: BaremExam, scores: List<Pair<String, String>>, r: Int): List<String> {
    val (theory, activity) = scores[r]
    val chapter = score(exam.rows[r][0])
    return if (exam.split) listOf(chapter, score(theory), score(activity), score(number(theory) + number(activity)))
    else listOf(chapter, score(theory))
}

private fun totals(exam: BaremExam, scores: List<Pair<String, String>>): List<String> {
    val theory = sum(scores.map { it.first })
    val activity = sum(scores.map { it.second })
    return if (exam.split) listOf("جمع", score(theory), score(activity), score(theory + activity))
    else listOf("جمع", score(theory))
}

// The tables of one book on an A4 page, one under another
private fun makeBaremPdf(context: Context, book: BaremBook, scores: List<List<Pair<String, String>>>): File {
    val document = PdfDocument()
    val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val canvas = page.canvas
    val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
    val fill = Paint()
    val line = Paint().apply { color = android.graphics.Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 0.7f }
    val grey = android.graphics.Color.rgb(217, 217, 217)
    fun cell(x: Float, y: Float, w: Float, h: Float, value: String, face: android.graphics.Typeface,
             size: Float = 11f, back: Int = android.graphics.Color.WHITE) {
        fill.color = back
        canvas.drawRect(x, y, x + w, y + h, fill)
        canvas.drawRect(x, y, x + w, y + h, line)
        text.typeface = face
        val shown = pdfText(value)
        var s = size
        fun layout(): StaticLayout {
            text.textSize = s
            return StaticLayout.Builder.obtain(shown, 0, shown.length, text, (w - 6).toInt())
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
        }
        var result = layout()
        while (result.height > h - 2 && s > 5f) { s -= 0.5f; result = layout() }
        canvas.save()
        canvas.translate(x + 3, y + (h - result.height) / 2)
        result.draw(canvas)
        canvas.restore()
    }
    var y = 30f
    cell(40f, y, 515f, 30f, book.title, titleTypeface(context), 14f, grey)
    y += 42f
    book.exams.forEachIndexed { e, exam ->
        val labels = headers(exam.split)
        val w = 515f / labels.size
        // Right to left: the first column is at the right
        fun row(values: List<String>, face: android.graphics.Typeface, back: Int = android.graphics.Color.WHITE) {
            values.forEachIndexed { i, v -> cell(555f - (i + 1) * w, y, w, 19f, v, face, back = back) }
            y += 19f
        }
        cell(40f, y, 515f, 21f, exam.title, headingTypeface(context), 12f, grey)
        y += 21f
        row(labels, headingTypeface(context), grey)
        exam.rows.forEachIndexed { r, data ->
            row(cells(exam, scores[e], r), outputTypeface(context))
            if (data[3].isNotEmpty()) {
                cell(40f, y, 515f, 17f, data[3], outputTypeface(context), 9f)
                y += 17f
            }
        }
        row(totals(exam, scores[e]), headingTypeface(context), grey)
        y += 14f
    }
    if (book.notice.isNotEmpty()) cell(40f, y, 515f, 22f, "توجه: " + book.notice, outputTypeface(context), 10f)
    document.finishPage(page)
    val file = File(File(context.cacheDir, "share").apply { mkdirs() }, "barem.pdf")
    file.outputStream().use { document.writeTo(it) }
    document.close()
    return file
}

@Composable
private fun Choices(labels: List<String>, chosen: Int, choose: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp))
                .background(if (i == chosen) ButtonFill else Color.Transparent)
                .border(1.dp, if (i == chosen) Ink else Line, RoundedCornerShape(10.dp))
                .clickable { choose(i) }, Alignment.Center) { T(label, size = 13) }
        }
    }

@Composable
private fun BaremRow(values: List<String>, header: Boolean = false, edit: ((Int) -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().background(if (header) ButtonFill else Color.Transparent)) {
        values.forEachIndexed { i, value ->
            // Only the score columns react, not the chapter and the row's sum
            val tap = if (edit != null && (i == 1 || i == 2 && values.size == 4)) Modifier.clickable { edit(i) } else Modifier
            Box(Modifier.weight(1f).height(40.dp).border(0.5.dp, Line).then(tap), Alignment.Center) {
                T(value, size = if (header) 11 else 14)
            }
        }
    }

@Composable
fun Barem(close: () -> Unit) {
    val context = LocalContext.current
    var grade by remember { mutableStateOf(store(context).getString("baremGrade", null)?.toIntOrNull() ?: 0) }
    var field by remember { mutableStateOf(store(context).getString("baremField", null)?.toIntOrNull() ?: 0) }
    val book = Books.first { it.grade == grade && it.field == field }
    var changes by remember { mutableStateOf(0) }
    val scores = remember(grade, field, changes) { loadScores(context, book) }
    // Exam, row and column of the score being edited
    var editing by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var resetting by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    // Kept while the system window for saving is open, also if the screen is rebuilt
    var saving by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri != null) {
            val done = runCatching {
                val chosen = Books.first { it.key == saving }
                val file = makeBaremPdf(context, chosen, loadScores(context, chosen))
                context.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            }.isSuccess
            android.widget.Toast.makeText(context, if (done) "فایل ذخیره شد." else "فایل ذخیره نشد.",
                android.widget.Toast.LENGTH_LONG).show()
        }
    }
    Column(Modifier.fillMaxSize()) {
        T("بارم‌بندی فیزیک $BAREM_YEAR", Modifier.fillMaxWidth().padding(12.dp).wrapContentWidth(), 19)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Choices(BaremGrades, grade) { grade = it; store(context).edit().putString("baremGrade", "$it").apply() }
            Choices(BaremFields, field) { field = it; store(context).edit().putString("baremField", "$it").apply() }
            book.exams.forEachIndexed { e, exam ->
                Column(Modifier.padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Line, RoundedCornerShape(12.dp))) {
                    T(exam.title, Modifier.fillMaxWidth().background(ButtonFill).padding(6.dp).wrapContentWidth(), 15)
                    BaremRow(headers(exam.split), header = true)
                    exam.rows.forEachIndexed { r, data ->
                        BaremRow(cells(exam, scores[e], r)) { column -> editing = Triple(e, r, column) }
                        if (data[3].isNotEmpty()) T(data[3], Modifier.fillMaxWidth().padding(6.dp).wrapContentWidth(), 11, Accent)
                    }
                    BaremRow(totals(exam, scores[e]), header = true)
                    val total = sum(scores[e].map { it.first }) + sum(scores[e].map { it.second })
                    if (total != 20.0) T("⚠ جمع این جدول ${score(total)} است، نه ۲۰.",
                        Modifier.fillMaxWidth().padding(6.dp).wrapContentWidth(), 12, Color.Red)
                }
            }
            if (book.notice.isNotEmpty()) T("توجه: ${book.notice}", Modifier.padding(vertical = 8.dp), 12, Accent)
            T("برای تغییر، روی نمره بزنید.", Modifier.padding(vertical = 8.dp), 12, Accent)
            if (store(context).getString(book.key, null) != null && changes >= 0)
                TextButton({ resetting = true }, Modifier.fillMaxWidth()) { T("برگشت به جدول رسمی", size = 13, color = Accent) }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("خروجی PDF", Modifier.weight(1f)) { exporting = true }
            Pill("بستن", Modifier.weight(1f), onClick = close)
        }
    }

    editing?.let { (e, r, column) ->
        val old = scores[e][r].let { if (column == 1) it.first else it.second }
        var value by remember(e, r, column) { mutableStateOf(old) }
        val typed = latinDigits(value.trim()).replace('/', '.').replace('٫', '.')
        val valid = typed.toDoubleOrNull()?.let { it in 0.0..20.0 } == true
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { T("${book.exams[e].title}، فصل ${score(book.exams[e].rows[r][0])}", size = 15) },
            text = { OutlinedTextField(value, { value = it }, singleLine = true, label = { T("نمره (مثل ۳/۵)", size = 12) }) },
            confirmButton = {
                TextButton({
                    val new = scores.map { it.toMutableList() }
                    new[e][r] = if (column == 1) typed to new[e][r].second else new[e][r].first to typed
                    saveScores(context, book, new)
                    changes++
                    editing = null
                }, enabled = valid) { T("ثبت") }
            },
            dismissButton = { CancelButton { editing = null } }
        )
    }
    if (resetting) ConfirmDialog("تغییرهای این پایه و رشته پاک شود و جدول رسمی برگردد؟", { resetting = false }) {
        store(context).edit().remove(book.key).apply()
        resetting = false
        changes++
    }
    if (exporting) AlertDialog(
        onDismissRequest = { exporting = false },
        title = { T("خروجی PDF", size = 17) },
        text = {
            Column {
                val height = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
                FontPicker(Modifier.heightIn(max = (height * 0.28f).dp))
                Spacer(Modifier.height(8.dp))
                Pill("ذخیره در گوشی/ کارت حافظه", Modifier.fillMaxWidth()) {
                    exporting = false
                    saving = book.key
                    save.launch("barem.pdf")
                }
                Spacer(Modifier.height(8.dp))
                Pill("اشتراک‌گذاری", Modifier.fillMaxWidth()) {
                    exporting = false
                    sendFile(context, makeBaremPdf(context, book, loadScores(context, book)), "application/pdf", "اشتراک‌گذاری بارم‌بندی")
                }
            }
        },
        confirmButton = { CancelButton { exporting = false } }
    )
}

@Composable
internal fun BaremIcon(color: Color = Ink) = Canvas(Modifier.size(22.dp)) {
    val w = 1.6.dp.toPx()
    val style = androidx.compose.ui.graphics.drawscope.Stroke(w)
    val inset = androidx.compose.ui.geometry.Offset(size.width * 0.12f, size.height * 0.12f)
    val area = androidx.compose.ui.geometry.Size(size.width * 0.76f, size.height * 0.76f)
    // A pie with one slice: the share of each chapter
    drawArc(color, 0f, 360f, false, inset, area, style = style)
    drawArc(color, -90f, 100f, true, inset, area, style = style)
}
