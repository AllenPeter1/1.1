package com.allenpeter.dailytracker.domain

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Exchange rates without the internet. Gulf currencies are pegged to the dollar, so those rates
 * are exact. The others are starting estimates (October 2026) that the user corrects once — the
 * rate they set is remembered (see data/FxStore) and used from then on.
 */
object FxRates {

    /** Units of each currency for 1 US dollar. */
    private val PER_USD: Map<String, BigDecimal> = mapOf(
        "USD" to "1", "AED" to "3.6725", "SAR" to "3.75", "QAR" to "3.64", "OMR" to "0.3845", "BHD" to "0.376",
        "KWD" to "0.307", "INR" to "88.0", "EUR" to "0.86", "GBP" to "0.75",
    ).mapValues { BigDecimal(it.value) }

    /** Fixed to the dollar: conversions between these are exact. */
    private val PEGGED = setOf("USD", "AED", "SAR", "QAR", "OMR", "BHD")

    /** How many [to] for one [from], or null if we don't know either currency. */
    fun estimate(from: String, to: String): BigDecimal? {
        if (from == to) return BigDecimal.ONE
        val f = PER_USD[from] ?: return null
        val t = PER_USD[to] ?: return null
        return t.divide(f, 6, RoundingMode.HALF_UP).stripTrailingZeros()
    }

    fun isExact(from: String, to: String): Boolean = from == to || (from in PEGGED && to in PEGGED)

    /** [cents] of the foreign currency → cents of the app's currency. */
    fun convert(cents: Long, rate: BigDecimal): Long =
        BigDecimal(cents).multiply(rate).setScale(0, RoundingMode.HALF_UP).longValueExact()

    /** "88", "3.6725", "0.2722" — at most 4 decimals, no trailing zeros. */
    fun rateText(rate: BigDecimal): String {
        val scale = if (rate >= BigDecimal.ONE) 4 else 6
        return rate.setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    fun parseRate(text: String): BigDecimal? = runCatching {
        BigDecimal(text.trim().replace(",", "")).takeIf { it.signum() > 0 && it < BigDecimal(1_000_000) }
    }.getOrNull()

    /**
     * A foreign amount kept in an entry's note: "GOOGLEPlay · USD 25.00" or, once converted,
     * "GOOGLEPlay · USD 25.00 @ 88" → ("USD", 2500).
     */
    fun foreignInNote(note: String, appCurrency: String): Pair<String, Long>? {
        val m = NOTE_AMOUNT.find(note) ?: return null
        val code = m.groupValues[1]
        if (code == appCurrency) return null
        // Only real currency codes ("USD", "EUR") — not "ATM 25.00" or "POS 12.50".
        if (runCatching { java.util.Currency.getInstance(code) }.isFailure) return null
        val cents = runCatching {
            BigDecimal(m.groupValues[2].replace(",", "")).setScale(2, RoundingMode.HALF_UP).unscaledValue().longValueExact()
        }.getOrNull() ?: return null
        return code to cents
    }

    /** The note after converting: "GOOGLEPlay · USD 25.00 @ 88" (an older rate is replaced). */
    fun noteWithRate(note: String, rate: BigDecimal): String {
        val m = NOTE_AMOUNT.find(note) ?: return note
        return note.replaceRange(m.range, "${m.groupValues[1]} ${m.groupValues[2]} @ " + rateText(rate))
    }

    private val NOTE_AMOUNT = Regex("\\b([A-Z]{3}) (\\d[\\d,]*\\.\\d{2})\\b( @ \\d+(\\.\\d+)?)?")
}
