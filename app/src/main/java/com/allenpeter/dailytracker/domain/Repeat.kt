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

/**
 * A task's repeat as stored in `repeatRule`: one of [Repeat] ("WEEKLY"), or a custom choice —
 * "DAYS:1,5" = every week on Monday and Friday (ISO day numbers), "DATES:20,26" = every month on
 * the 20th and 26th. A date past the month's end (31st in November) falls on its last day.
 * Older app versions read a custom rule as "Never", so nothing breaks after a restore.
 */
data class RepeatRule(
    val base: Repeat = Repeat.NONE,
    val days: Set<DayOfWeek> = emptySet(),
    val dates: Set<Int> = emptySet(),
) {
    val isDays get() = days.isNotEmpty()
    val isDates get() = dates.isNotEmpty()
    val repeats get() = base != Repeat.NONE || isDays || isDates

    fun encode(): String = when {
        isDays -> "DAYS:" + days.map { it.value }.sorted().joinToString(",")
        isDates -> "DATES:" + dates.sorted().joinToString(",")
        else -> base.name
    }

    /** "Every Mon, Fri", "Every month on the 20th, 26th", "Every week". */
    val label: String
        get() = when {
            isDays && days.size == 7 -> "Every day"
            isDays -> "Every " + dayNames()
            isDates -> "Every month on the " + dates.sorted().joinToString(", ") { ordinal(it) }
            else -> base.label
        }

    /** Short form for a task row chip: "Mon, Fri", "20th, 26th", "Weekly". */
    val chip: String
        get() = when {
            isDays && days.size == 7 -> "Daily"
            isDays -> dayNames()
            isDates -> dates.sorted().joinToString(", ") { ordinal(it) }
            else -> base.adjective
        }

    private fun dayNames() = days.sortedBy { it.value }.joinToString(", ") { it.name.take(3).lowercase().replaceFirstChar(Char::uppercase) }

    /** True when [d] is one of the chosen days or dates (always true for the simple repeats). */
    fun matches(d: LocalDate): Boolean = when {
        isDays -> d.dayOfWeek in days
        isDates -> d.dayOfMonth in dates || (d.dayOfMonth == d.lengthOfMonth() && dates.any { it > d.lengthOfMonth() })
        else -> true
    }

    /** The first chosen day on or after [d] — where a new custom-repeat task starts. */
    fun firstOnOrAfter(d: LocalDate): LocalDate {
        if (!isDays && !isDates) return d
        var x = d
        repeat(400) { if (matches(x)) return x; x = x.plusDays(1) }
        return d
    }

    /** First occurrence strictly after [after], counting from [start]. Null when not repeating. */
    fun nextAfter(start: LocalDate, after: LocalDate): LocalDate? {
        if (!isDays && !isDates) return base.nextAfter(start, after)
        var d = if (after.isBefore(start)) start else after.plusDays(1)
        repeat(400) { if (matches(d)) return d; d = d.plusDays(1) }
        return null
    }

    /**
     * Later dates of a repeating task that's now due on [due], within [from]..[to] — the due day
     * itself left out (it's the real task). For the Calendar and Upcoming. At most [max] dates.
     */
    fun laterIn(due: LocalDate, from: LocalDate, to: LocalDate, max: Int = 62): List<LocalDate> {
        if (!repeats) return emptyList()
        val out = ArrayList<LocalDate>()
        var d = nextAfter(due, due)
        while (d != null && !d.isAfter(to) && out.size < max) {
            if (!d.isBefore(from)) out += d
            d = nextAfter(due, d)
        }
        return out
    }

    /** Comes back most days (daily, weekdays, 5+ chosen days) — too many to list one by one in Upcoming. */
    val isFrequent: Boolean get() = base == Repeat.DAILY || base == Repeat.WEEKDAYS || days.size >= 5

    /** The next [count] dates from [start] (start included if it matches), for the preview line. */
    fun upcoming(start: LocalDate, count: Int): List<LocalDate> {
        if (!repeats) return emptyList()
        val out = ArrayList<LocalDate>()
        var d: LocalDate? = if (isDays || isDates) firstOnOrAfter(start) else start
        while (d != null && out.size < count) {
            out += d
            d = nextAfter(start, d)
        }
        return out
    }

    companion object {
        fun parse(raw: String?): RepeatRule {
            val s = raw?.trim().orEmpty()
            return when {
                s.startsWith("DAYS:") -> s.removePrefix("DAYS:").split(',').mapNotNull { it.trim().toIntOrNull()?.takeIf { n -> n in 1..7 }?.let(DayOfWeek::of) }
                    .toSet().let { if (it.isEmpty()) RepeatRule() else RepeatRule(days = it) }
                s.startsWith("DATES:") -> s.removePrefix("DATES:").split(',').mapNotNull { it.trim().toIntOrNull()?.takeIf { n -> n in 1..31 } }
                    .toSet().let { if (it.isEmpty()) RepeatRule() else RepeatRule(dates = it) }
                else -> RepeatRule(Repeat.fromName(s))
            }
        }

        fun ordinal(n: Int): String = n.toString() + when {
            n % 100 in 11..13 -> "th"
            n % 10 == 1 -> "st"
            n % 10 == 2 -> "nd"
            n % 10 == 3 -> "rd"
            else -> "th"
        }
    }
}

/**
 * The Repeat dialog's tips and hints, worked out from the task's own date — a task on
 * Sun 29 Nov reads "Every Sunday from 29 Nov … e.g. Sun & Wed", not a fixed example.
 */
object RepeatText {
    private fun dayMonth(d: LocalDate, l: java.util.Locale) = d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", l))
    private fun full(d: LocalDate, l: java.util.Locale) = d.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", l))
    private fun shortDay(d: DayOfWeek, l: java.util.Locale) = d.getDisplayName(java.time.format.TextStyle.SHORT, l)
    private fun longDay(d: DayOfWeek, l: java.util.Locale) = d.getDisplayName(java.time.format.TextStyle.FULL, l)

    /** A second weekday for the example: three days after the task's day (Sun → Wed). */
    private fun otherDay(start: LocalDate) = start.dayOfWeek.plus(3)

    /** A second date for the example, two weeks away inside 1–28 (29th → 15th, 5th → 19th). */
    private fun otherDate(start: LocalDate): Int {
        val d = start.dayOfMonth
        return if (d <= 14) d + 14 else d - 14
    }

    fun weeklyExample(start: LocalDate, l: java.util.Locale = java.util.Locale.getDefault()): String {
        val a = start.dayOfWeek
        val b = otherDay(start)
        return listOf(a, b).sortedBy { it.value }.joinToString(" & ") { shortDay(it, l) }
    }

    fun monthlyExample(start: LocalDate): String =
        listOf(start.dayOfMonth, otherDate(start)).sorted().joinToString(" & ") { RepeatRule.ordinal(it) }

    fun never(start: LocalDate, l: java.util.Locale = java.util.Locale.getDefault()) =
        "Shows once, on ${full(start, l)} — ticking it off finishes it."

    fun daily(start: LocalDate, l: java.util.Locale = java.util.Locale.getDefault()) =
        "Every day from ${full(start, l)}. Tick it off and it moves to ${full(start.plusDays(1), l)}."

    fun weekly(start: LocalDate, l: java.util.Locale = java.util.Locale.getDefault()) =
        "Every ${longDay(start.dayOfWeek, l)} from ${dayMonth(start, l)}. Tick more days to add them — e.g. ${weeklyExample(start, l)}."

    fun monthly(start: LocalDate, l: java.util.Locale = java.util.Locale.getDefault()): String {
        val d = start.dayOfMonth
        val short = if (d > 28) " In shorter months it falls on the last day." else ""
        return "On the ${RepeatRule.ordinal(d)} every month, from ${dayMonth(start, l)}. Tick more dates to add them — e.g. ${monthlyExample(start)}.$short"
    }

    fun yearly(start: LocalDate, l: java.util.Locale = java.util.Locale.getDefault()): String {
        val next = start.plusYears(1)
        return "Every year on ${dayMonth(start, l)} — next one ${dayMonth(next, l)} ${next.year}. Good for birthdays and renewals."
    }
}
