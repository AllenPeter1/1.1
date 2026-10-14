package com.allenpeter.dailytracker.data

import android.content.Context

/**
 * The currencies the user keeps money in besides the main one — e.g. an INR account in India
 * next to an AED account in Dubai. Entries in these are kept in that currency (never converted),
 * and the Daybook shows money in / out for each one separately.
 */
object MyCurrencies {
    private const val PREFS = "my_currencies"

    fun extras(context: Context): List<String> =
        prefs(context).getString("extras", null)?.split(',')?.map { it.trim() }?.filter { it.length == 3 }.orEmpty()

    /** The main currency first, then the others. */
    fun all(context: Context, main: String): List<String> = listOf(main) + extras(context).filter { it != main }

    fun add(context: Context, code: String) {
        val list = extras(context)
        if (code in list) return
        prefs(context).edit().putString("extras", (list + code).joinToString(",")).apply()
    }

    fun remove(context: Context, code: String) {
        prefs(context).edit().putString("extras", extras(context).filter { it != code }.joinToString(",")).apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
