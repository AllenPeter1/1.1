package com.allenpeter.dailytracker.ui.tasks

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Small Home view choices, shared by Home and Settings so a change shows at once:
 * - Today as a plain list (default) or a timeline.
 * - Task tracking (default off): when on, done tasks show when they were added, completed and how long they took.
 */
object ViewPrefs {
    private const val FILE = "home_view"
    private var loaded = false
    var todayAsList by mutableStateOf(true)
        private set
    var tracking by mutableStateOf(false)
        private set

    fun load(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        // The app always opens on List; Timeline is a tap away and lasts until the app is closed.
        todayAsList = true
        tracking = p.getBoolean("task_tracking", false)
        loaded = true
    }

    @Suppress("UNUSED_PARAMETER")
    fun setTodayAsList(context: Context, on: Boolean) {
        todayAsList = on
    }

    fun setTracking(context: Context, on: Boolean) {
        tracking = on
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("task_tracking", on).apply()
    }
}
