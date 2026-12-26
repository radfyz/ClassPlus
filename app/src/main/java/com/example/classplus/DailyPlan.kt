package com.example.classplus

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import java.io.File

// The parts of a daily lesson plan: stored key and label
private val DailyFields = listOf(
    "goal" to "هدف کلی",
    "aims" to "اهداف رفتاری",
    "method" to "روش تدریس",
    "tools" to "رسانه و وسایل آموزشی",
    "start" to "ایجاد انگیزه و ارزشیابی ورودی (با زمان)",
    "teach" to "ارائهٔ درس و فعالیت‌ها (با زمان)",
    "check" to "جمع‌بندی و ارزشیابی پایانی (با زمان)",
    "homework" to "تکلیف"
)

internal fun whenText(item: PlanItem): String {
    if (item.id < 0)
        return "شهریور، هفتهٔ ${WEEKS[earlyWeekOf(item.id)]}، جلسهٔ ${faNumber(sessionOf(item.id))}"
    val month = (item.id / 100).toInt()
    val week = (item.id / 10 % 10).toInt()
    val session = (item.id % 10).toInt()
    return "${MONTHS[month]}، هفتهٔ ${WEEKS[week]}، جلسهٔ ${faNumber(session)}"
}

// One entry for each lesson of the yearly plan; exam sessions have no daily plan
@Composable
internal fun DailyPlans(plan: Plan, start: Long?, started: () -> Unit, closed: () -> Unit,
                        save: (PlanItem) -> Unit) {
    val context = LocalContext.current
    var openId by remember(plan.id) { mutableStateOf(start) }
    LaunchedEffect(Unit) { started() }
    val lessons = plan.items.filter { !it.exam }.sortedBy { it.id }

    if (lessons.isEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
        T("ابتدا جلسه‌ها را در طرح درس سالانه ثبت کنید.", color = Accent)
    }
    else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        items(lessons, key = { it.id }) { item ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).border(1.dp, Line, RoundedCornerShape(12.dp))
                    .clickable { openId = item.id }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(item.title, size = 14)
                    T(whenText(item), size = 11)
                }
                T(if (item.daily.isEmpty()) "＋" else "✓", size = 17, color = Accent)
            }
        }
    }

    val item = lessons.find { it.id == openId } ?: return
    var values by remember(item.id) { mutableStateOf(item.daily) }
    fun cleaned() = item.copy(daily = values.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() })
    AlertDialog(
        // A tap outside must not throw away what was typed
        onDismissRequest = {},
        title = { T("طرح درس روزانه: ${item.title}", size = 16) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                T(whenText(item), size = 12)
                DailyFields.forEach { (key, label) ->
                    OutlinedTextField(values[key] ?: "", { values = values + (key to it) },
                        Modifier.fillMaxWidth(), label = { T(label, size = 12) }, minLines = 2)
                }
                Pill("ذخیره و خروجی PDF", Modifier.fillMaxWidth()) {
                    val new = cleaned()
                    save(new)
                    shareDailyPdf(context, plan.name, new)
                }
            }
        },
        confirmButton = { SaveButton { save(cleaned()); openId = null; closed() } },
        dismissButton = { CancelButton { openId = null; closed() } }
    )
}

// A4 pages; long text continues on the next page line by line
private fun shareDailyPdf(context: Context, planName: String, item: PlanItem) {
    val document = PdfDocument()
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.vazirmatn_text)
        color = Color.BLACK
    }
    var number = 1
    var page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
    var y = 36f

    fun write(value: String, size: Float, gap: Float = 4f) {
        paint.textSize = size
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, 523)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(android.text.TextDirectionHeuristics.RTL).build()
        for (i in 0 until layout.lineCount) {
            val top = layout.getLineTop(i)
            val height = layout.getLineBottom(i) - top
            if (y + height > 806f) {
                document.finishPage(page)
                page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
                y = 36f
            }
            page.canvas.save()
            page.canvas.translate(36f, y - top)
            page.canvas.clipRect(0, top, 523, top + height)
            layout.draw(page.canvas)
            page.canvas.restore()
            y += height
        }
        y += gap
    }

    write("طرح درس روزانهٔ $planName", 16f)
    write("${item.title} — ${whenText(item)}", 12f)
    if (item.pages.isNotBlank()) write("صفحات/ فصل‌ها: ${item.pages}", 11f)
    if (item.solved.isNotBlank()) write("مثال‌ها، فعالیت‌ها و تمرین‌ها: ${item.solved}", 11f)
    DailyFields.forEach { (key, label) ->
        y += 8f
        write("● $label", 12f)
        write(item.daily[key] ?: "..........", 11f)
    }

    document.finishPage(page)
    val file = File(File(context.cacheDir, "share").apply { mkdirs() }, "daily-lesson-plan.pdf")
    file.outputStream().use { document.writeTo(it) }
    document.close()
    sendFile(context, file, "application/pdf", "اشتراک‌گذاری طرح درس")
}
