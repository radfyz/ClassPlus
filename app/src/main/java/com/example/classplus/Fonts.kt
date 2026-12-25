package com.example.classplus

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import java.io.File

// The fonts the PDF can be written with: a few free ones that come with the app, and the person's own files
private val BUILT_IN = listOf(
    Triple("vazir", "وزیرمتن", R.font.vazirmatn_text),
    Triple("sahel", "ساحل", R.font.sahel),
    Triple("shabnam", "شبنم", R.font.shabnam),
    Triple("samim", "صمیم", R.font.samim))

private const val PREVIEW = "فصل اول، صفحهٔ ۱۲ تا ۲۵"

private val loaded = HashMap<String, Typeface>()

private fun fontFolder(context: Context) = File(context.filesDir, "fonts").apply { mkdirs() }

private fun addedFonts(context: Context) = fontFolder(context).listFiles().orEmpty().map { it.name }.sorted()

// An added font is known by its file name; a missing one falls back to the app's own
internal fun outputFontId(context: Context): String {
    val id = store(context).getString("pdfFont", null) ?: "vazir"
    return if (BUILT_IN.any { it.first == id } || File(fontFolder(context), id).isFile) id else "vazir"
}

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
internal fun FontPreview(id: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Text(PREVIEW, modifier, fontSize = 16.sp, fontFamily = remember(id) { FontFamily(typefaceOf(context, id)) })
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

// Used from the settings and from the PDF window; a tap chooses the font
@Composable
internal fun FontsDialog(close: () -> Unit) {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(outputFontId(context)) }
    var added by remember { mutableStateOf(addedFonts(context)) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = addFont(context, uri)
            if (name == null) Toast.makeText(context, "فونت اضافه نشد. فایل ttf یا otf انتخاب کنید.", Toast.LENGTH_LONG).show()
            else {
                added = addedFonts(context)
                chosen = name
                chooseFont(context, name)
            }
        }
    }
    fun choose(id: String) { chosen = id; chooseFont(context, id) }
    AlertDialog(
        onDismissRequest = close,
        title = { T("فونت‌های خروجی", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                (BUILT_IN.map { it.first } + added).forEach { id ->
                    Row(Modifier.fillMaxWidth().clickable { choose(id) }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                        RadioDot(chosen == id) { choose(id) }
                        Column(Modifier.weight(1f)) {
                            T(fontName(id), size = 12, color = Accent)
                            FontPreview(id)
                        }
                        if (id in added) TrashButton {
                            File(fontFolder(context), id).delete()
                            loaded.remove(id)
                            added = addedFonts(context)
                            if (chosen == id) choose("vazir")
                        }
                    }
                }
                TextButton({ pick.launch(arrayOf("*/*")) }) { T("＋ افزودن فونت از گوشی", size = 13) }
            }
        },
        confirmButton = { TextButton(close) { T("تأیید") } }
    )
}
