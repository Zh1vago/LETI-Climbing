package ru.leti.climbing

import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS

internal const val MAX_SEMESTER_DAYS = 730L
internal const val MAX_TARGET = 100
internal const val MAX_PERIOD_WEEKS = 12

data class Semester(
    val name: String,
    val start: LocalDate,
    val end: LocalDate,
    val target: Int = 4,
    val weeks: Int = 2,
    val reminders: Boolean = false,
) {
    init {
        require(name.isNotBlank() && name.length <= 80)
        require(start.year in 1900..2200 && end.year in 1900..2200)
        require(DAYS.between(start, end) in 0 until MAX_SEMESTER_DAYS)
        require(target in 1..MAX_TARGET && weeks in 1..MAX_PERIOD_WEEKS)
    }

    val periodDays get() = weeks * 7L

    fun periodFor(date: LocalDate): Int? =
        if (date in start..end) (DAYS.between(start, date) / periodDays).toInt() + 1 else null

    fun weekFor(date: LocalDate): Int = (DAYS.between(start, date) / 7).toInt() + 1
}

enum class PeriodStatus { MET, MISSED, ACTIVE, FUTURE }

data class AttendancePeriod(
    val number: Int,
    val start: LocalDate,
    val end: LocalDate,
    val firstWeek: Int,
    val lastWeek: Int,
    val actual: Int,
    val target: Int,
    val incoming: Int,
    val used: Int,
    val outgoing: Int,
    val missing: Int,
    val status: PeriodStatus,
) {
    val available get() = actual + incoming
    val future get() = status == PeriodStatus.FUTURE
    val met get() = status == PeriodStatus.MET
    val weekLabel get() = if (firstWeek == lastWeek) "Неделя $firstWeek" else "Недели $firstWeek–$lastWeek"
}

fun calculatePeriods(semester: Semester, visits: Iterable<LocalDate>, today: LocalDate): List<AttendancePeriod> {
    val counts = visits.asSequence()
        .filter { it <= today }
        .mapNotNull(semester::periodFor)
        .groupingBy { it }.eachCount()
    var reserve = 0
    return generateSequence(semester.start) { it.plusDays(semester.periodDays) }
        .takeWhile { it <= semester.end }
        .mapIndexed { index, start ->
            val end = minOf(semester.end, start.plusDays(semester.periodDays - 1))
            val actual = counts[index + 1] ?: 0
            val future = today < start
            val incoming = if (future) 0 else reserve
            val used = (semester.target - actual).coerceIn(0, incoming)
            val missing = (semester.target - actual - incoming).coerceAtLeast(0)
            val outgoing = (actual + incoming - semester.target).coerceAtLeast(0)
            val status = when {
                future -> PeriodStatus.FUTURE
                missing == 0 -> PeriodStatus.MET
                today > end -> PeriodStatus.MISSED
                else -> PeriodStatus.ACTIVE
            }
            if (!future) reserve = outgoing
            AttendancePeriod(
                index + 1, start, end, semester.weekFor(start), semester.weekFor(end),
                actual, semester.target, incoming, used, outgoing, missing, status,
            )
        }.toList()
}

data class AttendanceStats(val periods: List<AttendancePeriod>, val today: LocalDate) {
    val total = periods.sumOf { it.actual }
    val met = periods.count { it.met }
    val missed = periods.count { it.status == PeriodStatus.MISSED }
    val unfinished = periods.count { it.end >= today }
    private val ended = periods.filter { it.end < today }
    private val started = periods.filterNot { it.future }
    val completionPercent = ended.takeIf { it.isNotEmpty() }?.let { list ->
        (100.0 * list.count { it.met } / list.size).toInt()
    }
    val average = started.takeIf { it.isNotEmpty() }?.let { total.toDouble() / it.size }
    val mostActive = started.maxByOrNull { it.actual }?.takeIf { it.actual > 0 }
}
