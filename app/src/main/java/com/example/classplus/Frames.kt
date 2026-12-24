package com.example.classplus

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
) = androidx.compose.material3.DropdownMenu(
    expanded = expanded, onDismissRequest = onDismissRequest,
    modifier = modifier.border(1.dp, frameColor, MaterialTheme.shapes.extraSmall),
    properties = properties, content = content
)
