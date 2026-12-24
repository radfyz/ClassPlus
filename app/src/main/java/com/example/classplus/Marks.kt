package com.example.classplus

import androidx.compose.ui.draw.alpha
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.json.JSONObject

// Highlighted periods of the all-schools table, kept per school year.
// A mark belongs to a day and a period, whatever lesson is written there.
// colors holds the palette position chosen for each of the two pens
internal data class Marks(val cells: Map<String, Int>, val labels: List<String>, val colors: List<Int> = DefaultColors)

internal const val ERASER = -1
// Gold, teal, blue, purple, red, green: the same position in both looks
private val DarkMarks = listOf(0xFF6B5518, 0xFF17594F, 0xFF1F4A73, 0xFF4C3A73, 0xFF6E2F2F, 0xFF35591F)
private val LightMarks = listOf(0xFFF6DF8F, 0xFFAEE0D9, 0xFFBBD6F5, 0xFFD9CCF5, 0xFFF5C2C0, 0xFFCBE6A8)
private val DefaultColors = listOf(0, 1)
private val DefaultLabels = listOf("رنگ ۱", "رنگ ۲")

internal fun markKey(day: Int, period: Int) = "${day}_$period"

// color is a palette position, such as marks.colors[mark - 1]
internal fun markColor(color: Int, dark: Boolean) = (if (dark) DarkMarks else LightMarks)[color]

internal fun loadMarks(c: Context, year: Int): Marks {
    val json = JSONObject(store(c).getString("marks:$year", "{}") ?: "{}")
    val cells = json.optJSONObject("cells") ?: JSONObject()
    val labels = json.optJSONArray("labels")
    val colors = json.optJSONArray("colors")
    return Marks(
        cells.keys().asSequence().associateWith { cells.getInt(it) }.filterValues { it == 1 || it == 2 },
        DefaultLabels.mapIndexed { i, label -> labels?.optString(i)?.ifEmpty { label } ?: label },
        DefaultColors.mapIndexed { i, color -> (colors?.optInt(i, color) ?: color).coerceIn(0, DarkMarks.lastIndex) })
}

internal fun saveMarks(c: Context, year: Int, marks: Marks) {
    val json = JSONObject().put("cells", JSONObject(marks.cells)).put("labels", org.json.JSONArray(marks.labels))
        .put("colors", org.json.JSONArray(marks.colors))
    store(c).edit().putString("marks:$year", json.toString()).apply()
}

// A second tap with the same pen, or the eraser, clears the cell
internal fun Marks.tapped(key: String, pen: Int) =
    copy(cells = if (pen == ERASER || cells[key] == pen) cells - key else cells + (key to pen))

// The two pens with their labels, and the eraser; tapping the chosen one again puts it down
@Composable
internal fun MarkBar(marks: Marks, pen: Int, choose: (Int) -> Unit, change: (Int, String, Int) -> Unit) {
    var editing by remember { mutableStateOf<Int?>(null) }
    Column {
        for (mark in 1..2) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.height(48.dp)
                .selectable(pen == mark, role = Role.RadioButton) { choose(if (pen == mark) 0 else mark) },
                verticalAlignment = Alignment.CenterVertically) {
                // Same button, size and chosen ring as the eraser
                CircleButton(true, marks.labels[mark - 1], { choose(if (pen == mark) 0 else mark) }) { ink ->
                    drawCircle(Color(markColor(marks.colors[mark - 1], !Look.light)), radius = 240f, center = Offset(240f, 240f))
                    if (pen == mark) drawCircle(ink, radius = 230f, center = Offset(240f, 240f), style = Stroke(20f))
                }
                Spacer(Modifier.width(10.dp))
                T(marks.labels[mark - 1], size = 13)
            }
            EditButton { editing = mark }
        }
        EraserButton(pen == ERASER) { choose(if (pen == ERASER) 0 else ERASER) }
        if (pen != 0) T("روی خانه‌های جدول بزنید.", size = 12, color = Accent)
    }
    editing?.let { mark ->
        var text by remember(mark) { mutableStateOf(marks.labels[mark - 1]) }
        var color by remember(mark) { mutableStateOf(marks.colors[mark - 1]) }
        // The other pen's color is faded and cannot be picked, so the two stay distinct
        val taken = marks.colors[2 - mark]
        AlertDialog(onDismissRequest = { editing = null },
            text = {
                Column {
                    OutlinedTextField(text, { text = it }, singleLine = true, label = { T("برچسب رنگ") })
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        DarkMarks.indices.forEach { i ->
                            val name = listOf("طلایی", "فیروزه‌ای", "آبی", "بنفش", "قرمز", "سبز")[i]
                            Box(Modifier.weight(1f).aspectRatio(1f)
                                .selectable(color == i, enabled = i != taken, role = Role.RadioButton) { color = i }
                                .semantics { contentDescription = name }
                                .padding(3.dp).alpha(if (i == taken) 0.25f else 1f).clip(CircleShape)
                                .background(Color(markColor(i, !Look.light)))
                                .border(if (color == i) 3.dp else 0.5.dp, if (color == i) Ink else SoftLine, CircleShape))
                        }
                    }
                }
            },
            confirmButton = { IconPill(true, enabled = text.isNotBlank()) {
                change(mark, text.trim(), color)
                editing = null
            } },
            dismissButton = { CancelButton { editing = null } })
    }
}

// Same round button as undo and redo; the eraser is drawn on a 24x24 grid and ringed while chosen
@Composable
private fun EraserButton(chosen: Boolean, onClick: () -> Unit) =
    Box(Modifier.semantics { selected = chosen }) {
        CircleButton(true, "پاک‌کن", onClick) { color ->
            if (chosen) drawCircle(color, radius = 230f, center = Offset(240f, 240f), style = Stroke(20f))
            val path = PathParser().parsePathString(
                "M14.5 4.2a1.8 1.8 0 0 1 2.6 0l3.7 3.7a1.8 1.8 0 0 1 0 2.6L11.5 19.8H7.8L3.2 15.2a1.8 1.8 0 0 1 0-2.6Z" +
                    "M8.5 7.5l8 8M11.5 19.8H21"
            ).toPath()
            translate(138f, 138f) {
                scale(8.5f, pivot = Offset.Zero) {
                    drawPath(path, color, style = Stroke(1.76f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
