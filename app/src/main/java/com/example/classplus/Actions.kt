package com.example.classplus

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

@Composable
private fun LineIcon(vararg lines: List<Float>, color: Color = Accent) = Canvas(Modifier.size(20.dp)) {
    lines.forEach { (x1, y1, x2, y2) ->
        drawLine(color, Offset(size.width * x1, size.height * y1), Offset(size.width * x2, size.height * y2),
            1.8.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
internal fun EditButton(onClick: () -> Unit) = IconButton(onClick) {
    // Outlined pencil with a rounded end and a band below it, tip at the bottom left
    Canvas(Modifier.size(20.dp)) {
        val u = size.width / 24f
        val pencil = Path().apply {
            moveTo(16.5f * u, 3.5f * u)
            cubicTo(17.6f * u, 2.4f * u, 19.4f * u, 2.4f * u, 20.5f * u, 3.5f * u)
            cubicTo(21.6f * u, 4.6f * u, 21.6f * u, 6.4f * u, 20.5f * u, 7.5f * u)
            lineTo(8f * u, 20f * u)
            lineTo(3f * u, 21f * u)
            lineTo(4f * u, 16f * u)
            close()
        }
        val w = 1.8.dp.toPx()
        drawPath(pencil, Accent, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(Accent, Offset(14.5f * u, 5.5f * u), Offset(18.5f * u, 9.5f * u), w, StrokeCap.Round)
    }
}

@Composable
internal fun TrashButton(enabled: Boolean = true, onClick: () -> Unit) = IconButton(onClick, enabled = enabled) {
    // Rounded bin with a handle on the lid and two lines inside, drawn on a 24x24 grid
    Canvas(Modifier.size(20.dp)) {
        val bin = PathParser().parsePathString(
            "M3 6h18M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2M19 6v13a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V6M10 11v5M14 11v5"
        ).toPath()
        scale(size.width / 24f, pivot = Offset.Zero) {
            drawPath(bin, if (enabled) Accent else Color.DarkGray, style = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun ConfirmDialog(text: String, dismiss: () -> Unit, yes: () -> Unit) = AlertDialog(
    onDismissRequest = dismiss,
    text = { T(text) },
    confirmButton = { SaveButton(label = "بله") { dismiss(); yes() } },
    dismissButton = { CancelButton(dismiss) }
)

// save returns false when the new name is not accepted, so the dialog stays open
@Composable
internal fun NameDialog(initial: String, dismiss: () -> Unit, save: (String) -> Boolean) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { T("ویرایش نام", size = 17) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true) },
        confirmButton = { SaveButton { if (name.isNotBlank() && save(name.trim())) dismiss() } },
        dismissButton = { CancelButton(dismiss) }
    )
}

// Undo/redo of renames, kept while the app is running. An entry returns false if it could not be applied.
class History {
    private val done = mutableStateListOf<(Selection, Boolean) -> Boolean>()
    private val undone = mutableStateListOf<(Selection, Boolean) -> Boolean>()
    var version by mutableStateOf(0)
        private set
    val canUndo get() = done.isNotEmpty()
    val canRedo get() = undone.isNotEmpty()

    fun add(entry: (Selection, Boolean) -> Boolean) { done.add(entry); undone.clear() }
    fun clear() { done.clear(); undone.clear() }
    fun undo(selection: Selection) = step(done, undone, selection, false)
    fun redo(selection: Selection) = step(undone, done, selection, true)

    private fun step(from: MutableList<(Selection, Boolean) -> Boolean>, to: MutableList<(Selection, Boolean) -> Boolean>,
                     selection: Selection, forward: Boolean) {
        val entry = from.lastOrNull() ?: return
        if (!entry(selection, forward)) return
        from.removeAt(from.lastIndex)
        to.add(entry)
        version++
    }
}

@Composable
internal fun UndoRedo(history: History, selection: Selection) =
    // Arrows keep their usual sides even in the RTL layout
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        // Lines the circles up with the edge of the boxes below
        Row(Modifier.padding(start = 8.dp)) {
            ArrowButton(false, history.canUndo) { history.undo(selection) }
            ArrowButton(true, history.canRedo) { history.redo(selection) }
        }
    }

// The round undo and redo buttons, the same everywhere
@Composable
internal fun ArrowButton(mirrored: Boolean, enabled: Boolean, onClick: () -> Unit) =
    CircleButton(enabled, if (mirrored) "ازنو" else "واگرد", onClick) { arrowIcon(mirrored, it) }

@Composable
internal fun RemoveButton(label: String, onClick: () -> Unit) =
    IconButton(onClick, Modifier.semantics { contentDescription = label }) {
        LineIcon(listOf(0.12f, 0.5f, 0.88f, 0.5f))
    }

@Composable
internal fun AddButton(label: String, onClick: () -> Unit) =
    IconButton(onClick, Modifier.semantics { contentDescription = label }) {
        LineIcon(listOf(0.5f, 0.12f, 0.5f, 0.88f), listOf(0.12f, 0.5f, 0.88f, 0.5f))
    }

private val Cross = arrayOf(listOf(0.2f, 0.2f, 0.8f, 0.8f), listOf(0.8f, 0.2f, 0.2f, 0.8f))
// The one shape of every tick in the app: thin, open, with rounded ends
// Centred in the drawing area; `part` is how much of its width the tick takes
internal fun DrawScope.tick(color: Color, part: Float = 0.72f) {
    val w = size.width * part
    val h = w * 0.87f
    val x = (size.width - w) / 2
    val y = (size.height - h) / 2
    val line = maxOf(w * 0.09f, 1.2.dp.toPx())
    val corner = Offset(x + w * 0.39f, y + h)
    drawLine(color, Offset(x, y + h * 0.49f), corner, line, StrokeCap.Round)
    drawLine(color, corner, Offset(x + w, y), line, StrokeCap.Round)
}

@Composable
internal fun TickMark(color: Color, modifier: Modifier = Modifier.size(20.dp)) =
    Canvas(modifier) { tick(color) }

@Composable
internal fun CancelButton(onClick: () -> Unit) = IconButton(onClick, Modifier.semantics { contentDescription = "لغو" }) {
    LineIcon(*Cross)
}

@Composable
internal fun SaveButton(enabled: Boolean = true, label: String = "ذخیره", onClick: () -> Unit) =
    IconButton(onClick, Modifier.semantics { contentDescription = label }, enabled = enabled) {
        TickMark(if (enabled) Accent else Color.DarkGray)
    }

// The same two icons on the wide buttons at the bottom of a page
@Composable
internal fun IconPill(save: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.height(48.dp).semantics { contentDescription = if (save) "ذخیره" else "لغو" }, enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = ButtonFill, contentColor = Ink)) {
        if (save) TickMark(if (enabled) Ink else Color.DarkGray)
        else LineIcon(*Cross, color = if (enabled) Ink else Color.DarkGray)
    }

// Small rounded check box: blue with a thin white tick when on, grey outline when off
@Composable
internal fun TickBox(checked: Boolean, off: Color = Color(0xFF3C3C3C)) = Canvas(Modifier.size(16.dp)) {
    val corner = CornerRadius(4.5.dp.toPx())
    if (checked) {
        drawRoundRect(Accent, cornerRadius = corner)
        // Dark on the pale accents of the dark theme, white on the deep ones of the light theme
        tick(if (Look.light) Color.White else Color(0xFF151515), 0.62f)
    } else {
        val w = 1.5.dp.toPx()
        drawRoundRect(off, Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
            corner, style = Stroke(w))
    }
}

// The same box as TickBox, with a full-size touch area
@Composable
internal fun CheckTick(checked: Boolean, change: (Boolean) -> Unit) = Box(
    Modifier.size(28.dp, 40.dp).toggleable(checked, role = Role.Checkbox, onValueChange = change),
    Alignment.CenterStart) { TickBox(checked) }

// Radio button: a blue disc with a white dot when chosen, a thin grey ring when not
@Composable
internal fun RadioDot(selected: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(28.dp, 40.dp).selectable(selected, role = Role.RadioButton, onClick = onClick),
    Alignment.CenterStart) {
    Canvas(Modifier.size(18.dp)) {
        if (selected) {
            drawCircle(Accent)
            // Dark on the pale accents of the dark theme, white on the deep ones of the light theme
            drawCircle(if (Look.light) Color.White else Color(0xFF151515), 3.2.dp.toPx())
        } else drawCircle(Color(0xFF4D4D4B), size.minDimension / 2 - .5.dp.toPx(), style = Stroke(1.dp.toPx()))
    }
}

// The share mark; a tap asks for a picture or a PDF (with its fonts), dark or light
@Composable
internal fun ThemedShareButton(table: TableKind, allowed: () -> Boolean = { true }, web: (() -> Unit)? = null,
                              share: (dark: Boolean, pdf: Boolean) -> Unit) {
    var asking by remember { mutableStateOf(false) }
    var pdf by remember { mutableStateOf(false) }
    ShareButton { if (allowed()) asking = true }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { T("اشتراک‌گذاری", size = 17) },
        text = {
            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
                    listOf(false to "تصویر (PNG)", true to "PDF").forEach { (value, label) ->
                        Row(Modifier.clickable { pdf = value }, verticalAlignment = Alignment.CenterVertically) {
                            RadioDot(pdf == value) { pdf = value }
                            T(label, size = 13)
                        }
                    }
                }
                if (pdf) {
                    val height = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
                    FontPicker(Modifier.heightIn(max = (height * 0.2f).dp), table = table)
                    Spacer(Modifier.height(8.dp))
                }
                Pill("تیره", Modifier.fillMaxWidth()) { asking = false; share(true, pdf) }
                Spacer(Modifier.height(8.dp))
                Pill("روشن", Modifier.fillMaxWidth()) { asking = false; share(false, pdf) }
                if (web != null) {
                    Spacer(Modifier.height(8.dp))
                    Pill("صفحه وب برای دانش‌آموزان", Modifier.fillMaxWidth()) { asking = false; web() }
                }
            }
        },
        confirmButton = { CancelButton { asking = false } }
    )
}

// Android's share mark: three dots joined by two lines
@Composable
internal fun ShareButton(onClick: () -> Unit) =
    IconButton(onClick, Modifier.semantics { contentDescription = "اشتراک‌گذاری" }) {
        Canvas(Modifier.size(20.dp)) {
            fun at(x: Float, y: Float) = Offset(size.width * x, size.height * y)
            val w = 1.8.dp.toPx()
            drawLine(Accent, at(0.22f, 0.5f), at(0.76f, 0.18f), w, StrokeCap.Round)
            drawLine(Accent, at(0.22f, 0.5f), at(0.76f, 0.82f), w, StrokeCap.Round)
            for (p in listOf(at(0.22f, 0.5f), at(0.76f, 0.18f), at(0.76f, 0.82f))) drawCircle(Accent, size.width * 0.15f, p)
        }
    }
