package com.example.classplus

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// One table: the first row is the header, the first column the student's name
private fun table(c: Context, school: String, cls: String, subject: String?, grades: Boolean, attendance: Boolean): List<List<String>> {
    val exams = if (!grades) emptyList() else loadExams(c, "exams:$school\u001F$cls")
        .filter { subject == null || it.subject == subject }
    val marks = ClassDb.get(c).dao().attendance(school, cls).groupBy { it.code }
    val header = listOf("نام و نام خانوادگی") + exams.map { "${it.title} (${plainNumber(it.max)})" } +
        (if (grades) listOf("میانگین از ۲۰") else emptyList()) +
        (if (attendance) listOf("غیبت", "تأخیر") else emptyList())
    return listOf(header) + openClass(c, studentsKey(school, cls)).map { s ->
        val values = exams.mapNotNull { e -> e.scores[s.code]?.toDoubleOrNull()?.let { it / e.max * 20 } }
        listOf("${s.first} ${s.last}") + exams.map { e ->
            val v = e.scores[s.code] ?: ""
            if (v.isEmpty()) "-" else v
        } + (if (grades) listOf(if (values.isEmpty()) "-" else plainNumber(values.average())) else emptyList()) +
            (if (attendance) listOf("a", "l").map { st -> (marks[s.code]?.count { it.status == st } ?: 0).toString() } else emptyList())
    }
}

private fun plainNumber(n: Double) = String.format(Locale.US, "%.2f", n).trimEnd('0').trimEnd('.')

private fun reportFile(c: Context, name: String) = File(c.cacheDir, "share").apply { mkdirs() }.let { File(it, name) }

// A minimal right-to-left workbook; numbers stay numbers so they can be summed
private fun excel(c: Context, rows: List<List<String>>): File {
    fun safe(s: String) = s.filter { it >= ' ' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    val data = rows.joinToString("") { row ->
        "<row>" + row.joinToString("") { v ->
            if (v.toDoubleOrNull() != null) "<c><v>$v</v></c>"
            else "<c t=\"inlineStr\"><is><t>${safe(v)}</t></is></c>"
        } + "</row>"
    }
    val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    val pack = "http://schemas.openxmlformats.org/package/2006"
    val type = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    val parts = mapOf(
        "[Content_Types].xml" to "<Types xmlns=\"$pack/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"$type.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"$type.worksheet+xml\"/></Types>",
        "_rels/.rels" to "<Relationships xmlns=\"$pack/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
        "xl/workbook.xml" to "<workbook xmlns=\"$main\" xmlns:r=\"$rel\"><sheets><sheet name=\"Report\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
        "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"$pack/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
        "xl/worksheets/sheet1.xml" to "<worksheet xmlns=\"$main\"><sheetViews><sheetView workbookViewId=\"0\" rightToLeft=\"1\"/></sheetViews><cols><col min=\"1\" max=\"1\" width=\"28\" customWidth=\"1\"/></cols><sheetData>$data</sheetData></worksheet>")
    val file = reportFile(c, "class-report.xlsx")
    ZipOutputStream(file.outputStream()).use { zip ->
        parts.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) }
    }
    return file
}

// Landscape A4; more exams or students than fit go to further pages, names repeated
private fun pdf(c: Context, title: String, rows: List<List<String>>): File {
    val doc = PdfDocument()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(c, R.font.vazirmatn_text); textAlign = Paint.Align.CENTER
    }
    val columns = (1 until rows[0].size).chunked(9).ifEmpty { listOf(emptyList()) }
    var page = 0
    columns.forEach { chunk ->
        rows.drop(1).chunked(24).ifEmpty { listOf(emptyList()) }.forEach { part ->
            val sheet = doc.startPage(PdfDocument.PageInfo.Builder(842, 595, ++page).create())
            val canvas = sheet.canvas
            paint.textSize = 13f
            paint.style = Paint.Style.FILL
            canvas.drawText(title, 421f, 34f, paint)
            val table = android.graphics.RectF(814f - 165f - 68f * chunk.size, 50f, 814f, 50f + (part.size + 1) * 21f)
            canvas.startTable(table, 10f)
            (listOf(rows[0]) + part).forEachIndexed { r, row ->
                var right = 814f
                (listOf(0) + chunk).forEach { i ->
                    val width = if (i == 0) 165f else 68f
                    val top = 50f + r * 21f
                    paint.style = Paint.Style.STROKE
                    canvas.drawRect(right - width, top, right, top + 21f, paint)
                    paint.style = Paint.Style.FILL
                    paint.textSize = 9f
                    val value = if (r > 0 && i > 0) row[i].map { if (it in '0'..'9') '۰' + (it - '0') else if (it == '.') '٫' else it }.joinToString("") else row[i]
                    // Long text is shrunk to stay inside its cell
                    val wide = paint.measureText(value)
                    if (wide > width - 4) paint.textSize = 9f * (width - 4) / wide
                    canvas.drawText(value, right - width / 2, top + 14f, paint)
                    right -= width
                }
            }
            paint.style = Paint.Style.STROKE
            canvas.endTable(table, paint, 10f)
            doc.finishPage(sheet)
        }
    }
    val file = reportFile(c, "class-report.pdf")
    file.outputStream().use { doc.writeTo(it) }
    doc.close()
    return file
}

@Composable
private fun Choice(label: String, value: String, options: List<String>, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        T("$label: $value ▼", Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 12.dp))
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, o -> MenuItem(selected = o == value, text = { T(o) }, onClick = { pick(i); open = false }) }
        }
    }
}

@Composable
internal fun ClassReport(close: () -> Unit) {
    val context = LocalContext.current
    val schools = remember { loadNames(context, "schools") }
    var school by remember { mutableStateOf("") }
    var cls by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf<String?>(null) }
    var grades by remember { mutableStateOf(true) }
    var attendance by remember { mutableStateOf(true) }
    val classes = remember(school) { if (school.isEmpty()) emptyList() else loadNames(context, "classes:$school") }
    val subjects = remember(school, cls) {
        if (cls.isEmpty()) emptyList()
        else loadExams(context, "exams:$school\u001F$cls").map { it.subject }.filter { it.isNotEmpty() }.distinct()
    }
    val ready = cls.isNotEmpty() && (grades || attendance)
    fun export(asPdf: Boolean) {
        runCatching {
            val rows = table(context, school, cls, subject, grades, attendance)
            if (asPdf) sendFile(context, pdf(context, listOfNotNull("گزارش کلاس", shortSchool(school), cls, subject).joinToString("/ "), rows),
                "application/pdf", "گزارش کلاس")
            else sendFile(context, excel(context, rows),
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "گزارش کلاس")
        }.onFailure { Toast.makeText(context, "گزارش ساخته نشد.", Toast.LENGTH_LONG).show() }
    }
    AlertDialog(onDismissRequest = close,
        title = { T("گزارش کلاس", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Choice("مدرسه", school, schools) { school = schools[it]; cls = ""; subject = null }
                Choice("کلاس", cls, classes) { cls = classes[it]; subject = null }
                Choice("درس", subject ?: "همه", listOf("همه") + subjects) { subject = if (it == 0) null else subjects[it - 1] }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CheckTick(grades) { grades = it }; T("نمره‌ها")
                    Spacer(Modifier.width(12.dp))
                    CheckTick(attendance) { attendance = it }; T("حضور و غیاب")
                }
                Row {
                    TextButton({ export(true) }, enabled = ready) { T("خروجی PDF") }
                    TextButton({ export(false) }, enabled = ready) { T("خروجی اکسل") }
                }
            }
        },
        confirmButton = { CancelButton(close) })
}
