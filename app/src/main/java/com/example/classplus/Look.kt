package com.example.classplus

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

// Read once when the screen is built; a change rebuilds the screen
internal object Look {
    var light = false
    var accent = 0
    var size = 1
    val accentNames = listOf("خاکستری", "آبی", "سبز", "نارنجی")
    val sizeNames = listOf("کوچک", "معمولی", "بزرگ")
    private val dark = listOf(0xFF9E9E9E, 0xFF6FA8F0, 0xFF6FC28B, 0xFFE59A6F)
    private val pale = listOf(0xFF666666, 0xFF1F63B5, 0xFF237A45, 0xFFB4532A)
    val accentColor get() = Color((if (light) pale else dark)[accent.coerceIn(0, 3)])
    // For a shared picture, whose theme is chosen apart from the screen's
    fun accentArgb(night: Boolean) = (if (night) dark else pale)[accent.coerceIn(0, 3)].toInt()

    // Returns the context with the chosen text size, on top of the phone's own
    fun load(base: Context): Context {
        val p = base.getSharedPreferences("look", Context.MODE_PRIVATE)
        light = p.getBoolean("light", false)
        accent = p.getInt("accent", 0)
        size = p.getInt("size", 1)
        val config = Configuration(base.resources.configuration)
        config.fontScale *= listOf(0.9f, 1f, 1.15f)[size.coerceIn(0, 2)]
        return base.createConfigurationContext(config)
    }

    fun save(context: Context, light: Boolean = this.light, accent: Int = this.accent, size: Int = this.size) {
        context.getSharedPreferences("look", Context.MODE_PRIVATE).edit()
            .putBoolean("light", light).putInt("accent", accent).putInt("size", size).commit()
        (context as Activity).recreate()
    }

    fun paintWindow(activity: Activity, background: Color) {
        val window = activity.window
        window.setBackgroundDrawable(ColorDrawable(background.toArgb()))
        window.statusBarColor = background.toArgb()
        window.navigationBarColor = background.toArgb()
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

@Composable
internal fun PaletteIcon() {
    val path = remember {
        PathParser().parsePathString("M12 3C6.5 3 3 7 3 12C3 17 7 21 12 21C14 21 14.5 19.8 14 18.5C13.3 16.8 14.2 15.5 16 15.5H18C20 15.5 21 14 21 12C21 6.8 17 3 12 3Z").toPath()
    }
    val color = Ink
    Canvas(Modifier.size(22.dp)) {
        scale(size.width / 24f, Offset.Zero) {
            drawPath(path, color, style = Stroke(1.8f))
            listOf(Offset(7.5f, 11.5f), Offset(10f, 7.5f), Offset(14.5f, 7.5f)).forEach { drawCircle(color, 1.4f, it) }
        }
    }
}

@Composable
internal fun LookDialog(close: () -> Unit) {
    val context = LocalContext.current
    @Composable
    fun choices(title: String, names: List<String>, chosen: Int, pick: (Int) -> Unit) {
        T(title, Modifier.padding(top = 8.dp), 13, Accent)
        names.forEachIndexed { i, name ->
            Row(Modifier.fillMaxWidth().clickable { if (i != chosen) pick(i) }, verticalAlignment = Alignment.CenterVertically) {
                RadioDot(i == chosen) { if (i != chosen) pick(i) }
                T(name)
            }
        }
    }
    AlertDialog(onDismissRequest = close,
        title = { T("نمای برنامه", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                choices("پوسته", listOf("تیره", "روشن"), if (Look.light) 1 else 0) { Look.save(context, light = it == 1) }
                choices("رنگ", Look.accentNames, Look.accent) { Look.save(context, accent = it) }
                choices("اندازهٔ نوشته", Look.sizeNames, Look.size) { Look.save(context, size = it) }
            }
        },
        confirmButton = { CancelButton(close) })
}
