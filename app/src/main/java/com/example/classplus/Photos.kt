package com.example.classplus

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// Photo files are named "<exam id>_<time>.jpg"
internal fun photoFiles(c: Context): List<File> = File(c.filesDir, "photos").listFiles()?.toList() ?: emptyList()
internal fun photoExam(f: File) = f.name.substringBefore('_').toLongOrNull()

// Removes an exam's photos; typed score parts stay
internal fun dropExamPhotos(c: Context, examId: Long) {
    photoFiles(c).filter { photoExam(it) == examId }.forEach { it.delete() }
    val d = ClassDb.get(c).dao()
    d.settings().filter { it.k.startsWith("paper:$examId:") }.forEach {
        d.put(Setting(it.k, JSONObject(it.v).put("p", JSONArray()).toString()))
    }
}

@Composable
internal fun ExamPhotosDialog(close: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val exams = remember { ClassDb.get(context).dao().allExams() }
    var files by remember { mutableStateOf(photoFiles(context)) }
    var chosen by remember { mutableStateOf<ExamRow?>(null) }
    AlertDialog(onDismissRequest = close,
        title = { T("حذف عکس‌های یک آزمون", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val counts = files.groupingBy { photoExam(it) }.eachCount()
                val list = exams.filter { it.id in counts }
                if (list.isEmpty()) T("عکسی ذخیره نشده.")
                list.forEach { e ->
                    Column(Modifier.fillMaxWidth().clickable { chosen = e }.padding(vertical = 10.dp)) {
                        T("${e.title} (${faNumber(counts.getValue(e.id))} عکس)")
                        T("${e.school}، ${e.cls}", size = 12, color = Accent)
                    }
                }
            }
        },
        confirmButton = { CancelButton(close) })
    chosen?.let { e ->
        ConfirmDialog("عکس‌های آزمون «${e.title}» حذف شوند؟", { chosen = null }) {
            dropExamPhotos(context, e.id)
            files = photoFiles(context)
            chosen = null
        }
    }
}
