package com.example.classplus

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

@Composable
private fun LineIcon(vararg lines: List<Float>) = Canvas(Modifier.size(20.dp)) {
    lines.forEach { (x1, y1, x2, y2) ->
        drawLine(Accent, Offset(size.width * x1, size.height * y1), Offset(size.width * x2, size.height * y2),
            1.8.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
internal fun EditButton(onClick: () -> Unit) = IconButton(onClick) {
    LineIcon(
        listOf(0.15f, 0.85f, 0.22f, 0.62f), listOf(0.15f, 0.85f, 0.38f, 0.78f),
        listOf(0.22f, 0.62f, 0.68f, 0.16f), listOf(0.38f, 0.78f, 0.84f, 0.32f),
        listOf(0.68f, 0.16f, 0.84f, 0.32f)
    )
}

@Composable
internal fun TrashButton(onClick: () -> Unit) = IconButton(onClick) {
    LineIcon(
        listOf(0.12f, 0.24f, 0.88f, 0.24f), listOf(0.38f, 0.1f, 0.62f, 0.1f),
        listOf(0.22f, 0.24f, 0.28f, 0.9f), listOf(0.78f, 0.24f, 0.72f, 0.9f),
        listOf(0.28f, 0.9f, 0.72f, 0.9f), listOf(0.42f, 0.4f, 0.42f, 0.74f), listOf(0.58f, 0.4f, 0.58f, 0.74f)
    )
}

@Composable
internal fun ConfirmDialog(text: String, dismiss: () -> Unit, yes: () -> Unit) = AlertDialog(
    onDismissRequest = dismiss,
    text = { T(text) },
    confirmButton = { TextButton({ dismiss(); yes() }) { T("بله") } },
    dismissButton = { TextButton(dismiss) { T("خیر") } }
)

// save returns false when the new name is not accepted, so the dialog stays open
@Composable
internal fun NameDialog(initial: String, dismiss: () -> Unit, save: (String) -> Boolean) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { T("ویرایش نام", size = 17) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true) },
        confirmButton = { TextButton({ if (name.isNotBlank() && save(name.trim())) dismiss() }) { T("ذخیره") } },
        dismissButton = { TextButton(dismiss) { T("لغو") } }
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
        Row {
            ArrowButton(false, history.canUndo) { history.undo(selection) }
            ArrowButton(true, history.canRedo) { history.redo(selection) }
        }
    }

@Composable
private fun ArrowButton(mirrored: Boolean, enabled: Boolean, onClick: () -> Unit) = IconButton(onClick, enabled = enabled) {
    Canvas(Modifier.size(20.dp)) {
        val color = if (enabled) Accent else Color.DarkGray
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            fun x(v: Float) = size.width * if (mirrored) 1 - v else v
            drawLine(color, Offset(x(x1), size.height * y1), Offset(x(x2), size.height * y2), 1.8.dp.toPx(), StrokeCap.Round)
        }
        line(0.12f, 0.36f, 0.36f, 0.14f); line(0.12f, 0.36f, 0.36f, 0.58f); line(0.12f, 0.36f, 0.66f, 0.36f)
        line(0.66f, 0.36f, 0.86f, 0.5f); line(0.86f, 0.5f, 0.86f, 0.68f); line(0.86f, 0.68f, 0.66f, 0.84f)
        line(0.66f, 0.84f, 0.4f, 0.84f)
    }
}

@Composable
internal fun AddButton(label: String, onClick: () -> Unit) =
    IconButton(onClick, Modifier.semantics { contentDescription = label }) {
        LineIcon(listOf(0.5f, 0.12f, 0.5f, 0.88f), listOf(0.12f, 0.5f, 0.88f, 0.5f))
    }

@Composable
internal fun CancelButton(onClick: () -> Unit) = IconButton(onClick) {
    LineIcon(listOf(0.2f, 0.2f, 0.8f, 0.8f), listOf(0.8f, 0.2f, 0.2f, 0.8f))
}

@Composable
internal fun SaveButton(onClick: () -> Unit) = IconButton(onClick) {
    LineIcon(listOf(0.12f, 0.52f, 0.4f, 0.8f), listOf(0.4f, 0.8f, 0.88f, 0.22f))
}
