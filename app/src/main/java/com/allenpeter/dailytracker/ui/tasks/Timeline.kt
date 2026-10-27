package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.PhoneCalendar
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.ui.components.PhoneEventRow
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.Duration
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
 * Today, as one simple view (no List / Timeline switch):
 *  1. Missed — tasks whose time has passed (or from earlier days) and aren't done, in soft orange
 *  2. the red Now line, then what's still to come in time order (tasks and calendar meetings),
 *     each with "in 14 min"; the next one says "Up next" and its card fills during its last hour
 *  3. Anytime today — tasks without a time
 *  4. Done today — folded into one line; tap to show them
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
    nowMillis: Long = System.currentTimeMillis(),
    doneOpen: Boolean = false,
    /** Task tracking: done rows show "Done 4:30 pm". */
    tracking: Boolean = false,
    onToggleDone: () -> Unit = {},
) {
    val zone = ZoneId.systemDefault()
    val fmt = DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", Locale.getDefault())
    fun timeOf(t: TaskEntity): ZonedAt? = t.remindAt?.let { Instant.ofEpochMilli(it).atZone(zone) }?.let { ZonedAt(it.toLocalDate(), it.toLocalTime()) }

    val open = tasks.filter { !it.done }
    val done = tasks.filter { it.done }
    // Missed: earlier days, or a time today that has passed.
    val missed = open.filter { t ->
        val d = t.epochDay
        (d != null && d < today.toEpochDay()) || (timeOf(t)?.let { it.day == today && it.time <= now } ?: false)
    }.sortedWith(compareBy<TaskEntity>({ it.epochDay ?: Long.MAX_VALUE }, { it.remindAt ?: Long.MAX_VALUE }))
    val ahead = ArrayList<Slot>()
    val anytime = ArrayList<TaskEntity>()
    for (t in open) {
        if (t in missed) continue
        val at = timeOf(t)
        if (at != null && at.day == today) ahead += Slot.TaskSlot(t, at.time) else anytime += t
    }
    val allDay = events.filter { it.allDay }
    // Meetings still to come or on right now (finished ones drop off).
    events.filter { !it.allDay && it.end > nowMillis }.forEach { e ->
        val start = Instant.ofEpochMilli(e.start).atZone(zone)
        ahead += Slot.EventSlot(e, if (start.toLocalDate().isBefore(today)) LocalTime.MIN else start.toLocalTime())
    }
    ahead.sortBy { it.at }
    val hadTimedToday = tasks.any { timeOf(it)?.day == today } || events.any { !it.allDay }

    allDay.forEach { e ->
        item(key = "tl-allday-${e.id}-${e.start}") { PhoneEventRow(e, Modifier.animateItem()) }
    }

    // 1 · Missed
    if (missed.isNotEmpty()) {
        item(key = "tl-missed") {
            Row(Modifier.padding(start = 4.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Tracker.colors.warning, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Missed · ${missed.size}", style = MaterialTheme.typography.labelLarge, color = Tracker.colors.warning)
            }
        }
        missed.forEachIndexed { i, t ->
            item(key = "tl-m${t.id}") {
                val at = timeOf(t)
                TimelineRow(
                    time = if (at != null && at.day == today) at.time.format(fmt) else "Earlier",
                    past = true,
                    done = false,
                    upNext = null,
                    node = Tracker.colors.warning,
                    first = i == 0,
                    last = i == missed.lastIndex,
                    modifier = Modifier.animateItem(),
                ) {
                    TaskRow(
                        task = t,
                        today = today,
                        onToggle = { onToggle(t) },
                        onEdit = { onEdit(t) },
                        onDelete = { onDelete(t) },
                        showDate = false,
                        countdown = com.allenpeter.dailytracker.domain.Countdown.late(t.remindAt, t.epochDay, false, nowMillis),
                    )
                }
            }
        }
    }

    // 2 · Now, then what's still to come
    if ((hadTimedToday && ahead.isNotEmpty()) || missed.isNotEmpty()) {
        item(key = "tl-now") { NowMarker(now.format(fmt), Modifier.animateItem()) }
    }
    val next = ahead.firstOrNull()
    ahead.forEachIndexed { i, slot ->
        val key = when (slot) {
            is Slot.TaskSlot -> "tl-t${slot.task.id}"
            is Slot.EventSlot -> "tl-e${slot.event.id}-${slot.event.start}"
        }
        item(key = key) {
            val node = when (slot) {
                is Slot.EventSlot -> if (slot.event.color != 0) Color(slot.event.color) else MaterialTheme.colorScheme.primary
                is Slot.TaskSlot -> if (slot.task.important) Tracker.colors.warning else MaterialTheme.colorScheme.primary
            }
            val onNow = slot is Slot.EventSlot && slot.event.start <= nowMillis
            TimelineRow(
                time = slot.at.format(fmt),
                past = false,
                done = false,
                upNext = when {
                    onNow -> "On now"
                    // Same countdown as the pill on the card, so the two never disagree.
                    // A task's card already carries the countdown pill, so the label stays short.
                    slot === next && slot is Slot.TaskSlot -> "Up next"
                    slot === next && slot is Slot.EventSlot -> "Up next · " +
                        com.allenpeter.dailytracker.domain.Countdown.until(slot.event.start, nowMillis)
                    else -> null
                },
                node = node,
                first = i == 0,
                last = i == ahead.lastIndex,
                modifier = Modifier.animateItem(),
            ) {
                when (slot) {
                    is Slot.TaskSlot -> TaskRow(
                        task = slot.task,
                        today = today,
                        onToggle = { onToggle(slot.task) },
                        onEdit = { onEdit(slot.task) },
                        onDelete = { onDelete(slot.task) },
                        showDate = false,
                        // Only the next task counts down; the rest just show their time.
                        countdown = if (slot === next) com.allenpeter.dailytracker.domain.Countdown.of(slot.task.remindAt, slot.task.epochDay, false, nowMillis) else null,
                        fillCard = slot === next,
                    )
                    is Slot.EventSlot -> PhoneEventRow(slot.event)
                }
            }
        }
    }

    // 3 · Anytime today
    if (anytime.isNotEmpty()) {
        item(key = "tl-anytime") {
            Row(Modifier.padding(start = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Anytime today", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
                    showDate = false,
                )
            }
        }
    }

    // 4 · Done today, folded
    if (done.isNotEmpty()) {
        item(key = "tl-done") {
            Row(
                Modifier
                    .padding(top = 6.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Tracker.colors.card)
                    .border(1.dp, Tracker.colors.line, RoundedCornerShape(18.dp))
                    .clickable(onClickLabel = if (doneOpen) "Hide done tasks" else "Show done tasks", onClick = onToggleDone)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(Tracker.colors.income), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("Done today · ${done.size}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(if (doneOpen) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(
                    if (doneOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (doneOpen) {
            // Home keeps these short: done time and tag. The Done tab has the full details.
            done.forEach { t ->
                item(key = "tl-d${t.id}") {
                    TaskRow(
                        task = t,
                        today = today,
                        onToggle = { onToggle(t) },
                        onEdit = { onEdit(t) },
                        onDelete = { onDelete(t) },
                        modifier = Modifier.animateItem(),
                        showDate = false,
                        compactDone = true,
                        doneLabel = if (tracking) doneLabelOf(t, today, is24) else null,
                    )
                }
            }
        }
    }
}

/** A day and a clock time, for sorting today's tasks. */
private data class ZonedAt(val day: LocalDate, val time: LocalTime)

private val TIME_COL = 58.dp
private val RAIL_COL = 28.dp

/** Old label, kept for reference: rounded down, which disagreed with the pill. */
@Suppress("unused")
private fun untilLabel(now: LocalTime, at: LocalTime): String {
    val m = Duration.between(now, at).toMinutes().coerceAtLeast(1)
    return when {
        m < 60 -> "Up next · in $m min"
        m % 60 == 0L -> "Up next · in ${m / 60} h"
        else -> "Up next · in ${m / 60} h ${m % 60} min"
    }
}

/**
 * Time | rail with a dot (ticked when done) | the card. The rail is drawn a little past the row's
 * edges so it runs unbroken from one item to the next.
 */
@Composable
private fun TimelineRow(
    time: String,
    past: Boolean,
    done: Boolean,
    upNext: String?,
    node: Color,
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Light layout: no time column or rail. The time is on the card itself.
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (upNext != null) {
                Row(
                    Modifier
                        .padding(bottom = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(upNext, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
                }
            }
            content()
        }
    }
}

/** The current time: an arrow on the rail pointing at a red line across the day. */
@Composable
private fun NowMarker(time: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.error
    Row(modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(start = 4.dp).size(10.dp).clip(CircleShape).background(color))
        Box(Modifier.weight(1f).height(2.dp).background(color.copy(alpha = 0.6f)))
        Spacer(Modifier.width(8.dp))
        Text("Now $time", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = color)
    }
}
