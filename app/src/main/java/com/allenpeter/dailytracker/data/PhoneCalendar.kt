package com.allenpeter.dailytracker.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Shows the meetings already on the phone's calendar (Google, Outlook, Samsung …) next to
 * Daysum's tasks. Read-only, and offline: Android keeps those calendars in sync, Daysum only reads
 * them on the phone. Needs the "Calendar" permission, asked only when the user taps Allow.
 */
object PhoneCalendar {

    data class Event(
        val id: Long,
        val title: String,
        val start: Long,
        val end: Long,
        val allDay: Boolean,
        val color: Int,
        val location: String?,
    )

    fun canRead(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private const val PREFS = "phone_calendar"

    /** The user said "No thanks" to the calendar card. */
    fun dismissed(context: Context): Boolean = context.getSharedPreferences(PREFS, 0).getBoolean("dismissed", false)
    fun dismiss(context: Context) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean("dismissed", true).apply()
    }

    /** Events on [day], all-day ones first, then by start time. Empty without permission. */
    fun eventsOn(context: Context, day: LocalDate): List<Event> {
        if (!canRead(context)) return emptyList()
        val zone = ZoneId.systemDefault()
        val begin = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, begin - 86_400_000L) // all-day events are stored in UTC
            ContentUris.appendId(it, end + 86_400_000L)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.VISIBLE,
        )
        val out = ArrayList<Event>()
        runCatching {
            context.contentResolver.query(uri, cols, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(7) == 0) continue // calendar hidden by the user
                    val allDay = c.getInt(4) == 1
                    val s = c.getLong(2)
                    val e = c.getLong(3)
                    val inDay = if (allDay) {
                        // All-day events run from UTC midnight to UTC midnight.
                        val first = Instant.ofEpochMilli(s).atZone(ZoneOffset.UTC).toLocalDate()
                        val last = Instant.ofEpochMilli(e - 1).atZone(ZoneOffset.UTC).toLocalDate()
                        !day.isBefore(first) && !day.isAfter(last)
                    } else {
                        s < end && e > begin
                    }
                    if (!inDay) continue
                    out += Event(
                        id = c.getLong(0),
                        title = c.getString(1)?.ifBlank { null } ?: "(No title)",
                        start = s,
                        end = e,
                        allDay = allDay,
                        color = c.getInt(5),
                        location = c.getString(6)?.ifBlank { null },
                    )
                }
            }
        }
        return out.distinctBy { it.id to it.start }.sortedWith(compareByDescending<Event> { it.allDay }.thenBy { it.start })
    }

    /** Opens the event in the phone's calendar app. */
    fun open(context: Context, event: Event) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id))
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.start)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
