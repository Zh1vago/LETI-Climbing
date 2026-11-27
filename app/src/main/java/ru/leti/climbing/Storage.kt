package ru.leti.climbing

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.LocalDate

@Entity(tableName = "visits")
data class Visit(@PrimaryKey(autoGenerate = true) val id: Long = 0, val day: Long) {
    val date: LocalDate get() = LocalDate.ofEpochDay(day)
}

@Entity(tableName = "semester")
data class SemesterRow(
    @PrimaryKey val id: Int = 1,
    val name: String,
    val start: Long,
    val end: Long,
    val target: Int,
    val weeks: Int,
    val reminders: Boolean,
) {
    fun toSemester() = Semester(name, LocalDate.ofEpochDay(start), LocalDate.ofEpochDay(end), target, weeks, reminders)
}

@Dao
interface AttendanceDao {
    @Query("SELECT * FROM semester WHERE id = 1")
    fun observeSemester(): Flow<SemesterRow?>

    @Query("SELECT * FROM semester WHERE id = 1")
    suspend fun semester(): SemesterRow?

    @Query("SELECT * FROM visits ORDER BY day DESC, id DESC")
    fun observeVisits(): Flow<List<Visit>>

    @Query("SELECT * FROM visits ORDER BY day DESC, id DESC")
    suspend fun visits(): List<Visit>

    @Query("SELECT COUNT(*) FROM visits WHERE day = :day AND id != :excludeId")
    suspend fun countOn(day: Long, excludeId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSemester(row: SemesterRow)

    @Insert
    suspend fun insert(visit: Visit)

    @Insert
    suspend fun insertAll(visits: List<Visit>)

    @Query("UPDATE visits SET day = :day WHERE id = :id")
    suspend fun editVisit(id: Long, day: Long): Int

    @Query("DELETE FROM visits WHERE id = :id")
    suspend fun deleteVisit(id: Long): Int

    @Query("DELETE FROM visits")
    suspend fun clearVisits()

    @Query("DELETE FROM semester")
    suspend fun clearSemester()
}

@Database(entities = [Visit::class, SemesterRow::class], version = 1)
abstract class ClimbingDatabase : RoomDatabase() {
    abstract fun attendance(): AttendanceDao
}

data class Backup(val semester: Semester?, val dates: List<LocalDate>)

enum class AppTheme { SYSTEM, LIGHT, DARK }
private val Context.displaySettings by preferencesDataStore("display_settings")

class ClimbingApp : Application() {
    val database by lazy { Room.databaseBuilder(this, ClimbingDatabase::class.java, "climbing.db").build() }
    val repository by lazy { AttendanceRepository(database) }
    private val themeKey = stringPreferencesKey("theme")
    val theme get() = displaySettings.data.map { prefs ->
        AppTheme.entries.firstOrNull { it.name == prefs[themeKey] } ?: AppTheme.SYSTEM
    }

    suspend fun setTheme(theme: AppTheme) {
        displaySettings.edit { it[themeKey] = theme.name }
    }
}

class AttendanceRepository(private val database: ClimbingDatabase) {
    private val dao = database.attendance()
    val semesters = dao.observeSemester().map { it?.toSemester() }
    val visits = dao.observeVisits()

    suspend fun saveSemester(semester: Semester) = dao.saveSemester(semester.toRow())

    suspend fun saveVisit(id: Long?, date: LocalDate, allowDuplicate: Boolean, today: LocalDate): Boolean =
        database.withTransaction {
            require(!date.isAfter(today) && date.year in 1900..2200)
            val day = date.toEpochDay()
            if (!allowDuplicate && dao.countOn(day, id ?: 0) > 0) return@withTransaction false
            if (id == null) dao.insert(Visit(day = day)) else check(dao.editVisit(id, day) == 1)
            true
        }

    suspend fun deleteVisit(id: Long) {
        check(dao.deleteVisit(id) == 1)
    }

    suspend fun snapshot(): Backup = database.withTransaction {
        Backup(dao.semester()?.toSemester(), dao.visits().map { it.date })
    }

    suspend fun restore(backup: Backup) = database.withTransaction {
        dao.clearVisits()
        val semester = backup.semester
        if (semester == null) dao.clearSemester() else dao.saveSemester(semester.toRow())
        dao.insertAll(backup.dates.map { Visit(day = it.toEpochDay()) })
    }

    private fun Semester.toRow() = SemesterRow(
        name = name, start = start.toEpochDay(), end = end.toEpochDay(),
        target = target, weeks = weeks, reminders = reminders,
    )
}

object BackupJson {
    const val MAX_BYTES = 2_000_000
    private const val MAX_VISITS = 100_000

    fun encode(backup: Backup): String {
        val semester = backup.semester?.let {
            JSONObject().put("name", it.name).put("start", it.start.toString()).put("end", it.end.toString())
                .put("target", it.target).put("weeks", it.weeks).put("reminders", it.reminders)
        }
        return JSONObject().put("version", 1).put("semester", semester ?: JSONObject.NULL)
            .put("visits", JSONArray(backup.dates.map { it.toString() })).toString(2)
    }

    fun decode(content: String): Backup {
        val parser = JSONTokener(content)
        val root = parser.nextValue() as JSONObject
        require(parser.nextClean() == '\u0000')
        require(root.get("version") == 1 && root.has("semester"))
        val semester = if (root.isNull("semester")) null else root.getJSONObject("semester").let {
            Semester(
                it.get("name") as String, parseDate(it.get("start") as String), parseDate(it.get("end") as String),
                it.get("target") as Int, it.get("weeks") as Int, it.get("reminders") as Boolean,
            )
        }
        val dates = root.getJSONArray("visits")
        require(dates.length() <= MAX_VISITS)
        return Backup(semester, List(dates.length()) { parseDate(dates.get(it) as String) })
    }

    private fun parseDate(value: String): LocalDate = LocalDate.parse(value).also {
        require(it.year in 1900..2200)
    }
}
