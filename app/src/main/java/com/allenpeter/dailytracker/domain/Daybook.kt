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
 * Built-in categories. Entries store the category's [name], so names must never change;
 * [short] is the label shown on chips, [colorArgb] the strong tint (backgrounds use it faded).
 */
data class Category(val name: String, val colorArgb: Long, val iconKey: String, val short: String = name)

object Categories {
    val expense: List<Category> = listOf(
        Category("Food & Dining", 0xFFF97316, "restaurant", "Food"),
        Category("Groceries", 0xFF22A35A, "grocery"),
        Category("Transport", 0xFF0EA5E9, "transport"),
        Category("Rent & Housing", 0xFF8B5CF6, "home", "Rent"),
        Category("Utilities", 0xFFEAB308, "bolt", "Bills"),
        Category("Shopping", 0xFFEC4899, "shopping"),
        Category("Health", 0xFFEF4444, "health"),
        Category("Entertainment", 0xFF6366F1, "movie", "Fun"),
        Category("Subscriptions", 0xFF14B8A6, "subscription", "Subs"),
        Category("Education", 0xFF84CC16, "school"),
        Category("Travel", 0xFF06B6D4, "travel"),
        /** EMI / loan repayment. */
        Category("Loan", 0xFF2563EB, "bank"),
        /** Paying the credit card bill — shown, but not counted: the card purchases already are. */
        Category(CARD_BILL, 0xFF64748B, "card", "Card bill"),
        Category("Other", 0xFF94A3B8, "other"),
    )

    val income: List<Category> = listOf(
        Category("Salary", 0xFF16A34A, "salary"),
        Category("Freelance", 0xFF0EA5E9, "freelance"),
        Category("Business", 0xFF8B5CF6, "business"),
        Category("Investment", 0xFFF59E0B, "investment"),
        Category("Gift", 0xFFEC4899, "gift"),
        Category("Refund", 0xFF14B8A6, "refund"),
        /** A loan received (money borrowed). */
        Category("Loan", 0xFF2563EB, "bank"),
        Category("Other", 0xFF94A3B8, "other"),
    )

    private const val FALLBACK_COLOR = 0xFF5D6679

    fun forType(type: TxType): List<Category> = if (type == TxType.INCOME) income else expense

    /** Looks up a stored category name; unknown names (e.g. from an old backup) get a neutral style. */
    fun find(type: TxType, name: String): Category =
        if (name == TRANSFER) Transfer
        else forType(type).firstOrNull { it.name == name } ?: Category(name, FALLBACK_COLOR, "other")

    /** Money moved between the user's own currencies (AED → INR). Not spending, not income. */
    const val TRANSFER = "Transfer"

    /** Credit card bill payments: listed in the Daybook but left out of Money out and the net. */
    const val CARD_BILL = "Card bill"

    /** Categories that are shown but never added to the totals. */
    val NOT_COUNTED = setOf(TRANSFER, CARD_BILL)
    val Transfer = Category(TRANSFER, 0xFF3E4784, "transfer")
}

/** How an entry was paid. Stored by [name]; UNSET is for entries made before this field existed. */
enum class Payment(val label: String) {
    CASH("Cash"),
    CARD("Card"),
    BANK("Bank transfer"),
    WALLET("Wallet / UPI"),
    UNSET("Not set");

    companion object {
        val choices: List<Payment> = listOf(CASH, CARD, BANK, WALLET)
        fun fromName(name: String?): Payment = entries.firstOrNull { it.name == name } ?: UNSET
    }
}

/** Daybook period filter. "Last 7 days" means today plus the 6 days before it (7 days total). */
enum class Period(val label: String) {
    THIS_MONTH("This month"),
    LAST_7_DAYS("7 days"),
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
