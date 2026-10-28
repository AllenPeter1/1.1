package com.allenpeter.dailytracker.ui.tasks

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
/*
 * CLASSIC TIMELINE (kept for rollback, not used by default).
 * The Today timeline as it was up to v3.10.0: a time column and a rail on the left, every timed
 * task and meeting as a normal card in order, done ones ticked, an arrow for "Now", the next one
 * labelled "Up next · in X". To go back to it: in TasksScreen.kt call timelineItemsClassic(...)
 * instead of timelineItems(...); the parameters are the same.
 */
private sealed interface ClassicSlot {
    val at: LocalTime
    data class TaskSlot(val task: TaskEntity, override val at: LocalTime) : ClassicSlot
    data class EventSlot(val event: PhoneCalendar.Event, override val at: LocalTime) : ClassicSlot
}

/**
 * Today as a timeline: a rail runs down the left with a dot for every timed task and meeting,
 * done ones ticked, an arrow marking "Now", and the next thing highlighted with how long until it.
 * Everything without a time sits under "Anytime today".
 */
fun LazyListScope.timelineItemsClassic(
    tasks: List<TaskEntity>,
    events: List<PhoneCalendar.Event>,
    today: LocalDate,
    now: LocalTime,
    is24: Boolean,
    onToggle: (TaskEntity) -> Unit,
    onEdit: (TaskEntity) -> Unit,
    onDelete: (TaskEntity) -> Unit,
    nowMillis: Long = System.currentTimeMillis(),
    /** Task tracking (Settings): done tasks also show "Done 4:30 pm". */
    tracking: Boolean = false,
) {
    val zone = ZoneId.systemDefault()
    val timed = ArrayList<ClassicSlot>()
    val anytime = ArrayList<TaskEntity>()
    // Tasks from earlier days that are still open: shown first, under "Overdue", not as "Anytime today".
    val overdue = tasks.filter { !it.done && it.epochDay != null && it.epochDay < today.toEpochDay() }
        .sortedBy { it.epochDay }
    for (t in tasks) {
        if (t in overdue) continue
        val at = t.remindAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        if (at != null && at.toLocalDate() == today) timed += ClassicSlot.TaskSlot(t, at.toLocalTime()) else anytime += t
    }
    val allDay = events.filter { it.allDay }
    events.filter { !it.allDay }.forEach { e ->
        val start = Instant.ofEpochMilli(e.start).atZone(zone)
        timed += ClassicSlot.EventSlot(e, if (start.toLocalDate().isBefore(today)) LocalTime.MIN else start.toLocalTime())
    }
    timed.sortBy { it.at }
    val fmt = DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", Locale.getDefault())
    val next = timed.firstOrNull { it.at > now }

    if (overdue.isNotEmpty()) {
        item(key = "tl-overdue") {
            Row(Modifier.padding(start = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Tracker.colors.expense, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "Overdue · from earlier days",
                    style = MaterialTheme.typography.labelLarge,
                    color = Tracker.colors.expense,
                )
            }
        }
        overdue.forEach { t ->
            item(key = "tl-o${t.id}") {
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
        item(key = "tl-today-label") {
            Text(
                "Today",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 10.dp),
            )
        }
    }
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
    timed.forEachIndexed { i, slot ->
        if (!nowShown && slot.at > now) {
            nowShown = true
            item(key = "tl-now") { NowMarker(now.format(fmt), Modifier.animateItem()) }
        }
        val key = when (slot) {
            is ClassicSlot.TaskSlot -> "tl-t${slot.task.id}"
            is ClassicSlot.EventSlot -> "tl-e${slot.event.id}-${slot.event.start}"
        }
        item(key = key) {
            val done = slot is ClassicSlot.TaskSlot && slot.task.done
            val node = when (slot) {
                is ClassicSlot.EventSlot -> if (slot.event.color != 0) Color(slot.event.color) else MaterialTheme.colorScheme.primary
                is ClassicSlot.TaskSlot -> if (slot.task.important) Tracker.colors.warning else MaterialTheme.colorScheme.primary
            }
            TimelineRow(
                time = slot.at.format(fmt),
                past = slot.at <= now,
                done = done,
                // Same countdown as the pill on the card, so the two never disagree.
                upNext = if (slot === next) "Up next · " + com.allenpeter.dailytracker.domain.Countdown.until(
                    when (slot) {
                        is ClassicSlot.TaskSlot -> slot.task.remindAt ?: nowMillis
                        is ClassicSlot.EventSlot -> slot.event.start
                    },
                    nowMillis,
                ) else null,
                node = node,
                first = i == 0,
                last = i == timed.lastIndex,
                modifier = Modifier.animateItem(),
            ) {
                when (slot) {
                    is ClassicSlot.TaskSlot -> TaskRow(
                        task = slot.task,
                        today = today,
                        onToggle = { onToggle(slot.task) },
                        onEdit = { onEdit(slot.task) },
                        onDelete = { onDelete(slot.task) },
                        showDate = false,
                        // "in 14 min" on every task still to come; the next one's card fills up.
                        // Still to come: "in 14 min". Time passed but not ticked: "34 min ago" in orange.
                        countdown = com.allenpeter.dailytracker.domain.Countdown.late(slot.task.remindAt, slot.task.epochDay, slot.task.done, nowMillis)
                            ?: com.allenpeter.dailytracker.domain.Countdown.of(slot.task.remindAt, slot.task.epochDay, slot.task.done, nowMillis),
                        fillCard = slot === next,
                        compactDone = true,
                        doneLabel = if (tracking && slot.task.done) doneLabelOf(slot.task, today, is24) else null,
                    )
                    is ClassicSlot.EventSlot -> PhoneEventRow(slot.event)
                }
            }
        }
    }
    if (!nowShown && timed.isNotEmpty()) item(key = "tl-now") { NowMarker(now.format(fmt), Modifier.animateItem()) }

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
                )
            }
        }
    }
}

private val TIME_COL = 58.dp
private val RAIL_COL = 28.dp

/** Old label, rounded down; replaced by Countdown.until so it matches the pill. */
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
    val railColor = Tracker.colors.line
    val pastRail = node.copy(alpha = 0.55f)
    Row(modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Text(
            time,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (upNext != null) FontWeight.Bold else FontWeight.Normal),
            color = when {
                upNext != null -> MaterialTheme.colorScheme.primary
                past -> Tracker.colors.faint
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.width(TIME_COL),
        )
        Box(
            Modifier
                .width(RAIL_COL)
                .fillMaxHeight()
                .drawBehind {
                    val x = size.width / 2
                    val ext = 8.dp.toPx() // reaches into the gap between items
                    val top = if (first) size.height / 2 else -ext
                    val bottom = if (last) size.height / 2 else size.height + ext
                    // Past part of the day: solid in the item's colour; the future: a soft dashed line.
                    if (past) {
                        drawLine(pastRail, Offset(x, top), Offset(x, bottom), strokeWidth = 3.dp.toPx())
                    } else {
                        drawLine(
                            railColor,
                            Offset(x, top),
                            Offset(x, bottom),
                            strokeWidth = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            when {
                // Ticked off: a green tick.
                done -> Box(
                    Modifier.size(18.dp).clip(CircleShape).background(Tracker.colors.income),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Done", tint = Color.White, modifier = Modifier.size(12.dp))
                }
                // Its time has passed but it isn't done yet: an arrow — still to do.
                past -> Box(
                    Modifier.size(20.dp).clip(CircleShape).background(node),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Still to do", tint = Color.White, modifier = Modifier.size(13.dp))
                }
                upNext != null -> {
                    val pulse = rememberInfiniteTransition(label = "next")
                    val s by pulse.animateFloat(1f, 1.35f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "s")
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.size(18.dp).scale(s).clip(CircleShape).background(node.copy(alpha = 0.25f)))
                        Box(Modifier.size(12.dp).clip(CircleShape).background(node))
                    }
                }
                else -> Box(
                    Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.background)
                        .border(2.5.dp, node, CircleShape),
                )
            }
        }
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
        Text(
            "Now",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = color,
            modifier = Modifier.width(TIME_COL),
        )
        Box(Modifier.width(RAIL_COL), contentAlignment = Alignment.Center) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
        Box(Modifier.weight(1f).height(2.dp).background(color.copy(alpha = 0.6f)))
        Spacer(Modifier.width(6.dp))
        Text(time, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = color)
    }
}
