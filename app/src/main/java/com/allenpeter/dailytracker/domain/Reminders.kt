package com.allenpeter.dailytracker.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure date/time maths for reminders, kept here so it can be unit-tested. */
object ReminderTimes {

    /** Next time the daily check-in should ring: today at [time] if still ahead, otherwise tomorrow. */
    fun nextDaily(now: LocalDateTime, time: LocalTime): LocalDateTime {
        val today = now.toLocalDate().atTime(time)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    fun toMillis(dt: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Long = dt.atZone(zone).toInstant().toEpochMilli()

    fun fromMillis(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime =
        LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), zone)

    /** Moves a reminder to the same clock time on [newDay] (used when a repeating task rolls forward). */
    fun shiftToDay(remindAt: Long, newDay: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long =
        toMillis(newDay.atTime(fromMillis(remindAt, zone).toLocalTime()), zone)

    /** "9:00 AM" or "21:00", following the phone's 12/24-hour setting. */
    fun timeLabel(time: LocalTime, is24Hour: Boolean, locale: Locale = Locale.getDefault()): String =
        time.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", locale))
}
