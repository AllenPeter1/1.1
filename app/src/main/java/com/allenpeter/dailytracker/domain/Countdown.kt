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
            val text = when {
                mins < 60 -> "in $mins min"
                mins < 5 * 60 -> if (mins % 60 == 0L) "in ${mins / 60} h" else "in ${mins / 60} h ${mins % 60} min"
                mins < 24 * 60 -> "in ${mins / 60} h"
                else -> days(today, Instant.ofEpochMilli(remindAt).atZone(zone).toLocalDate())
            }
            val fill = if (mins <= 60) (1f - left / 3_600_000f).coerceIn(0.04f, 1f) else null
            return Info(text, soon = mins <= 10, fill = fill)
        }
        val day = epochDay?.let(LocalDate::ofEpochDay) ?: return null
        if (!day.isAfter(today)) return null
        return Info(days(today, day), soon = false, fill = null)
    }

    private fun days(today: LocalDate, day: LocalDate): String {
        val n = ChronoUnit.DAYS.between(today, day)
        return if (n <= 1) "tomorrow" else "in $n days"
    }
}
