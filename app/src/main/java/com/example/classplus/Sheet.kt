package com.example.classplus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.io.File
import java.util.Locale

// What a shared picture is drawn on: a bitmap saved as PNG, or an SVG file. It takes the same
// calls as Canvas. In SVG the text is stored as shapes, so it looks the same on a device without
// the font. SVG needs Android 8 (API 26), where a path can be turned into points.
internal class Sheet(private val width: Int, height: Int, private val svg: Boolean) {
    private val bitmap = if (svg) null else Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
    private val canvas = bitmap?.let { Canvas(it) }
    private val out = StringBuilder()
    private var clips = 0
    private val head = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
        "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"$width\" height=\"$height\" viewBox=\"0 0 $width $height\">\n"
    private val size = "width=\"$width\" height=\"$height\""

    private fun n(value: Float) = String.format(Locale.US, "%.2f", value)

    private fun paintOf(color: Int, stroke: Float?): String {
        val rgb = String.format(Locale.US, "#%06X", color and 0xFFFFFF)
        val alpha = n(Color.alpha(color) / 255f)
        return if (stroke == null) "fill=\"$rgb\" fill-opacity=\"$alpha\""
        else "fill=\"none\" stroke=\"$rgb\" stroke-opacity=\"$alpha\" stroke-width=\"${n(stroke)}\""
    }

    private fun paintOf(paint: Paint) =
        paintOf(paint.color, if (paint.style == Paint.Style.STROKE) paint.strokeWidth else null)

    fun drawColor(color: Int) {
        if (svg) out.append("<rect $size ${paintOf(color, null)}/>\n") else canvas!!.drawColor(color)
    }

    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
        if (svg) out.append("<rect x=\"${n(left)}\" y=\"${n(top)}\" width=\"${n(right - left)}\" " +
            "height=\"${n(bottom - top)}\" ${paintOf(paint)}/>\n")
        else canvas!!.drawRect(left, top, right, bottom, paint)
    }

    private fun rounded(area: RectF, corner: Float) = "x=\"${n(area.left)}\" y=\"${n(area.top)}\" " +
        "width=\"${n(area.width())}\" height=\"${n(area.height())}\" rx=\"${n(corner)}\""

    fun drawRoundRect(area: RectF, rx: Float, ry: Float, paint: Paint) {
        if (svg) out.append("<rect ${rounded(area, rx)} ${paintOf(paint)}/>\n")
        else canvas!!.drawRoundRect(area, rx, ry, paint)
    }

    fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, paint: Paint) {
        if (svg) out.append("<line x1=\"${n(x1)}\" y1=\"${n(y1)}\" x2=\"${n(x2)}\" y2=\"${n(y2)}\" " +
            "${paintOf(paint.color, paint.strokeWidth)}/>\n")
        else canvas!!.drawLine(x1, y1, x2, y2, paint)
    }

    fun drawCircle(x: Float, y: Float, radius: Float, paint: Paint) {
        if (svg) out.append("<circle cx=\"${n(x)}\" cy=\"${n(y)}\" r=\"${n(radius)}\" ${paintOf(paint)}/>\n")
        else canvas!!.drawCircle(x, y, radius, paint)
    }

    fun drawText(value: String, x: Float, y: Float, paint: Paint) {
        if (!svg) {
            canvas!!.drawText(value, x, y, paint)
            return
        }
        val path = Path()
        paint.getTextPath(value, 0, value.length, x, y, path)
        if (path.isEmpty || android.os.Build.VERSION.SDK_INT < 26) return
        // Triples of length fraction, x, y. A jump keeps the fraction, which starts a new outline
        val points = path.approximate(0.15f)
        out.append("<path ${paintOf(paint.color, null)} d=\"")
        for (i in points.indices step 3) {
            val jump = i == 0 || points[i] == points[i - 3]
            if (i > 0 && jump && points[i + 1] == points[i - 2] && points[i + 2] == points[i - 1]) continue
            out.append(if (jump) 'M' else 'L').append(n(points[i + 1])).append(' ').append(n(points[i + 2]))
        }
        out.append("\"/>\n")
    }

    // Everything drawn until endTable is cut to the rounded corners of the table
    fun startTable(area: RectF) {
        if (svg) {
            clips++
            out.append("<clipPath id=\"table$clips\"><rect ${rounded(area, CORNER)}/></clipPath>\n")
            out.append("<g clip-path=\"url(#table$clips)\">\n")
        } else canvas!!.startTable(area)
    }

    fun endTable(area: RectF, rule: Paint) {
        if (svg) {
            out.append("</g>\n")
            out.append("<rect ${rounded(area, CORNER)} ${paintOf(rule.color, rule.strokeWidth)}/>\n")
        } else canvas!!.endTable(area, rule)
    }

    fun send(context: Context, name: String, chooser: String) {
        val folder = File(context.cacheDir, "share").apply { mkdirs() }
        if (svg) {
            val file = File(folder, "$name.svg")
            file.writeText(head + out + "</svg>\n")
            sendFile(context, file, "image/svg+xml", chooser)
        } else {
            val file = File(folder, "$name.png")
            file.outputStream().use { bitmap!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap!!.recycle()
            sendFile(context, file, "image/png", chooser)
        }
    }
}
