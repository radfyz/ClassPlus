package com.example.classplus

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONArray
import org.json.JSONObject

// Colors of a shared picture: dark like the app, or light for printing
internal class Palette(val page: Int, val ink: Int, val band: Int, val rule: Int, val soft: Int)

private fun palette(dark: Boolean) =
    if (dark) Palette(Color.BLACK, Color.rgb(245, 245, 245), Color.rgb(32, 32, 32), Color.rgb(72, 72, 72), Color.rgb(158, 158, 158))
    else Palette(Color.WHITE, Color.BLACK, Color.rgb(242, 242, 242), Color.rgb(190, 190, 190), Color.rgb(100, 100, 100))

// Draws the whole score list as one picture (right to left) and opens Android's share sheet.
// Each row is a student (name or national code, as nameHeader says) and the score as shown.
fun shareScores(context: Context, titles: List<String>, nameHeader: String, rows: List<Pair<String, String>>, dark: Boolean,
                valueHeader: String = "نمره", chooser: String = "اشتراک‌گذاری نمره‌ها", pdf: Boolean = false) {
    val colors = palette(dark)
    val width = 1080
    val margin = 40f
    val line = 64f
    val row = 72f
    val top = margin + titles.size * line + 24f
    val height = (top + (rows.size + 1) * row + margin).toInt()
    val canvas = Sheet(context, width, height, pdf)
    canvas.drawColor(colors.page)
    val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = canvas.body
        color = colors.ink
        textAlign = Paint.Align.CENTER
    }
    val fill = Paint().apply { color = colors.band }
    val rule = Paint().apply { color = colors.rule; strokeWidth = 2f }

    fun write(value: String, center: Float, y: Float, room: Float, size: Float) {
        text.textSize = size
        val fitted = TextUtils.ellipsize(value, text, room, TextUtils.TruncateAt.END).toString()
        canvas.drawText(fitted, center, y - (text.ascent() + text.descent()) / 2, text)
    }
    text.typeface = canvas.title
    titles.forEachIndexed { i, title ->
        write(title, width / 2f, margin + i * line + line / 2, width - 2 * margin, if (i == 0) 42f else 36f)
    }
    text.typeface = canvas.body

    // Column edges from left to right: score, name, row number (on the right)
    val left = margin
    val nameStart = left + 220f
    val numberStart = width - margin - 120f
    val right = width - margin
    val table = android.graphics.RectF(left, top, right, top + (rows.size + 1) * row)
    canvas.startTable(table)
    for (i in 0..rows.size) {
        val y = top + i * row
        if (i == 0 || i % 2 == 0) canvas.drawRect(left, y, right, y + row, fill)
        text.typeface = if (i == 0) canvas.heading else canvas.body
        val (name, score) = if (i == 0) nameHeader to valueHeader else rows[i - 1]
        write(if (i == 0) "ردیف" else faNumber(i), (numberStart + right) / 2, y + row / 2, right - numberStart - 16f, 32f)
        write(name, (nameStart + numberStart) / 2, y + row / 2, numberStart - nameStart - 24f, 34f)
        write(score, (left + nameStart) / 2, y + row / 2, nameStart - left - 16f, 34f)
        canvas.drawLine(left, y, right, y, rule)
    }
    val bottom = top + (rows.size + 1) * row
    canvas.drawLine(left, bottom, right, bottom, rule)
    for (x in listOf(left, nameStart, numberStart, right)) canvas.drawLine(x, top, x, bottom, rule)
    canvas.endTable(table, rule)

    canvas.send(context, "scores", chooser)
}

// The progress table right to left: number, name, the exams oldest first, then the trend.
// Each row holds the name, one score per exam and the trend mark.
internal fun shareProgress(context: Context, titles: List<String>, exams: List<String>,
                           rows: List<Triple<String, List<String>, String>>, dark: Boolean,
                           pdf: Boolean) {
    val colors = palette(dark)
    val margin = 40f
    val line = 64f
    val row = 72f
    val widths = listOf(110f, 420f) + List(exams.size) { 200f } + 120f
    val width = maxOf(1080f, widths.sum() + 2 * margin)
    // A narrow table gives its spare width to the exam columns
    val extra = (width - 2 * margin - widths.sum()) / maxOf(exams.size, 1)
    val top = margin + titles.size * line + 24f
    val bottom = top + (rows.size + 1) * row
    val canvas = Sheet(context, width.toInt(), (bottom + margin).toInt(), pdf)
    canvas.drawColor(colors.page)
    val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = canvas.body
        textAlign = Paint.Align.CENTER
    }
    val fill = Paint().apply { color = colors.band }
    val rule = Paint().apply { color = colors.rule; strokeWidth = 2f }

    fun write(value: String, center: Float, y: Float, room: Float, size: Float, ink: Int = colors.ink) {
        text.textSize = size
        text.color = ink
        val fitted = TextUtils.ellipsize(value, text, room, TextUtils.TruncateAt.END).toString()
        canvas.drawText(fitted, center, y - (text.ascent() + text.descent()) / 2, text)
    }
    text.typeface = canvas.title
    titles.forEachIndexed { i, title ->
        write(title, width / 2f, margin + i * line + line / 2, width - 2 * margin, if (i == 0) 42f else 36f)
    }
    text.typeface = canvas.body

    // Column edges, starting from the right
    val edges = mutableListOf(width - margin)
    widths.forEachIndexed { i, w -> edges.add(edges.last() - w - if (i >= 2 && i < widths.lastIndex) extra else 0f) }

    val table = android.graphics.RectF(edges.last(), top, edges.first(), bottom)
    canvas.startTable(table)
    for (i in 0..rows.size) {
        val y = top + i * row
        if (i == 0 || i % 2 == 0) canvas.drawRect(edges.last(), y, edges.first(), y + row, fill)
        text.typeface = if (i == 0) canvas.heading else canvas.body
        val cells = if (i == 0) listOf("ردیف", "نام و نام خانوادگی") + exams + "روند"
            else rows[i - 1].let { (name, scores, trend) -> listOf(faNumber(i), name) + scores + trend }
        cells.forEachIndexed { j, value ->
            val ink = when (value) {
                "▲" -> 0xFF4CAF50.toInt()
                "▼" -> 0xFFE5534B.toInt()
                else -> colors.ink
            }
            write(value, (edges[j] + edges[j + 1]) / 2, y + row / 2, edges[j] - edges[j + 1] - 16f, 32f, ink)
        }
        canvas.drawLine(edges.last(), y, edges.first(), y, rule)
    }
    canvas.drawLine(edges.last(), bottom, edges.first(), bottom, rule)
    edges.forEach { canvas.drawLine(it, top, it, bottom, rule) }
    canvas.endTable(table, rule)
    canvas.send(context, "progress", "اشتراک‌گذاری پیشرفت")
}

// One day of a shared month
internal class SharedDay(val number: String, val isClass: Boolean, val exam: Boolean, val plannedExam: Boolean,
                         val selected: Boolean, val today: Boolean)

// Draws the framed month just as it stands on the calendar page: header, days and legend inside the
// rounded frame. Absences and the pace against the plan stay private and are left out.
internal fun shareCalendar(context: Context, titles: List<String>, month: String, blanks: Int, days: List<SharedDay>, dark: Boolean,
                           pdf: Boolean) {
    // The colors of the app's dark and light themes
    val page = if (dark) 0xFF151515.toInt() else 0xFFF7F6F2.toInt()
    val ink = if (dark) 0xFFF0EFEB.toInt() else 0xFF1C1C1A.toInt()
    val bar = if (dark) 0xFF2C2C2A.toInt() else 0xFFE4E3DE.toInt()
    val frame = if (dark) 0xFF333331.toInt() else 0xFFD5D4CF.toInt()
    val accent = Look.accentArgb(dark)
    val green = 0x5966BB6A
    val yellow = 0xFFFFEB3B.toInt()

    // Sizes are the screen's dp, for a frame 336 dp wide with 8 dp around it
    val width = 1080
    val dp = width / 352f
    val left = 8 * dp
    val right = width - left
    // The titles stand above the frame
    val line = 64f
    val top = 8 * dp + titles.size * line + 24f
    val headerBottom = top + 36 * dp
    val daysTop = headerBottom + 20 * dp
    val daysBottom = daysTop + 6 * 40 * dp
    val bottom = daysBottom + 52 * dp
    val canvas = Sheet(context, width, (bottom + 8 * dp).toInt(), pdf)
    canvas.drawColor(page)
    val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    fun write(value: String, center: Float, y: Float, size: Float, color: Int = ink) {
        text.textSize = size * dp
        text.color = color
        canvas.drawText(value, center, y - (text.ascent() + text.descent()) / 2, text)
    }

    text.typeface = canvas.title
    titles.forEachIndexed { i, title ->
        text.textSize = if (i == 0) 42f else 36f
        text.color = ink
        val fitted = TextUtils.ellipsize(title, text, right - left, TextUtils.TruncateAt.END).toString()
        canvas.drawText(fitted, width / 2f, 8 * dp + i * line + line / 2 - (text.ascent() + text.descent()) / 2, text)
    }

    val area = android.graphics.RectF(left, top, right, bottom)
    canvas.startTable(area)
    fill.color = bar
    canvas.drawRect(left, top, right, headerBottom, fill)
    text.typeface = canvas.title
    write(month, width / 2f, (top + headerBottom) / 2, 17f)

    val cell = (right - left - 16 * dp) / 7
    val start = right - 8 * dp
    text.typeface = canvas.heading
    listOf("ش", "ی", "د", "س", "چ", "پ", "ج").forEachIndexed { i, name ->
        write(name, start - (i + 0.5f) * cell, headerBottom + 10 * dp, 12f, accent)
    }

    text.typeface = canvas.body
    days.forEachIndexed { i, day ->
        val at = blanks + i
        val x = start - (at % 7 + 1) * cell
        val y = daysTop + (at / 7) * 40 * dp
        val box = android.graphics.RectF(x + 2 * dp, y + 2 * dp, x + cell - 2 * dp, y + 38 * dp)
        if (day.exam || day.isClass) {
            fill.style = Paint.Style.FILL
            fill.color = if (day.exam) yellow else green
            canvas.drawRoundRect(box, 8 * dp, 8 * dp, fill)
        }
        if (day.selected || day.plannedExam) {
            fill.style = Paint.Style.STROKE
            fill.strokeWidth = 2 * dp
            fill.color = if (day.selected) 0xFF2979FF.toInt() else yellow
            val line = android.graphics.RectF(box).apply { inset(dp, dp) }
            canvas.drawRoundRect(line, 7 * dp, 7 * dp, fill)
        }
        // Fridays are faint, as on the screen
        val color = if (day.exam) Color.BLACK else if (at % 7 == 6) ink and 0x00FFFFFF or 0x59000000 else ink
        write(day.number, box.centerX(), box.centerY(), 13f, color)
        if (day.today) {
            fill.style = Paint.Style.FILL
            fill.color = color
            canvas.drawRect(box.centerX() - 7 * dp, box.bottom - 4 * dp, box.centerX() + 7 * dp,
                box.bottom - 2 * dp, fill)
        }
    }

    // The legend, from the right
    val middle = daysBottom + 22 * dp
    fill.style = Paint.Style.FILL
    text.textSize = 12 * dp
    val lesson = "کلاس درس"
    val exam = "آزمون"
    var edge = right - 12 * dp
    var wide = text.measureText(lesson)
    fill.color = 0xFF66BB6A.toInt()
    canvas.drawCircle(edge - 5 * dp, middle, 5 * dp, fill)
    write(lesson, edge - 16 * dp - wide / 2, middle, 12f)
    edge -= 16 * dp + wide + 24 * dp
    wide = text.measureText(exam)
    val pill = android.graphics.RectF(edge - 44 * dp - wide, middle - 18 * dp, edge, middle + 18 * dp)
    if (days.any { it.selected && it.exam }) {
        fill.color = yellow and 0x00FFFFFF or 0x4D000000
        canvas.drawRoundRect(pill, 18 * dp, 18 * dp, fill)
    }
    fill.style = Paint.Style.STROKE
    fill.strokeWidth = 1.5f * dp
    fill.color = yellow
    canvas.drawRoundRect(pill, 18 * dp, 18 * dp, fill)
    fill.style = Paint.Style.FILL
    canvas.drawCircle(edge - 19 * dp, middle, 5 * dp, fill)
    write(exam, edge - 30 * dp - wide / 2, middle, 12f)

    canvas.endTable(area, Paint().apply { color = frame; strokeWidth = dp })
    canvas.send(context, "calendar", "اشتراک‌گذاری تقویم")
}

// One lesson written inside a timetable cell
internal class CellLine(val text: String, val soft: Boolean)

// Draws the weekly timetable right to left: days are rows, the day names on the right.
// cells[day][period] holds the lines of that cell, empty when there is no lesson.
internal fun shareTimetable(context: Context, titles: List<String>, days: List<String>,
                            cells: List<List<List<CellLine>>>, dark: Boolean, shadeEmpty: Boolean = false,
                            fills: Map<Pair<Int, Int>, Int> = emptyMap(), legend: List<Pair<Int, String>> = emptyList(), pdf: Boolean = false) {
    val colors = palette(dark)
    val columns = cells.maxOf { it.size }
    val margin = 40f
    val dayWidth = 170f
    val width = maxOf(1080, (2 * margin + dayWidth).toInt() + columns * 180)
    val cell = (width - 2 * margin - dayWidth) / columns
    val line = 64f
    val header = 72f
    val textLine = 44f
    val top = margin + titles.size * line + 24f
    val heights = cells.map { day -> maxOf(120f, (day.maxOfOrNull { it.size } ?: 0) * textLine + 28f) }
    val bottom = top + header + heights.sum()
    val legendHeight = if (legend.isEmpty()) 0f else 24f + legend.size * line
    val canvas = Sheet(context, width, (bottom + legendHeight + margin).toInt(), pdf)
    canvas.drawColor(colors.page)
    val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = canvas.body
        textAlign = Paint.Align.CENTER
    }
    val fill = Paint().apply { color = colors.band }
    val rule = Paint().apply { color = colors.rule; strokeWidth = 2f }

    fun write(value: String, center: Float, y: Float, room: Float, size: Float, color: Int = colors.ink) {
        text.textSize = size
        text.color = color
        val fitted = TextUtils.ellipsize(value, text, room, TextUtils.TruncateAt.END).toString()
        canvas.drawText(fitted, center, y - (text.ascent() + text.descent()) / 2, text)
    }
    text.typeface = canvas.title
    titles.forEachIndexed { i, title ->
        write(title, width / 2f, margin + i * line + line / 2, width - 2 * margin, if (i == 0) 42f else 36f)
    }
    text.typeface = canvas.body

    val left = margin
    val right = width - margin
    val dayStart = right - dayWidth
    val table = android.graphics.RectF(left, top, right, bottom)
    canvas.startTable(table)
    canvas.drawRect(left, top, right, top + header, fill)
    canvas.drawRect(dayStart, top, right, bottom, fill)
    text.typeface = canvas.heading
    write("روز", dayStart + dayWidth / 2, top + header / 2, dayWidth - 16f, 32f)
    for (i in 0 until columns)
        write("زنگ ${faNumber(i + 1)}", dayStart - (i + 0.5f) * cell, top + header / 2, cell - 16f, 32f)

    text.typeface = canvas.body
    var y = top + header
    cells.forEachIndexed { day, periods ->
        val height = heights[day]
        canvas.drawLine(left, y, right, y, rule)
        write(days[day], dayStart + dayWidth / 2, y + height / 2, dayWidth - 16f, 32f)
        periods.forEachIndexed { i, lines ->
            if (shadeEmpty && lines.isEmpty()) canvas.drawRect(
                dayStart - (i + 1) * cell, y, dayStart - i * cell, y + height,
                Paint().apply { color = if (dark) Color.rgb(48, 48, 48) else Color.rgb(215, 215, 215) })
            val marked = fills[day to i]
            if (marked != null) canvas.drawRect(
                dayStart - (i + 1) * cell, y, dayStart - i * cell, y + height, Paint().apply { color = marked })
            val start = y + (height - lines.size * textLine) / 2
            lines.forEachIndexed { j, l ->
                write(l.text, dayStart - (i + 0.5f) * cell, start + (j + 0.5f) * textLine, cell - 12f,
                    if (l.soft) 26f else 32f, if (l.soft && marked == null) colors.soft else colors.ink)
            }
        }
        y += height
    }
    canvas.drawLine(left, top, right, top, rule)
    canvas.drawLine(left, bottom, right, bottom, rule)
    for (i in 0..columns) canvas.drawLine(left + i * cell, top, left + i * cell, bottom, rule)
    canvas.drawLine(right, top, right, bottom, rule)
    canvas.endTable(table, rule)

    // The meaning of each colour, under the table on the right
    text.textAlign = Paint.Align.RIGHT
    legend.forEachIndexed { i, (color, label) ->
        val middle = bottom + 24f + i * line + line / 2
        canvas.drawRect(right - 44f, middle - 22f, right, middle + 22f, Paint().apply { this.color = color })
        write(label, right - 64f, middle, width - 2 * margin - 64f, 32f)
    }

    canvas.send(context, "schedule", "اشتراک‌گذاری برنامه")
}

private const val ROUNDS = 20000

private fun sha256(vararg parts: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").run { parts.forEach { update(it) }; digest() }

private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(java.util.Locale.US, it.toInt() and 255) }

// A web page where each student sees only their own score by entering the national code.
// Every record is locked with a key made from that code; assets/grades.html opens it the same way.
// Each row is national code, name and the score as shown.
internal fun shareGradePage(context: Context, titles: List<String>, rows: List<Triple<String, String, String>>) {
    val salt = hex(ByteArray(16).also { SecureRandom().nextBytes(it) })
    val saltBytes = salt.toByteArray()
    val records = JSONObject()
    var missing = 0
    rows.forEach { (rawCode, name, score) ->
        val digits = latinDigits(rawCode).filter { it.isDigit() }
        if (digits.length !in 8..10) {
            missing++
            return@forEach
        }
        var key = sha256(digits.padStart(10, '0').toByteArray(), saltBytes)
        repeat(ROUNDS) { key = sha256(key, saltBytes) }
        val plain = JSONObject().put("n", name).put("s", score).toString().toByteArray()
        var pad = ByteArray(0)
        val box = ByteArray(plain.size) { i ->
            if (i % 32 == 0) pad = sha256(key, byteArrayOf(1, (i / 32).toByte()))
            (plain[i].toInt() xor pad[i % 32].toInt()).toByte()
        }
        records.put(hex(sha256(key, byteArrayOf(0))), hex(box))
    }
    if (records.length() == 0) {
        Toast.makeText(context, "هیچ دانش‌آموزی کد ملی ندارد.", Toast.LENGTH_LONG).show()
        return
    }
    if (missing > 0)
        Toast.makeText(context, "${faNumber(missing)} دانش‌آموز بدون کد ملی در صفحه نیستند.", Toast.LENGTH_LONG).show()
    val data = JSONObject().put("salt", salt).put("rounds", ROUNDS)
        .put("titles", JSONArray(titles)).put("records", records)
    val page = context.assets.open("grades.html").bufferedReader().use { it.readText() }
        .replace("/*DATA*/null", data.toString().replace("<", "\\u003c"))
    val file = File(File(context.cacheDir, "share").apply { mkdirs() }, "grades.html")
    file.writeText(page)
    sendFile(context, file, "text/html", "اشتراک‌گذاری صفحهٔ نمره‌ها")
}

// Tables in the pictures have the same rounded corners as in the app (12 dp, about 36 px here)
internal const val CORNER = 36f

internal fun Canvas.startTable(area: android.graphics.RectF, corner: Float = CORNER) {
    save()
    clipPath(android.graphics.Path().apply { addRoundRect(area, corner, corner, android.graphics.Path.Direction.CW) })
}

internal fun Canvas.endTable(area: android.graphics.RectF, rule: Paint, corner: Float = CORNER) {
    restore()
    drawRoundRect(area, corner, corner, Paint(rule).apply { style = Paint.Style.STROKE; isAntiAlias = true })
}

internal fun sendFile(context: Context, file: File, mime: String, chooser: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, chooser))
}
