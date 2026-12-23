package com.example.classplus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import java.util.Locale

private fun num(n: Double) = String.format(Locale.US, "%.2f", n).trimEnd('0').trimEnd('.')
    .map { if (it in '0'..'9') '۰' + (it - '0') else if (it == '.') '٫' else it }.joinToString("")

// A score out of 20; null for absent or empty
private fun Exam.of20(code: String) = scores[code]?.toDoubleOrNull()?.let { it / max * 20 }

@Composable
internal fun StatsDialog(exam: Exam, students: List<Student>, close: () -> Unit) {
    val ranked = students.mapNotNull { s -> exam.scores[s.code]?.toDoubleOrNull()?.let { s to it } }
        .sortedByDescending { it.second }
    AlertDialog(onDismissRequest = close,
        title = { T("آمار ${exam.title}", size = 17) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (ranked.isEmpty()) T("هنوز نمره‌ای ثبت نشده.")
                else {
                    val values = ranked.map { it.second }
                    val scaled = values.map { it / exam.max * 20 }
                    T("تعداد نمره‌ها: ${faNumber(values.size)}")
                    T("میانگین: ${num(values.average())}", color = Accent)
                    T("بالاترین: ${num(values.first())}")
                    T("پایین‌ترین: ${num(values.last())}")
                    T("زیر ۱۰ (از ۲۰): ${faNumber(scaled.count { it < 10 })}")
                    Spacer(Modifier.height(12.dp))
                    listOf("بالای ۱۵" to scaled.count { it > 15 },
                        "۱۰ تا ۱۵" to scaled.count { it >= 10 && it <= 15 },
                        "زیر ۱۰" to scaled.count { it < 10 }).forEach { (label, count) ->
                        T("$label: ${faNumber(count)}", size = 12)
                        Box(Modifier.fillMaxWidth().height(10.dp).background(ButtonFill)) {
                            Box(Modifier.fillMaxWidth(count.toFloat() / values.size).fillMaxHeight().background(Accent))
                        }
                    }
                    T("رتبه‌بندی", Modifier.padding(top = 16.dp, bottom = 4.dp), color = Accent)
                    ranked.forEachIndexed { i, (s, v) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            T("${faNumber(i + 1)}. ${s.first} ${s.last}", Modifier.weight(1f), 13)
                            T(num(v), size = 13)
                        }
                    }
                }
            }
        },
        confirmButton = { CancelButton(close) })
}

// The student's scores out of 20, oldest on the right
@Composable
internal fun ProgressChart(code: String, exams: List<Exam>) {
    val values = exams.sortedBy { it.date }.mapNotNull { it.of20(code) }
    if (values.size < 2) return
    Canvas(Modifier.fillMaxWidth().height(120.dp).padding(8.dp)) {
        val points = values.mapIndexed { i, v ->
            Offset(size.width * (1f - i.toFloat() / (values.size - 1)), size.height * (1f - v.toFloat() / 20f))
        }
        points.zipWithNext().forEach { (a, b) -> drawLine(Accent, a, b, 3.dp.toPx()) }
        points.forEach { drawCircle(Accent, 5.dp.toPx(), it) }
    }
}

internal fun compareToClass(e: Exam, code: String): String {
    val mine = e.scores[code]?.toDoubleOrNull() ?: return ""
    val diff = mine - e.scores.values.mapNotNull { it.toDoubleOrNull() }.average()
    return if (kotlin.math.abs(diff) < 0.005) "برابر میانگین کلاس"
    else num(kotlin.math.abs(diff)) + if (diff > 0) " بالاتر از میانگین کلاس" else " پایین‌تر از میانگین کلاس"
}
