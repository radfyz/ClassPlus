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
private class BaremBook(val grade: Int, val field: Int, val exams: List<BaremExam>)

private val BaremGrades = listOf("دهم", "یازدهم", "دوازدهم")
private val BaremFields = listOf("ریاضی و فیزیک", "علوم تجربی")
private fun yearLabel(year: Int) = "سال تحصیلی ${faNumber(shownYear(year))} تا ${faNumber(shownYear(year) + 1)}"
private const val FIRST = "نوبت اول"
private const val FINAL = "نوبت دوم (امتحان نهایی)"
private const val LOCAL = "نوبت دوم (غیر امتحان نهایی)"

private fun exam(title: String, split: Boolean, vararg rows: String) =
    BaremExam(title, split, rows.map { r -> r.split(';').let { p -> List(4) { p.getOrElse(it) { "" } } } })

private val Books = listOf(
    BaremBook(0, 0, listOf(
        exam(FIRST, true, "1;3.5;1.5", "2;6;2", "3;6.5;0.5;تا پایان فصل ۳"),
        exam(FINAL, true, "1;2.5;0.5", "2;3;1", "3;3.5;0.5", "4;4.5;1.5", "5;2.5;0.5"),
        exam(LOCAL, false, "1;1.25", "2;3", "3;3.25", "4;8.5", "5;4"))),
    BaremBook(0, 1, listOf(
        exam(FIRST, true, "1;5;1.5", "2;8;2.5", "3;3;0;فصل سوم تا ابتدای بخش ۳-۳، صفحه ۶۱"),
        exam(FINAL, true, "1;3;0.5", "2;3.75;1.25", "3;4.5;0.5", "4;4.75;1.75"),
        exam(LOCAL, false, "1;2", "2;3.5", "3;5.5", "4;9"))),
    BaremBook(1, 0, listOf(
        exam(FIRST, true, "1;10.5;2.5", "2;5.5;1.5;فصل دوم تا صفحه ۶۷، ابتدای توان در مدارهای الکتریکی"),
        exam(FINAL, true, "1;5.5;1.25", "2;4.75;1", "3;3;1", "4;2.75;0.75"))),
    BaremBook(1, 1, listOf(
        exam(FIRST, true, "1;11.5;2.5", "2;5;1;فصل دوم تا صفحه ۵۳، ابتدای ۲-۵ توان در مدارهای الکتریکی"),
        exam(FINAL, true, "1;6;1.25", "2;4;1", "3;6;1.75"),
        exam(LOCAL, false, "1;5", "2;2.5;;تا صفحه ۵۳، ابتدای توان", "2;3.5;;از صفحه ۵۳ تا آخر فصل", "3;9"))),
    BaremBook(2, 0, listOf(
        exam(FIRST, false, "1;7.5", "2;8", "3;4.5;;فصل سوم تا صفحه ۷۷ (سر موج طولی) و تمرین‌های مربوطه از آخر فصل"),
        exam(FINAL, false, "1;3.75", "2;4", "3;3.75", "4;3.25", "5;2.75", "6;2.5"))),
    BaremBook(2, 1, listOf(
        exam(FIRST, false, "1;8", "2;8.5", "3;3.5;;فصل سوم تا صفحه ۶۲ (ابتدای ۳-۶ مشخصه‌های موج) و تمرین‌های مربوط از آخر فصل"),
        exam(FINAL, false, "1;4.25", "2;4.5", "3;6.5", "4;4.75")))
)

private val BaremBook.key get() = "barem:$grade$field"
private fun BaremBook.title(year: Int) =
    "بارم‌بندی کتاب فیزیک (${faNumber(grade + 1)}) پایه ${BaremGrades[grade]} رشته ${BaremFields[field]} ${yearLabel(year)}"

// One cell of the joint table. x and w are in column widths, counted from the right; y and h are in
// header rows (0 and 1), body rows or the row of sums. edit is exam, row and column of a score.
private class BaremCell(val x: Float, val w: Float, val part: Part, val y: Int, val h: Int, val text: String,
                        val back: Int, val edit: Triple<Int, Int, Int>? = null)
private enum class Part { HEAD, BODY, SUM }

// Grade twelve has one score for each chapter in both exams
private val BaremBook.plain get() = exams.none { it.split }

private fun widths(book: BaremBook, e: Int) = when {
    book.exams[e].split -> listOf(0.7f, 1.3f, 1.5f, 0.7f)
    book.plain && e == 0 -> listOf(0.7f, 4f)
    else -> listOf(0.7f, 2.6f)
}
private fun tableWidth(book: BaremBook) = book.exams.indices.sumOf { widths(book, it).sum().toDouble() }.toFloat()

private fun chapters(book: BaremBook) = book.exams.flatMap { e -> e.rows.map { it[0] } }.distinct().sortedBy { it.toInt() }
// A chapter is taller where one exam divides it into parts
private fun tall(book: BaremBook, chapter: String) = book.exams.maxOf { e -> e.rows.count { it[0] == chapter } }
private fun bodyRows(book: BaremBook) = book.exams.maxOf { e ->
    val last = e.rows.last()
    val noteBelow = last[3].isNotEmpty() && e.rows.count { it[0] == last[0] } == 1
    e.rows.map { it[0] }.distinct().sumOf { tall(book, it) } + if (noteBelow) 1 else 0
}

// All the exams side by side, the first one at the right, as in the official sheet. A chapter stands
// at the same height in every exam
private fun tableCells(book: BaremBook, scores: List<List<Pair<String, String>>>): List<BaremCell> {
    val result = mutableListOf<BaremCell>()
    val body = bodyRows(book)
    val chapterBack = 0xFFFBE5D6.toInt()
    var start = 0f
    book.exams.forEachIndexed { e, exam ->
        val w = widths(book, e)
        val x = w.runningFold(start) { a, b -> a + b }
        val back = when (exam.title) { FIRST -> 0xFFE2EFDA; FINAL -> 0xFFE4D7F5; else -> 0xFFFFF9C4 }.toInt()
        fun head(i: Int, span: Float, row: Int, rows: Int, text: String) {
            result += BaremCell(x[i], span, Part.HEAD, row, rows, text, chapterBack)
        }
        // The chapter column of the first exam stands outside its name
        val outside = e == 0 || book.plain
        if (outside) head(0, w[0], 0, 2, "فصل")
        val from = if (outside) 1 else 0
        head(from, w.drop(from).sum(), 0, if (book.plain) 2 else 1, exam.title)
        if (!book.plain) {
            val labels = if (exam.split) headers(true) else listOf("فصل", if (book.grade == 0 && book.field == 0) "بارم" else "بارم کل")
            for (i in from until w.size) head(i, w[i], 1, 1, labels[i])
        }
        var y = 0
        chapters(book).forEach { chapter ->
            val rows = exam.rows.indices.filter { exam.rows[it][0] == chapter }
            if (rows.isEmpty()) return@forEach
            val height = tall(book, chapter)
            val divided = rows.size > 1
            val note = if (divided) "" else exam.rows[rows[0]][3]
            // A note under the last chapter takes all the rows that are left
            val below = if (note.isEmpty()) 0 else body - y - height
            result += BaremCell(x[0], w[0], Part.BODY, y, height + below, score(chapter), chapterBack)
            rows.forEachIndexed { part, r ->
                val values = cells(exam, scores[e], r)
                val top = y + part
                val rowsHere = if (divided) 1 else height
                for (i in 1 until values.size) {
                    val editable = i == 1 || i == 2 && exam.split
                    // The parts of a divided chapter carry their pages beside the score
                    val text = if (divided) "${exam.rows[r][3]}\n${values[i]} نمره" else values[i]
                    result += BaremCell(x[i], w[i], Part.BODY, top, rowsHere, text, back,
                        if (editable) Triple(e, r, i) else null)
                }
            }
            if (below > 0) result += BaremCell(x[1], w.sum() - w[0], Part.BODY, y + height, below, note, back)
            y += height + below
        }
        if (y < body) w.indices.forEach { i -> result += BaremCell(x[i], w[i], Part.BODY, y, body - y, "", back) }
        totals(exam, scores[e]).forEachIndexed { i, v -> result += BaremCell(x[i], w[i], Part.SUM, 0, 1, v, chapterBack) }
        start += w.sum()
    }
    return result
}

private val TitleBack = 0xFFD4E157.toInt()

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
private fun makeBaremPdf(context: Context, book: BaremBook, scores: List<List<Pair<String, String>>>,
                         year: Int): File {
    val document = PdfDocument()
    val page = document.startPage(PdfDocument.PageInfo.Builder(842, 595, 1).create())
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
    val unit = 782f / tableWidth(book)
    val rowHeight = 30f
    // Rounded outer corners, like the other tables in PDF
    val bottom = bodyTop + bodyRows(book) * rowHeight +
        tableCells(book, scores).filter { it.part == Part.SUM }.maxOf { it.h } * headHeight
    val table = android.graphics.RectF(30f, 30f, 812f, bottom)
    canvas.startTable(table, 10f)
    cell(30f, 30f, 782f, 34f, book.title(year), titleTypeface(context), 15f, TitleBack)
    val headHeight = 26f
    val bodyTop = 64f + 2 * headHeight
    tableCells(book, scores).forEach { c ->
        val top = when (c.part) {
            Part.HEAD -> 64f + c.y * headHeight
            Part.BODY -> bodyTop + c.y * rowHeight
            Part.SUM -> bodyTop + bodyRows(book) * rowHeight
        }
        val height = c.h * if (c.part == Part.BODY) rowHeight else headHeight
        val face = if (c.part == Part.BODY) outputTypeface(context) else headingTypeface(context)
        cell(812f - (c.x + c.w) * unit, top, c.w * unit, height, c.text, face, 12f, c.back)
    }
    canvas.endTable(table, line, 10f)
    document.finishPage(page)
    val file = File(File(context.cacheDir, "share").apply { mkdirs() }, "barem.pdf")
    file.outputStream().use { document.writeTo(it) }
    document.close()
    return file
}

private const val BAREM_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

// The same table as the page and the PDF, with its merged cells and colors. Scores stay numbers
private fun makeBaremExcel(context: Context, book: BaremBook, scores: List<List<Pair<String, String>>>, year: Int): File {
    val table = tableCells(book, scores)
    // Where each column ends, in column widths from the right; counted in tenths to compare exactly
    val edges = book.exams.indices.flatMap { widths(book, it) }.runningFold(0f) { a, b -> a + b }
        .map { Math.round(it * 10) }
    fun column(x: Float) = edges.indexOf(Math.round(x * 10))
    val body = bodyRows(book)
    val colors = listOf(TitleBack, 0xFFFBE5D6.toInt(), 0xFFE2EFDA.toInt(), 0xFFE4D7F5.toInt(), 0xFFFFF9C4.toInt())
    val rows = java.util.TreeMap<Int, java.util.TreeMap<Int, String>>()
    val merges = mutableListOf<String>()
    fun name(column: Int, row: Int) = "${'A' + column}$row"
    fun safe(v: String) = v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    fun place(left: Int, top: Int, wide: Int, high: Int, value: String, back: Int) {
        val style = colors.indexOf(back) + 1
        val latin = latinDigits(value).replace('/', '.')
        // Every cell of a merged block needs the style, or its border is missing
        for (r in top until top + high) for (c in left until left + wide) {
            val start = "<c r=\"${name(c, r)}\" s=\"$style\""
            rows.getOrPut(r) { java.util.TreeMap() }[c] = when {
                r != top || c != left || value.isEmpty() -> "$start/>"
                latin.toDoubleOrNull() != null -> "$start><v>$latin</v></c>"
                else -> "$start t=\"inlineStr\"><is><t>${safe(value)}</t></is></c>"
            }
        }
        if (wide > 1 || high > 1) merges += "${name(left, top)}:${name(left + wide - 1, top + high - 1)}"
    }
    place(0, 1, edges.size - 1, 1, book.title(year), TitleBack)
    table.forEach { c ->
        val top = when (c.part) {
            Part.HEAD -> 2 + c.y
            Part.BODY -> 4 + c.y
            Part.SUM -> 4 + body
        }
        place(column(c.x), top, column(c.x + c.w) - column(c.x), c.h, c.text, c.back)
    }
    val data = rows.entries.joinToString("") { (r, cells) ->
        val height = if (r in 4 until 4 + body) 36 else 24
        "<row r=\"$r\" ht=\"$height\" customHeight=\"1\">" + cells.values.joinToString("") + "</row>"
    }
    val columns = (1 until edges.size).joinToString("") { i ->
        val width = maxOf(8, (edges[i] - edges[i - 1]) * 11 / 10)
        "<col min=\"$i\" max=\"$i\" width=\"$width\" customWidth=\"1\"/>"
    }
    val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    val pack = "http://schemas.openxmlformats.org/package/2006"
    val type = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    val fills = colors.joinToString("") {
        "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"${String.format(java.util.Locale.US, "%08X", it)}\"/></patternFill></fill>"
    }
    val formats = colors.indices.joinToString("") {
        "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"${it + 2}\" borderId=\"1\" xfId=\"0\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\">" +
            "<alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\" readingOrder=\"2\"/></xf>"
    }
    val styles = "<styleSheet xmlns=\"$main\"><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
        "<fills count=\"${colors.size + 2}\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>$fills</fills>" +
        "<borders count=\"2\"><border/><border><left style=\"thin\"/><right style=\"thin\"/><top style=\"thin\"/><bottom style=\"thin\"/></border></borders>" +
        "<cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"${colors.size + 1}\"><xf/>$formats</cellXfs></styleSheet>"
    val parts = mapOf(
        "[Content_Types].xml" to "<Types xmlns=\"$pack/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"$type.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"$type.worksheet+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"$type.styles+xml\"/></Types>",
        "_rels/.rels" to "<Relationships xmlns=\"$pack/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
        "xl/workbook.xml" to "<workbook xmlns=\"$main\" xmlns:r=\"$rel\"><sheets><sheet name=\"Barem\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
        "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"$pack/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>",
        "xl/styles.xml" to styles,
        "xl/worksheets/sheet1.xml" to "<worksheet xmlns=\"$main\"><sheetViews><sheetView workbookViewId=\"0\" rightToLeft=\"1\"/></sheetViews><cols>$columns</cols><sheetData>$data</sheetData><mergeCells count=\"${merges.size}\">" +
            merges.joinToString("") { "<mergeCell ref=\"$it\"/>" } + "</mergeCells><pageSetup paperSize=\"9\" orientation=\"landscape\"/></worksheet>")
    val file = File(File(context.cacheDir, "share").apply { mkdirs() }, "barem.xlsx")
    java.util.zip.ZipOutputStream(file.outputStream()).use { zip ->
        parts.forEach { (part, text) -> zip.putNextEntry(java.util.zip.ZipEntry(part)); zip.write(text.toByteArray()) }
    }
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

// The page is wider than a phone, so the table scrolls sideways, starting at the right
@Composable
private fun BaremTable(book: BaremBook, scores: List<List<Pair<String, String>>>, edit: (Triple<Int, Int, Int>) -> Unit) {
    val unit = 52.dp
    val row = 48.dp
    val head = 40.dp
    val body = bodyRows(book)
    Column(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState())) {
        Box(Modifier.size(unit * tableWidth(book), head * 3 + row * body)) {
            tableCells(book, scores).forEach { c ->
                val top = when (c.part) {
                    Part.HEAD -> head * c.y
                    Part.BODY -> head * 2 + row * c.y
                    Part.SUM -> head * 2 + row * body
                }
                val tap = c.edit
                Box(Modifier.offset(unit * c.x, top).size(unit * c.w, (if (c.part == Part.BODY) row else head) * c.h)
                    .background(Color(c.back)).border(0.5.dp, Color.Gray)
                    .then(if (tap != null) Modifier.clickable { edit(tap) } else Modifier).padding(2.dp), Alignment.Center) {
                    T(c.text, Modifier.wrapContentWidth(), size = if (c.part == Part.BODY && '\n' !in c.text) 13 else 11,
                        color = Color.Black)
                }
            }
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
    // The school year written on the page and in the PDF; the current one until the arrows change it
    var year by remember { mutableStateOf(store(context).getString("baremYear", null)?.toIntOrNull() ?: currentSchoolYear()) }
    fun step(by: Int) {
        year += by
        store(context).edit().putString("baremYear", "$year").apply()
    }
    val scores = remember(grade, field, changes) { loadScores(context, book) }
    // Exam, row and column of the score being edited
    var editing by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var resetting by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var excel by remember { mutableStateOf(false) }
    // Kept while the system window for saving is open, also if the screen is rebuilt
    var saving by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri != null) {
            val done = runCatching {
                val chosen = Books.first { it.key == saving }
                val file = makeBaremPdf(context, chosen, loadScores(context, chosen), year)
                context.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            }.isSuccess
            android.widget.Toast.makeText(context, if (done) "فایل ذخیره شد." else "فایل ذخیره نشد.",
                android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val saveExcel = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BAREM_XLSX)) { uri: Uri? ->
        if (uri != null) {
            val done = runCatching {
                val chosen = Books.first { it.key == saving }
                val file = makeBaremExcel(context, chosen, loadScores(context, chosen), year)
                context.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            }.isSuccess
            android.widget.Toast.makeText(context, if (done) "فایل ذخیره شد." else "فایل ذخیره نشد.",
                android.widget.Toast.LENGTH_LONG).show()
        }
    }
    Column(Modifier.fillMaxSize()) {
        T("بارم‌بندی فیزیک", Modifier.fillMaxWidth().padding(12.dp).wrapContentWidth(), 19)
        // The same year row as the timetable
        Row(Modifier.fillMaxWidth().padding(horizontal = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            T("▶", Modifier.clickable { step(-1) }.padding(12.dp), color = Accent)
            Box(Modifier.weight(1f), Alignment.Center) { T(yearLabel(year)) }
            T("◀", Modifier.clickable { step(1) }.padding(12.dp), color = Accent)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Choices(BaremGrades, grade) { grade = it; store(context).edit().putString("baremGrade", "$it").apply() }
            Choices(BaremFields, field) { field = it; store(context).edit().putString("baremField", "$it").apply() }
            BaremTable(book, scores) { editing = it }
            book.exams.forEachIndexed { e, exam ->
                val total = sum(scores[e].map { it.first }) + sum(scores[e].map { it.second })
                if (total != 20.0) T("⚠ جمع «${exam.title}» ${score(total)} است، نه ۲۰.",
                    Modifier.fillMaxWidth().padding(6.dp).wrapContentWidth(), 12, Color.Red)
            }
            T("برای تغییر، روی نمره بزنید.", Modifier.padding(vertical = 8.dp), 12, Accent)
            if (store(context).getString(book.key, null) != null && changes >= 0)
                TextButton({ resetting = true }, Modifier.fillMaxWidth()) { T("برگشت به جدول رسمی", size = 13, color = Accent) }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Three buttons share the width, so less side padding keeps each label whole
            val padding = PaddingValues(horizontal = 6.dp)
            Pill("خروجی PDF", Modifier.weight(1f), padding = padding) { exporting = true }
            Pill("خروجی اکسل", Modifier.weight(1f), padding = padding) { excel = true }
            Pill("بستن", Modifier.weight(1f), padding = padding, onClick = close)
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
    if (excel) AlertDialog(
        onDismissRequest = { excel = false },
        title = { T("خروجی اکسل", size = 17) },
        text = {
            Column {
                Pill("ذخیره در گوشی/ کارت حافظه", Modifier.fillMaxWidth()) {
                    excel = false
                    saving = book.key
                    saveExcel.launch("barem.xlsx")
                }
                Spacer(Modifier.height(8.dp))
                Pill("اشتراک‌گذاری", Modifier.fillMaxWidth()) {
                    excel = false
                    sendFile(context, makeBaremExcel(context, book, loadScores(context, book), year), BAREM_XLSX,
                        "اشتراک‌گذاری بارم‌بندی")
                }
            }
        },
        confirmButton = { CancelButton { excel = false } }
    )
    if (exporting) AlertDialog(
        onDismissRequest = { exporting = false },
        title = { T("خروجی PDF", size = 17) },
        text = {
            Column {
                val height = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
                FontPicker(Modifier.heightIn(max = (height * 0.28f).dp),
                    listOf("فصل ۱ · ۳٫۵ · ۴", "بارم‌بندی فیزیک", "فصل · بارم · جمع"), barem = true)
                Spacer(Modifier.height(8.dp))
                Pill("ذخیره در گوشی/ کارت حافظه", Modifier.fillMaxWidth()) {
                    exporting = false
                    saving = book.key
                    save.launch("barem.pdf")
                }
                Spacer(Modifier.height(8.dp))
                Pill("اشتراک‌گذاری", Modifier.fillMaxWidth()) {
                    exporting = false
                    sendFile(context, makeBaremPdf(context, book, loadScores(context, book), year), "application/pdf", "اشتراک‌گذاری بارم‌بندی")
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
