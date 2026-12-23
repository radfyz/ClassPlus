package com.example.classplus

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val FORMAT = 1

private fun <T> array(list: List<T>, row: (T) -> JSONObject) = JSONArray().also { a -> list.forEach { a.put(row(it)) } }
private fun <T> JSONObject.rows(name: String, row: (JSONObject) -> T): List<T> =
    getJSONArray(name).let { a -> List(a.length()) { row(a.getJSONObject(it)) } }

// Everything the app keeps is in the database, so these five tables are the whole backup
private class Backup(val settings: List<Setting>, val students: List<StudentRow>, val exams: List<ExamRow>,
                     val scores: List<ScoreRow>, val attendance: List<AttendanceRow>)

private fun backupText(c: Context): String {
    val db = ClassDb.get(c)
    val d = db.dao()
    val json = JSONObject().put("app", "ClassPlus").put("format", FORMAT)
    db.runInTransaction {
        json.put("settings", array(d.settings()) { JSONObject().put("k", it.k).put("v", it.v) })
        json.put("students", array(d.allStudents()) {
            JSONObject().put("school", it.school).put("cls", it.cls).put("pos", it.pos)
                .put("code", it.code).put("first", it.first).put("last", it.last)
        })
        json.put("exams", array(d.allExams()) {
            JSONObject().put("id", it.id).put("school", it.school).put("cls", it.cls).put("pos", it.pos)
                .put("title", it.title).put("subject", it.subject).put("date", it.date).put("max", it.max)
        })
        json.put("scores", array(d.allScores()) {
            JSONObject().put("examId", it.examId).put("code", it.code).put("value", it.value)
        })
        json.put("attendance", array(d.allAttendance()) {
            JSONObject().put("school", it.school).put("cls", it.cls).put("date", it.date)
                .put("code", it.code).put("status", it.status)
        })
    }
    return json.toString()
}

// Throws if the text is not a complete backup, so nothing is deleted for a wrong file
private fun readBackup(text: String): Backup {
    val j = JSONObject(text)
    require(j.getString("app") == "ClassPlus" && j.getInt("format") == FORMAT)
    return Backup(
        j.rows("settings") { Setting(it.getString("k"), it.getString("v")) },
        j.rows("students") { StudentRow(it.getString("school"), it.getString("cls"), it.getInt("pos"),
            it.getString("code"), it.getString("first"), it.getString("last")) },
        j.rows("exams") { ExamRow(it.getLong("id"), it.getString("school"), it.getString("cls"), it.getInt("pos"),
            it.getString("title"), it.getString("subject"), it.getString("date"), it.getDouble("max")) },
        j.rows("scores") { ScoreRow(it.getLong("examId"), it.getString("code"), it.getString("value")) },
        j.rows("attendance") { AttendanceRow(it.getString("school"), it.getString("cls"), it.getString("date"),
            it.getString("code"), it.getString("status")) })
}

// Replaces all data, all or nothing
private fun restore(c: Context, b: Backup) {
    val db = ClassDb.get(c)
    val d = db.dao()
    db.runInTransaction {
        d.clearSettings(); d.clearStudents(); d.clearExams(); d.clearScores(); d.clearAttendance()
        b.settings.forEach { d.put(it) }
        d.insertStudents(b.students)
        b.exams.forEach { d.insertExam(it) }
        d.insertScores(b.scores)
        b.attendance.forEach { d.mark(it) }
    }
}

class BackupActions(val save: () -> Unit, val load: () -> Unit)

// The system's file window offers both the phone's storage and Google Drive
@Composable
fun rememberBackupActions(): BackupActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_LONG).show()

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) scope.launch {
            val done = runCatching {
                val bytes = backupText(context).toByteArray()
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) } }
            }.isSuccess
            toast(if (done) "پشتیبان ذخیره شد." else "ذخیرهٔ پشتیبان انجام نشد.")
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val backup = runCatching {
                readBackup(withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                })
            }.getOrNull()
            if (backup == null) toast("این فایل پشتیبان ClassPlus نیست یا خوانده نشد.")
            else pending = {
                if (runCatching { restore(context, backup) }.isSuccess) {
                    toast("پشتیبان بازیابی شد.")
                    // Start over, so no page keeps the old data
                    (context as Activity).recreate()
                } else toast("بازیابی انجام نشد؛ داده‌ها تغییری نکردند.")
            }
        }
    }
    pending?.let { yes ->
        ConfirmDialog("همهٔ داده‌های فعلی با داده‌های این فایل جایگزین شوند؟", { pending = null }, yes)
    }
    return BackupActions(
        save = { create.launch("ClassPlus-backup-${todayDate()}.json") },
        load = { open.launch(arrayOf("*/*")) })
}
