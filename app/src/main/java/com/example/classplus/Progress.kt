package com.example.classplus

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
internal fun ProgressIcon() = Canvas(Modifier.size(22.dp).semantics { contentDescription = "پیشرفت" }) {
    val path = PathParser().parsePathString("M3 17l6-6 4 4 8-8M15 7h6v6").toPath()
    val color = Accent
    scale(size.width / 24f, pivot = Offset.Zero) {
        drawPath(path, color, style = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun score(n: Double) = String.format(Locale.US, "%.2f", n).trimEnd('0').trimEnd('.')
    .map { if (it in '0'..'9') '۰' + (it - '0') else if (it == '.') '٫' else it }.joinToString("")

@Composable
private fun ProgressCell(width: Dp, fill: Color = Color.Transparent, content: @Composable () -> Unit) =
    Box(Modifier.width(width).fillMaxHeight().background(fill).border(0.5.dp, SoftLine).padding(3.dp), Alignment.Center) {
        ProvideTextStyle(TextStyle(textAlign = TextAlign.Center)) { content() }
    }

// One line of the table: the name and the change stay put, the exams scroll together
@Composable
private fun ProgressRow(scroll: ScrollState, fill: Color, name: @Composable () -> Unit,
                 cells: @Composable () -> Unit, change: @Composable () -> Unit) =
    Row(Modifier.height(IntrinsicSize.Min).heightIn(min = 48.dp)) {
        ProgressCell(120.dp, fill, name)
        Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll)) { cells() }
        ProgressCell(40.dp, fill, change)
    }

// Every student's scores in the exams of one subject, scaled to 20, oldest first (on the right)
@Composable
internal fun ProgressScreen(heading: String, subject: String, all: List<Exam>, students: List<Student>,
                            close: () -> Unit) {
    BackHandler { close() }
    val exams = all.filter { it.subject == subject }.sortedBy { it.date }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        T(heading, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), 15, Accent)
        T("پیشرفت" + if (subject.isEmpty()) "" else " - $subject", Modifier.padding(16.dp), 19)
        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            // A few exams share the free width; many keep their size and scroll
            val column = maxOf(76.dp, (maxWidth - 160.dp) / maxOf(exams.size, 1))
          Column {
            ProgressRow(scroll, HeaderFill, { T("دانش‌آموز", size = 12) }, {
                exams.forEach { ProgressCell(column, HeaderFill) { T(it.title.ifEmpty { showDate(it.date) }, size = 11) } }
            }, { T("روند", size = 11) })
            LazyColumn(Modifier.weight(1f)) {
                items(students) { s ->
                    val values = exams.map { e -> e.scores[s.code]?.toDoubleOrNull()?.let { it / e.max * 20 } }
                    ProgressRow(scroll, Color.Transparent, { T("${s.first} ${s.last}", size = 12) }, {
                        exams.forEachIndexed { i, e ->
                            val v = values[i]
                            ProgressCell(column) {
                                T(if (v != null) score(v) else if (e.scores[s.code] == ABSENT) "غایب" else "-", size = 13)
                            }
                        }
                    }, {
                        // Compares the last two scores the student has
                        val last = values.filterNotNull().takeLast(2)
                        if (last.size < 2) T("-")
                        else if (last[1] > last[0]) T("▲", color = Color(0xFF4CAF50))
                        else if (last[1] < last[0]) T("▼", color = Color(0xFFE5534B))
                        else T("=")
                    })
                }
            }
          }
        }
        T("نمره‌ها از ۲۰؛ روند: مقایسهٔ دو نمرهٔ آخر", Modifier.fillMaxWidth().padding(horizontal = 16.dp), 11, Accent)
        Pill("بستن", Modifier.fillMaxWidth().padding(12.dp), onClick = close)
    }
}
