package com.allenpeter.dailytracker.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * How often a task or a Daybook entry comes back. Stored by [name], so never rename a constant.
 * Occurrences are always counted from the original start day, so "monthly on the 31st" doesn't
 * drift to the 28th after February.
 */
enum class Repeat(val label: String, val adjective: String) {
    NONE("Never", ""),
    DAILY("Every day", "Daily"),
    WEEKDAYS("Every weekday", "Weekdays"),
    WEEKLY("Every week", "Weekly"),
    MONTHLY("Every month", "Monthly"),
    YEARLY("Every year", "Yearly");

    /** The [n]th occurrence after [start] (n = 0 is [start] itself). */
    fun occurrence(start: LocalDate, n: Long): LocalDate = when (this) {
        NONE -> start
        DAILY -> start.plusDays(n)
        WEEKDAYS -> {
            var d = start
            var left = n
            while (left > 0) {
                d = d.plusDays(1)
                if (d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY) left--
            }
            d
        }
        WEEKLY -> start.plusWeeks(n)
        MONTHLY -> start.plusMonths(n)
        YEARLY -> start.plusYears(n)
    }

    /** First occurrence strictly after [after], counting from [start]. Null for [NONE]. */
    fun nextAfter(start: LocalDate, after: LocalDate): LocalDate? {
        if (this == NONE) return null
        if (after.isBefore(start)) return start
        if (this == WEEKDAYS) {
            var d = after.plusDays(1)
            while (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) d = d.plusDays(1)
            return d
        }
        val unit = when (this) {
            DAILY -> ChronoUnit.DAYS
            WEEKLY -> ChronoUnit.WEEKS
            MONTHLY -> ChronoUnit.MONTHS
            else -> ChronoUnit.YEARS
        }
        // Estimate, then step forward; at most a couple of iterations.
        var n = maxOf(1L, unit.between(start, after))
        while (n > 1 && occurrence(start, n - 1).isAfter(after)) n--
        while (!occurrence(start, n).isAfter(after)) n++
        return occurrence(start, n)
    }

    companion object {
        fun fromName(name: String?): Repeat = entries.firstOrNull { it.name == name } ?: NONE
        /** Options offered for money: weekdays/daily make little sense for bills and salaries. */
        val forMoney: List<Repeat> = listOf(NONE, WEEKLY, MONTHLY, YEARLY)
    }
}
