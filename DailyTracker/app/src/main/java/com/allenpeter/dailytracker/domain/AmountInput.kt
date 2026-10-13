package com.allenpeter.dailytracker.domain

/**
 * State machine behind the on-screen number pad. Immutable: every key press returns a new value.
 *
 * Rules: at most [MAX_INTEGER_DIGITS] whole digits, at most [maxFractionDigits] decimals,
 * a single decimal point, no leading zeros ("007" -> "7").
 */
data class AmountInput(
    val text: String = "",
    val maxFractionDigits: Int = 2,
) {
    val isEmpty: Boolean get() = text.isEmpty()

    val cents: Long get() = Money.parseToCents(text.ifEmpty { "0" }.trimEnd('.')) ?: 0L

    val isValidAmount: Boolean get() = cents > 0

    fun digit(d: Char): AmountInput {
        require(d in '0'..'9') { "Not a digit: $d" }
        val dot = text.indexOf('.')
        if (dot >= 0) {
            val decimals = text.length - dot - 1
            if (decimals >= maxFractionDigits) return this
            return copy(text = text + d)
        }
        if (text == "0") return copy(text = if (d == '0') "0" else d.toString())
        if (text.length >= MAX_INTEGER_DIGITS) return this
        return copy(text = text + d)
    }

    fun decimalPoint(): AmountInput {
        if (maxFractionDigits == 0 || text.contains('.')) return this
        return copy(text = if (text.isEmpty()) "0." else "$text.")
    }

    fun backspace(): AmountInput = if (text.isEmpty()) this else copy(text = text.dropLast(1))

    fun clear(): AmountInput = copy(text = "")

    /** Text to show on screen with grouping in the integer part: "12,345.5". */
    fun display(groupingSeparator: Char = ',', decimalSeparator: Char = '.'): String {
        if (text.isEmpty()) return "0"
        val dot = text.indexOf('.')
        val intPart = if (dot >= 0) text.substring(0, dot) else text
        val fracPart = if (dot >= 0) text.substring(dot + 1) else null
        val grouped = intPart.ifEmpty { "0" }
            .reversed()
            .chunked(3)
            .joinToString(groupingSeparator.toString())
            .reversed()
        return if (fracPart == null) grouped else grouped + decimalSeparator + fracPart
    }

    companion object {
        const val MAX_INTEGER_DIGITS = 9

        /** Pre-fills the pad when editing an existing expense: 125050 cents -> "1250.5". */
        fun fromCents(cents: Long, maxFractionDigits: Int): AmountInput {
            if (cents <= 0) return AmountInput("", maxFractionDigits)
            val decimal = Money.toDecimal(cents).stripTrailingZeros()
            val scaled = if (decimal.scale() > maxFractionDigits) {
                decimal.setScale(maxFractionDigits, java.math.RoundingMode.HALF_UP)
            } else decimal
            val text = scaled.toPlainString().let { if (it.contains('.')) it.trimEnd('0').trimEnd('.') else it }
            return AmountInput(text, maxFractionDigits)
        }
    }
}
