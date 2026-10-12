package com.allenpeter.dailytracker.domain

import java.time.LocalDate
import kotlin.math.roundToInt

enum class BudgetLevel { OK, WARNING, OVER }

/** Where this month's spending stands against the monthly budget. */
data class BudgetStatus(
    val limitCents: Long,
    val spentCents: Long,
    val daysLeft: Int,
) {
    val leftCents: Long get() = limitCents - spentCents
    val fraction: Float get() = if (limitCents <= 0) 0f else (spentCents.toFloat() / limitCents).coerceAtLeast(0f)

    /** What can still be spent per day for the rest of the month, today included. */
    val perDayCents: Long get() = if (leftCents <= 0 || daysLeft <= 0) 0 else leftCents / daysLeft

    val level: BudgetLevel get() = when {
        spentCents > limitCents -> BudgetLevel.OVER
        fraction >= 0.8f -> BudgetLevel.WARNING
        else -> BudgetLevel.OK
    }

    companion object {
        /** Null when no budget is set. */
        fun of(limitCents: Long, spentThisMonthCents: Long, today: LocalDate): BudgetStatus? {
            if (limitCents <= 0) return null
            val daysLeft = today.lengthOfMonth() - today.dayOfMonth + 1
            return BudgetStatus(limitCents, spentThisMonthCents, daysLeft)
        }
    }
}

/** Small, friendly facts about spending, shown on the Daybook. */
object Insights {

    /** Days 1..today of last month, to compare like with like ("so far this month" vs "same point last month"). */
    fun sameDaysLastMonth(today: LocalDate): LongRange {
        val last = today.minusMonths(1)
        val endDay = minOf(today.dayOfMonth, last.lengthOfMonth())
        return last.withDayOfMonth(1).toEpochDay()..last.withDayOfMonth(endDay).toEpochDay()
    }

    /** Percent change from [before] to [now], or null when there is nothing to compare. */
    fun percentChange(now: Long, before: Long): Int? {
        if (before <= 0) return null
        return (((now - before).toDouble() / before) * 100).roundToInt()
    }

    fun compareMessage(now: Long, before: Long): String? {
        val pct = percentChange(now, before) ?: return null
        return when {
            pct <= -5 -> "You've spent ${-pct}% less than this time last month. Nice."
            pct >= 5 -> "You've spent $pct% more than this time last month."
            else -> "Spending is about the same as this time last month."
        }
    }

    /** Average spend per day so far this month. */
    fun dailyAverage(spentThisMonth: Long, today: LocalDate): Long = spentThisMonth / today.dayOfMonth
}

/** One line that sums up a period's money, with or without a budget. */
object NetSummary {
    /** Share of income kept (0–100), or null when there was no income. */
    fun keptPercent(incomeCents: Long, expenseCents: Long): Int? {
        if (incomeCents <= 0) return null
        return (((incomeCents - expenseCents).toDouble() / incomeCents) * 100).roundToInt()
    }

    /** [fmt] formats cents as money, e.g. "AED 250.00". */
    fun message(incomeCents: Long, expenseCents: Long, fmt: (Long) -> String): String? {
        if (incomeCents <= 0 && expenseCents <= 0) return null
        if (incomeCents <= 0) return "No income logged yet — ${fmt(expenseCents)} went out."
        val net = incomeCents - expenseCents
        val kept = keptPercent(incomeCents, expenseCents) ?: 0
        return when {
            net > 0 -> "You kept $kept% of what came in — ${fmt(net)} saved."
            net == 0L -> "You spent exactly what came in."
            else -> "You spent ${fmt(-net)} more than you earned."
        }
    }
}
