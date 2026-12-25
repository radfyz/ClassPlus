package com.example.classplus

import android.content.Context
import android.net.Uri
import org.w3c.dom.Element
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

// The sessions read from an Excel file; skipped counts rows that have text but no valid place
internal class ExcelPlan(val items: List<PlanItem>, val skipped: Int)

private fun Element.all(tag: String): List<Element> {
    val found = getElementsByTagNameNS("*", tag)
    return List(found.length) { found.item(it) as Element }
}

private fun xml(bytes: ByteArray): Element =
    DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(bytes.inputStream()).documentElement

// The first sheet of an .xlsx file: every row as column number -> text
private fun sheetRows(c: Context, uri: Uri): List<Map<Int, String>> {
    val parts = mutableMapOf<String, ByteArray>()
    c.contentResolver.openInputStream(uri)!!.use { input ->
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == "xl/sharedStrings.xml" || entry.name.startsWith("xl/worksheets/sheet"))
                    parts[entry.name] = zip.readBytes()
            }
        }
    }
    val shared = parts["xl/sharedStrings.xml"]?.let { bytes ->
        xml(bytes).all("si").map { si -> si.all("t").joinToString("") { it.textContent } }
    } ?: emptyList()
    val sheet = parts["xl/worksheets/sheet1.xml"] ?: error("no sheet")
    return xml(sheet).all("row").map { row ->
        row.all("c").associate { cell ->
            // "C7" is column 2
            val column = cell.getAttribute("r").takeWhile { it.isLetter() }
                .fold(0) { n, letter -> n * 26 + (letter - 'A' + 1) } - 1
            val value = cell.all("v").firstOrNull()?.textContent ?: ""
            column to when (cell.getAttribute("t")) {
                "s" -> shared.getOrElse(value.toIntOrNull() ?: -1) { "" }
                "inlineStr" -> cell.all("t").joinToString("") { it.textContent }
                else -> value
            }.trim()
        }
    }
}

// Columns are found by their header words. The school's form has two halves side by side
// (weeks 1 and 3, then 2 and 4), each with its own week, pages and title columns.
internal fun readExcelPlan(c: Context, uri: Uri): ExcelPlan {
    val rows = sheetRows(c, uri)
    var header = -1
    var month = -1
    var blocks = listOf<Map<String, Int>>()
    for ((i, row) in rows.withIndex()) {
        val found = row.mapNotNull { (column, text) ->
            val t = normalizeName(text)
            when {
                t == "ماه" -> "month"
                t == "هفته" -> "week"
                t.startsWith("جلسه") -> "session"
                "مثال" in t || "تمرین" in t || "فعالیت" in t -> "solved"
                "صفح" in t || "فصل" in t -> "pages"
                "عنو" in t || "عنا" in t || "موضوع" in t -> "title"
                t == "آزمون" -> "exam"
                else -> null
            }?.let { it to column }
        }.sortedBy { it.second }
        val monthColumn = found.firstOrNull { it.first == "month" }?.second ?: continue
        val weeks = found.filter { it.first == "week" }.map { it.second }
        if (weeks.isEmpty()) continue
        // In a right-to-left sheet a half's columns follow its week column, otherwise they precede it
        val follow = monthColumn < weeks.first()
        val halves = weeks.map { week ->
            found.filter { (key, column) ->
                key != "month" && column == week || key != "week" && key != "month" &&
                    week == if (follow) weeks.lastOrNull { it < column } else weeks.firstOrNull { it > column }
            }.toMap()
        }.filter { "title" in it }
        if (halves.isNotEmpty()) {
            header = i
            month = monthColumn
            blocks = halves
            break
        }
    }
    require(header >= 0) { "no header" }

    // A number cell may be stored as 1 or 1.0
    fun number(text: String) = latinDigits(text).toDoubleOrNull()?.toInt()
    val items = mutableMapOf<Long, PlanItem>()
    var skipped = 0
    var current = -1
    val weekOf = IntArray(blocks.size) { -1 }
    val used = mutableMapOf<Pair<Int, Int>, Int>()
    rows.drop(header + 1).forEach { row ->
        // Empty month and week cells (merged in Excel) repeat the row above
        val monthText = normalizeName(row[month] ?: "")
        if (monthText.isNotEmpty()) {
            current = MONTHS.indexOfFirst { normalizeName(it) == monthText }
            weekOf.fill(-1)
        }
        blocks.forEachIndexed { b, columns ->
            // A line of dots is an empty cell of the printed form
            fun cell(key: String) = (columns[key]?.let { row[it] } ?: "")
                .let { text -> if (text.all { it in ".… " }) "" else text }
            val weekText = normalizeName(cell("week"))
            if (weekText.isNotEmpty())
                weekOf[b] = WEEKS.indexOfFirst { normalizeName(it) == weekText }.takeIf { it >= 0 }
                    ?: number(weekText)?.let { it - 1 }?.takeIf { it in WEEKS.indices } ?: -1
            val week = weekOf[b]
            val pages = cell("pages")
            val solved = cell("solved")
            // A session named "آزمون ..." is an exam, like the yellow cells of the form
            val named = listOf(cell("title"), pages).firstOrNull { normalizeName(it).startsWith("آزمون") }
            val exam = named != null || normalizeName(cell("exam")) !in listOf("", "0", "خیر", "نه")
            val title = cell("title").ifEmpty { if (exam) named ?: "آزمون" else "" }
            val filled = title.isNotEmpty() || pages.isNotEmpty() || solved.isNotEmpty()
            if (current < 0 || week < 0) {
                if (filled) skipped++
                return@forEachIndexed
            }
            // Without a session column, the rows of a week are its sessions in order
            val session = number(cell("session"))?.let { it - 1 } ?: (used[current to week] ?: 0)
            used[current to week] = session + 1
            if (!filled) return@forEachIndexed
            val id = slot(current, week, session)
            if (session !in 0 until MAX_SESSIONS || id in items) skipped++
            else items[id] = PlanItem(id, title, pages, solved, exam)
        }
    }
    return ExcelPlan(items.values.sortedBy { it.id }, skipped)
}
