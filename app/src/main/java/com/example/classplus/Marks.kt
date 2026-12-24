package com.example.classplus

import android.content.Context
import androidx.compose.foundation.background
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
internal data class Marks(val cells: Map<String, Int>, val labels: List<String>)

internal const val ERASER = -1
private val DarkMarks = listOf(0xFF6B5518, 0xFF17594F)
private val LightMarks = listOf(0xFFF6DF8F, 0xFFAEE0D9)
private val DefaultLabels = listOf("رنگ ۱", "رنگ ۲")

internal fun markKey(day: Int, period: Int) = "${day}_$period"

// mark is 1 or 2
internal fun markColor(mark: Int, dark: Boolean) = (if (dark) DarkMarks else LightMarks)[mark - 1]

internal fun loadMarks(c: Context, year: Int): Marks {
    val json = JSONObject(store(c).getString("marks:$year", "{}") ?: "{}")
    val cells = json.optJSONObject("cells") ?: JSONObject()
    val labels = json.optJSONArray("labels")
    return Marks(
        cells.keys().asSequence().associateWith { cells.getInt(it) }.filterValues { it == 1 || it == 2 },
        DefaultLabels.mapIndexed { i, label -> labels?.optString(i)?.ifEmpty { label } ?: label })
}

internal fun saveMarks(c: Context, year: Int, marks: Marks) {
    val json = JSONObject().put("cells", JSONObject(marks.cells)).put("labels", org.json.JSONArray(marks.labels))
    store(c).edit().putString("marks:$year", json.toString()).apply()
}

// A second tap with the same pen, or the eraser, clears the cell
internal fun Marks.tapped(key: String, pen: Int) =
    copy(cells = if (pen == ERASER || cells[key] == pen) cells - key else cells + (key to pen))

// The two pens with their labels, and the eraser; tapping the chosen one again puts it down
@Composable
internal fun MarkBar(marks: Marks, pen: Int, choose: (Int) -> Unit, rename: (Int, String) -> Unit) {
    var editing by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.padding(horizontal = 8.dp)) {
        for (mark in 1..2) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(44.dp)
                .selectable(pen == mark, role = Role.RadioButton) { choose(if (pen == mark) 0 else mark) },
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp).clip(CircleShape)
                    .background(Color(markColor(mark, !Look.light)))
                    .border(if (pen == mark) 3.dp else 0.5.dp, if (pen == mark) Ink else SoftLine, CircleShape))
                Spacer(Modifier.width(10.dp))
                T(marks.labels[mark - 1], size = 13)
            }
            EditButton { editing = mark }
        }
        TextButton({ choose(if (pen == ERASER) 0 else ERASER) }) {
            T(if (pen == ERASER) "پاک‌کن ✓" else "پاک‌کن", size = 13, color = Accent)
        }
        if (pen != 0) T("روی خانه‌های جدول بزنید.", size = 12, color = Accent)
    }
    editing?.let { mark ->
        var text by remember(mark) { mutableStateOf(marks.labels[mark - 1]) }
        AlertDialog(onDismissRequest = { editing = null },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { T("برچسب رنگ") }) },
            confirmButton = { IconPill(true, enabled = text.isNotBlank()) {
                rename(mark, text.trim())
                editing = null
            } },
            dismissButton = { CancelButton { editing = null } })
    }
}
