package com.example.classplus

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "students", primaryKeys = ["school", "cls", "pos"])
data class StudentRow(val school: String, val cls: String, val pos: Int, val code: String, val first: String, val last: String)

@Entity(tableName = "exams")
data class ExamRow(@PrimaryKey val id: Long, val school: String, val cls: String, val pos: Int,
                   val title: String, val subject: String, val date: String, val max: Double)

@Entity(tableName = "scores", primaryKeys = ["examId", "code"])
data class ScoreRow(val examId: Long, val code: String, val value: String)

@Entity(tableName = "attendance", primaryKeys = ["school", "cls", "date", "code"])
data class AttendanceRow(val school: String, val cls: String, val date: String, val code: String, val status: String)

// Names, selections, timetables, bell times and lesson names, one value per key
@Entity(tableName = "kv")
data class Setting(@PrimaryKey val k: String, val v: String)

@Dao
interface ClassDao {
    @Query("SELECT * FROM kv") fun settings(): List<Setting>
    // For backup and restore
    @Query("SELECT * FROM students") fun allStudents(): List<StudentRow>
    @Query("SELECT * FROM exams") fun allExams(): List<ExamRow>
    @Query("SELECT * FROM scores") fun allScores(): List<ScoreRow>
    @Query("SELECT * FROM attendance") fun allAttendance(): List<AttendanceRow>
    @Query("DELETE FROM kv") fun clearSettings()
    @Query("DELETE FROM students") fun clearStudents()
    @Query("DELETE FROM exams") fun clearExams()
    @Query("DELETE FROM scores") fun clearScores()
    @Query("DELETE FROM attendance") fun clearAttendance()
    @Query("SELECT v FROM kv WHERE k = :k") fun setting(k: String): String?
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun put(row: Setting)
    @Query("DELETE FROM kv WHERE k = :k") fun remove(k: String)

    @Query("SELECT * FROM students WHERE school = :school AND cls = :cls ORDER BY pos")
    fun students(school: String, cls: String): List<StudentRow>
    @Query("DELETE FROM students WHERE school = :school AND cls = :cls")
    fun deleteStudents(school: String, cls: String)
    @Insert fun insertStudents(rows: List<StudentRow>)

    @Query("SELECT * FROM exams WHERE school = :school AND cls = :cls ORDER BY pos")
    fun exams(school: String, cls: String): List<ExamRow>
    @Query("SELECT * FROM scores WHERE examId = :id")
    fun scores(id: Long): List<ScoreRow>
    @Query("DELETE FROM scores WHERE examId IN (SELECT id FROM exams WHERE school = :school AND cls = :cls)")
    fun deleteScores(school: String, cls: String)
    @Query("DELETE FROM exams WHERE school = :school AND cls = :cls")
    fun deleteExams(school: String, cls: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertExam(row: ExamRow)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertScores(rows: List<ScoreRow>)
    @Query("UPDATE exams SET title = :title WHERE id = :id")
    fun renameExam(id: Long, title: String)
    @Query("UPDATE exams SET title = :title, subject = :subject, date = :date, max = :max WHERE id = :id")
    fun editExam(id: Long, title: String, subject: String, date: String, max: Double)

    @Query("SELECT * FROM attendance WHERE school = :school AND cls = :cls")
    fun attendance(school: String, cls: String): List<AttendanceRow>
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun mark(row: AttendanceRow)
    @Query("DELETE FROM attendance WHERE school = :school AND cls = :cls AND date = :date AND code = :code")
    fun unmark(school: String, cls: String, date: String, code: String)
    @Query("DELETE FROM attendance WHERE school = :school AND cls = :cls")
    fun deleteAttendance(school: String, cls: String)

    @Query("UPDATE OR REPLACE scores SET code = :to WHERE code = :from AND examId IN (SELECT id FROM exams WHERE school = :school AND cls = :cls)")
    fun recodeScores(school: String, cls: String, from: String, to: String)
    @Query("UPDATE OR REPLACE attendance SET code = :to WHERE school = :school AND cls = :cls AND code = :from")
    fun recodeAttendance(school: String, cls: String, from: String, to: String)

    @Query("UPDATE students SET school = :toSchool, cls = :to WHERE school = :school AND cls = :from")
    fun moveStudents(school: String, from: String, toSchool: String, to: String)
    @Query("UPDATE exams SET school = :toSchool, cls = :to WHERE school = :school AND cls = :from")
    fun moveExams(school: String, from: String, toSchool: String, to: String)
    @Query("UPDATE attendance SET school = :toSchool, cls = :to WHERE school = :school AND cls = :from")
    fun moveAttendance(school: String, from: String, toSchool: String, to: String)
}

@Database(entities = [StudentRow::class, ExamRow::class, ScoreRow::class, AttendanceRow::class, Setting::class], version = 2, exportSchema = false)
abstract class ClassDb : RoomDatabase() {
    abstract fun dao(): ClassDao

    companion object {
        private var instance: ClassDb? = null

        // The data of one teacher is small, so queries run on the main thread
        @Synchronized
        fun get(c: Context): ClassDb = instance ?: Room.databaseBuilder(c.applicationContext, ClassDb::class.java, "classplus.db")
            .addMigrations(AddSettings).allowMainThreadQueries().build().also { instance = it }
    }
}

private fun dao(c: Context) = ClassDb.get(c).dao()

private object AddSettings : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `kv` (`k` TEXT NOT NULL, `v` TEXT NOT NULL, PRIMARY KEY(`k`))")
    }
}

// The same calls as SharedPreferences, kept in the database
class Store(private val c: Context) {
    val all get() = dao(c).settings().associate { it.k to it.v }
    fun getString(k: String, default: String?): String? = dao(c).setting(k) ?: default
    fun contains(k: String) = dao(c).setting(k) != null
    fun edit() = Editor()

    inner class Editor {
        private val changes = mutableListOf<Pair<String, String?>>()
        fun putString(k: String, v: String?) = also { changes.add(k to v) }
        fun remove(k: String) = also { changes.add(k to null) }
        fun apply() = ClassDb.get(c).runInTransaction {
            changes.forEach { (k, v) -> if (v == null) dao(c).remove(k) else dao(c).put(Setting(k, v)) }
        }
    }
}

fun store(c: Context) = Store(c)

// Copies everything else of earlier versions into the database, once
fun migrateSettings(c: Context) {
    val prefs = c.getSharedPreferences("class", 0)
    if (prefs.getBoolean("settingsInRoom", false)) return
    ClassDb.get(c).runInTransaction {
        prefs.all.forEach { (key, value) ->
            val moved = listOf("students:", "exams:", "attendance:").any { key.startsWith(it) }
            if (value is String && !moved) dao(c).put(Setting(key, value))
        }
    }
    prefs.edit().putBoolean("settingsInRoom", true).commit()
}

// "students:school␟class" and the like name a school and a class
private fun parts(key: String) = key.substringAfter(':').split('\u001F', limit = 2).let { it[0] to it[1] }

fun load(c: Context, key: String): List<Student> {
    val (school, cls) = parts(key)
    return dao(c).students(school, cls).map { Student(it.code, it.first, it.last, it.code) }
}

fun save(c: Context, key: String, list: List<Student>) {
    val (school, cls) = parts(key)
    ClassDb.get(c).runInTransaction {
        // A changed code takes its scores, attendance and score parts along. Going through a
        // temporary code keeps two students who swap codes apart.
        val changed = list.filter { it.saved.isNotEmpty() && it.saved != it.code }
        changed.forEach { recode(c, school, cls, it.saved, "~tmp" + it.saved) }
        changed.forEach { recode(c, school, cls, "~tmp" + it.saved, it.code) }
        dao(c).deleteStudents(school, cls)
        dao(c).insertStudents(list.mapIndexed { i, s -> StudentRow(school, cls, i, s.code, s.first, s.last) })
    }
}

private fun recode(c: Context, school: String, cls: String, from: String, to: String) {
    dao(c).recodeScores(school, cls, from, to)
    dao(c).recodeAttendance(school, cls, from, to)
    dao(c).exams(school, cls).forEach { exam ->
        val old = "paper:${exam.id}:$from"
        dao(c).setting(old)?.let {
            dao(c).put(Setting("paper:${exam.id}:$to", it))
            dao(c).remove(old)
        }
    }
}

fun loadExams(c: Context, key: String): List<Exam> {
    val (school, cls) = parts(key)
    return dao(c).exams(school, cls).map { e ->
        Exam(e.id, e.title, e.subject, e.date, e.max, dao(c).scores(e.id).associate { it.code to it.value })
    }
}

fun saveExams(c: Context, key: String, exams: List<Exam>) {
    val (school, cls) = parts(key)
    ClassDb.get(c).runInTransaction {
        dao(c).deleteScores(school, cls)
        dao(c).deleteExams(school, cls)
        exams.forEachIndexed { i, e ->
            dao(c).insertExam(ExamRow(e.id, school, cls, i, e.title, e.subject, e.date, e.max))
            dao(c).insertScores(e.scores.map { ScoreRow(e.id, it.key, it.value) })
        }
    }
}

fun renameExam(c: Context, id: Long, title: String) = dao(c).renameExam(id, title)

// Changes an exam's details, not its scores; refused if a saved score would exceed the new maximum
fun editExam(c: Context, e: Exam): Boolean {
    if (dao(c).scores(e.id).any { (it.value.toDoubleOrNull() ?: 0.0) > e.max }) return false
    dao(c).editExam(e.id, e.title, e.subject, e.date, e.max)
    return true
}

// { date: { national code: status } }
fun loadAttendance(c: Context, key: String): JSONObject {
    val (school, cls) = parts(key)
    val all = JSONObject()
    dao(c).attendance(school, cls).forEach {
        val day = all.optJSONObject(it.date) ?: JSONObject().also { d -> all.put(it.date, d) }
        day.put(it.code, it.status)
    }
    return all
}

fun setAttendance(c: Context, key: String, date: String, code: String, status: String) {
    val (school, cls) = parts(key)
    if (status.isEmpty()) dao(c).unmark(school, cls, date, code)
    else dao(c).mark(AttendanceRow(school, cls, date, code, status))
}

// Students, exams and attendance follow a renamed class; toSchool == null deletes them
fun moveClassData(c: Context, school: String, from: String, toSchool: String?, to: String) {
    val d = dao(c)
    // Read before the exams are deleted, so their photos can be removed afterwards
    val gone = if (toSchool == null) d.exams(school, from).map { it.id } else emptyList()
    ClassDb.get(c).runInTransaction {
        if (toSchool == null) {
            d.deleteStudents(school, from)
            d.deleteScores(school, from)
            d.deleteExams(school, from)
            d.deleteAttendance(school, from)
            d.remove(examDaysKey(school, from))
            d.remove(examTitlesKey(school, from))
            d.remove(planOfKey(school, from))
            d.remove(planDoneKey(school, from))
        } else {
            d.moveStudents(school, from, toSchool, to)
            d.moveExams(school, from, toSchool, to)
            d.moveAttendance(school, from, toSchool, to)
            listOf(planOfKey(school, from) to planOfKey(toSchool, to),
                   planDoneKey(school, from) to planDoneKey(toSchool, to),
                   examTitlesKey(school, from) to examTitlesKey(toSchool, to)).forEach { (old, new) ->
                d.setting(old)?.let { d.remove(old); d.put(Setting(new, it)) }
            }
            d.setting(examDaysKey(school, from))?.let {
                d.remove(examDaysKey(school, from))
                d.put(Setting(examDaysKey(toSchool, to), it))
            }
        }
    }
    gone.forEach { dropExamPhotos(c, it) }
}

// Copies data of earlier versions into the database, once. The old values are kept as a backup.
fun migrateToRoom(c: Context) {
    val prefs = c.getSharedPreferences("class", 0)
    if (prefs.getBoolean("inRoom", false)) return
    ClassDb.get(c).runInTransaction {
        prefs.all.forEach { (key, value) ->
            if (value !is String || '\u001F' !in key) return@forEach
            when (key.substringBefore(':')) {
                "students" -> JSONArray(value).let { a ->
                    save(c, key, List(a.length()) { a.getJSONObject(it).run { Student(getString("c"), getString("f"), getString("l")) } })
                }
                "exams" -> JSONArray(value).let { a ->
                    saveExams(c, key, List(a.length()) { i ->
                        val o = a.getJSONObject(i)
                        val s = o.getJSONObject("s")
                        Exam(o.getLong("id"), o.getString("t"), o.getString("u"), o.getString("d"), o.getDouble("m"),
                            s.keys().asSequence().associateWith { s.getString(it) })
                    })
                }
                "attendance" -> JSONObject(value).let { all ->
                    all.keys().forEach { date ->
                        val day = all.getJSONObject(date)
                        day.keys().forEach { setAttendance(c, key, date, it, day.getString(it)) }
                    }
                }
            }
        }
    }
    prefs.edit().putBoolean("inRoom", true).commit()
}
