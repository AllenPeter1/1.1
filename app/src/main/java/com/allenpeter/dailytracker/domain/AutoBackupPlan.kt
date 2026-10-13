package com.allenpeter.dailytracker.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** How often the automatic backup runs (like WhatsApp's "Back up to Google Drive" setting). */
enum class BackupFrequency(val label: String, val detail: String) {
    OFF("Only when I tap \"Back up now\"", "Off"),
    DAILY("Daily", "Every night"),
    WEEKLY("Weekly", "Once a week"),
    MONTHLY("Monthly", "Once a month");

    companion object {
        fun fromName(name: String?): BackupFrequency = entries.firstOrNull { it.name == name } ?: OFF
    }
}

object AutoBackupPlan {

    /** Automatic backups run around this time, while the phone is usually idle and charging. */
    val RUN_AT: LocalTime = LocalTime.of(2, 0)

    /**
     * Whether an automatic backup should run now. Calendar-based, so a "Back up now" tap today
     * counts and a backup that ran a little later yesterday doesn't push today's one to tomorrow.
     */
    fun isDue(frequency: BackupFrequency, lastMillis: Long, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (frequency == BackupFrequency.OFF) return false
        if (lastMillis <= 0L) return true
        val lastDay = Instant.ofEpochMilli(lastMillis).atZone(zone).toLocalDate()
        val today = now.toLocalDate()
        return when (frequency) {
            BackupFrequency.OFF -> false
            BackupFrequency.DAILY -> lastDay.isBefore(today)
            BackupFrequency.WEEKLY -> !lastDay.plusWeeks(1).isAfter(today)
            BackupFrequency.MONTHLY -> !lastDay.plusMonths(1).isAfter(today)
        }
    }

    /** Delay from [now] until the next [RUN_AT] (today if it's still ahead, otherwise tomorrow). */
    fun delayUntilNextRun(now: LocalDateTime): Duration {
        var next = now.toLocalDate().atTime(RUN_AT)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    /** "Today, 10:53" · "Yesterday, 02:00" · "13 Oct 2026, 02:00" · "Never". */
    fun lastLabel(lastMillis: Long, today: LocalDate, is24h: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
        if (lastMillis <= 0L) return "Never"
        val at = Instant.ofEpochMilli(lastMillis).atZone(zone).toLocalDateTime()
        val time = ReminderTimes.timeLabel(at.toLocalTime(), is24h)
        val day = at.toLocalDate()
        val dayLabel = when (day) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> "${day.dayOfMonth} ${day.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${day.year}"
        }
        return "$dayLabel, $time"
    }

    /**
     * Safety net: never let an automatic backup replace a backup that had data with an empty one
     * (for example right after "Erase all data" or on a fresh install before restoring).
     */
    fun shouldSkipEmpty(itemsNow: Int, itemsInLastBackup: Int): Boolean = itemsNow == 0 && itemsInLastBackup > 0
}
