package com.example.classplus

import android.content.Context
import android.net.Uri
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.util.zip.ZipInputStream

data class Student(val code: String = "", val first: String = "", val last: String = "") {
    val isBlank get() = code.isBlank() && first.isBlank() && last.isBlank()
}

fun latinDigits(s: String) = s.map { if (it.isDigit()) Character.digit(it, 10).toString() else it.toString() }.joinToString("")

fun faNumber(n: Int) = n.toString().map { '۰' + (it - '0') }.joinToString("")

fun load(c: Context): List<Student> {
    val a = JSONArray(c.getSharedPreferences("class", 0).getString("students", "[]"))
    return List(a.length()) { a.getJSONObject(it).run { Student(getString("c"), getString("f"), getString("l")) } }
}

fun save(c: Context, list: List<Student>) {
    val a = JSONArray()
    list.forEach { a.put(JSONObject().put("c", it.code).put("f", it.first).put("l", it.last)) }
    c.getSharedPreferences("class", 0).edit().putString("students", a.toString()).apply()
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
    val header = rows.indexOfFirst { r -> r.values.any { "خانوادگی" in norm(it) || "ملی" in norm(it) } }
    if (header >= 0) rows[header].forEach { (i, v) ->
        val h = norm(v)
        when {
            "ملی" in h -> code = i
            "خانوادگی" in h -> last = i
            h == "نام" -> first = i
            "نام" in h && "پدر" !in h && first < 0 -> first = i
        }
    } else {
        // no header: (row number,) code, first name, last name
        val start = if (rows.any { it.size >= 4 }) 1 else 0
        code = start; first = start + 1; last = start + 2
    }
    return rows.drop(header + 1).map {
        Student(cleanCode(it[code] ?: ""), norm(it[first] ?: ""), norm(it[last] ?: ""))
    }.filterNot { it.isBlank }
}
