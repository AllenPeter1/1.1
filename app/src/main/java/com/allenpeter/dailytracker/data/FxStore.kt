package com.allenpeter.dailytracker.data

import android.content.Context
import com.allenpeter.dailytracker.domain.FxRates
import java.math.BigDecimal

/** The exchange rates the user set ("1 USD = 88.20 INR"), remembered on the phone. */
object FxStore {

    data class Rate(val value: BigDecimal, /** Set by the user, or exact (pegged): no need to check it. */ val sure: Boolean)

    private const val PREFS = "fx_rates"

    /** The rate to use for [from] → [to]: the user's own, else the built-in estimate, else null. */
    fun rate(context: Context, from: String, to: String): Rate? {
        if (from == to) return Rate(BigDecimal.ONE, true)
        prefs(context).getString(key(from, to), null)?.let { FxRates.parseRate(it) }?.let { return Rate(it, true) }
        val est = FxRates.estimate(from, to) ?: return null
        return Rate(est, FxRates.isExact(from, to))
    }

    fun set(context: Context, from: String, to: String, rate: BigDecimal) {
        prefs(context).edit().putString(key(from, to), rate.toPlainString()).apply()
    }

    private fun key(from: String, to: String) = "$from>$to"
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
