package com.allenpeter.dailytracker.domain

import java.time.LocalDate

/** Stored by [name] in the database, so never rename a constant. */
enum class TxType(val label: String) {
    INCOME("Income"),
    EXPENSE("Expense");

    companion object {
        fun fromName(name: String?): TxType = entries.firstOrNull { it.name == name } ?: EXPENSE
    }
}

/**
 * Built-in categories (the same lists as Daily Tracker V1). Entries store the category's
 * [name], so names must stay stable; the icon key maps to an icon in the UI layer.
 */
data class Category(val name: String, val colorArgb: Long, val iconKey: String)

object Categories {
    val expense: List<Category> = listOf(
        Category("Food & Dining", 0xFF4C7EB0, "restaurant"),
        Category("Transport", 0xFF17A2B8, "transport"),
        Category("Rent & Housing", 0xFFC98A1F, "home"),
        Category("Utilities", 0xFF4C9A5B, "bolt"),
        Category("Shopping", 0xFF6F42C1, "shopping"),
        Category("Health", 0xFFC0605A, "health"),
        Category("Entertainment", 0xFF0B9EC2, "movie"),
        Category("Other", 0xFFC57A4A, "other"),
    )

    val income: List<Category> = listOf(
        Category("Salary", 0xFF4C7EB0, "salary"),
        Category("Freelance", 0xFF17A2B8, "freelance"),
        Category("Investment", 0xFFC98A1F, "investment"),
        Category("Gift", 0xFF4C9A5B, "gift"),
        Category("Other", 0xFF6F42C1, "other"),
    )

    private const val FALLBACK_COLOR = 0xFF8A84A3

    fun forType(type: TxType): List<Category> = if (type == TxType.INCOME) income else expense

    /** Looks up a stored category name; unknown names (e.g. from an old backup) get a neutral style. */
    fun find(type: TxType, name: String): Category =
        forType(type).firstOrNull { it.name == name } ?: Category(name, FALLBACK_COLOR, "other")
}

/** Daybook period filter. "Last 7 days" means today plus the 6 days before it (7 days total). */
enum class Period(val label: String) {
    THIS_MONTH("This month"),
    LAST_7_DAYS("Last 7 days"),
    LAST_30_DAYS("Last 30 days"),
    ALL_TIME("All time");

    /** Inclusive epoch-day range for this period, relative to [today]. */
    fun range(today: LocalDate): LongRange = when (this) {
        THIS_MONTH -> today.withDayOfMonth(1).toEpochDay()..today.withDayOfMonth(today.lengthOfMonth()).toEpochDay()
        LAST_7_DAYS -> today.minusDays(6).toEpochDay()..today.toEpochDay()
        LAST_30_DAYS -> today.minusDays(29).toEpochDay()..today.toEpochDay()
        ALL_TIME -> Long.MIN_VALUE..Long.MAX_VALUE
    }

    companion object {
        fun fromName(name: String?): Period = entries.firstOrNull { it.name == name } ?: THIS_MONTH
    }
}

/** Income/expense/net totals for a set of entries. */
data class Totals(val incomeCents: Long, val expenseCents: Long) {
    val netCents: Long get() = incomeCents - expenseCents
    val totalCents: Long get() = incomeCents + expenseCents

    companion object {
        val ZERO = Totals(0, 0)

        fun <T> of(items: List<T>, type: (T) -> TxType, amount: (T) -> Long): Totals {
            var inc = 0L
            var exp = 0L
            items.forEach { if (type(it) == TxType.INCOME) inc += amount(it) else exp += amount(it) }
            return Totals(inc, exp)
        }
    }
}
