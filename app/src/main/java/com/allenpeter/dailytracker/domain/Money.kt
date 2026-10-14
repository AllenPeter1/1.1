package com.allenpeter.dailytracker.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * All amounts are stored as a [Long] of hundredths ("cents") regardless of currency,
 * so switching currency never corrupts stored values. Formatting adapts to the currency's
 * own number of decimals (e.g. JPY shows none, INR/AED/USD show two).
 */
object Money {

    fun currencyOrDefault(code: String): Currency =
        runCatching { Currency.getInstance(code) }.getOrElse { Currency.getInstance("USD") }

    /** Decimals the user may type for this currency (0..2; we store at most 2). */
    fun fractionDigits(code: String): Int =
        currencyOrDefault(code).defaultFractionDigits.coerceIn(0, 2)

    fun symbol(code: String, locale: Locale = Locale.getDefault()): String =
        currencyOrDefault(code).getSymbol(locale)

    /** "₹1,23,456.50", "AED 1,250.00", "¥1,250". */
    fun format(
        cents: Long,
        currencyCode: String,
        locale: Locale = Locale.getDefault(),
        showDecimals: Boolean = true,
    ): String {
        val currency = currencyOrDefault(currencyCode)
        if (currency.currencyCode == "INR") return indian(cents, showDecimals)
        val nf = NumberFormat.getCurrencyInstance(locale).apply {
            this.currency = currency
            val digits = if (showDecimals) currency.defaultFractionDigits.coerceIn(0, 2) else 0
            minimumFractionDigits = digits
            maximumFractionDigits = digits
            roundingMode = RoundingMode.HALF_UP
        }
        return nf.format(toDecimal(cents))
    }

    /** Rupees the Indian way, whatever the phone's language: ₹1,23,456.50 (lakh and crore grouping). */
    fun indian(cents: Long, showDecimals: Boolean = true): String {
        val v = toDecimal(cents).abs().setScale(if (showDecimals) 2 else 0, RoundingMode.HALF_UP)
        val whole = v.toBigInteger().toString()
        val grouped = if (whole.length <= 3) {
            whole
        } else {
            val last3 = whole.takeLast(3)
            val rest = whole.dropLast(3)
            rest.reversed().chunked(2).joinToString(",").reversed() + "," + last3
        }
        val decimals = if (showDecimals) "." + v.toPlainString().substringAfter('.', "00").padEnd(2, '0').take(2) else ""
        return (if (cents < 0) "-" else "") + "₹" + grouped + decimals
    }

    /** Short form for chart labels and tight spaces: 950, 1.2K, 3.4M (no currency symbol). */
    fun compact(cents: Long): String {
        val value = toDecimal(cents).abs()
        val sign = if (cents < 0) "-" else ""
        val (scaled, suffix) = when {
            value >= BigDecimal(1_000_000_000) -> value.divide(BigDecimal(1_000_000_000)) to "B"
            value >= BigDecimal(1_000_000) -> value.divide(BigDecimal(1_000_000)) to "M"
            value >= BigDecimal(1_000) -> value.divide(BigDecimal(1_000)) to "K"
            else -> value to ""
        }
        val digits = if (suffix.isEmpty() || scaled >= BigDecimal(100)) 0 else 1
        val text = scaled.setScale(digits, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        return sign + text + suffix
    }

    /** Plain decimal string without grouping, used for CSV export: "1250.50". */
    fun plain(cents: Long): String = toDecimal(cents).setScale(2, RoundingMode.UNNECESSARY).toPlainString()

    fun toDecimal(cents: Long): BigDecimal = BigDecimal.valueOf(cents, 2)

    /** Parses user-typed text such as "12", "12.5", "12.50". Returns null when invalid. */
    fun parseToCents(text: String): Long? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            BigDecimal(trimmed).setScale(2, RoundingMode.HALF_UP).unscaledValueExact()
        }.getOrNull()
    }

    private fun BigDecimal.unscaledValueExact(): Long = unscaledValue().longValueExact()
}
