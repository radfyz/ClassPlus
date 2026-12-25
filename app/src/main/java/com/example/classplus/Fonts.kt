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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import java.io.File

// The fonts the PDF can be written with: the ones that come with the app, and the person's own files
private val BUILT_IN = listOf(
    Triple("vazir", "وزیرمتن", R.font.vazirmatn_text),
    Triple("b_nazanin", "B Nazanin", R.font.b_nazanin),
    Triple("b_mitra", "B Mitra", R.font.b_mitra),
    Triple("b_lotus", "B Lotus", R.font.b_lotus),
    Triple("b_zar", "B Zar", R.font.b_zar),
    Triple("b_zar_bold", "B Zar Bold", R.font.b_zar_bold),
    Triple("b_yagut", "B Yagut", R.font.b_yagut),
    Triple("b_yagut_bold", "B Yagut Bold", R.font.b_yagut_bold),
    Triple("b_roya", "B Roya", R.font.b_roya),
    Triple("b_roya_bold", "B Roya Bold", R.font.b_roya_bold),
    Triple("b_koodak", "B Koodak", R.font.b_koodak),
    Triple("b_yekan", "B Yekan", R.font.b_yekan),
    Triple("b_homa", "B Homa", R.font.b_homa),
    Triple("b_titr", "B Titr", R.font.b_titr))

private const val PREVIEW = "فصل اول، صفحهٔ ۱۲ تا ۲۵"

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
internal fun FontPreview(id: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Text(pdfText(PREVIEW), modifier, fontSize = 16.sp, fontFamily = remember(id) { FontFamily(typefaceOf(context, id)) })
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

// The three tabs and the fonts under them; a tap chooses the font. The tabs stay while the list scrolls
@Composable
internal fun FontPicker(listModifier: Modifier = Modifier) {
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
        Row(Modifier.fillMaxWidth()) {
            listOf("متن", "عنوان اصلی", "سرستون‌ها").forEachIndexed { i, label ->
                val on = part == i
                TextButton({ part = i }, Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) {
                    T(if (on) "● $label" else label, size = 13, color = if (on) Accent else Color.Gray)
                }
            }
        }

        Column(listModifier.verticalScroll(rememberScrollState())) {
            if (part != 0) Row(Modifier.fillMaxWidth().clickable { choose("") }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                RadioDot(chosen == "") { choose("") }
                T("همان فونت متن", Modifier.weight(1f))
            }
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
                        if (choices[0] == id) set(0, "vazir")
                        for (i in 1..2) if (choices[i] == id) set(i, "")
                    }
                }
            }
            TextButton({ pick.launch(arrayOf("*/*")) }) { T("＋ افزودن فونت از گوشی", size = 13) }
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
