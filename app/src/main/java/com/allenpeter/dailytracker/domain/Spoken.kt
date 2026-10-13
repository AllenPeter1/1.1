package com.allenpeter.dailytracker.domain

/**
 * Text for the voice assistant to read aloud. Written replies use symbols and codes
 * ("AED 32.00 · Food") that speech engines read letter by letter; spoken replies use words
 * ("32 dirhams, for food").
 */
object Spoken {

    private data class Units(val one: String, val many: String, val minorOne: String, val minorMany: String)

    private val UNITS = mapOf(
        "AED" to Units("dirham", "dirhams", "fil", "fils"),
        "INR" to Units("rupee", "rupees", "paisa", "paise"),
        "USD" to Units("dollar", "dollars", "cent", "cents"),
        "EUR" to Units("euro", "euros", "cent", "cents"),
        "GBP" to Units("pound", "pounds", "penny", "pence"),
        "SAR" to Units("riyal", "riyals", "halala", "halalas"),
        "QAR" to Units("riyal", "riyals", "dirham", "dirhams"),
        "OMR" to Units("rial", "rials", "baisa", "baisa"),
        "KWD" to Units("dinar", "dinars", "fils", "fils"),
        "BHD" to Units("dinar", "dinars", "fils", "fils"),
        "PKR" to Units("rupee", "rupees", "paisa", "paisa"),
        "LKR" to Units("rupee", "rupees", "cent", "cents"),
        "NPR" to Units("rupee", "rupees", "paisa", "paisa"),
        "SGD" to Units("dollar", "dollars", "cent", "cents"),
        "AUD" to Units("dollar", "dollars", "cent", "cents"),
        "CAD" to Units("dollar", "dollars", "cent", "cents"),
        "PHP" to Units("peso", "pesos", "centavo", "centavos"),
        "EGP" to Units("pound", "pounds", "piastre", "piastres"),
        "JPY" to Units("yen", "yen", "", ""),
    )

    /** 3250 → "32 dirhams 50 fils"; 100000 → "1000 dirhams"; 100 → "1 dirham". */
    fun money(cents: Long, currencyCode: String): String {
        val neg = cents < 0
        val abs = kotlin.math.abs(cents)
        val major = abs / 100
        val minor = abs % 100
        val u = UNITS[currencyCode.uppercase()]
        val body = if (u == null) {
            val num = if (minor == 0L) "$major" else "$major point ${minor.toString().padStart(2, '0')}"
            "$num $currencyCode"
        } else {
            val main = "$major " + if (major == 1L) u.one else u.many
            if (minor == 0L || u.minorMany.isEmpty()) main else "$main $minor " + if (minor == 1L) u.minorOne else u.minorMany
        }
        return if (neg) "minus $body" else body
    }

    /** Removes symbols that get read out ("·", quotes, dashes) and keeps natural pauses. */
    fun clean(text: String): String = text
        .replace(Regex("\\s*·\\s*"), ", ")
        .replace(Regex("\\s+[—–-]\\s+"), ", ")
        .replace(Regex("[“”\"«»]"), "")
        .replace(Regex("\\s+"), " ")
        .replace(Regex(",\\s*,"), ",")
        .trim()
}
