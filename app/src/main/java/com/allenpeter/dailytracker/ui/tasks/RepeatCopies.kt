package com.allenpeter.dailytracker.ui.tasks

import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.ReminderTimes
import com.allenpeter.dailytracker.domain.RepeatRule
import java.time.LocalDate

/**
 * A repeating task is stored once, on its next date. To show it on the later days it falls on
 * (Calendar, Upcoming), these make read-only copies with the date (and reminder time) moved.
 * A copy keeps the real task's id, so editing or deleting it changes the real task.
 */
object RepeatCopies {

    /** Copies of [task] on its later dates within [from]..[to]; empty if it doesn't repeat or is done. */
    fun of(task: TaskEntity, from: LocalDate, to: LocalDate, max: Int = 62): List<TaskEntity> {
        if (task.done) return emptyList()
        val due = task.epochDay?.let(LocalDate::ofEpochDay) ?: return emptyList()
        val rule = RepeatRule.parse(task.repeatRule)
        if (!rule.repeats) return emptyList()
        return rule.laterIn(due, from, to, max).map { d ->
            task.copy(epochDay = d.toEpochDay(), remindAt = task.remindAt?.let { ReminderTimes.shiftToDay(it, d) })
        }
    }

    /** True when [shown] is a future copy rather than the task itself (its date differs from the real one). */
    fun isCopy(shown: TaskEntity, real: Map<Long, TaskEntity>): Boolean =
        real[shown.id]?.let { it.epochDay != shown.epochDay } ?: false
}
