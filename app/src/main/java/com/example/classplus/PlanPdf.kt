package com.example.classplus

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File

// Whether a box has so much text that the PDF has to print it very small. Same row and column sizes as below
internal fun tinyInPdf(context: Context, plan: Plan, pages: String, title: String): Boolean {
    val examsOnly = !plan.khordad && plan.items.none { it.id / 100 == MONTHS.lastIndex.toLong() }
    val row = (822f - 52f - 22f - if (examsOnly) 30f else 0f) /
        ((MONTHS.size - if (examsOnly) 1 else 0) * 2 * plan.perWeek)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = outputTypeface(context)
        textSize = 5.5f
    }
    return listOf(pdfText(pages) to 100, pdfText(title) to 110).any { (value, width) ->
        value.length > 20 && StaticLayout.Builder.obtain(value, 0, value.length, paint, width - 4)
            .setIncludePad(false).build().height > row - 1
    }
}

// The yearly plan as the school's form: one A4 page, weeks 1 and 2 (then 3 and 4) side by side
internal fun makePlanPdf(context: Context, plan: Plan, school: String, early: IntRange = IntRange.EMPTY): File {
    val document = PdfDocument()
    val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val canvas = page.canvas
    val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = outputTypeface(context)
        color = Color.BLACK
    }
    val body = outputTypeface(context)
    val title = titleTypeface(context)
    val heading = headingTypeface(context)
    val fill = Paint()
    val line = Paint().apply { color = Color.BLACK; style = Paint.Style.STROKE }

    // A boxed cell; the text wraps and gets smaller until it fits
    fun cell(x: Float, y: Float, w: Float, h: Float, value: String, size: Float = 8f, back: Int = Color.WHITE, border: Float = 0.6f,
             face: android.graphics.Typeface = body) {
        val shown = pdfText(value)
        text.typeface = face
        fill.color = back
        canvas.drawRect(x, y, x + w, y + h, fill)
        line.strokeWidth = border
        canvas.drawRect(x, y, x + w, y + h, line)
        var s = size
        fun layout(): StaticLayout {
            text.textSize = s
            return StaticLayout.Builder.obtain(shown, 0, shown.length, text, (w - 4).toInt())
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
        }
        var result = layout()
        while (result.height > h - 1 && s > 3f) { s -= 0.5f; result = layout() }
        canvas.save()
        canvas.translate(x + 2, y + (h - result.height) / 2)
        result.draw(canvas)
        canvas.restore()
    }

    val grey = Color.rgb(217, 217, 217)
    val widths = listOf(40f, 100f, 110f)
    // Right to left: month, then week, pages and title of each half
    var x = 520f
    // The column headers start right under the title row
    val top = 52f
    // The whole table, from the title row down to the foot of the page
    val table = android.graphics.RectF(20f, 20f, 575f, 822f)
    canvas.startTable(table, 10f)
    val heading1 = listOf("طرح درس سالانهٔ ${plan.name}", school).filter { it.isNotBlank() }.joinToString("/ ")
    cell(20f, 20f, 555f, top - 20f, heading1, 15f, grey, 1.2f, face = title)
    cell(x, top, 55f, 22f, "ماه", 10f, grey, 1.2f, face = heading)
    repeat(2) {
        listOf("هفته", "صفحات/ فصل‌ها", "عناوین درس").forEachIndexed { i, label ->
            x -= widths[i]
            cell(x, top, widths[i], 22f, label, 10f, grey, 1.2f, face = heading)
        }
    }

    val items = plan.items.associateBy { it.id }
    // An exam-only last month takes one short band, so the other months get taller rows
    val examsOnly = !plan.khordad && plan.items.none { it.id / 100 == MONTHS.lastIndex.toLong() }
    val band = 30f
    // Shahrivar takes only the rows of two weeks that the school year reaches
    val earlyPairs = if (early.isEmpty()) IntRange.EMPTY else early.first / 2..1
    val row = (822f - top - 22f - if (examsOnly) band else 0f) /
        (((MONTHS.size - if (examsOnly) 1 else 0) * 2 + earlyPairs.count()) * plan.perWeek)
    var y = top + 22f
    // One month of the form; a week that is not part of the school year stays blank
    fun monthRows(month: String, pairs: IntRange, used: (Int) -> Boolean, id: (Int, Int) -> Long) {
        val monthHeight = row * plan.perWeek * pairs.count()
        cell(520f, y, 55f, monthHeight, month, 11f, grey, 1.2f)
        for (pair in pairs) {
            var right = 520f
            for (half in 0..1) {
                val w = pair * 2 + half
                right -= widths[0]
                cell(right, y, widths[0], row * plan.perWeek, if (used(w)) WEEKS[w] else "", 10f)
                // A week with one session of two has one tall box
                val count = plan.sessions(w)
                val h = row * plan.perWeek / count
                for (n in 0 until count) {
                    val item = items[id(w, n)]
                    val back = if (item?.exam == true) Color.YELLOW else Color.WHITE
                    val dots = if (used(w)) ".........." else ""
                    cell(right - widths[1], y + n * h, widths[1], h, item?.pages?.ifBlank { null } ?: dots, back = back)
                    cell(right - widths[1] - widths[2], y + n * h, widths[2], h, item?.title ?: dots, back = back)
                }
                right -= widths[1] + widths[2]
            }
            y += row * plan.perWeek
        }
        line.strokeWidth = 1.6f
        canvas.drawLine(20f, y, 575f, y, line)
    }
    if (!early.isEmpty()) monthRows("شهریور", earlyPairs, { it in early }, ::earlyId)
    MONTHS.forEachIndexed { m, month ->
        if (examsOnly && m == MONTHS.lastIndex) {
            cell(520f, y, 55f, band, month, 11f, grey, 1.2f)
            cell(20f, y, 500f, band, "آزمون‌های پایان سال", 11f, Color.YELLOW, 1.2f)
            y += band
        } else monthRows(month, 0..1, { true }) { w, n -> slot(m, w, n) }
    }

    line.strokeWidth = 1.2f
    canvas.endTable(table, line, 10f)

    document.finishPage(page)
    val file = File(File(context.cacheDir, "share").apply { mkdirs() }, "lesson-plan.pdf")
    file.outputStream().use { document.writeTo(it) }
    document.close()
    return file
}
