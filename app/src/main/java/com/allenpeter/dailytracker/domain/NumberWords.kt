package com.allenpeter.dailytracker.domain

import java.math.BigDecimal

/**
 * Speech-to-text often writes amounts as words: "income thousand", "two thousand five hundred",
 * "1.5 lakh", "fifty". This turns them into digits so they're read as money.
 */
object NumberWords {

    private val UNITS = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
        "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14,
        "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fourty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70,
        "eighty" to 80, "ninety" to 90,
    )
    private val SCALES = mapOf(
        "thousand" to 1_000L, "k" to 1_000L, "lakh" to 100_000L, "lakhs" to 100_000L, "lac" to 100_000L, "lacs" to 100_000L,
        "million" to 1_000_000L, "crore" to 10_000_000L, "crores" to 10_000_000L,
    )

    private val WORD = "(?:\\d+(?:\\.\\d+)?|" + (UNITS.keys + SCALES.keys - "k" + "hundred").joinToString("|") + ")"
    private val RUN = Regex("(?i)(?<![\\p{L}\\d.])$WORD(?:[\\s-]+(?:and[\\s-]+)?$WORD)*(?![\\p{L}\\d])")

    fun normalize(text: String): String = RUN.replace(text) { m ->
        val words = m.value.lowercase().split(Regex("[\\s-]+")).filter { it.isNotEmpty() && it != "and" }
        // A lone number ("32") or lone small word that isn't money-like ("one") stays as it is,
        // unless it's a scale ("thousand") or a clear amount word ("fifty").
        val hasWord = words.any { !it[0].isDigit() }
        if (!hasWord) return@replace m.value
        if (words.size == 1 && words[0] in setOf("zero", "one")) return@replace m.value
        value(words)?.let { format(it) } ?: m.value
    }

    private fun value(words: List<String>): BigDecimal? {
        var total = BigDecimal.ZERO
        var current = BigDecimal.ZERO
        var seen = false
        for (w in words) {
            when {
                w[0].isDigit() -> {
                    current += w.toBigDecimalOrNull() ?: return null
                    seen = true
                }
                w in UNITS -> {
                    current += BigDecimal(UNITS.getValue(w))
                    seen = true
                }
                w == "hundred" -> {
                    current = (if (current.signum() == 0) BigDecimal.ONE else current) * BigDecimal(100)
                    seen = true
                }
                w in SCALES -> {
                    total += (if (current.signum() == 0) BigDecimal.ONE else current) * BigDecimal(SCALES.getValue(w))
                    current = BigDecimal.ZERO
                    seen = true
                }
                else -> return null
            }
        }
        return if (seen) total + current else null
    }

    private fun format(v: BigDecimal): String {
        val s = v.stripTrailingZeros()
        return if (s.scale() <= 0) s.toBigInteger().toString() else s.toPlainString()
    }
}
