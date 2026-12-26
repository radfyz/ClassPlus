package com.example.classplus

import androidx.compose.foundation.ScrollState
import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import java.io.File

// The fonts the PDF can be written with: the ones that come with the app, and the person's own files
private val BUILT_IN = listOf(
    Triple("vazir", "Vazirmatn", R.font.vazirmatn_text),
    Triple("b_nazanin", "B Nazanin", R.font.b_nazanin),
    Triple("b_titr", "B Titr", R.font.b_titr),
    Triple("b_homa", "B Homa", R.font.b_homa),
    Triple("b_mitra", "B Mitra", R.font.b_mitra),
    Triple("b_lotus", "B Lotus", R.font.b_lotus),
    Triple("b_zar", "B Zar", R.font.b_zar),
    Triple("b_zar_bold", "B Zar Bold", R.font.b_zar_bold),
    Triple("b_yagut", "B Yagut", R.font.b_yagut),
    Triple("b_yagut_bold", "B Yagut Bold", R.font.b_yagut_bold),
    Triple("b_roya", "B Roya", R.font.b_roya),
    Triple("b_roya_bold", "B Roya Bold", R.font.b_roya_bold),
    Triple("b_koodak", "B Koodak", R.font.b_koodak),
    Triple("b_yekan", "B Yekan", R.font.b_yekan))

// One sample for each part: the text, the main title, the column headers
private val SAMPLES = listOf("فصل اول، صفحهٔ ۱۲ تا ۲۵", "طرح درس سالانهٔ ریاضی", "هفته · صفحات/ فصل‌ها · عناوین درس")

// The shared tables: each has its own samples and tab names (text, title, headers) in the font picker
internal enum class TableKind(val samples: List<String>, val tabs: List<String> = listOf("متن", "عنوان", "سرستون‌ها")) {
    SCORES(listOf("علی رضایی، ۱۸٫۵", "نمره‌های آزمون مهرماه", "ردیف · نام · نمره")),
    ATTENDANCE(listOf("علی رضایی، غایب", "حضور و غیاب، ۵ دی", "ردیف · نام · وضعیت")),
    PROGRESS(listOf("علی رضایی، ۱۷ ▲", "پیشرفت کلاس", "ردیف · نام و نام خانوادگی · روند")),
    CALENDAR(listOf("۵، ۱۲، ۱۹ · کلاس درس · آزمون", "تقویم درسی دی ۱۴۰۵", "ش ی د س چ پ ج"),
        listOf("متن", "عنوان", "روزهای هفته")),
    TIMETABLE(listOf("شنبه · فیزیک، دهم تجربی", "برنامهٔ هفتگی", "روز · زنگ ۱ · زنگ ۲"),
        listOf("متن", "عنوان", "زنگ‌ها"))
}

private val loaded = HashMap<String, Typeface>()

private fun fontFolder(context: Context) = File(context.filesDir, "fonts").apply { mkdirs() }

private fun addedFonts(context: Context) = fontFolder(context).listFiles().orEmpty().map { it.name }.sorted()

// An added font is known by its file name; a missing one falls back to the app's own
internal fun outputFontId(context: Context): String {
    val id = store(context).getString("pdfFont", null) ?: "vazir"
    return if (BUILT_IN.any { it.first == id } || File(fontFolder(context), id).isFile) id else "vazir"
}

// The main title ("pdfTitleFont") and the column headers ("pdfHeadFont") have their own choices;
// an empty one (or a removed file) means the same font as the text
private fun ownChoice(context: Context, key: String): String {
    val id = store(context).getString(key, null).orEmpty()
    return if (BUILT_IN.any { it.first == id } || (id.isNotEmpty() && File(fontFolder(context), id).isFile)) id else ""
}

internal fun titleFontId(context: Context) = ownChoice(context, "pdfTitleFont").ifEmpty { outputFontId(context) }

internal fun headingFontId(context: Context) = ownChoice(context, "pdfHeadFont").ifEmpty { outputFontId(context) }

internal fun titleTypeface(context: Context) = typefaceOf(context, titleFontId(context))

internal fun headingTypeface(context: Context) = typefaceOf(context, headingFontId(context))

// Some of the fonts have no separate hamza mark, but they do have the joined letter
internal fun pdfText(value: String) = value.replace("\u0647\u0654", "\u06C0")

private fun chooseFont(context: Context, id: String) =
    store(context).edit().putString("pdfFont", id).apply()

internal fun fontName(id: String) = BUILT_IN.find { it.first == id }?.second ?: id.substringBeforeLast('.')

internal fun typefaceOf(context: Context, id: String): Typeface = loaded.getOrPut(id) {
    val built = BUILT_IN.find { it.first == id }
    (if (built != null) ResourcesCompat.getFont(context, built.third)
    else runCatching { Typeface.createFromFile(File(fontFolder(context), id)) }.getOrNull())
        ?: ResourcesCompat.getFont(context, R.font.vazirmatn_text)!!
}

internal fun outputTypeface(context: Context) = typefaceOf(context, outputFontId(context))

@Composable
internal fun FontPreview(id: String, modifier: Modifier = Modifier, sample: String = SAMPLES[0]) {
    val context = LocalContext.current
    Text(pdfText(sample), modifier, fontSize = 16.sp, fontFamily = remember(id) { FontFamily(typefaceOf(context, id)) })
}

// Copies the picked file into the app, so it stays also if the original is removed
private fun addFont(context: Context, uri: Uri): String? = runCatching {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!
        .use { it.moveToFirst(); it.getString(0) }.substringAfterLast('/')
    require(name.endsWith(".ttf", true) || name.endsWith(".otf", true))
    val temp = File(context.cacheDir, "new-font")
    context.contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
    // A damaged file gives no typeface
    require(Typeface.createFromFile(temp) != Typeface.DEFAULT)
    temp.copyTo(File(fontFolder(context), name), overwrite = true)
    temp.delete()
    loaded.remove(name)
    name
}.getOrNull()

// A small drawing of the PDF page, right to left, with the chosen part in color
@Composable
private fun PartSketch(part: Int, barem: Boolean, modifier: Modifier = Modifier) {
    val accent = Accent
    val plain = Ink.copy(alpha = 0.3f)
    Canvas(modifier.size(width = 108.dp, height = 84.dp)
        .semantics { contentDescription = "جای این فونت در صفحهٔ PDF" }) {
        // Drawn on a 108 x 84 grid
        val u = size.width / 108f
        fun box(x: Float, y: Float, w: Float, h: Float, color: Color, fill: Boolean = false) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u), style = if (fill) Fill else Stroke(u))
        box(0.5f, 0.5f, 107f, 83f, plain)
        if (barem) {
            // The title, then one table: the exam names, the column headers, the chapters and the sums
            box(6f, 8f, 96f, 10f, plain)
            box(30f, 11.5f, 48f, 3f, if (part == 1) accent else plain, fill = true)
            for (row in 0..6) for (i in 0..7) {
                val x = 6f + i * 12f
                val y = 18f + row * 8f
                val on = if (row < 2 || row == 6) part == 2 else part == 0
                box(x, y, 12f, 8f, plain)
                box(x + 2f, y + 3f, 8f, 2f, if (on) accent else plain, fill = true)
            }
            return@Canvas
        }
        // The title is the first row of the table
        box(6f, 8f, 96f, 10f, plain)
        box(30f, 11.5f, 48f, 3f, if (part == 1) accent else plain, fill = true)
        val columns = listOf(88f to 14f, 78f to 10f, 60f to 18f, 40f to 20f, 30f to 10f, 6f to 24f)
        for (row in 0..5) columns.forEach { (x, w) ->
            val y = 18f + row * 10f
            val on = if (row == 0) part == 2 else part == 0
            box(x, y, w, 10f, plain)
            box(x + 2f, y + 3.5f, w - 4f, 3f, if (on) accent else plain, fill = true)
        }
    }
}

// The same kind of drawing for a shared table: the title above it, with the chosen part in color
@Composable
private fun TableSketch(table: TableKind, part: Int, modifier: Modifier = Modifier) {
    val accent = Accent
    val plain = Ink.copy(alpha = 0.3f)
    Canvas(modifier.size(width = 108.dp, height = 84.dp)
        .semantics { contentDescription = "جای این فونت در صفحهٔ PDF" }) {
        // Drawn on a 108 x 84 grid
        val u = size.width / 108f
        fun box(x: Float, y: Float, w: Float, h: Float, color: Color, fill: Boolean = false) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u), style = if (fill) Fill else Stroke(u))
        fun words(x: Float, y: Float, w: Float, of: Int) =
            box(x + 2f, y, w - 4f, 3f, if (part == of) accent else plain, fill = true)
        box(0.5f, 0.5f, 107f, 83f, plain)
        words(28f, 6f, 52f, 1)
        if (table == TableKind.CALENDAR) {
            val w = 96f / 7
            for (i in 0..6) words(6f + i * w, 16f, w, 2)
            for (row in 0..3) for (i in 0..6) {
                box(7f + i * w, 24f + row * 11f, w - 2f, 9f, plain)
                words(7f + i * w + 1f, 27f + row * 11f, w - 4f, 0)
            }
            // The legend
            words(78f, 74f, 24f, 0)
            words(48f, 74f, 24f, 0)
            return@Canvas
        }
        // Columns as (left, width), the first one on the left
        val columns = when (table) {
            TableKind.PROGRESS -> listOf(6f to 12f, 18f to 18f, 36f to 18f, 54f to 36f, 90f to 12f)
            TableKind.TIMETABLE -> listOf(6f to 20f, 26f to 20f, 46f to 20f, 66f to 20f, 86f to 16f)
            else -> listOf(6f to 26f, 32f to 56f, 88f to 14f)
        }
        for (row in 0..5) columns.forEach { (x, w) ->
            val y = 16f + row * 10f
            box(x, y, w, 10f, plain)
            words(x, y + 3.5f, w, if (row == 0) 2 else 0)
        }
    }
}

// A thin bar on the left that only shows where in the list we are. Put before the scrolling
internal fun Modifier.scrollBar(scroll: ScrollState, color: Color) = drawWithContent {
    drawContent()
    val most = scroll.maxValue
    if (most in 1 until Int.MAX_VALUE) {
        val width = 3.dp.toPx()
        val thumb = (size.height * size.height / (size.height + most)).coerceAtLeast(24.dp.toPx())
        val top = (size.height - thumb) * scroll.value / most
        val round = CornerRadius(width / 2)
        drawRoundRect(color.copy(alpha = 0.2f), size = Size(width, size.height), cornerRadius = round)
        drawRoundRect(color.copy(alpha = 0.8f), Offset(0f, top), Size(width, thumb), round)
    }
}

// Says there is more below: a moving chevron over the faded foot of the list
@Composable
private fun MoreBelow(modifier: Modifier = Modifier) {
    // Counted from the frame clock, so it also moves on a phone whose animations are turned off,
    // where Compose's own animations stand still
    var move by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { time ->
            // Down and back up in 1.2 seconds
            val phase = (time / 1_000_000L % 1200L) / 600f
            move = 6f * if (phase < 1f) phase else 2f - phase
        }
    }
    val color = Accent
    Box(modifier) {
        Canvas(Modifier.size(28.dp, 20.dp)) {
            // Drawn on a 28 x 20 grid
            val u = size.width / 28f
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(color, Offset(x1 * u, (y1 + move) * u), Offset(x2 * u, (y2 + move) * u), 3f * u, StrokeCap.Round)
            line(5f, 3f, 14f, 11f)
            line(14f, 11f, 23f, 3f)
        }
    }
}

// The three tabs and the fonts under them; a tap chooses the font. The tabs stay while the list scrolls
@Composable
internal fun FontPicker(listModifier: Modifier = Modifier, samples: List<String> = SAMPLES, barem: Boolean = false,
                        table: TableKind? = null) {
    val context = LocalContext.current
    // 0: the text, 1: the main title, 2: the column headers
    var part by remember { mutableStateOf(0) }
    val keys = listOf("pdfFont", "pdfTitleFont", "pdfHeadFont")
    var choices by remember {
        mutableStateOf(listOf(outputFontId(context), ownChoice(context, keys[1]), ownChoice(context, keys[2])))
    }
    val chosen = choices[part]
    fun set(i: Int, id: String) {
        choices = choices.toMutableList().also { it[i] = id }
        store(context).edit().putString(keys[i], id).apply()
    }
    fun choose(id: String) = set(part, id)
    var added by remember { mutableStateOf(addedFonts(context)) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = addFont(context, uri)
            if (name == null) Toast.makeText(context, "فونت اضافه نشد. فایل ttf یا otf انتخاب کنید.", Toast.LENGTH_LONG).show()
            else {
                added = addedFonts(context)
                choose(name)
            }
        }
    }
    Column {
        // The same look as the page tabs: a rounded bar with the chosen part raised out of it
        val shape = RoundedCornerShape(12.dp)
        Row(Modifier.fillMaxWidth().background(HeaderFill, shape).border(1.dp, Line, shape)) {
            (table?.tabs ?: listOf("متن", "عنوان اصلی", "سرستون‌ها")).forEachIndexed { i, label ->
                val on = part == i
                Box(Modifier.weight(1f).height(44.dp)
                    .then(if (on) Modifier.background(ButtonFill, shape).border(1.dp, Line, shape) else Modifier)
                    .clip(shape)
                    .selectable(on, role = Role.Tab) { part = i },
                    Alignment.Center) {
                    T(label, size = 13, color = if (on) Ink else Accent, lines = 1)
                }
            }
        }
        val middle = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp)
        if (table != null) TableSketch(table, part, middle) else PartSketch(part, barem, middle)

        val scroll = rememberScrollState()
        // Where each row starts, and how tall it is
        val rows = remember { HashMap<String, Pair<Int, Int>>() }
        fun Modifier.noted(id: String) = onGloballyPositioned { rows[id] = it.positionInParent().y.toInt() to it.size.height }
        // Each part opens with its chosen font in view, with the row before it above
        LaunchedEffect(part) {
            // The rows have to be laid out first
            repeat(2) { withFrameNanos { } }
            val (top, tall) = rows[choices[part]] ?: (0 to 0)
            scroll.scrollTo((top - tall).coerceAtLeast(0))
        }
        Box {
        // The rows themselves fade out, so no color has to match the window behind them
        // The thin bar is outside the fade
        Column(listModifier.scrollBar(scroll, Accent).graphicsLayer(alpha = 0.99f).drawWithContent {
            drawContent()
            if (scroll.value < scroll.maxValue) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent),
                startY = size.height - 56.dp.toPx(), endY = size.height), blendMode = BlendMode.DstIn)
        }.verticalScroll(scroll)) {
            if (part != 0) Row(Modifier.fillMaxWidth().noted("").clickable { choose("") }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                RadioDot(chosen == "") { choose("") }
                T("همان فونت متن", Modifier.weight(1f))
            }
            (BUILT_IN.map { it.first } + added).forEach { id ->
                Row(Modifier.fillMaxWidth().noted(id).clickable { choose(id) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                    RadioDot(chosen == id) { choose(id) }
                    Column(Modifier.weight(1f)) {
                        T(fontName(id), size = 12, color = Accent)
                        FontPreview(id, sample = (table?.samples ?: samples)[part])
                    }
                    if (id in added) TrashButton {
                        File(fontFolder(context), id).delete()
                        loaded.remove(id)
                        added = addedFonts(context)
                        if (choices[0] == id) set(0, "vazir")
                        for (i in 1..2) if (choices[i] == id) set(i, "")
                    }
                }
            }
            TextButton({ pick.launch(arrayOf("*/*")) }) { T("＋ افزودن فونت از گوشی", size = 13) }
        }
        // Shown while there is more of the list below
        if (scroll.value < scroll.maxValue) MoreBelow(Modifier.align(Alignment.BottomCenter))
        }
    }
}

// Used from the settings
@Composable
internal fun FontsDialog(close: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { T("فونت‌های خروجی", size = 17) },
        text = { FontPicker() },
        confirmButton = { TextButton(close) { T("تأیید") } }
    )
}
