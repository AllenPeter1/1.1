package com.allenpeter.dailytracker.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** Dates are stored as epoch days (LocalDate.toEpochDay) — timezone-proof and cheap to range-query. */
object Dates {

    fun monthRange(month: YearMonth): LongRange =
        month.atDay(1).toEpochDay()..month.atEndOfMonth().toEpochDay()

    /** Same wording as Daily Tracker V1. */
    fun greeting(hour: Int): String = when {
        hour < 5 -> "Still up?"
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        hour < 21 -> "Good evening"
        else -> "Good night"
    }

    /** "Today", "Yesterday", "Mon, 6 Oct", or "Mon, 6 Oct 2025" for other years. */
    fun relativeDayLabel(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String = when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        today.plusDays(1) -> "Tomorrow"
        else -> {
            val pattern = if (day.year == today.year) "EEE, d MMM" else "EEE, d MMM yyyy"
            day.format(DateTimeFormatter.ofPattern(pattern, locale))
        }
    }

    /** Short badge for task rows: "Today", "Tomorrow", "Yesterday", "9 Oct", "9 Oct 2025". */
    fun shortBadge(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String = when (day) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMM" else "d MMM yyyy", locale))
    }

    /** "Friday, October 9, 2026" style heading for the calendar's selected day. */
    fun longDay(day: LocalDate, locale: Locale = Locale.getDefault()): String =
        day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale))

    /** "Friday, October 9" — the header date line. */
    fun headerDate(day: LocalDate, locale: Locale = Locale.getDefault()): String =
        day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale))

    /** "October 2026". */
    fun monthYear(month: YearMonth, locale: Locale = Locale.getDefault()): String {
        val name = month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
        return "$name ${month.year}"
    }

    /** ISO "2026-10-09" for CSV — sorts correctly and opens cleanly in Excel/Sheets. */
    fun iso(day: LocalDate): String = day.format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun firstDayOfWeek(locale: Locale = Locale.getDefault()): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

    /** Seven weekday labels starting at [first], e.g. "Sun", "Mon", … */
    fun weekdayLabels(first: DayOfWeek, locale: Locale = Locale.getDefault()): List<String> =
        (0L until 7L).map { first.plus(it).getDisplayName(TextStyle.SHORT, locale) }

    /**
     * Cells for a month grid: leading nulls for blank cells before day 1, then each date.
     * Always padded to whole weeks.
     */
    fun monthGrid(month: YearMonth, first: DayOfWeek): List<LocalDate?> {
        val start = month.atDay(1)
        val lead = ((start.dayOfWeek.value - first.value) + 7) % 7
        val cells = ArrayList<LocalDate?>(42)
        repeat(lead) { cells.add(null) }
        for (d in 1..month.lengthOfMonth()) cells.add(month.atDay(d))
        while (cells.size % 7 != 0) cells.add(null)
        return cells
    }
}
