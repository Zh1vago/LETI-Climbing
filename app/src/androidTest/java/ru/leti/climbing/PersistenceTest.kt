package ru.leti.climbing

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class PersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val start = LocalDate.of(2026, 9, 7)
    private val semester = Semester("Осенний семестр", start, start.plusDays(27), reminders = true)

    @Test fun databaseReopenPreservesVisitsAndSemester() = runBlocking {
        val name = "persistence-test.db"
        context.deleteDatabase(name)
        try {
            Room.databaseBuilder(context, ClimbingDatabase::class.java, name).build().useDatabase { db ->
                val repo = AttendanceRepository(db)
                repo.saveSemester(semester)
                assertTrue(repo.saveVisit(null, start, false, start))
                assertFalse(repo.saveVisit(null, start, false, start))
                assertTrue(repo.saveVisit(null, start, true, start))
            }
            Room.databaseBuilder(context, ClimbingDatabase::class.java, name).build().useDatabase { db ->
                val repo = AttendanceRepository(db)
                assertEquals(Backup(semester, listOf(start, start)), repo.snapshot())
                val first = db.attendance().visits().first()
                assertTrue(repo.saveVisit(first.id, start.plusDays(1), false, start.plusDays(1)))
                repo.deleteVisit(first.id)
                assertEquals(Backup(semester, listOf(start)), repo.snapshot())
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test fun jsonRoundTripAndRestorePreserveRepeatedDates() = runBlocking {
        val backup = Backup(semester, listOf(start.plusDays(14), start, start))
        val decoded = BackupJson.decode(BackupJson.encode(backup))
        assertEquals(backup, decoded)
        Room.inMemoryDatabaseBuilder(context, ClimbingDatabase::class.java).build().useDatabase { db ->
            val repo = AttendanceRepository(db)
            repo.saveVisit(null, start.plusDays(3), false, start.plusDays(20))
            repo.restore(decoded)
            assertEquals(backup, repo.snapshot())
        }
    }

    private suspend fun ClimbingDatabase.useDatabase(block: suspend (ClimbingDatabase) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }
}
