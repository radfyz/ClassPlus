package com.example.classplus

import android.content.Context
import android.net.Uri
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.util.zip.ZipInputStream

// code is the student's identity in scores and attendance. A student entered without a national code
// gets a made-up one starting with "~", which is never shown. saved is the code the data is stored under.
data class Student(val code: String = "", val first: String = "", val last: String = "", val saved: String = "") {
    val nationalCode get() = if (code.startsWith("~")) "" else code
    val isBlank get() = nationalCode.isBlank() && first.isBlank() && last.isBlank()
}

// Letters only, so it is never taken for a national code
fun madeUpCode() = "~" + (1..12).map { ('a'..'z').random() }.joinToString("")

fun latinDigits(s: String) = s.map { if (it.isDigit()) Character.digit(it, 10).toString() else it.toString() }.joinToString("")

fun faNumber(n: Int) = n.toString().map { '۰' + (it - '0') }.joinToString("")

// Saved names for one picker box: listKey holds all of them, selectedKey the chosen one
fun loadNames(c: Context, listKey: String): List<String> {
    val a = JSONArray(store(c).getString(listKey, "[]"))
    return List(a.length()) { a.getString(it) }
}

fun loadSelected(c: Context, selectedKey: String): String =
    store(c).getString(selectedKey, "") ?: ""

fun saveNames(c: Context, listKey: String, names: List<String>, selectedKey: String, selected: String) {
    store(c).edit()
        .putString(listKey, JSONArray(names).toString()).putString(selectedKey, selected).apply()
}

// Each school has its own classes. Classes saved by version 1.2 move to the first school opened.
fun openSchool(c: Context, school: String): List<String> {
    if (school.isEmpty()) return emptyList()
    val prefs = store(c)
    if (prefs.contains("classes") && !prefs.contains("classes:$school")) {
        prefs.edit()
            .putString("classes:$school", prefs.getString("classes", "[]"))
            .putString("className:$school", prefs.getString("className", ""))
            .remove("classes").remove("className").apply()
    }
    return loadNames(c, "classes:$school")
}

fun studentsKey(school: String, className: String) = "students:$school\u001F$className"

// The single list saved by older versions moves to the first class opened
fun openClass(c: Context, key: String): List<Student> {
    val prefs = store(c)
    val old = prefs.getString("students", null)
    if (old != null && load(c, key).isEmpty()) {
        val a = JSONArray(old)
        save(c, key, List(a.length()) { a.getJSONObject(it).run { Student(getString("c"), getString("f"), getString("l")) } })
        prefs.edit().remove("students").apply()
    }
    return load(c, key)
}

private fun parser(bytes: ByteArray) = Xml.newPullParser().apply { setInput(bytes.inputStream(), "UTF-8") }

private fun XmlPullParser.forEachEvent(block: (Int) -> Unit) {
    var e = next()
    while (e != XmlPullParser.END_DOCUMENT) { block(e); e = next() }
}

/** Reads the first worksheet of an xlsx file as rows of column-index to text. */
private fun readSheet(c: Context, uri: Uri): List<Map<Int, String>> {
    val files = HashMap<String, ByteArray>()
    ZipInputStream(c.contentResolver.openInputStream(uri)!!).use { zip ->
        generateSequence { zip.nextEntry }.forEach {
            if (it.name == "xl/sharedStrings.xml" || it.name.startsWith("xl/worksheets/sheet")) files[it.name] = zip.readBytes()
        }
    }
    val shared = mutableListOf<String>()
    files["xl/sharedStrings.xml"]?.let { bytes ->
        val p = parser(bytes)
        val text = StringBuilder()
        p.forEachEvent { e ->
            if (e == XmlPullParser.START_TAG && p.name == "t") text.append(p.nextText())
            if (e == XmlPullParser.END_TAG && p.name == "si") { shared.add(text.toString()); text.clear() }
        }
    }
    val sheet = files["xl/worksheets/sheet1.xml"] ?: files.entries.first { "sheet" in it.key }.value
    val rows = mutableListOf<Map<Int, String>>()
    var row = mutableMapOf<Int, String>()
    var col = 0
    var type: String? = null
    val p = parser(sheet)
    p.forEachEvent { e ->
        if (e == XmlPullParser.START_TAG) when (p.name) {
            "row" -> { row = mutableMapOf(); col = -1 }
            "c" -> {
                val letters = p.getAttributeValue(null, "r")?.takeWhile { it.isLetter() }
                col = letters?.fold(0) { n, ch -> n * 26 + (ch - 'A' + 1) }?.minus(1) ?: (col + 1)
                type = p.getAttributeValue(null, "t")
            }
            "v" -> p.nextText().let { row[col] = if (type == "s") shared[it.toInt()] else it }
            "t" -> row[col] = (row[col] ?: "") + p.nextText()
        }
        if (e == XmlPullParser.END_TAG && p.name == "row") rows.add(row)
    }
    return rows
}

private fun cleanCode(raw: String): String {
    var s = latinDigits(raw.trim())
    // Excel may store the code as a number (1.2E9, 123.0) and drop leading zeros
    s.toBigDecimalOrNull()?.let { if ('.' in s || 'E' in s) s = it.stripTrailingZeros().toPlainString() }
    return if (s.length in 8..9 && s.all { it.isDigit() }) s.padStart(10, '0') else s
}

fun importXlsx(c: Context, uri: Uri): List<Student> {
    val rows = readSheet(c, uri)
    fun norm(s: String) = s.replace('ي', 'ی').replace('ك', 'ک').trim()
    var code = -1
    var first = -1
    var last = -1
    val header = rows.indexOfFirst { r -> r.values.any { "خانوادگی" in norm(it) || "فامیل" in norm(it) || "ملی" in norm(it) } }
    if (header >= 0) rows[header].forEach { (i, v) ->
        val h = norm(v)
        when {
            "ملی" in h -> code = i
            "خانوادگی" in h || "فامیل" in h -> last = i
            h == "نام" -> first = i
            "نام" in h && "پدر" !in h && first < 0 -> first = i
        }
    }

    // Columns the header did not name are recognised by their content
    var data = rows.drop(header + 1)
    val columns = data.flatMap { it.keys }.distinct().sorted()
    fun mostly(i: Int, test: (String) -> Boolean): Boolean {
        val values = data.mapNotNull { it[i]?.trim()?.takeIf(String::isNotEmpty) }
        return values.isNotEmpty() && values.count(test) * 2 > values.size
    }
    if (code < 0) code = columns.firstOrNull { i ->
        mostly(i) { v -> cleanCode(v).let { it.length == 10 && it.all(Char::isDigit) } }
    } ?: -1
    if (first < 0 || last < 0) {
        val names = columns.filter { i ->
            i != code && i != first && i != last &&
                "پدر" !in norm(rows.getOrNull(header)?.get(i) ?: "") &&
                mostly(i) { v -> v.any(Char::isLetter) }
        }
        if (first < 0 && last < 0 && names.size >= 2) {
            // Code after the names means the columns are in reverse order: last, first, code
            val reversed = code > names[1]
            first = names[if (reversed) 1 else 0]
            last = names[if (reversed) 0 else 1]
        } else if (first < 0) first = names.firstOrNull() ?: -1
        else if (last < 0) last = names.firstOrNull() ?: -1
    }
    // An unrecognised title row has text where the code should be
    if (header < 0) data.firstOrNull()?.get(code)?.let { v ->
        if (v.isNotBlank() && v.none(Char::isDigit)) data = data.drop(1)
    }

    return data.map {
        Student(cleanCode(it[code] ?: ""), norm(it[first] ?: ""), norm(it[last] ?: ""))
    }.filterNot { it.isBlank }
}

// Ignores Arabic forms of ی and ک, spaces and half-spaces
fun normalizeName(s: String) = s.replace('ي', 'ی').replace('ك', 'ک').replace("\u200C", "").replace(" ", "")

// q must already be normalized
fun nameMatches(s: Student, q: String) =
    q in normalizeName(s.first + s.last) || q in normalizeName(s.last + s.first)
