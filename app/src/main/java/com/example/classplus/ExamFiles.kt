package com.example.classplus

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// The two files an exam can carry: the questions and the answer key
internal enum class ExamFileKind(val code: String, val title: String) { QUESTIONS("q", "سوال‌ها"), KEY("k", "کلید") }

private val TYPES = listOf("pdf", "pptx", "ppt", "docx", "doc", "jpg", "jpeg", "png", "webp")
internal val PICKER_TYPES = arrayOf(
    "application/pdf", "image/*",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/msword")

// Files are copies inside the app, named "<exam id>_<q or k>.<type>"
internal fun examFiles(c: Context): List<File> = File(c.filesDir, "examfiles").listFiles()?.toList() ?: emptyList()

internal fun examFile(c: Context, examId: Long, kind: ExamFileKind): File? =
    examFiles(c).find { it.name.substringBeforeLast('.') == "${examId}_${kind.code}" }

internal fun dropExamFiles(c: Context, examId: Long) {
    examFiles(c).filter { photoExam(it) == examId }.forEach { it.delete() }
}

private fun mimeOf(file: File) =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"

// Sent and opened files get a readable name
private fun named(c: Context, file: File, name: String): File {
    val folder = File(c.cacheDir, "share").apply { mkdirs() }
    val safe = name.map { if (it in "\\/:*?\"<>|\n") ' ' else it }.joinToString("").trim().take(80)
    return file.copyTo(File(folder, "$safe.${file.extension}"), overwrite = true)
}

internal fun shareFile(c: Context, file: File, name: String) {
    val copy = named(c, file, name)
    sendFile(c, copy, mimeOf(copy), "ارسال فایل")
}

internal fun openFile(c: Context, file: File, name: String) {
    val copy = named(c, file, name)
    val uri = FileProvider.getUriForFile(c, "${c.packageName}.share", copy)
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeOf(copy))
        clipData = ClipData.newRawUri("", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        c.startActivity(view)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(c, "برنامه‌ای برای باز کردن این فایل روی گوشی نیست.", Toast.LENGTH_LONG).show()
    }
}

private fun shareExamFile(c: Context, file: File, title: String, kind: ExamFileKind) =
    shareFile(c, file, "${title.take(60)} - ${kind.title}")

private fun openExamFile(c: Context, file: File, title: String, kind: ExamFileKind) =
    openFile(c, file, "${title.take(60)} - ${kind.title}")

// Waits in the cache until the exam form is confirmed
private fun stageFile(c: Context, kind: ExamFileKind, type: String): File {
    val folder = File(c.cacheDir, "examstage").apply { mkdirs() }
    return File(folder, "${kind.code}_${System.nanoTime()}.$type")
}

private fun typeOf(c: Context, uri: Uri): String? {
    val name = c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
    val byName = name?.substringAfterLast('.', "")?.lowercase()
    if (byName != null && byName in TYPES) return byName
    return c.contentResolver.getType(uri)?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        ?.takeIf { it in TYPES }
}

// Copies a picked file to the cache; null when its type is not accepted
internal fun copyPicked(c: Context, uri: Uri, kind: ExamFileKind = ExamFileKind.QUESTIONS): File? {
    val type = typeOf(c, uri) ?: return null
    val target = stageFile(c, kind, type)
    c.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
    return target
}

// Changes made in the exam form; nothing is stored until save() is called
internal class ExamFileChanges {
    // A missing kind is unchanged, a null file is removed
    val files = mutableStateMapOf<ExamFileKind, File?>()
    var busy by mutableStateOf(false)

    fun current(c: Context, examId: Long, kind: ExamFileKind): File? =
        if (files.containsKey(kind)) files[kind] else examFile(c, examId, kind)

    fun save(c: Context, examId: Long) {
        val folder = File(c.filesDir, "examfiles").apply { mkdirs() }
        files.forEach { (kind, file) ->
            val saved = runCatching {
                // The old file goes only after the new one is safely written
                val old = examFile(c, examId, kind)
                val temp = file?.copyTo(File(folder, "new.tmp"), overwrite = true)
                old?.delete()
                if (file != null) check(temp!!.renameTo(File(folder, "${examId}_${kind.code}.${file.extension}")))
            }.isSuccess
            if (!saved) Toast.makeText(c, "فایل ${kind.title} ذخیره نشد.", Toast.LENGTH_LONG).show()
        }
    }
}

// The two rows of the exam form
@Composable
internal fun ExamFileRows(examId: Long, title: String, changes: ExamFileChanges) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(ExamFileKind.QUESTIONS) }
    var other by remember { mutableStateOf<ExamFileKind?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val kind = picking
        if (uri != null) scope.launch {
            changes.busy = true
            val file = runCatching {
                withContext(Dispatchers.IO) { copyPicked(context, uri, kind) }
            }.getOrNull()
            if (file != null) changes.files[kind] = file
            else Toast.makeText(context, "فایل خوانده نشد. PDF، عکس، پاورپوینت یا Word انتخاب کنید.", Toast.LENGTH_LONG).show()
            changes.busy = false
        }
    }
    ExamFileKind.values().forEach { kind ->
        val file = changes.current(context, examId, kind)
        var menu by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).border(1.dp, Line, RoundedCornerShape(16.dp))
                .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                T(if (file == null) "＋ فایل ${kind.title}" else "${kind.title} (${file.extension.uppercase()})",
                    Modifier.fillMaxWidth().clickable { if (file == null) menu = true }.padding(8.dp), 14,
                    if (file == null) Accent else Ink)
                DropdownMenu(menu, { menu = false }) {
                    MenuItem(text = { T("انتخاب فایل") }, onClick = { menu = false; picking = kind; pick.launch(PICKER_TYPES) })
                    MenuItem(text = { T("از آزمون دیگر") }, onClick = { menu = false; other = kind })
                }
            }
            if (file != null) {
                TextButton({ openExamFile(context, file, title.ifBlank { "آزمون" }, kind) }, contentPadding = PaddingValues(horizontal = 6.dp)) { T("باز کردن", size = 12) }
                TextButton({ shareExamFile(context, file, title.ifBlank { "آزمون" }, kind) }, contentPadding = PaddingValues(horizontal = 6.dp)) { T("ارسال", size = 12) }
                TextButton({ menu = true }, contentPadding = PaddingValues(horizontal = 6.dp)) { T("تعویض", size = 12) }
                TrashButton { changes.files[kind] = null }
            }
        }
    }
    other?.let { kind ->
        val list = remember(kind) {
            ClassDb.get(context).dao().allExams().filter { it.id != examId }
                .mapNotNull { e -> examFile(context, e.id, kind)?.let { e to it } }
                .sortedByDescending { it.first.id }
        }
        AlertDialog(
            onDismissRequest = { other = null },
            title = { T("${kind.title} از کدام آزمون؟", size = 17) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (list.isEmpty()) T("هنوز آزمون دیگری این فایل را ندارد.")
                    list.forEach { (e, file) ->
                        Column(Modifier.fillMaxWidth().clickable {
                            runCatching { file.copyTo(stageFile(context, kind, file.extension)) }
                                .onSuccess { changes.files[kind] = it }
                            other = null
                        }.padding(vertical = 10.dp)) {
                            T(e.title)
                            T("${e.school}، ${e.cls}", size = 12, color = Accent)
                        }
                    }
                }
            },
            confirmButton = { CancelButton { other = null } })
    }
}

@Composable
internal fun ClipIcon(size: Dp = 20.dp) =
    Canvas(Modifier.size(size).semantics { contentDescription = "فایل‌های آزمون" }) {
        val clip = PathParser().parsePathString(
            "M21 11l-8.6 8.6a5.3 5.3 0 0 1-7.5-7.5l8.6-8.6a3.5 3.5 0 0 1 5 5l-8.6 8.6a1.8 1.8 0 0 1-2.5-2.5L15.300 6.700"
        ).toPath()
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            drawPath(clip, Accent, style = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

// The paperclip of the score sheet and the exam list; it only opens a PDF, and is faded without one
@Composable
internal fun ExamFilesButton(examId: Long, title: String) {
    val context = LocalContext.current
    val files = remember(examId) {
        ExamFileKind.values().mapNotNull { kind ->
            examFile(context, examId, kind)?.takeIf { it.extension == "pdf" }?.let { kind to it }
        }
    }
    if (files.isEmpty()) {
        // A faded, disabled paperclip stands in for a missing PDF
        IconButton({}, enabled = false) { Box(Modifier.alpha(0.3f)) { ClipIcon() } }
        return
    }
    var menu by remember { mutableStateOf(false) }
    Box {
        // A single file opens at once; with both, a menu asks which
        IconButton({
            val only = files.singleOrNull()
            if (only == null) menu = true else openExamFile(context, only.second, title, only.first)
        }) { ClipIcon() }
        DropdownMenu(menu, { menu = false }) {
            files.forEach { (kind, file) ->
                MenuItem(text = { T(kind.title) },
                    onClick = { menu = false; openExamFile(context, file, title, kind) })
            }
        }
    }
}
