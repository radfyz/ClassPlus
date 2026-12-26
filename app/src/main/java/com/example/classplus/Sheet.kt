package com.example.classplus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.core.content.res.ResourcesCompat
import java.io.File

// What a shared table is drawn on: a bitmap saved as PNG, or a one-page PDF whose text stays text.
// The PDF uses the fonts chosen for the text, the title and the headers; the picture keeps Vazirmatn.
internal class Sheet(context: Context, width: Int, height: Int, private val pdf: Boolean) {
    private val document = if (pdf) PdfDocument() else null
    private val page = document?.startPage(PdfDocument.PageInfo.Builder(width, height, 1).create())
    private val bitmap = if (pdf) null else Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
    private val canvas = page?.canvas ?: Canvas(bitmap!!)

    private val plain = ResourcesCompat.getFont(context, R.font.vazirmatn_text)!!
    val body = if (pdf) outputTypeface(context) else plain
    val title = if (pdf) titleTypeface(context) else plain
    val heading = if (pdf) headingTypeface(context) else plain

    fun drawColor(color: Int) = canvas.drawColor(color)

    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) =
        canvas.drawRect(left, top, right, bottom, paint)

    fun drawRoundRect(area: RectF, rx: Float, ry: Float, paint: Paint) = canvas.drawRoundRect(area, rx, ry, paint)

    fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, paint: Paint) = canvas.drawLine(x1, y1, x2, y2, paint)

    fun drawCircle(x: Float, y: Float, radius: Float, paint: Paint) = canvas.drawCircle(x, y, radius, paint)

    fun drawText(value: String, x: Float, y: Float, paint: Paint) =
        canvas.drawText(if (pdf) pdfText(value) else value, x, y, paint)

    // Everything drawn until endTable is cut to the rounded corners of the table
    fun startTable(area: RectF) {
        canvas.startTable(area)
    }

    fun endTable(area: RectF, rule: Paint) {
        canvas.endTable(area, rule)
    }

    fun send(context: Context, name: String, chooser: String) {
        val folder = File(context.cacheDir, "share").apply { mkdirs() }
        if (document != null) {
            document.finishPage(page!!)
            val file = File(folder, "$name.pdf")
            file.outputStream().use { document.writeTo(it) }
            document.close()
            sendFile(context, file, "application/pdf", chooser)
        } else {
            val file = File(folder, "$name.png")
            file.outputStream().use { bitmap!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap!!.recycle()
            sendFile(context, file, "image/png", chooser)
        }
    }
}
