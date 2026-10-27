package com.allenpeter.dailytracker.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * What a finished task shows: when it was done, when it was added, how long it took, and —
 * when it had a due date — whether it was on time ("Done 2:41 pm · Added 24 Oct · Took 3 days ·
 * On time").
 */
object DoneInfo {

    data class Info(
        /** "Done 2:41 pm", "Done yesterday, 6:10 pm", "Done 24 Oct, 9:05 am", or "Done" when not recorded. */
        val done: String,
        /** "Added 24 Oct" (or "Added today"). */
        val added: String,
        /** "Took 3 days", "Took 2 h", "Took 25 min"; null when the done time isn't known. */
        val took: String?,
        /** "On time", "2 h late", "1 day late"; null when it had no due date or the done time isn't known. */
        val late: String?,
        val onTime: Boolean,
    )

    fun of(
        createdAt: Long,
        doneAt: Long?,
        remindAt: Long?,
        epochDay: Long?,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): Info {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val time = DateTimeFormatter.ofPattern("h:mm a", locale)
        val dayFmt = DateTimeFormatter.ofPattern("d MMM", locale)
        fun dayText(d: LocalDate) = when (d) {
            today -> "today"
            today.minusDays(1) -> "yesterday"
            else -> d.format(dayFmt)
        }
        val added = if (createdAt > 0) "Added " + dayText(Instant.ofEpochMilli(createdAt).atZone(zone).toLocalDate()) else "Added earlier"
        if (doneAt == null) return Info("Done", added, null, null, onTime = false)

        val doneZ = Instant.ofEpochMilli(doneAt).atZone(zone)
        val doneDay = doneZ.toLocalDate()
        val doneText = "Done " + when (doneDay) {
            today -> doneZ.format(time).lowercase(locale)
            else -> dayText(doneDay) + ", " + doneZ.format(time).lowercase(locale)
        }
        val took = if (createdAt > 0) "Took " + span(doneAt - createdAt, Instant.ofEpochMilli(createdAt).atZone(zone).toLocalDate(), doneDay) else null

        // On time: by the reminder time if it had one; a task with only a due day, by that day.
        val late: String? = when {
            remindAt != null -> {
                val over = doneAt - remindAt
                when {
                    // A few minutes after the reminder still counts as on time.
                    over <= 15 * 60_000L -> "On time"
                    over < 24 * 3_600_000L -> {
                        val m = over / 60_000
                        if (m < 60) "$m min late" else "${m / 60} h late"
                    }
                    else -> days(ChronoUnit.DAYS.between(Instant.ofEpochMilli(remindAt).atZone(zone).toLocalDate(), doneDay))
                }
            }
            epochDay != null -> {
                val n = ChronoUnit.DAYS.between(LocalDate.ofEpochDay(epochDay), doneDay)
                if (n <= 0) "On time" else days(n)
            }
            else -> null
        }
        return Info(doneText, added, took, late, onTime = late == "On time")
    }

    private fun days(n: Long) = if (n <= 1L) "1 day late" else "$n days late"

    /** The real gap from added to done: "25 min", "7 h 37 min", "1 day 3 h", "3 days". */
    @Suppress("UNUSED_PARAMETER")
    private fun span(ms: Long, from: LocalDate, to: LocalDate): String {
        val mins = (ms / 60_000).coerceAtLeast(0)
        val h = mins / 60
        val m = mins % 60
        val d = h / 24
        return when {
            mins < 1 -> "a moment"
            mins < 60 -> "$mins min"
            h < 24 -> if (m == 0L) "$h h" else "$h h $m min"
            else -> {
                val rest = h % 24
                (if (d == 1L) "1 day" else "$d days") + (if (rest > 0) " $rest h" else "")
            }
        }
    }
}
