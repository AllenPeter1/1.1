package com.allenpeter.dailytracker.data

import android.content.Context

/**
 * Currencies the user sometimes pays or gets paid in besides the main one (INR on an AED app).
 * Only used when "Use other currencies" is Yes: amounts typed in them are converted to the main
 * currency at the user's rate — still one simple book.
 */
object MyCurrencies {
    private const val PREFS = "my_currencies"

    /**
     * Settings → "Use other currencies": Yes / No. Off (the default) = everything in the main
     * currency, no currency choices anywhere. Anyone who already added one keeps it on.
     */
    fun enabled(context: Context): Boolean = prefs(context).getBoolean("on", rawExtras(context).isNotEmpty())
    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("on", on).apply()
    }

    /** The other currencies — empty while the setting is off. */
    fun extras(context: Context): List<String> = if (enabled(context)) rawExtras(context) else emptyList()

    private fun rawExtras(context: Context): List<String> =
        prefs(context).getString("extras", null)?.split(',')?.map { it.trim() }?.filter { it.length == 3 }.orEmpty()

    /** The main currency first, then the others. */
    fun all(context: Context, main: String): List<String> = listOf(main) + extras(context).filter { it != main }

    fun add(context: Context, code: String) {
        val list = rawExtras(context)
        if (code in list) return
        prefs(context).edit().putString("extras", (list + code).joinToString(",")).apply()
    }

    fun remove(context: Context, code: String) {
        prefs(context).edit().putString("extras", rawExtras(context).filter { it != code }.joinToString(",")).apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
