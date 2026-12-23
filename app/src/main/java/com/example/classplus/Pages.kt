package com.example.classplus

import android.content.Context
import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

// Title, undo/redo, then the school and class boxes
@Composable
internal fun PageHeader(title: String, selection: Selection, history: History, editable: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(title, Modifier.weight(1f).padding(16.dp), 19)
        if (editable) UndoRedo(history, selection)
    }
    PickerBox(selection.schools, selection.school, "نام مدرسه", "افزودن مدرسه",
        selection::renameSchool, selection::deleteSchool, editable,
        listOf("دبیرستان", "هنرستان")) { selection.chooseSchool(it) }
    if (selection.school.isNotEmpty()) key(selection.school) {
        PickerBox(selection.classes, selection.className, "نام کلاس", "افزودن کلاس",
            selection::renameClass, selection::deleteClass, editable) { selection.chooseClass(it) }
    }
}

// Saved as { date: { national code: "a" (absent) or "l" (late) } }; anyone not listed was present
private fun loadAttendance(c: Context, key: String) =
    JSONObject(c.getSharedPreferences("class", 0).getString(key, "{}") ?: "{}")

@Composable
fun Attendance(drafts: MutableMap<String, ClassList>, history: History, close: () -> Unit) {
    val context = LocalContext.current
    val selection = remember { Selection(context, drafts, history) }
    val school = selection.school
    val className = selection.className
    val ready = school.isNotEmpty() && className.isNotEmpty()
    val students = remember(school, className, history.version) {
        if (ready) openClass(context, studentsKey(school, className)) else emptyList()
    }
    val storeKey = "attendance:$school\u001F$className"
    var daysBack by remember { mutableStateOf(0) }
    var changes by remember { mutableStateOf(0) }
    val time = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysBack) }.time
    // Latin digits keep the stored date independent of the display
    val date = SimpleDateFormat("yyyy/MM/dd", ULocale("en_US@calendar=persian")).format(time)
    val shownDate = SimpleDateFormat("EEEE d MMMM yyyy", ULocale("fa_IR@calendar=persian")).format(time)
    val all = remember(storeKey, changes, history.version) { loadAttendance(context, storeKey) }
    val day = all.optJSONObject(date) ?: JSONObject()

    fun mark(code: String, status: String) {
        if (status.isEmpty()) day.remove(code) else day.put(code, status)
        all.put(date, day)
        context.getSharedPreferences("class", 0).edit().putString(storeKey, all.toString()).apply()
        changes++
    }
    fun yearOf(d: String) = schoolYear(d.substring(0, 4).toInt(), d.substring(5, 7).toInt())
    fun total(code: String, status: String) =
        all.keys().asSequence().count { yearOf(it) == yearOf(date) && all.getJSONObject(it).optString(code) == status }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        PageHeader("حضور و غیاب", selection, history)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            // In RTL the first button is on the right: previous day
            TextButton({ daysBack++ }) { T("▶", color = Accent) }
            Box(Modifier.weight(1f), Alignment.Center) { T(shownDate) }
            TextButton({ daysBack-- }, enabled = daysBack > 0) { T("◀", color = if (daysBack > 0) Accent else Color.DarkGray) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (!ready || students.isEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                T(if (ready) "ابتدا در «لیست کلاسی» دانش‌آموزان این کلاس را ثبت کنید"
                  else "ابتدا مدرسه و کلاس را انتخاب کنید", color = Accent)
            } else LazyColumn(Modifier.padding(horizontal = 8.dp)) {
                itemsIndexed(students, key = { _, s -> s.code }) { i, s ->
                    val status = day.optString(s.code)
                    Row(Modifier.height(58.dp)) {
                        Cell(0.5f) { T(faNumber(i + 1)) }
                        Cell(2f) {
                            Column {
                                T("${s.first} ${s.last}", size = 13)
                                val absences = total(s.code, "a")
                                if (absences > 0) T("غیبت: ${faNumber(absences)}", size = 11, color = Accent)
                            }
                        }
                        listOf("" to "حاضر", "a" to "غایب", "l" to "تأخیر").forEach { (value, label) ->
                            Cell(0.7f) {
                                Box(Modifier.fillMaxSize()
                                    .background(if (status == value) ButtonFill else Color.Transparent)
                                    .clickable { mark(s.code, value) }, Alignment.Center) {
                                    T(label, size = 11, color = if (status == value) Ink else Accent)
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp)) { Pill("بستن", Modifier.weight(1f), onClick = close) }
    }
}
