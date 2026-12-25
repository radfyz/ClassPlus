package com.example.classplus

import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.StrokeJoin
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

// Scores are kept in hundredths so sums are exact
private fun plainCenti(c: Int) = String.format(Locale.US, "%.2f", c / 100.0).trimEnd('0').trimEnd('.')
private fun faCenti(c: Int) = plainCenti(c).map { if (it in '0'..'9') '۰' + (it - '0') else if (it == '.') '٫' else it }.joinToString("")
// Keypad buttons and score boxes always show two decimals
private fun faKey(c: Int) = String.format(Locale.US, "%.2f", c / 100.0)
    .map { if (it in '0'..'9') '۰' + (it - '0') else '٫' }.joinToString("")
private fun JSONArray?.ints() = this?.let { a -> List(a.length()) { a.getInt(it) } } ?: emptyList()

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun PaperScreen(examId: Long, code: String, name: String, current: String, max: Double,
                         done: (String?) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val db = remember { ClassDb.get(context).dao() }
    val id = "paper:$examId:$code"
    val saved = remember { db.setting(id)?.let { JSONObject(it) } }
    // Parts are reused only while they still add up to the score in the sheet
    val old = remember {
        saved?.optJSONArray("k").ints().takeIf { plainCenti(it.sum()) == current } ?: emptyList()
    }
    var parts by remember { mutableStateOf(old) }
    // Earlier and undone lists of parts, kept while this screen is open
    var past by remember { mutableStateOf(listOf<List<Int>>()) }
    var future by remember { mutableStateOf(listOf<List<Int>>()) }
    fun change(new: List<Int>) {
        past = past + listOf(parts)
        future = emptyList()
        parts = new
    }
    fun undo() {
        val last = past.lastOrNull() ?: return
        future = future + listOf(parts)
        past = past.dropLast(1)
        parts = last
    }
    fun redo() {
        val next = future.lastOrNull() ?: return
        past = past + listOf(parts)
        future = future.dropLast(1)
        parts = next
    }
    var photos by remember {
        mutableStateOf(saved?.optJSONArray("p")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList())
    }
    // Removed photos with their places; the files are deleted only on leaving this screen
    var removed by remember { mutableStateOf(listOf<Pair<Int, String>>()) }
    var keys by remember {
        mutableStateOf(db.setting("paperKeys")?.let { JSONArray(it).ints() } ?: List(12) { (it + 1) * 25 })
    }
    var editKey by remember { mutableStateOf<Int?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf("") }
    val dir = remember { File(context.filesDir, "photos").apply { mkdirs() } }
    val buzzer = remember { Buzzer(context) }
    DisposableEffect(Unit) { onDispose { removed.forEach { File(dir, it.second).delete() } } }
    fun store(k: List<Int>) = db.put(Setting(id,
        JSONObject().put("k", JSONArray(k)).put("p", JSONArray(photos)).toString()))
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) { photos = photos + pending; store(saved?.optJSONArray("k").ints()) }
        else File(dir, pending).delete()
    }
    val scope = rememberCoroutineScope()
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapIndexedNotNull { i, uri ->
                    val file = File(dir, "${examId}_${System.currentTimeMillis()}_$i.jpg")
                    runCatching {
                        context.contentResolver.openInputStream(uri)!!.use { input ->
                            file.outputStream().use { input.copyTo(it) }
                        }
                        file.name
                    }.onFailure { file.delete() }.getOrNull()
                }
            }
            photos = photos + added
            store(saved?.optJSONArray("k").ints())
        }
    }
    val total = parts.sum()
    val top = Math.round(max * 100).toInt()

    Dialog({ done(null) }, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(10.dp), Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(name, Modifier.weight(1f), 19)
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                    photos.forEachIndexed { i, f ->
                        T("عکس ${faNumber(i + 1)}", Modifier.clickable { viewing = f }.padding(vertical = 8.dp), color = Accent)
                    }
                }
                if (removed.isNotEmpty()) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(ButtonFill)
                    .clickable {
                        val (at, file) = removed.last()
                        removed = removed.dropLast(1)
                        photos = photos.toMutableList().apply { add(at.coerceAtMost(size), file) }
                        store(saved?.optJSONArray("k").ints())
                    }.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("عکس حذف شد", Modifier.weight(1f))
                    T("بازگردانی ↶", color = Accent)
                }
                // Hold a part to remove it: it takes the theme colour and buzzes, then goes
                var leaving by remember { mutableStateOf<Int?>(null) }
                val scroll = rememberScrollState()
                // Keeps the newest part in view as the list grows
                LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                    // Five equal boxes to a row, so they line up in columns; a short row starts from the right
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        parts.chunked(5).forEachIndexed { r, row ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                for (c in 0 until 5) {
                                    val i = r * 5 + c
                                    if (c < row.size) Box(Modifier.weight(1f).height(44.dp)
                                        .clip(RoundedCornerShape(50)).background(if (leaving == i) Accent else ButtonFill)
                                        .combinedClickable(onLongClick = {
                                            if (leaving == null) {
                                                leaving = i
                                                buzzer.strong()
                                                val before = parts
                                                scope.launch {
                                                    delay(250)
                                                    // Left alone if the list changed meanwhile
                                                    if (parts == before) change(before.filterIndexed { j, _ -> j != i })
                                                    leaving = null
                                                }
                                            }
                                        }) {}, Alignment.Center) {
                                        T(faKey(row[c]), size = 17, color = if (leaving != i) Color.Unspecified
                                            else if (Look.light) Color.White else Color.Black)
                                    } else Spacer(Modifier.weight(1f))
                                    // Every box has a slot of the same width after it, with or without a plus
                                    Box(Modifier.width(18.dp), Alignment.Center) {
                                        if (i < parts.lastIndex) T("+", size = 18, color = Accent)
                                    }
                                }
                            }
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    // The width of one keypad column: four of them with three 5dp gaps
                    val column = (maxWidth - 15.dp) / 4
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T("جمع بارم = ${faCenti(total)}", Modifier.weight(1f).combinedClickable(onLongClick = {
                                clipboard.setText(AnnotatedString(plainCenti(total)))
                            }) {}.padding(vertical = 8.dp), 22, if (total > top) Color.Red else Color.Unspecified)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T(if (total > top) "${faCenti(total - top)} بیشتر از سقف"
                              else if (total == top) "دقیقاً به سقف رسیدی ✓" else "${faCenti(top - total)} مونده",
                                Modifier.weight(1f), 17, Accent)
                            Box(Modifier.width(column), Alignment.Center) {
                                T("(${faNumber(parts.size)} مورد)", size = 17, color = Accent)
                            }
                        }
                        Box(Modifier.fillMaxWidth()) {
                            // Undo and redo, centred over the 1.00 key
                            Box(Modifier.align(Alignment.CenterStart).width(column), Alignment.Center) {
                                // Arrows keep their usual sides even in the RTL layout
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    // Both keep their full size even where a column is a little narrower
                                    Row(Modifier.requiredWidth(96.dp)) {
                                        ArrowButton(false, past.isNotEmpty()) { undo() }
                                        ArrowButton(true, future.isNotEmpty()) { redo() }
                                    }
                                }
                            }
                            // Clears all parts at once; one undo brings them back
                            Box(Modifier.align(Alignment.CenterEnd).padding(end = (column + 5.dp) * 2).width(column), Alignment.Center) {
                                CircleButton(parts.isNotEmpty(), "پاک کردن همه", { buzzer.strong(); change(emptyList()) }) { trashIcon(it) }
                            }
                            // Gallery over the .50 key, camera over the .25 key
                            Box(Modifier.align(Alignment.CenterEnd).padding(end = column + 5.dp).width(column), Alignment.Center) {
                                CircleButton(true, "گالری", { gallery.launch("image/*") }) { galleryIcon(it) }
                            }
                            Box(Modifier.align(Alignment.CenterEnd).width(column), Alignment.Center) {
                                CircleButton(true, "دوربین", {
                                    pending = "${examId}_${System.currentTimeMillis()}.jpg"
                                    runCatching {
                                        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.share", File(dir, pending)))
                                    }.onFailure { Toast.makeText(context, "دوربین باز نشد.", Toast.LENGTH_SHORT).show() }
                                }) { cameraIcon(it) }
                            }
                        }
                    }
                }
                for (r in 0 until 3) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (c in 0 until 4) {
                        // The row runs right to left, so this shows .25 .50 .75 1.00 from the left
                        val n = r * 4 + 3 - c
                        Box(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(50)).background(ButtonFill).combinedClickable(
                            onLongClick = { buzzer.strong(); editKey = n }) {
                            buzzer.tap()
                            change(parts + keys[n])
                        }, Alignment.Center) {
                            // Whole numbers take the colour chosen in the settings; grey would not stand out, so it gets sand
                            T(faKey(keys[n]), size = 17, color = when {
                                keys[n] % 100 != 0 -> Color.Unspecified
                                Look.accent != 0 -> Accent
                                Look.light -> Color(0xFF7A5C14)
                                else -> Color(0xFFD9C08C)
                            })
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val column = (maxWidth - 15.dp) / 4
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        IconPill(false, Modifier.width(column).height(52.dp)) { done(null) }
                        IconPill(true, Modifier.weight(1f).height(52.dp), total <= top) {
                            store(parts)
                            // With nothing typed here, a hand-written score stays as it is
                            done(if (parts.isNotEmpty()) plainCenti(total) else if (old.isNotEmpty()) "" else null)
                        }
                        // Delete the last part; holding keeps deleting, and one undo brings the whole run back
                        val fill = if (parts.isNotEmpty()) Ink.copy(alpha = .7f) else Color.DarkGray
                        val cross = MaterialTheme.colorScheme.surface
                        Box(Modifier.size(column, 52.dp).clip(RoundedCornerShape(50)).background(ButtonFill)
                            .semantics {
                                contentDescription = "حذف آخرین بارم"
                                onClick { if (parts.isNotEmpty()) { buzzer.tap(); change(parts.dropLast(1)) }; true }
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(onPress = {
                                    if (parts.isEmpty()) return@detectTapGestures
                                    buzzer.tap()
                                    change(parts.dropLast(1))
                                    val repeat = scope.launch {
                                        delay(400)
                                        while (parts.isNotEmpty()) {
                                            buzzer.repeat() // one for every part removed
                                            parts = parts.dropLast(1)
                                            delay(100)
                                        }
                                    }
                                    try { tryAwaitRelease() } finally { repeat.cancel() }
                                })
                            }, Alignment.Center) {
                            // Points right, towards where the list shrinks in this RTL screen
                            Canvas(Modifier.size(28.dp, 20.dp)) {
                                val w = size.width
                                val h = size.height
                                drawPath(Path().apply {
                                    moveTo(0f, 0f); lineTo(w * .66f, 0f); lineTo(w, h / 2)
                                    lineTo(w * .66f, h); lineTo(0f, h); close()
                                }, fill)
                                val x = w * .39f
                                val r = h * .2f
                                drawLine(cross, Offset(x - r, h / 2 - r), Offset(x + r, h / 2 + r), 2.dp.toPx(), StrokeCap.Round)
                                drawLine(cross, Offset(x - r, h / 2 + r), Offset(x + r, h / 2 - r), 2.dp.toPx(), StrokeCap.Round)
                            }
                        }
                    }
                }
            }
        }
        editKey?.let { n ->
            var text by remember(n) { mutableStateOf(plainCenti(keys[n])) }
            val v = latinDigits(text).replace('٫', '.').replace('/', '.').toDoubleOrNull()
                ?.let { Math.round(it * 100).toInt() }?.takeIf { it in 1..9999 }
            AlertDialog(onDismissRequest = { editKey = null },
                text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { T("عدد دکمه") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)) },
                confirmButton = { IconPill(true, enabled = v != null) {
                    keys = keys.toMutableList().also { it[n] = v!! }
                    db.put(Setting("paperKeys", JSONArray(keys).toString()))
                    editKey = null
                } })
        }
        viewing?.let { f ->
            val image = remember(f) { loadPhoto(File(dir, f).path, 4) }
            var full by remember(f) { mutableStateOf(false) }
            AlertDialog(onDismissRequest = { viewing = null },
                text = {
                    if (image != null) Box {
                        Image(image, null, Modifier.fillMaxWidth())
                        ZoomButton(false, Modifier.align(AbsoluteAlignment.TopRight)) { full = true }
                    } else T("عکس باز نشد.")
                },
                confirmButton = { TextButton({ viewing = null }) { T("بستن") } },
                dismissButton = { TrashButton {
                    removed = removed + (photos.indexOf(f) to f)
                    photos = photos - f
                    store(saved?.optJSONArray("k").ints())
                    viewing = null
                } })
            if (full && image != null) FullPhoto(File(dir, f).path, image) { full = false }
        }
    }
}

// The photo, turned upright; null if it cannot be read
private fun loadPhoto(path: String, sample: Int): ImageBitmap? = runCatching {
    val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })!!
    val turn = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
        6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
    }
    android.graphics.Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height,
        Matrix().apply { postRotate(turn) }, true).asImageBitmap()
}.getOrNull()

// Sharp enough for zooming, but no side above what every phone can draw
private fun loadSharp(path: String): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 4096) sample *= 2
    return loadPhoto(path, sample)
}

// Arrows point outwards to enlarge and inwards to go back
@Composable
private fun ZoomButton(inwards: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.padding(6.dp).size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = .55f))
        .semantics { contentDescription = if (inwards) "خروج از تمام‌صفحه" else "بزرگنمایی" }
        .clickable(onClick = onClick), Alignment.Center) {
        Canvas(Modifier.size(24.dp)) {
            val u = size.width
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(Color.White, Offset(u * x1, u * y1), Offset(u * x2, u * y2), 2.dp.toPx(), StrokeCap.Round)
            // An arrow from the tail to the tip; the head's two strokes run back towards the tail
            fun arrow(tx: Float, ty: Float, x: Float, y: Float) {
                line(tx, ty, x, y)
                line(x, y, x + if (tx > x) .3f else -.3f, y)
                line(x, y, x, y + if (ty > y) .3f else -.3f)
            }
            if (inwards) {
                arrow(.95f, .05f, .6f, .4f)
                arrow(.05f, .95f, .4f, .6f)
            } else {
                arrow(.5f, .5f, .9f, .1f)
                arrow(.5f, .5f, .1f, .9f)
            }
        }
    }

@Composable
private fun FullPhoto(path: String, preview: ImageBitmap, close: () -> Unit) =
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        // The small copy is shown until the sharp one is ready
        val image by produceState(preview, path) {
            withContext(Dispatchers.IO) { loadSharp(path) }?.let { value = it }
        }
        var scale by remember { mutableStateOf(1f) }
        var shift by remember { mutableStateOf(Offset.Zero) }
        var area by remember { mutableStateOf(IntSize.Zero) }
        // Zooms about the touched point and keeps the photo from leaving the screen
        fun move(point: Offset, pan: Offset, zoom: Float) {
            val new = (scale * zoom).coerceIn(1f, 8f)
            val from = point - Offset(area.width / 2f, area.height / 2f)
            val next = (shift - from) * (new / scale) + from + pan
            val fit = minOf(area.width.toFloat() / preview.width, area.height.toFloat() / preview.height)
            val x = maxOf(0f, (preview.width * fit * new - area.width) / 2)
            val y = maxOf(0f, (preview.height * fit * new - area.height) / 2)
            shift = Offset(next.x.coerceIn(-x, x), next.y.coerceIn(-y, y))
            scale = new
        }
        Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { area = it }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { point ->
                        if (scale > 1f) { scale = 1f; shift = Offset.Zero }
                        else move(point, Offset.Zero, 3f)
                    })
                }
                .pointerInput(Unit) { detectTransformGestures { point, pan, zoom, _ -> move(point, pan, zoom) } }) {
                Image(image, null, Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale
                    translationX = shift.x; translationY = shift.y
                }, contentScale = ContentScale.Fit)
            }
            ZoomButton(true, Modifier.align(AbsoluteAlignment.TopRight), close)
        }
    }

// A round button: a filled circle with a thin line icon, drawn on a 480x480 grid over the circle
@Composable
internal fun CircleButton(enabled: Boolean, label: String, onClick: () -> Unit, icon: DrawScope.(Color) -> Unit) {
    val fill = if (Look.light) Color(0xFFE9E8E4) else Color(0xFF373735)
    val ink = if (Look.light) Color(0xFF1F1F1E) else Color(0xFFF0EEE8)
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick)
        .semantics { contentDescription = label }, Alignment.Center) {
        Canvas(Modifier.size(39.dp).alpha(if (enabled) 1f else 0.35f)) {
            drawCircle(fill)
            scale(size.width / 480f, pivot = Offset.Zero) { icon(ink) }
        }
    }
}

private fun DrawScope.iconLine(path: String, color: Color) = drawPath(PathParser().parsePathString(path).toPath(), color,
    style = Stroke(15f, cap = StrokeCap.Round, join = StrokeJoin.Round))

private fun DrawScope.cameraIcon(color: Color) {
    iconLine("M175 183H200L217 160Q224 151 240 151Q256 151 263 160L280 183H307C327 183 340 196 340 216V294" +
        "C340 314 327 327 307 327H175C155 327 142 314 142 294V216C142 196 155 183 175 183Z", color)
    iconLine("M207 253a33 33 0 1 0 66 0a33 33 0 1 0 -66 0Z", color)
}

private fun DrawScope.galleryIcon(color: Color) {
    iconLine("M183 153H297C316 153 327 164 327 183V297C327 316 316 327 297 327H183C164 327 153 316 153 297V183" +
        "C153 164 164 153 183 153Z", color)
    iconLine("M247 212a20 20 0 1 0 40 0a20 20 0 1 0 -40 0Z", color)
    iconLine("M153 278C165 258 179 248 193 248C222 248 236 327 275 327", color)
}

internal fun DrawScope.plusIcon(color: Color) = iconLine("M240 178V302M178 240H302", color)

// Undo; redo is its mirror image
internal fun DrawScope.arrowIcon(mirrored: Boolean, color: Color) {
    val shape = "M153 209L209 157M153 209L209 261M153 209H280L327 242V285L280 323H219"
    if (mirrored) scale(-1f, 1f, pivot = Offset(240f, 240f)) { iconLine(shape, color) } else iconLine(shape, color)
}

private fun DrawScope.trashIcon(color: Color) = translate(126f, 126f) {
    scale(9.5f, pivot = Offset.Zero) {
        drawPath(PathParser().parsePathString(
            "M3 6h18M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2M19 6v13a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V6M10 11v5M14 11v5"
        ).toPath(), color, style = Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
