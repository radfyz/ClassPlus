package com.example.classplus

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalContext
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

// One line of the table: the number, the name and the change stay put, the exams scroll together.
// `unit` is one weight of the gradebook's table, whose columns are 0.5, 2, 1 and 0.8.
@Composable
private fun ProgressRow(unit: Dp, scroll: ScrollState, fill: Color, corners: Modifier, number: @Composable () -> Unit,
                        name: @Composable () -> Unit, cells: @Composable () -> Unit, change: @Composable () -> Unit) =
    Row(Modifier.height(IntrinsicSize.Min).heightIn(min = 52.dp).then(corners)) {
        ProgressCell(unit * 0.5f, fill, number)
        ProgressCell(unit * 2f, fill, name)
        Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll)) { cells() }
        ProgressCell(unit * 0.8f, fill, change)
    }

// Every student's scores in the exams of one subject, scaled to 20, oldest first (on the right)
@Composable
internal fun ProgressScreen(heading: String, subject: String, all: List<Exam>, students: List<Student>,
                            close: () -> Unit) {
    BackHandler { close() }
    val context = LocalContext.current
    val exams = all.filter { it.subject == subject }.sortedBy { it.date }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        T(heading, Modifier.fillMaxWidth().padding(16.dp), 19)
        T("پیشرفت" + if (subject.isEmpty()) "" else "/ $subject", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), 17)
        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            // The same column widths as the gradebook; more exams are reached by scrolling
            val unit = maxWidth / 4.3f
            val column = unit
          Column {
            // Sits right above the trend column, centred on it
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(Modifier.width(unit * 0.8f), Alignment.Center) {
                    ThemedShareButton(TableKind.PROGRESS) { dark, pdf ->
                        shareProgress(context,
                            listOf(heading, "پیشرفت" + if (subject.isEmpty()) "" else "/ $subject", "نمره‌ها از ۲۰"),
                            exams.map { it.title.ifEmpty { showDate(it.date) } },
                            students.map { s ->
                                val values = exams.map { e -> e.scores[s.code]?.toDoubleOrNull()?.let { it / e.max * 20 } }
                                val last = values.filterNotNull().takeLast(2)
                                Triple("${s.first} ${s.last}",
                                    exams.mapIndexed { i, e ->
                                        values[i]?.let { score(it) } ?: if (e.scores[s.code] == ABSENT) "غایب" else "-"
                                    },
                                    if (last.size < 2) "-" else if (last[1] > last[0]) "▲"
                                    else if (last[1] < last[0]) "▼" else "=")
                            }, dark, pdf)
                    }
                }
            }
            ProgressRow(unit, scroll, HeaderFill, Modifier.tableCorners(true, students.isEmpty()), { T("ردیف", size = 11) }, { T("دانش‌آموز", size = 12) }, {
                exams.forEach { ProgressCell(column, HeaderFill) { T(it.title.ifEmpty { showDate(it.date) }, size = 11) } }
            }, { T("روند", size = 11) })
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(students) { row, s ->
                    val values = exams.map { e -> e.scores[s.code]?.toDoubleOrNull()?.let { it / e.max * 20 } }
                    ProgressRow(unit, scroll, Color.Transparent, Modifier.tableCorners(false, row == students.lastIndex), { T(faNumber(row + 1)) },
                        { T("${s.first} ${s.last}", size = 13) }, {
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
