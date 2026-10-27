package com.allenpeter.dailytracker.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * "How long until" for a task still to come — the pill on each card ("in 14 min",
 * "in 1 h 20 min", "in 6 h", "tomorrow", "in 3 days") and the soft fill on the next task's
 * card during its last hour.
 */
object Countdown {

    data class Info(
        val text: String,
        /** Ten minutes or less to go: shown in a warmer colour. */
        val soon: Boolean,
        /** 0..1 how far through its last hour; null when more than an hour away (or no time set). */
        val fill: Float?,
    )

    fun of(
        remindAt: Long?,
        epochDay: Long?,
        done: Boolean,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Info? {
        if (done) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        if (remindAt != null) {
            if (remindAt <= now) return null
            val left = remindAt - now
            val mins = (left + 59_999) / 60_000 // round up: 30 s to go reads "in 1 min"
            val text = until(remindAt, now, zone)
            val fill = if (mins <= 60) (1f - left / 3_600_000f).coerceIn(0.04f, 1f) else null
            return Info(text, soon = mins <= 10, fill = fill)
        }
        val day = epochDay?.let(LocalDate::ofEpochDay) ?: return null
        if (!day.isAfter(today)) return null
        return Info(days(today, day), soon = false, fill = null)
    }

    /**
     * "in 2 min", "in 1 h 20 min", "in 6 h", "tomorrow", "in 3 days" until [target]. The ONE
     * rounding used everywhere (pill and "Up next" label), so they never disagree: minutes round
     * up, so 1 min 20 s to go reads "in 2 min" in both places.
     */
    fun until(target: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val mins = ((target - now).coerceAtLeast(0) + 59_999) / 60_000
        return when {
            mins < 1 -> "now"
            mins < 60 -> "in $mins min"
            mins < 5 * 60 -> if (mins % 60 == 0L) "in ${mins / 60} h" else "in ${mins / 60} h ${mins % 60} min"
            mins < 24 * 60 -> "in ${mins / 60} h"
            else -> days(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), Instant.ofEpochMilli(target).atZone(zone).toLocalDate())
        }
    }

    private fun days(today: LocalDate, day: LocalDate): String {
        val n = ChronoUnit.DAYS.between(today, day)
        return if (n <= 1) "tomorrow" else "in $n days"
    }

    /**
     * How late a task still to do is — "34 min ago", "4 h ago", "yesterday", "3 days ago" — for
     * the Missed group. Null when it isn't late (or is done).
     */
    fun late(
        remindAt: Long?,
        epochDay: Long?,
        done: Boolean,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Info? {
        if (done) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = remindAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: epochDay?.let(LocalDate::ofEpochDay) ?: return null
        if (day.isBefore(today)) {
            val n = ChronoUnit.DAYS.between(day, today)
            return Info(if (n == 1L) "yesterday" else "$n days ago", soon = true, fill = null)
        }
        if (remindAt == null || remindAt > now) return null
        val mins = ((now - remindAt) / 60_000).coerceAtLeast(1)
        val text = if (mins < 60) "$mins min ago" else "${mins / 60} h ago"
        return Info(text, soon = true, fill = null)
    }
}
