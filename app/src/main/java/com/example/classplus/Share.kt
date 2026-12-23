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
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import java.io.File

// Draws the whole score list as one picture (right to left) and opens Android's share sheet.
// Each row is a student (name or national code, as nameHeader says) and the score as shown.
fun shareScores(context: Context, titles: List<String>, nameHeader: String, rows: List<Pair<String, String>>) {
    val width = 1080
    val margin = 40f
    val line = 64f
    val row = 72f
    val top = margin + titles.size * line + 24f
    val height = (top + (rows.size + 1) * row + margin).toInt()
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.WHITE)
    val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.vazirmatn_text)
        color = Color.BLACK
        textAlign = Paint.Align.CENTER
    }
    val fill = Paint().apply { color = Color.rgb(242, 242, 242) }
    val rule = Paint().apply { color = Color.rgb(190, 190, 190); strokeWidth = 2f }

    fun write(value: String, center: Float, y: Float, room: Float, size: Float) {
        text.textSize = size
        val fitted = TextUtils.ellipsize(value, text, room, TextUtils.TruncateAt.END).toString()
        canvas.drawText(fitted, center, y - (text.ascent() + text.descent()) / 2, text)
    }
    titles.forEachIndexed { i, title ->
        write(title, width / 2f, margin + i * line + line / 2, width - 2 * margin, if (i == 0) 42f else 36f)
    }

    // Column edges from left to right: score, name, row number (on the right)
    val left = margin
    val nameStart = left + 220f
    val numberStart = width - margin - 120f
    val right = width - margin
    for (i in 0..rows.size) {
        val y = top + i * row
        if (i == 0 || i % 2 == 0) canvas.drawRect(left, y, right, y + row, fill)
        val (name, score) = if (i == 0) nameHeader to "نمره" else rows[i - 1]
        write(if (i == 0) "ردیف" else faNumber(i), (numberStart + right) / 2, y + row / 2, right - numberStart - 16f, 32f)
        write(name, (nameStart + numberStart) / 2, y + row / 2, numberStart - nameStart - 24f, 34f)
        write(score, (left + nameStart) / 2, y + row / 2, nameStart - left - 16f, 34f)
        canvas.drawLine(left, y, right, y, rule)
    }
    val bottom = top + (rows.size + 1) * row
    canvas.drawLine(left, bottom, right, bottom, rule)
    for (x in listOf(left, nameStart, numberStart, right)) canvas.drawLine(x, top, x, bottom, rule)

    val folder = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(folder, "scores.png")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "اشتراک‌گذاری نمره‌ها"))
}
