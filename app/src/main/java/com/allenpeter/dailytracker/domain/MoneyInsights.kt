package com.allenpeter.dailytracker.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * The Daybook's "what does it mean" numbers, kept simple and honest:
 *  - fixed payments (loan, rent, bills, subscriptions) are counted once, never spread over days,
 *  - safe to spend = what's left this month ÷ days left,
 *  - comparisons, top places, weekday pattern and goal forecasts from the user's own entries.
 * Pure functions, so they're unit tested.
 */
object MoneyInsights {

    /** Categories that are commitments rather than day-to-day choices. */
    val FIXED = setOf("Loan", "Rent & Housing", "Utilities", "Subscriptions")

    fun isFixed(category: String) = category in FIXED

    /** One expense, as far as these insights care. */
    data class Spend(val day: LocalDate, val category: String, val cents: Long, val note: String = "")

    // ---- Fixed vs everyday ----

    data class Split(val fixedCents: Long, val everydayCents: Long, val fixedNames: List<String>) {
        val totalCents get() = fixedCents + everydayCents
    }

    fun split(spends: List<Spend>): Split {
        val fixed = spends.filter { isFixed(it.category) }
        return Split(
            fixedCents = fixed.sumOf { it.cents },
            everydayCents = spends.filterNot { isFixed(it.category) }.sumOf { it.cents },
            fixedNames = fixed.groupBy { it.category }.entries.sortedByDescending { e -> e.value.sumOf { it.cents } }.map { it.key },
        )
    }

    /** Everyday spending per day so far this month — fixed payments left out. */
    fun everydayPerDay(everydayCents: Long, today: LocalDate): Long = everydayCents / today.dayOfMonth.coerceAtLeast(1)

    /** Where the month ends: fixed so far (once) + everyday at today's pace. */
    fun monthEnd(split: Split, today: LocalDate): Long =
        split.fixedCents + everydayPerDay(split.everydayCents, today) * today.lengthOfMonth()

    // ---- Safe to spend ----

    data class Safe(val leftCents: Long, val daysLeft: Int, val perDayCents: Long, val spentTodayCents: Long)

    /**
     * Money that came in this month minus what went out, shared over the days left (today included).
     * Null when nothing came in yet — there's nothing honest to say then.
     */
    fun safeToSpend(incomeCents: Long, expenseCents: Long, spentTodayCents: Long, today: LocalDate): Safe? {
        if (incomeCents <= 0) return null
        val daysLeft = today.lengthOfMonth() - today.dayOfMonth + 1
        // Today's spending is part of today's allowance, so it's added back before sharing out.
        val left = incomeCents - expenseCents + spentTodayCents
        val perDay = if (left > 0) left / daysLeft else 0
        return Safe(incomeCents - expenseCents, daysLeft, perDay, spentTodayCents)
    }

    // ---- Top places ----

    data class Place(val name: String, val count: Int, val cents: Long, val category: String)

    /** "Lulu Hypermarket · 4 visits · AED182" — by shop / person from the note, else by category. */
    fun topPlaces(spends: List<Spend>, limit: Int = 4): List<Place> =
        spends.groupBy { placeName(it).lowercase() }
            .map { (_, list) ->
                Place(placeName(list.first()), list.size, list.sumOf { it.cents }, list.groupBy { it.category }.maxBy { it.value.size }.key)
            }
            .sortedByDescending { it.cents }
            .take(limit)

    /** The shop or person from the note — not an amount like "INR 12930.00 @ 0.0387" kept for converted payments. */
    private fun placeName(s: Spend): String =
        s.note.split(" · ").map { it.trim() }
            .firstOrNull { it.isNotEmpty() && it.any(Char::isLetter) && !AMOUNT_NOTE.matches(it) }
            ?: s.category

    private val AMOUNT_NOTE = Regex("^[A-Za-z]{3}\\s?[\\d.,]+(\\s*@\\s*[\\d.,]+)?$")

    // ---- This month vs last month (same number of days) ----

    data class Change(val category: String, val nowCents: Long, val beforeCents: Long) {
        /** Rounded percent change, or null when there was nothing last month. */
        val percent: Int? get() = if (beforeCents <= 0) null else Math.round((nowCents - beforeCents) * 100.0 / beforeCents).toInt()
    }

    data class Comparison(val everydayNow: Long, val everydayBefore: Long, val changes: List<Change>) {
        val percent: Int? get() = if (everydayBefore <= 0) null else Math.round((everydayNow - everydayBefore) * 100.0 / everydayBefore).toInt()
    }

    /** Null until there's something from last month to compare with. */
    fun compare(now: List<Spend>, before: List<Spend>, limit: Int = 4): Comparison? {
        if (before.isEmpty()) return null
        val n = now.filterNot { isFixed(it.category) }.groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.cents } }
        val b = before.filterNot { isFixed(it.category) }.groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.cents } }
        val changes = (n.keys + b.keys).map { Change(it, n[it] ?: 0, b[it] ?: 0) }
            .sortedByDescending { maxOf(it.nowCents, it.beforeCents) }
            .take(limit)
        return Comparison(n.values.sum(), b.values.sum(), changes)
    }

    // ---- Weekday pattern ----

    data class Pattern(val averages: Map<DayOfWeek, Long>, val sentence: String, val top: Set<DayOfWeek>)

    /**
     * Average everyday spending per weekday over the given days. Null until there's enough to say
     * something real (at least 3 weeks and 8 days with spending).
     */
    fun pattern(spends: List<Spend>, from: LocalDate, to: LocalDate, locale: Locale = Locale.getDefault()): Pattern? {
        val everyday = spends.filterNot { isFixed(it.category) }
        if (everyday.map { it.day }.distinct().size < 8) return null
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()
        if (days.size < 21) return null
        val perDay = everyday.groupBy { it.day }.mapValues { (_, l) -> l.sumOf { it.cents } }
        val averages = DayOfWeek.entries.associateWith { dow ->
            val those = days.filter { it.dayOfWeek == dow }
            if (those.isEmpty()) 0L else those.sumOf { perDay[it] ?: 0L } / those.size
        }
        val weekend = setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        val sorted = averages.entries.sortedByDescending { it.value }
        val top = sorted.take(2).filter { it.value > 0 }.map { it.key }.toSet()
        if (top.isEmpty()) return null
        fun name(d: DayOfWeek) = d.getDisplayName(TextStyle.FULL, locale) + "s"
        val names = top.sortedBy { it.value }.joinToString(" and ") { name(it) }
        val wkAvg = averages.filterKeys { it in weekend }.values.average()
        val wdAvg = averages.filterKeys { it !in weekend }.values.average()
        val extra = when {
            wdAvg > 0 && wkAvg / wdAvg >= 1.5 -> " — weekends are about ${String.format(locale, "%.1f", wkAvg / wdAvg).removeSuffix(".0").removeSuffix(",0")}× your weekdays."
            wkAvg > 0 && wdAvg / wkAvg >= 1.5 -> " — you spend more on weekdays than at weekends."
            else -> "."
        }
        return Pattern(averages, "You spend most on $names$extra", top)
    }

    // ---- Savings goal forecast ----

    data class GoalPlan(val monthlyCents: Long, val months: Int, val by: YearMonth)

    /**
     * How long a goal takes at the user's usual monthly leftover (average of months that ended up
     * positive). Null when there's no positive month yet or the goal is reached.
     */
    fun goalPlan(leftCents: Long, monthlyLeftovers: List<Long>, today: LocalDate): GoalPlan? {
        if (leftCents <= 0) return null
        val positive = monthlyLeftovers.filter { it > 0 }
        if (positive.isEmpty()) return null
        val monthly = positive.sum() / positive.size
        if (monthly <= 0) return null
        val months = ((leftCents + monthly - 1) / monthly).toInt().coerceAtLeast(1)
        return GoalPlan(monthly, months, YearMonth.from(today).plusMonths(months.toLong()))
    }
}

/** Bar-chart scale that keeps ordinary days readable next to one huge day (a loan, rent). */
object ChartScale {
    /**
     * The biggest value, unless it's more than 3× the next biggest — then the next biggest + 25%,
     * and the huge bar is drawn full height with a label. Never below 1.
     */
    fun capped(values: List<Long>): Long {
        val sorted = values.filter { it > 0 }.sortedDescending()
        val max = sorted.firstOrNull() ?: return 1
        val second = sorted.getOrNull(1) ?: return max
        return if (max > second * 3) (second * 5 / 4).coerceAtLeast(1) else max
    }
}
