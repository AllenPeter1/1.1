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

    /** The Calendar tab's "Google Calendar" switch: show the phone's events, or Daysum only. */
    fun showing(context: Context): Boolean = context.getSharedPreferences(PREFS, 0).getBoolean("show", true)
    fun setShowing(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean("show", on).apply()
    }

    /** The user said "No thanks" to the calendar card. */
    /** True once Daysum has shown Android's calendar permission prompt. */
    fun asked(context: Context): Boolean = context.getSharedPreferences(PREFS, 0).getBoolean("asked", false)
    fun markAsked(context: Context) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean("asked", true).putBoolean("dismissed", false).apply()
    }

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
        return dedupe(out).sortedWith(compareByDescending<Event> { it.allDay }.thenBy { it.start })
    }

    /**
     * The same holiday or meeting often comes from several calendars (two Google accounts, a
     * "Holidays in India" calendar and the phone's own …): show it once.
     */
    private fun dedupe(list: List<Event>): List<Event> =
        list.distinctBy { e ->
            val title = e.title.trim().lowercase()
            if (e.allDay) {
                Triple(title, Instant.ofEpochMilli(e.start).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay(), true)
            } else {
                Triple(title, e.start / 60_000L, false)
            }
        }

    /**
     * Events whose title contains the words of [query] ("darthi fresa birthday"), from [from] to
     * [to], best matches first — so the assistant can answer "when is Darthi's birthday?".
     */
    fun search(context: Context, query: String, from: LocalDate, to: LocalDate): List<Event> {
        if (!canRead(context)) return emptyList()
        val words = query.lowercase().split(Regex("[^\\p{L}\\p{N}]+"))
            .map { it.removeSuffix("'s").removeSuffix("s") }
            .filter { it.length >= 3 && it !in SEARCH_SKIP }
        if (words.isEmpty()) return emptyList()
        val zone = ZoneId.systemDefault()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from.atStartOfDay(zone).toInstant().toEpochMilli())
            ContentUris.appendId(it, to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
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
        val scored = ArrayList<Pair<Event, Int>>()
        runCatching {
            context.contentResolver.query(uri, cols, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(7) == 0) continue
                    val title = c.getString(1)?.ifBlank { null } ?: continue
                    val low = title.lowercase()
                    val hits = words.count { low.contains(it) }
                    if (hits == 0) continue
                    scored += Event(c.getLong(0), title, c.getLong(2), c.getLong(3), c.getInt(4) == 1, c.getInt(5), c.getString(6)?.ifBlank { null }) to hits
                }
            }
        }
        val best = scored.maxOfOrNull { it.second } ?: return emptyList()
        // Keep only the strongest matches (all words if any event has them all).
        return dedupe(scored.filter { it.second == best }.map { it.first })
    }

    private val SEARCH_SKIP = setOf("the", "and", "for", "with", "when", "what", "day", "date", "event", "meeting", "today", "tomorrow", "this", "next", "week", "time")

    /** Days in [from]..[to] that have at least one event, for the dots on the month grid. */
    fun eventDays(context: Context, from: LocalDate, to: LocalDate): Set<LocalDate> {
        if (!canRead(context)) return emptySet()
        val zone = ZoneId.systemDefault()
        val begin = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, begin - 86_400_000L)
            ContentUris.appendId(it, end + 86_400_000L)
        }.build()
        val cols = arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.VISIBLE)
        val days = HashSet<LocalDate>()
        runCatching {
            context.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(3) == 0) continue
                    val allDay = c.getInt(2) == 1
                    val z = if (allDay) ZoneOffset.UTC else zone
                    var d = Instant.ofEpochMilli(c.getLong(0)).atZone(z).toLocalDate()
                    val last = Instant.ofEpochMilli(maxOf(c.getLong(0), c.getLong(1) - 1)).atZone(z).toLocalDate()
                    var guard = 0
                    while (!d.isAfter(last) && guard++ < 62) {
                        if (!d.isBefore(from) && !d.isAfter(to)) days += d
                        d = d.plusDays(1)
                    }
                }
            }
        }
        return days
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
