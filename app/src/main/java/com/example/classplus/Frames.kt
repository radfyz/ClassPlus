package com.example.classplus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MenuDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties

// Every dialog and menu in the app gets the same thin outline. These take the place of the
// Material functions of the same name throughout this package.
private val frameColor get() = if (Look.light) Color(0xFFCFCEC8) else Color(0xFF3D3D3A)

@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    properties: DialogProperties = DialogProperties()
) = androidx.compose.material3.AlertDialog(
    onDismissRequest = onDismissRequest, confirmButton = confirmButton,
    modifier = modifier.border(1.dp, frameColor, shape),
    dismissButton = dismissButton, icon = icon, title = title, text = text,
    shape = shape, containerColor = containerColor, properties = properties
)

@Composable
internal fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit
) {
    val round = RoundedCornerShape(26.dp)
    // The menu takes its corners from extraSmall; changed here only, so text boxes keep theirs
    MaterialTheme(shapes = MaterialTheme.shapes.copy(extraSmall = round)) {
        androidx.compose.material3.DropdownMenu(
            expanded = expanded, onDismissRequest = onDismissRequest,
            modifier = modifier.border(1.dp, frameColor, round),
            properties = properties, content = content
        )
    }
}

// One row of a menu. The chosen row is filled and ticked in the accent colour of the settings
@Composable
internal fun MenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    selected: Boolean = false,
    icon: MenuGlyph? = null
) {
    val accent = Accent
    androidx.compose.material3.DropdownMenuItem(
        text = text, onClick = onClick,
        modifier = Modifier.padding(horizontal = 6.dp).clip(RoundedCornerShape(20.dp))
            .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
            .semantics { this.selected = selected },
        leadingIcon = icon?.let { { Glyph(it, if (selected) accent else Ink) } },
        trailingIcon = if (selected) { { Glyph(MenuGlyph.TICK, accent) } } else null,
        colors = MenuDefaults.itemColors(textColor = if (selected) accent else Ink)
    )
}

internal enum class MenuGlyph { TICK, SAVE, LOAD, HELP, ABOUT }

// Thin line icons drawn on a 24 x 24 grid
@Composable
private fun Glyph(glyph: MenuGlyph, color: Color) = Canvas(Modifier.size(20.dp)) {
    val u = size.width / 24f
    val width = 1.8.dp.toPx()
    fun line(x1: Int, y1: Int, x2: Int, y2: Int) =
        drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), width, StrokeCap.Round)
    when (glyph) {
        MenuGlyph.TICK -> { line(5, 12, 10, 17); line(10, 17, 20, 7) }
        MenuGlyph.SAVE -> { line(12, 15, 12, 4); line(7, 9, 12, 4); line(12, 4, 17, 9); line(4, 20, 20, 20) }
        MenuGlyph.LOAD -> { line(12, 4, 12, 15); line(7, 10, 12, 15); line(12, 15, 17, 10); line(4, 20, 20, 20) }
        MenuGlyph.HELP, MenuGlyph.ABOUT -> {
            drawCircle(color, 10 * u, style = Stroke(width))
            if (glyph == MenuGlyph.ABOUT) { line(12, 11, 12, 17); line(12, 7, 12, 7) } else {
                drawArc(color, 180f, 270f, false, Offset(9 * u, 6 * u), Size(6 * u, 6 * u), style = Stroke(width, cap = StrokeCap.Round))
                line(12, 12, 12, 14); line(12, 17, 12, 17)
            }
        }
    }
}
