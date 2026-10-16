package com.allenpeter.dailytracker.domain

import java.math.BigDecimal
import java.math.RoundingMode

/** A money movement read from a bank or wallet SMS. */
data class SmsTx(
    val type: TxType,
    val amountCents: Long,
    /** ISO code as written in the SMS ("AED", "INR" …), or null if none was given. */
    val currency: String?,
    val merchant: String?,
    val payment: Payment,
    val category: String,
)

/**
 * Reads bank, card and UPI messages such as
 *  - "Your Cr Card XX1234 was used for AED 45.50 at CARREFOUR on 13/10/2026. Avl Cr Lmt AED 9,000"
 *  - "Rs.250.00 debited from A/c XX5678 on 13-10-26 to VPA swiggy@icici (UPI Ref 1234)"
 *  - "AED 12,000.00 has been credited to your account XXX123 – Salary"
 * and ignores OTPs, promotions, bill reminders, failed and declined payments.
 * Pattern-based and fully on the phone.
 */
object BankSms {

    private val CURRENCY_WORDS = mapOf(
        "aed" to "AED", "dhs" to "AED", "dh" to "AED", "dirham" to "AED", "dirhams" to "AED",
        "inr" to "INR", "rs" to "INR", "rs." to "INR", "₹" to "INR", "rupees" to "INR",
        "usd" to "USD", "$" to "USD", "sar" to "SAR", "qar" to "QAR", "omr" to "OMR", "kwd" to "KWD", "bhd" to "BHD",
        "eur" to "EUR", "€" to "EUR", "gbp" to "GBP", "£" to "GBP",
    )

    private val CUR = "aed|dhs|dh|dirhams?|inr|rs\\.?|rupees|usd|sar|qar|omr|kwd|bhd|eur|gbp|[₹\$€£]"
    private val NUM = "(\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)"

    private val IGNORE = Regex(
        "\\b(otp|one[- ]time password|verification code|passcode|do not share|never share|is your code|" +
            "declined|failed|unsuccessful|insufficient|not processed|could not|was rejected|" +
            "due date|is due|minimum amount due|min amt due|total amt due|bill of|statement|will be debited|" +
            "to be debited|request(ed)? (for|of)|requested money|collect request|offer|cashback up to|win|congratulations|" +
            "pre-?approved|apply now|emi of|loan of up to|limit increased)\\b",
    )
    private val DEBIT = Regex(
        "\\b(debited|spent|purchase|purchased|paid|withdrawn|withdrawal|sent|transferred to|debit|used for|used at|was used|" +
            "txn of|transaction of|payment of|pos|atm)\\b",
    )
    private val CREDIT = Regex("\\b(credited|received|deposited|deposit|refund|refunded|reversed|reversal|cashback of|salary)\\b")
    private val BANKISH = Regex("\\b(a/c|ac|acct|account|card|upi|vpa|bank|txn|transaction|ref|imps|neft|rtgs|wallet|pos|atm|avl|available|balance)\\b")

    /**
     * [base] = the app's currency: when a message shows both ("USD 25.00 … INR 2,206.40 debited"),
     * the amount in the app's currency is the one charged, so it wins.
     */
    fun parse(body: String, base: String? = null): SmsTx? {
        val low = body.lowercase().replace('\n', ' ')
        if (IGNORE.containsMatchIn(low)) return null
        if (!BANKISH.containsMatchIn(low)) return null
        val isDebit = DEBIT.containsMatchIn(low)
        val isCredit = CREDIT.containsMatchIn(low)
        if (!isDebit && !isCredit) return null
        // "debited … refund" is unusual; credit words win only when there's no debit word before them.
        val type = when {
            isCredit && !isDebit -> TxType.INCOME
            isCredit && isDebit -> {
                val d = DEBIT.find(low)!!.range.first
                val c = CREDIT.find(low)!!.range.first
                if (c < d) TxType.INCOME else TxType.EXPENSE
            }
            else -> TxType.EXPENSE
        }

        val amount = findAmount(low, base) ?: return null
        val merchant = merchant(body, low, type)
        val payment = when {
            Regex("\\b(upi|vpa|gpay|phonepe|paytm|apple pay|wallet)\\b").containsMatchIn(low) -> Payment.WALLET
            Regex("\\b(card|cr card|debit card|credit card|pos)\\b").containsMatchIn(low) -> Payment.CARD
            Regex("\\b(atm|cash withdrawal)\\b").containsMatchIn(low) -> Payment.CASH
            Regex("\\b(a/c|account|neft|imps|rtgs|transfer)\\b").containsMatchIn(low) -> Payment.BANK
            else -> Payment.UNSET
        }
        val category = when {
            type == TxType.INCOME && Regex("\\b(salary|wps|payroll)\\b").containsMatchIn(low) -> "Salary"
            type == TxType.INCOME && Regex("\\b(refund|reversal|reversed|cashback)\\b").containsMatchIn(low) -> "Refund"
            Regex("\\batm\\b").containsMatchIn(low) && type == TxType.EXPENSE -> "Other"
            else -> CategoryGuess.guess(type, (merchant ?: "") + " " + low)
        }
        return SmsTx(type, amount.first, amount.second, merchant, payment, category)
    }

    /** The transaction amount — not the "available balance" or "credit limit" figures. */
    private fun findAmount(low: String, base: String? = null): Pair<Long, String?>? {
        val candidates = mutableListOf<Triple<Int, Long, String?>>()
        Regex("(?<![\\p{L}])($CUR)\\s*$NUM").findAll(low).forEach { m ->
            cents(m.groupValues[2])?.let { candidates += Triple(m.range.first, it, code(m.groupValues[1])) }
        }
        Regex("$NUM\\s*($CUR)(?![\\p{L}])").findAll(low).forEach { m ->
            cents(m.groupValues[1])?.let { candidates += Triple(m.range.first, it, code(m.groupValues[2])) }
        }
        val usable = candidates.sortedBy { it.first }.filter { (pos, _, _) ->
            val before = low.substring(maxOf(0, pos - 24), pos)
            !Regex("(bal|balance|limit|lmt|avl|available|outstanding|due)[^0-9]*$").containsMatchIn(before)
        }
        val good = (if (base != null) usable.firstOrNull { it.third == base } else null) ?: usable.firstOrNull() ?: return null
        return good.second to good.third
    }

    private fun code(word: String): String? = CURRENCY_WORDS[word] ?: CURRENCY_WORDS[word.trimEnd('.')]

    private fun cents(text: String): Long? = runCatching {
        BigDecimal(text.replace(",", "")).setScale(2, RoundingMode.HALF_UP).unscaledValue().longValueExact()
    }.getOrNull()?.takeIf { it > 0 }

    private fun merchant(body: String, low: String, type: TxType): String? {
        val stop = "(?=\\s+on\\b|\\s+dated\\b|\\s+ref\\b|\\s+upi\\b|\\s+via\\b|\\s+using\\b|\\s+avl\\b|\\s+txn\\b|\\s+for\\b|\\.\\s|\\. |,|;|\\(|\\s-\\s|$)"
        val patterns = buildList {
            if (type == TxType.EXPENSE) {
                add(Regex("\\bat\\s+([a-z0-9][a-z0-9&'.* _/-]{1,40}?)$stop"))
                add(Regex("\\bto\\s+(?:vpa\\s+)?([a-z0-9][a-z0-9&'.@* _/-]{1,40}?)$stop"))
                add(Regex("\\btowards\\s+([a-z0-9][a-z0-9&'. _/-]{1,40}?)$stop"))
            } else {
                add(Regex("\\bfrom\\s+(?:vpa\\s+)?([a-z0-9][a-z0-9&'.@ _/-]{1,40}?)$stop"))
                add(Regex("\\bby\\s+([a-z0-9][a-z0-9&'. _/-]{1,40}?)$stop"))
            }
            add(Regex("\\binfo:?\\s*([a-z0-9][a-z0-9&'.@* _/-]{1,40}?)$stop"))
        }
        for (rx in patterns) {
            val m = rx.find(low) ?: continue
            val g = m.groups[1] ?: continue
            var name = body.substring(g.range.first, g.range.last + 1).trim()
            // "swiggy@icici" → "swiggy"; drop masked account numbers.
            name = name.substringBefore('@').trim()
            if (Regex("^(your|a/?c|ac|account|xx|\\*+|x+\\d+|\\d+)\\b", RegexOption.IGNORE_CASE).containsMatchIn(name)) continue
            if (name.length < 2) continue
            return prettify(name)
        }
        return null
    }

    private fun prettify(name: String): String {
        val clean = name.replace(Regex("[*_]+"), " ").replace(Regex("\\s+"), " ").trim()
        // Bank SMS shout in capitals; "CARREFOUR MOE" reads better as "Carrefour Moe".
        return if (clean == clean.uppercase()) {
            clean.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
        } else {
            clean
        }
    }

    /**
     * Tap-to-pay wallet notifications (Google Wallet, Samsung Wallet …), which put the shop in the
     * title and only the amount and card in the text:
     *   title "METRO RESTAURANT", text "AED13.00 with ADCB EasyPay Debit Mastercard ••4086".
     */
    fun parseWallet(title: String, body: String): SmsTx? {
        val low = body.lowercase().replace('\n', ' ').trim()
        val m = Regex("^(?:($CUR)\\s*)?$NUM\\s*(?:($CUR))?\\s+(?:paid )?(?:with|via|using|on)\\s+(.+)$").find(low) ?: return null
        val rest = m.groupValues[4]
        if (!Regex("\\b(card|mastercard|visa|debit|credit|amex|rupay|pay|wallet)\\b").containsMatchIn(rest)) return null
        if (IGNORE.containsMatchIn(low)) return null
        val amount = cents(m.groupValues[2]) ?: return null
        val currency = code(m.groupValues[1].ifEmpty { m.groupValues[3] })
        val shop = title.trim().trimEnd('.', '…', ' ').takeIf { it.isNotEmpty() && it.any(Char::isLetter) } ?: return null
        val merchant = prettify(shop)
        return SmsTx(TxType.EXPENSE, amount, currency, merchant, Payment.CARD, CategoryGuess.guess(TxType.EXPENSE, merchant))
    }

    /** "XX4086", "••4086", "ending 4086" → "4086": tells the same card's alerts apart from others. */
    fun cardLast4(text: String): String? =
        Regex("(?:xx+|x{2,}|\\*{2,}|•{2,}|ending(?: in| with)?)\\s?(\\d{4})\\b", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)

    /** Stable id for one SMS so it's never added twice (auto capture + import + re-import). */
    fun fingerprint(sender: String?, body: String, sentAtMillis: Long): String {
        val minute = sentAtMillis / 60_000L
        val key = "${sender.orEmpty().lowercase()}|${body.trim()}|$minute"
        return "sms:" + Integer.toHexString(key.hashCode()) + ":" + key.length
    }
}

/** Sub-tasks stored in one text column: one line per item, "1|" done or "0|" open. */
object Checklist {
    data class Item(val text: String, val done: Boolean)

    fun parse(raw: String?): List<Item> = raw.orEmpty().lines().mapNotNull { line ->
        when {
            line.startsWith("1|") -> Item(line.substring(2), true)
            line.startsWith("0|") -> Item(line.substring(2), false)
            line.isBlank() -> null
            else -> Item(line, false)
        }
    }.filter { it.text.isNotBlank() }

    fun encode(items: List<Item>): String? =
        items.filter { it.text.isNotBlank() }
            .joinToString("\n") { (if (it.done) "1|" else "0|") + it.text.replace('\n', ' ').trim() }
            .ifBlank { null }

    /** "2/5" for the task row; null when there's no checklist. */
    fun progress(raw: String?): String? {
        val items = parse(raw)
        if (items.isEmpty()) return null
        return "${items.count { it.done }}/${items.size}"
    }
}

/** Days in a row with something logged or ticked off. */
data class Streak(val current: Int, val best: Int, val lastDay: Long) {
    /** Call when the user does something on [today] (epoch day). */
    fun mark(today: Long): Streak = when {
        lastDay == today -> this
        lastDay == today - 1 -> (current + 1).let { Streak(it, maxOf(best, it), today) }
        else -> Streak(1, maxOf(best, 1), today)
    }

    /** The streak as it stands on [today]: it's still alive if the last active day was today or yesterday. */
    fun shownOn(today: Long): Int = if (lastDay >= today - 1) current else 0

    companion object {
        val NONE = Streak(0, 0, Long.MIN_VALUE / 2)
    }
}

/** Income and spending per month for the Daybook trend chart. */
data class MonthTotal(val month: java.time.YearMonth, val incomeCents: Long, val expenseCents: Long)

object MonthlyTrend {
    fun <T> of(
        items: List<T>,
        today: java.time.LocalDate,
        months: Int,
        day: (T) -> Long,
        type: (T) -> TxType,
        amount: (T) -> Long,
    ): List<MonthTotal> {
        val end = java.time.YearMonth.from(today)
        val list = (months - 1 downTo 0).map { end.minusMonths(it.toLong()) }
        val inc = HashMap<java.time.YearMonth, Long>()
        val exp = HashMap<java.time.YearMonth, Long>()
        items.forEach {
            val ym = java.time.YearMonth.from(java.time.LocalDate.ofEpochDay(day(it)))
            if (type(it) == TxType.INCOME) inc[ym] = (inc[ym] ?: 0) + amount(it) else exp[ym] = (exp[ym] ?: 0) + amount(it)
        }
        return list.map { MonthTotal(it, inc[it] ?: 0, exp[it] ?: 0) }
    }

    /** Average monthly spend over the months before the current one that have any spending. */
    fun averageSpend(totals: List<MonthTotal>): Long? {
        val past = totals.dropLast(1).filter { it.expenseCents > 0 }
        if (past.isEmpty()) return null
        return past.sumOf { it.expenseCents } / past.size
    }
}

/** The Sunday summary text. */
object WeeklySummary {
    fun text(spentCents: Long, lastWeekCents: Long, tasksDone: Int, streak: Int, fmt: (Long) -> String): String {
        val money = when {
            spentCents == 0L -> "No spending logged this week."
            lastWeekCents == 0L -> "You spent ${fmt(spentCents)} this week."
            else -> {
                val pct = ((spentCents - lastWeekCents) * 100 / lastWeekCents).toInt()
                when {
                    pct <= -1 -> "You spent ${fmt(spentCents)} — ${-pct}% less than last week."
                    pct >= 1 -> "You spent ${fmt(spentCents)} — $pct% more than last week."
                    else -> "You spent ${fmt(spentCents)}, about the same as last week."
                }
            }
        }
        val tasks = when (tasksDone) {
            0 -> ""
            1 -> " 1 task done."
            else -> " $tasksDone tasks done."
        }
        val fire = if (streak >= 2) " $streak-day streak — keep it going!" else ""
        return money + tasks + fire
    }
}
