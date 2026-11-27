package ru.leti.climbing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AttendanceTest {
    private val start = LocalDate.of(2026, 9, 7)
    private val semester = Semester("Тестовый семестр", start, start.plusDays(41))
    private val later = start.plusDays(28)

    private fun calculate(vararg days: Long, today: LocalDate = later, term: Semester = semester) =
        calculatePeriods(term, days.map(start::plusDays), today)

    @Test fun fourAndFiveVisitsMeetTheTarget() {
        val exactly = calculate(0, 1, 7, 8).first()
        val excess = calculate(0, 1, 7, 8, 9).first()
        assertTrue(exactly.met)
        assertEquals(0, exactly.outgoing)
        assertTrue(excess.met)
        assertEquals(5, excess.actual)
        assertEquals(1, excess.outgoing)
    }

    @Test fun threeVisitsChangeFromActiveToMissedAfterInclusiveEnd() {
        val lastDay = calculate(0, 1, 2, today = start.plusDays(13)).first()
        val nextDay = calculate(0, 1, 2, today = start.plusDays(14)).first()
        assertEquals(PeriodStatus.ACTIVE, lastDay.status)
        assertEquals(PeriodStatus.MISSED, nextDay.status)
        assertEquals(1, nextDay.missing)
    }

    @Test fun weeklyDistributionDoesNotMatter() {
        assertTrue(calculate(0, 1, 2, 6).first().met)
        assertTrue(calculate(0, 1, 2, 7).first().met)
    }

    @Test fun sixAndZeroLeaveTheSecondPeriodShortByTwo() {
        val periods = calculate(0, 1, 2, 3, 4, 5)
        assertTrue(periods[0].met)
        assertEquals(2, periods[0].outgoing)
        assertEquals(PeriodStatus.MISSED, periods[1].status)
        assertEquals(2, periods[1].used)
        assertEquals(2, periods[1].missing)
    }

    @Test fun sixAndTwoBothMeetTheTarget() {
        val periods = calculate(0, 1, 2, 3, 4, 5, 14, 27)
        assertTrue(periods[0].met)
        assertTrue(periods[1].met)
        assertEquals(2, periods[1].actual)
        assertEquals(2, periods[1].incoming)
        assertEquals(2, periods[1].used)
        assertEquals(0, periods[1].outgoing)
    }

    @Test fun eightAndZeroBothMeetTheTarget() {
        val periods = calculate(0, 1, 2, 3, 4, 5, 6, 7)
        assertTrue(periods[0].met)
        assertTrue(periods[1].met)
        assertEquals(4, periods[1].used)
        assertEquals(0, periods[1].outgoing)
    }

    @Test fun fourAndThreeMissTheSecondPeriod() {
        val periods = calculate(0, 1, 2, 3, 14, 15, 16)
        assertTrue(periods[0].met)
        assertEquals(PeriodStatus.MISSED, periods[1].status)
        assertEquals(1, periods[1].missing)
    }

    @Test fun sevenAndFiveLeaveFourInReserve() {
        val periods = calculate(0, 1, 2, 3, 4, 5, 6, 14, 15, 16, 17, 18)
        assertEquals(3, periods[1].incoming)
        assertEquals(0, periods[1].used)
        assertEquals(4, periods[1].outgoing)
    }

    @Test fun zeroAndEightNeverRepairTheFirstPeriod() {
        val periods = calculate(14, 15, 16, 17, 18, 19, 20, 21)
        assertEquals(PeriodStatus.MISSED, periods[0].status)
        assertEquals(4, periods[0].missing)
        assertTrue(periods[1].met)
        assertEquals(4, periods[1].outgoing)
    }

    @Test fun retroactiveInsertAndDeleteRecalculateEveryLaterPeriodAndStats() {
        val visits = mutableListOf(0L, 1, 2, 3, 4, 5, 6, 14, 28, 29, 30)
        val today = start.plusDays(42)
        fun stats() = AttendanceStats(calculate(*visits.toLongArray(), today = today), today)
        val before = stats()
        assertEquals(2, before.met)
        assertEquals(11, before.total)
        assertFalse(before.periods[2].met)
        visits.add(7)
        val added = stats()
        assertEquals(12, added.total)
        assertEquals(3, added.met)
        assertEquals(1, added.periods[1].outgoing)
        assertEquals(1, added.periods[2].used)
        assertEquals(100, added.completionPercent)
        visits.remove(7L)
        assertEquals(before, stats())
    }

    @Test fun changingSemesterStartReassignsExistingDates() {
        val shifted = semester.copy(start = start.plusDays(7))
        val original = calculate(6, 7, 13, 14)
        val updated = calculate(6, 7, 13, 14, term = shifted)
        assertEquals(listOf(3, 1, 0), original.map { it.actual })
        assertEquals(listOf(3, 0, 0), updated.map { it.actual })
        assertEquals(1, shifted.periodFor(start.plusDays(14)))
        assertNull(shifted.periodFor(start.plusDays(6)))
    }

    @Test fun futureVisitsAndPeriodsStayOutOfCurrentBalance() {
        val periods = calculate(0, 0, 0, 0, 0, 13, 14, today = start)
        assertEquals(5, periods[0].actual)
        assertEquals(1, periods[0].outgoing)
        assertEquals(PeriodStatus.FUTURE, periods[1].status)
        assertEquals(0, periods[1].used)
    }

    @Test fun configurablePeriodsAndFinalPartialPeriodKeepTheirBoundaries() {
        val term = semester.copy(end = start.plusDays(9), target = 2, weeks = 1)
        val periods = calculate(0, 6, 6, 7, 9, 10, term = term)
        assertEquals(listOf(3, 2), periods.map { it.actual })
        assertEquals(listOf(start.plusDays(6), term.end), periods.map { it.end })
        assertEquals(listOf(1, 1), periods.map { it.outgoing })
        assertTrue(periods.all { it.met })
    }

    @Test fun remindersRespectReserveAndUseLocalCalendarDays() {
        val fiveDays = start.plusDays(9)
        val twoDays = start.plusDays(12)
        assertEquals(5, findReminder(calculate(0, 1, today = fiveDays), fiveDays)?.days)
        assertEquals(2, findReminder(calculate(0, 1, today = twoDays), twoDays)?.days)
        assertNull(findReminder(calculate(0, 1, 2, 3, today = twoDays), twoDays))
        val afterFirst = start.plusDays(14)
        assertEquals(0, findReminder(calculate(0, 1, today = afterFirst), afterFirst)?.days)
        val secondFiveDays = start.plusDays(23)
        assertNull(findReminder(calculate(0, 0, 0, 0, 0, 0, 0, 0, today = secondFiveDays), secondFiveDays))
    }
}
