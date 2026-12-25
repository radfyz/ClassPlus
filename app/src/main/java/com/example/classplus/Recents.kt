package com.example.classplus

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

// One opened page: its kind, the school and class it showed, and for a score sheet or
// a student's grades the exam or the student
data class Recent(val page: String, val school: String = "", val className: String = "",
                  val exam: Long = 0, val code: String = "")

private const val KEY = "recents"
private const val MAX_RECENTS = 50

private fun loadRecents(c: Context): List<Recent> {
    val a = JSONArray(store(c).getString(KEY, "[]"))
    return List(a.length()) {
        a.getJSONObject(it).run {
            Recent(getString("p"), optString("s"), optString("c"), optLong("e"), optString("n"))
        }
    }
}

private fun saveRecents(c: Context, list: List<Recent>) {
    val a = JSONArray()
    list.forEach {
        a.put(JSONObject().put("p", it.page).put("s", it.school).put("c", it.className)
            .put("e", it.exam).put("n", it.code))
    }
    store(c).edit().putString(KEY, a.toString()).apply()
}

// Puts the page at the top of the list
fun addRecent(c: Context, new: Recent) {
    val rest = loadRecents(c).filterNot {
        // The same page before its school or class was chosen is not worth a row of its own
        it == new || (it.page == new.page && it.exam == 0L && it.code.isEmpty() &&
            ((it.school.isEmpty() && new.school.isNotEmpty()) ||
             (it.school == new.school && it.className.isEmpty() && new.className.isNotEmpty())))
    }
    saveRecents(c, (listOf(new) + rest).take(MAX_RECENTS))
}

// Entries follow a renamed class or school, and go away with a deleted one (toSchool == null).
// from == "" means the entries of the school that have no class.
fun moveRecents(c: Context, school: String, from: String, toSchool: String?, to: String) {
    saveRecents(c, loadRecents(c).mapNotNull {
        if (it.school != school || it.className != from) it
        else if (toSchool == null) null
        else it.copy(school = toSchool, className = to)
    }.distinct())
}

// The title of an entry, or null when what it points to no longer exists
private fun title(c: Context, r: Recent): String? {
    if (r.school.isNotEmpty() && r.school !in loadNames(c, "schools")) return null
    if (r.className.isNotEmpty() && r.className !in loadNames(c, "classes:${r.school}")) return null
    return when (r.page) {
        "schedule" -> "برنامهٔ هفتگی"
        "roster" -> "لیست کلاسی"
        "grades" -> "دفتر نمره"
        "attendance" -> "حضور و غیاب"
        "exam" -> loadExams(c, "exams:${r.school}\u001F${r.className}")
            .find { it.id == r.exam }?.let { "نمره‌ها: ${it.title}" }
        "student" -> load(c, studentsKey(r.school, r.className))
            .find { it.code == r.code }?.let { "کارنامه: ${it.first} ${it.last}" }
        else -> null
    }
}

// As many of the latest pages as fit in the height that is left
@Composable
fun RecentList(modifier: Modifier, open: (Recent) -> Unit) {
    val context = LocalContext.current
    // Rows grow with the phone's font size, so the text is never cut off
    val rowHeight = 52.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val count = (maxHeight / rowHeight).toInt()
        val rows = remember(count) {
            loadRecents(context).asSequence()
                .mapNotNull { r -> title(context, r)?.let { r to it } }
                .take(count).toList()
        }
        Column {
            rows.forEach { (recent, name) ->
                val place = listOf(shortSchool(recent.school), recent.className).filter { it.isNotEmpty() }.joinToString("/ ")
                Column(Modifier.fillMaxWidth().height(rowHeight).clickable { open(recent) }.padding(start = 16.dp, end = 28.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.Start) {
                    T(name, size = 14, lines = 1)
                    if (place.isNotEmpty()) T(place, size = 11, color = Accent, lines = 1)
                }
            }
        }
    }
}
