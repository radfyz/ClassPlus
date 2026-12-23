package com.example.classplus

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

// Scores are kept in hundredths so sums are exact
private fun plainCenti(c: Int) = String.format(Locale.US, "%.2f", c / 100.0).trimEnd('0').trimEnd('.')
private fun faCenti(c: Int) = plainCenti(c).map { if (it in '0'..'9') '۰' + (it - '0') else if (it == '.') '٫' else it }.joinToString("")
private fun JSONArray?.ints() = this?.let { a -> List(a.length()) { a.getInt(it) } } ?: emptyList()

@OptIn(ExperimentalFoundationApi::class)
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
    var photos by remember {
        mutableStateOf(saved?.optJSONArray("p")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList())
    }
    var keys by remember {
        mutableStateOf(db.setting("paperKeys")?.let { JSONArray(it).ints() } ?: List(12) { (it + 1) * 25 })
    }
    var editKey by remember { mutableStateOf<Int?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf("") }
    val dir = remember { File(context.filesDir, "photos").apply { mkdirs() } }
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
                    T(name, Modifier.weight(1f), 17)
                    // Gallery icon
                    Box(Modifier.size(48.dp).clickable { gallery.launch("image/*") }, Alignment.Center) {
                        Canvas(Modifier.size(26.dp, 22.dp)) {
                            val line = Stroke(2.dp.toPx())
                            val w = size.width
                            val h = size.height
                            drawRoundRect(Accent, cornerRadius = CornerRadius(4.dp.toPx()), style = line)
                            drawCircle(Accent, h * .1f, Offset(w * .3f, h * .32f))
                            drawLine(Accent, Offset(w * .15f, h * .85f), Offset(w * .6f, h * .45f), line.width)
                            drawLine(Accent, Offset(w * .6f, h * .45f), Offset(w * .92f, h * .75f), line.width)
                        }
                    }
                    // Camera icon
                    Box(Modifier.size(48.dp).clickable {
                        pending = "${examId}_${System.currentTimeMillis()}.jpg"
                        runCatching {
                            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.share", File(dir, pending)))
                        }.onFailure { Toast.makeText(context, "دوربین باز نشد.", Toast.LENGTH_SHORT).show() }
                    }, Alignment.Center) {
                        Canvas(Modifier.size(28.dp, 22.dp)) {
                            val line = Stroke(2.dp.toPx())
                            drawRoundRect(Accent, Offset(0f, size.height * .18f), Size(size.width, size.height * .82f),
                                CornerRadius(4.dp.toPx()), line)
                            drawCircle(Accent, size.height * .22f, Offset(size.width / 2, size.height * .59f), style = line)
                            drawRect(Accent, Offset(size.width * .32f, 0f), Size(size.width * .36f, size.height * .18f))
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                    photos.forEachIndexed { i, f ->
                        T("عکس ${faNumber(i + 1)}", Modifier.clickable { viewing = f }.padding(vertical = 8.dp), color = Accent)
                    }
                }
                // Tap a part to remove it
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    parts.chunked(5).forEachIndexed { r, row ->
                        Row {
                            row.forEachIndexed { c, v ->
                                T(faCenti(v), Modifier.clickable { parts = parts.filterIndexed { i, _ -> i != r * 5 + c } }.padding(14.dp))
                            }
                        }
                    }
                }
                T("جمع بارم = ${faCenti(total)}", Modifier.fillMaxWidth().combinedClickable(onLongClick = {
                    clipboard.setText(AnnotatedString(plainCenti(total)))
                }) {}.padding(8.dp), 22, if (total > top) Color.Red else Color.Unspecified)
                T(if (total > top) "${faCenti(total - top)} بیشتر از سقف"
                  else if (total == top) "دقیقاً به سقف رسیدی ✓" else "${faCenti(top - total)} مونده", size = 12, color = Accent)
                for (r in 0 until 3) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (c in 0 until 4) {
                        val n = r * 4 + c
                        Box(Modifier.weight(1f).height(52.dp).background(ButtonFill).combinedClickable(
                            onLongClick = { editKey = n }) { parts = parts + keys[n] }, Alignment.Center) {
                            T(faCenti(keys[n]), size = 17)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconPill(false, Modifier.weight(1f)) { done(null) }
                    IconPill(true, Modifier.weight(1f), total <= top) {
                        store(parts)
                        // With nothing typed here, a hand-written score stays as it is
                        done(if (parts.isNotEmpty()) plainCenti(total) else if (old.isNotEmpty()) "" else null)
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
            val image = remember(f) {
                runCatching {
                    val path = File(dir, f).path
                    val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = 4 })!!
                    val turn = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                        6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
                    }
                    android.graphics.Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height,
                        Matrix().apply { postRotate(turn) }, true).asImageBitmap()
                }.getOrNull()
            }
            AlertDialog(onDismissRequest = { viewing = null },
                text = { if (image != null) Image(image, null, Modifier.fillMaxWidth()) else T("عکس باز نشد.") },
                confirmButton = { TextButton({ viewing = null }) { T("بستن") } },
                dismissButton = { TrashButton {
                    File(dir, f).delete()
                    photos = photos - f
                    store(saved?.optJSONArray("k").ints())
                    viewing = null
                } })
        }
    }
}
