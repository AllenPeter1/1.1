package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.PhoneCalendar
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.ui.components.PhoneEventRow
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One thing on today's timeline: a task with a time, or a meeting from the phone's calendar. */
private sealed interface Slot {
    val at: LocalTime
    data class TaskSlot(val task: TaskEntity, override val at: LocalTime) : Slot
    data class EventSlot(val event: PhoneCalendar.Event, override val at: LocalTime) : Slot
}

/**
 * Today as a timeline: timed tasks and calendar meetings in order, with a "Now" line, and
 * everything without a time under "Anytime today". Uses the same task rows as the list.
 */
fun LazyListScope.timelineItems(
    tasks: List<TaskEntity>,
    events: List<PhoneCalendar.Event>,
    today: LocalDate,
    now: LocalTime,
    is24: Boolean,
    onToggle: (TaskEntity) -> Unit,
    onEdit: (TaskEntity) -> Unit,
    onDelete: (TaskEntity) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val timed = ArrayList<Slot>()
    val anytime = ArrayList<TaskEntity>()
    for (t in tasks) {
        val at = t.remindAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        if (at != null && at.toLocalDate() == today && !t.done) timed += Slot.TaskSlot(t, at.toLocalTime()) else anytime += t
    }
    val allDay = events.filter { it.allDay }
    events.filter { !it.allDay }.forEach { e ->
        val start = Instant.ofEpochMilli(e.start).atZone(zone)
        timed += Slot.EventSlot(e, if (start.toLocalDate().isBefore(today)) LocalTime.MIN else start.toLocalTime())
    }
    timed.sortBy { it.at }
    val fmt = DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", Locale.getDefault())

    allDay.forEach { e ->
        item(key = "tl-allday-${e.id}-${e.start}") { PhoneEventRow(e, Modifier.animateItem()) }
    }
    if (timed.isEmpty()) {
        item(key = "tl-empty") {
            Text(
                "Nothing at a set time today. Add a time to a task — “call bank 3pm” — and it appears here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
    var nowShown = false
    timed.forEach { slot ->
        if (!nowShown && slot.at > now) {
            nowShown = true
            item(key = "tl-now") { NowLine(now.format(fmt)) }
        }
        val key = when (slot) {
            is Slot.TaskSlot -> "tl-t${slot.task.id}"
            is Slot.EventSlot -> "tl-e${slot.event.id}-${slot.event.start}"
        }
        item(key = key) {
            Row(Modifier.animateItem(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    slot.at.format(fmt),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (slot.at < now) Tracker.colors.faint else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(64.dp),
                )
                Box(Modifier.weight(1f)) {
                    when (slot) {
                        is Slot.TaskSlot -> TaskRow(
                            task = slot.task,
                            today = today,
                            onToggle = { onToggle(slot.task) },
                            onEdit = { onEdit(slot.task) },
                            onDelete = { onDelete(slot.task) },
                            showDate = false,
                        )
                        is Slot.EventSlot -> PhoneEventRow(slot.event)
                    }
                }
            }
        }
    }
    if (!nowShown && timed.isNotEmpty()) item(key = "tl-now") { NowLine(now.format(fmt)) }

    if (anytime.isNotEmpty()) {
        item(key = "tl-anytime") {
            Text(
                "Anytime today",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 10.dp),
            )
        }
        anytime.forEach { t ->
            item(key = "tl-a${t.id}") {
                TaskRow(
                    task = t,
                    today = today,
                    onToggle = { onToggle(t) },
                    onEdit = { onEdit(t) },
                    onDelete = { onDelete(t) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun NowLine(time: String) {
    val color = MaterialTheme.colorScheme.error
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Now", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = color, modifier = Modifier.width(64.dp))
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Box(Modifier.weight(1f).height(2.dp).background(color.copy(alpha = 0.6f)))
        Spacer(Modifier.width(6.dp))
        Text(time, style = MaterialTheme.typography.labelSmall, color = color)
    }
}
