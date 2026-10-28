package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.allenpeter.dailytracker.data.PhoneCalendar
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.Countdown
import com.allenpeter.dailytracker.ui.components.PhoneEventRow
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Today as a real day view (the List says WHAT to do, the Timeline shows WHEN):
 *  - spaced by real time: every hour is the same height, a long meeting is a tall block,
 *    and big gaps say "— 2 h free —"
 *  - Morning / Afternoon / Evening bands behind the hours
 *  - the rail is solid up to Now and dashed after; the red Now dot glows and slides down
 *  - the next task's dot is a ring that closes as its time gets near; its card fills too
 *  - ticking pops the dot into a green tick
 *  - the time lives on the rail, so cards show only the title and what matters
 * The previous design is kept in TimelineClassic.kt (timelineItemsClassic) for rollback.
 */

private sealed interface DayItem {
    val start: Long
    val end: Long

    data class Task(val task: TaskEntity, override val start: Long) : DayItem {
        override val end: Long get() = start + 30 * 60_000L
    }

    data class Event(val event: PhoneCalendar.Event, override val start: Long, override val end: Long) : DayItem
}

private val HOUR: Dp = 64.dp
private val LABEL_COL: Dp = 46.dp
private val RAIL_X: Dp = 60.dp
private val CARD_X: Dp = 80.dp
private val MIN_CARD: Dp = 54.dp
private val CARD_GAP: Dp = 6.dp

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
    /** Task tracking (Settings): done tasks also say when they were finished. */
    tracking: Boolean = false,
) {
    val zone = ZoneId.systemDefault()
    val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    val overdue = tasks.filter { !it.done && it.epochDay != null && it.epochDay < today.toEpochDay() }.sortedBy { it.epochDay }
    val timed = ArrayList<DayItem>()
    val anytime = ArrayList<TaskEntity>()
    for (t in tasks) {
        if (t in overdue) continue
        val at = t.remindAt
        if (at != null && at in dayStart until dayEnd) timed += DayItem.Task(t, at) else anytime += t
    }
    val allDay = events.filter { it.allDay }
    events.filter { !it.allDay }.forEach { e ->
        timed += DayItem.Event(e, e.start.coerceAtLeast(dayStart), e.end.coerceIn(e.start.coerceAtLeast(dayStart), dayEnd))
    }
    timed.sortBy { it.start }

    // 1 · Tasks still open from earlier days.
    if (overdue.isNotEmpty()) {
        item(key = "tl-overdue") {
            Row(Modifier.padding(start = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Tracker.colors.expense, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Overdue · from earlier days", style = MaterialTheme.typography.labelLarge, color = Tracker.colors.expense)
            }
        }
        overdue.forEach { t ->
            item(key = "tl-o${t.id}") {
                TaskRow(task = t, today = today, onToggle = { onToggle(t) }, onEdit = { onEdit(t) }, onDelete = { onDelete(t) }, modifier = Modifier.animateItem())
            }
        }
    }
    // 2 · All-day events above the day.
    allDay.forEach { e ->
        item(key = "tl-allday-${e.id}-${e.start}") { PhoneEventRow(e, Modifier.animateItem()) }
    }
    // 3 · The day itself.
    if (timed.isEmpty()) {
        item(key = "tl-empty") {
            Text(
                "Nothing at a set time today. Add a time to a task — “call bank 3pm” — and it appears here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    } else {
        item(key = "tl-day") {
            DayView(timed, dayStart, nowMillis, is24, tracking, today, onToggle, onEdit)
        }
    }
    // 4 · No time set.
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
                TaskRow(task = t, today = today, onToggle = { onToggle(t) }, onEdit = { onEdit(t) }, onDelete = { onDelete(t) }, modifier = Modifier.animateItem())
            }
        }
    }
}

/** One placed card: where it sits (pushed down if it would overlap the one above) and how tall. */
private data class Placed(val item: DayItem, val top: Dp, val height: Dp, val dotY: Dp)

@Composable
private fun DayView(
    items: List<DayItem>,
    dayStart: Long,
    nowMillis: Long,
    is24: Boolean,
    tracking: Boolean,
    today: LocalDate,
    onToggle: (TaskEntity) -> Unit,
    onEdit: (TaskEntity) -> Unit,
) {
    val c = Tracker.colors
    val primary = MaterialTheme.colorScheme.primary
    val nowRed = MaterialTheme.colorScheme.error
    val fmt = remember(is24) { DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", Locale.getDefault()) }
    val hourFmt = remember(is24) { DateTimeFormatter.ofPattern(if (is24) "HH:00" else "h a", Locale.getDefault()) }

    // The window: at least 8 am – 8 pm, stretched to fit everything and now.
    fun hourOf(ms: Long) = ((ms - dayStart) / 3_600_000.0)
    val firstHour = minOf(8.0, items.minOf { hourOf(it.start) }, hourOf(nowMillis)).toInt().coerceIn(0, 23)
    val lastHour = maxOf(20.0, items.maxOf { hourOf(it.end) } + 0.5, hourOf(nowMillis) + 0.5).let { kotlin.math.ceil(it).toInt() }.coerceIn(firstHour + 1, 24)
    fun yOf(ms: Long): Dp = HOUR * (hourOf(ms) - firstHour).toFloat()

    // Place the cards: at their real time, pushed down only if they'd overlap the one above.
    val placed = ArrayList<Placed>()
    var floor = 0.dp
    for (it in items) {
        val y = yOf(it.start)
        val natural = when (it) {
            is DayItem.Event -> max(MIN_CARD, yOf(it.end) - y)
            is DayItem.Task -> MIN_CARD
        }
        val top = if (y < floor) floor else y
        placed += Placed(it, top, natural, top + 18.dp)
        floor = top + natural + CARD_GAP
    }
    val totalHeight = max(HOUR * (lastHour - firstHour).toFloat(), floor) + 8.dp
    val nowY by animateDpAsState(yOf(nowMillis).coerceIn(0.dp, totalHeight), tween(800), label = "now")
    val next = items.firstOrNull { it.start > nowMillis && !(it is DayItem.Task && it.task.done) }

    val glow = rememberInfiniteTransition(label = "now")
    val halo by glow.animateFloat(0.15f, 0.45f, infiniteRepeatable(tween(1_200), RepeatMode.Reverse), label = "halo")

    Box(
        Modifier
            .fillMaxWidth()
            .height(totalHeight)
            .clip(RoundedCornerShape(20.dp))
            .background(c.card)
            .border(1.dp, c.line, RoundedCornerShape(20.dp))
            .drawBehind {
                val hourPx = HOUR.toPx()
                // Morning / afternoon / evening bands.
                for (h in firstHour until lastHour) {
                    val top = (h - firstHour) * hourPx
                    val tint = when {
                        h < 12 -> c.card2.copy(alpha = 0.55f)
                        h < 17 -> Color.Transparent
                        else -> c.card2.copy(alpha = 0.85f)
                    }
                    drawRect(tint, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(size.width, hourPx))
                    drawLine(c.line, Offset(RAIL_X.toPx() + 10.dp.toPx(), top), Offset(size.width, top), strokeWidth = 1f)
                }
                // The rail: solid up to now, dashed after.
                val x = RAIL_X.toPx()
                val ny = nowY.toPx().coerceIn(0f, size.height)
                drawLine(primary, Offset(x, 0f), Offset(x, ny), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                drawLine(
                    c.line, Offset(x, ny), Offset(x, size.height), strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())),
                )
            },
    ) {
        // Hour labels and part-of-day names.
        for (h in firstHour until lastHour) {
            val top = HOUR * (h - firstHour).toFloat()
            Text(
                LocalTime.of(h, 0).format(hourFmt).lowercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelSmall,
                color = c.faint,
                modifier = Modifier.offset(x = 8.dp, y = top + 4.dp).width(LABEL_COL),
            )
            val part = when (h) { firstHour -> partOfDay(h); 12 -> "AFTERNOON"; 17 -> "EVENING"; else -> null }
            if (part != null && (h == firstHour || h > firstHour)) {
                Text(
                    part,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
                    color = c.faint.copy(alpha = 0.8f),
                    modifier = Modifier.offset(x = 8.dp, y = top + 20.dp),
                )
            }
        }

        // Free time between things (1½ hours or more).
        val freeLabels = ArrayList<Pair<Dp, String>>()
        for (i in 0 until placed.size - 1) {
            val gapMin = (placed[i + 1].item.start - placed[i].item.end) / 60_000
            if (gapMin >= 90) {
                val a = placed[i].top + placed[i].height
                val b = placed[i + 1].top
                if (b - a > 26.dp) freeLabels += ((a + b) / 2 - 9.dp) to freeText(gapMin)
            }
        }
        freeLabels.forEach { (y, text) ->
            Text(
                "— $text free —",
                style = MaterialTheme.typography.labelMedium,
                color = c.faint,
                modifier = Modifier.offset(x = CARD_X + 8.dp, y = y),
            )
        }

        // The cards and their dots.
        placed.forEach { p ->
            when (val it = p.item) {
                is DayItem.Task -> {
                    val t = it.task
                    val isNext = it === next
                    val count = if (t.done) null else Countdown.late(t.remindAt, t.epochDay, false, nowMillis) ?: Countdown.of(t.remindAt, t.epochDay, false, nowMillis)
                    val late = !t.done && it.start <= nowMillis
                    TaskDot(
                        done = t.done,
                        late = late,
                        next = isNext,
                        progress = count?.fill ?: 0f,
                        color = if (t.important) c.warning else primary,
                        modifier = Modifier.offset(x = RAIL_X - 13.dp, y = p.dotY - 13.dp),
                    )
                    DayTaskCard(
                        task = t,
                        time = Instant.ofEpochMilli(it.start).atZone(ZoneId.systemDefault()).toLocalTime().format(fmt).lowercase(Locale.getDefault()),
                        sub = when {
                            t.done -> listOfNotNull(t.listName, if (tracking) doneLabelOf(t, today, is24).replaceFirst("Done", "done") else "done").joinToString(" · ")
                            isNext -> "Up next · " + Countdown.until(it.start, nowMillis)
                            count != null -> count.text
                            else -> t.listName ?: ""
                        },
                        subColor = when {
                            t.done -> c.faint
                            late -> c.warning
                            isNext -> primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fill = if (isNext) count?.fill ?: 0f else 0f,
                        highlight = isNext,
                        onToggle = { onToggle(t) },
                        onEdit = { onEdit(t) },
                        modifier = Modifier.offset(y = p.top).padding(start = CARD_X, end = 10.dp).height(p.height),
                    )
                }
                is DayItem.Event -> {
                    val e = it.event
                    val bar = if (e.color != 0) Color(e.color) else primary
                    Box(
                        Modifier
                            .offset(x = RAIL_X - 6.dp, y = p.dotY - 6.dp)
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(if (it.end <= nowMillis) bar else c.card)
                            .border(3.dp, bar, CircleShape),
                    )
                    DayEventCard(
                        event = e,
                        span = Instant.ofEpochMilli(e.start).atZone(ZoneId.systemDefault()).toLocalTime().format(fmt).lowercase(Locale.getDefault()) +
                            " – " + Instant.ofEpochMilli(e.end).atZone(ZoneId.systemDefault()).toLocalTime().format(fmt).lowercase(Locale.getDefault()),
                        bar = bar,
                        modifier = Modifier.offset(y = p.top).padding(start = CARD_X, end = 10.dp).height(p.height),
                    )
                }
            }
        }

        // Now: a red line across the day with a glowing dot that slides down by itself.
        Box(Modifier.offset(y = nowY - 1.dp).padding(start = RAIL_X + 6.dp, end = 10.dp).fillMaxWidth().height(2.dp).background(nowRed.copy(alpha = 0.6f)))
        Box(Modifier.offset(x = RAIL_X - 11.dp, y = nowY - 11.dp).size(22.dp).clip(CircleShape).background(nowRed.copy(alpha = halo)))
        Box(Modifier.offset(x = RAIL_X - 6.dp, y = nowY - 6.dp).size(12.dp).clip(CircleShape).background(nowRed))
        Text(
            "Now " + Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).toLocalTime().format(fmt).lowercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = nowRed,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = (-12).dp, y = nowY - 18.dp).background(c.card, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp),
        )
    }
}

private fun partOfDay(h: Int) = when { h < 12 -> "MORNING"; h < 17 -> "AFTERNOON"; else -> "EVENING" }

private fun freeText(min: Long): String {
    val h = min / 60
    val m = min % 60
    return when {
        h == 0L -> "$m min"
        m == 0L -> "$h h"
        else -> "$h h $m min"
    }
}

/** The dot on the rail: a ring that closes for the next task, a pop into a green tick when done. */
@Composable
private fun TaskDot(done: Boolean, late: Boolean, next: Boolean, progress: Float, color: Color, modifier: Modifier) {
    val c = Tracker.colors
    val pop = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(done) {
        if (!first && done) {
            pop.snapTo(0.3f)
            pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 400f))
        }
        first = false
    }
    Box(modifier.size(26.dp), contentAlignment = Alignment.Center) {
        when {
            done -> Box(
                Modifier.size(20.dp).scale(pop.value).clip(CircleShape).background(c.income),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Check, contentDescription = "Done", tint = Color.White, modifier = Modifier.size(13.dp)) }
            next -> {
                val track = c.line
                Box(
                    Modifier.size(26.dp).drawBehind {
                        val stroke = 3.dp.toPx()
                        drawCircle(c.card, radius = size.minDimension / 2)
                        drawArc(track, 0f, 360f, false, style = Stroke(stroke), topLeft = Offset(stroke / 2, stroke / 2), size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke))
                        drawArc(color, -90f, 360f * progress.coerceIn(0.04f, 1f), false, style = Stroke(stroke, cap = StrokeCap.Round), topLeft = Offset(stroke / 2, stroke / 2), size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke))
                        drawCircle(color, radius = 4.5.dp.toPx())
                    },
                )
            }
            late -> Box(Modifier.size(14.dp).clip(CircleShape).background(c.warning))
            else -> Box(Modifier.size(14.dp).clip(CircleShape).background(c.card).border(3.dp, color, CircleShape))
        }
    }
}

@Composable
private fun DayTaskCard(
    task: TaskEntity,
    time: String,
    sub: String,
    subColor: Color,
    fill: Float,
    highlight: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier,
) {
    val c = Tracker.colors
    val shape = RoundedCornerShape(14.dp)
    val primary = MaterialTheme.colorScheme.primary
    val fillTo by androidx.compose.animation.core.animateFloatAsState(fill, tween(900), label = "fill")
    val fillColor = MaterialTheme.colorScheme.primaryContainer
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .drawBehind { if (fillTo > 0f) drawRect(fillColor, size = androidx.compose.ui.geometry.Size(size.width * fillTo, size.height)) }
            .border(if (highlight) 1.5.dp else 1.dp, if (highlight) primary else c.line, shape)
            .clickable(onClickLabel = "Edit task", onClick = onEdit)
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundCheck(checked = task.done, onToggle = onToggle)
        Column(Modifier.weight(1f)) {
            Text(
                task.text,
                style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None),
                color = if (task.done) c.faint else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (sub.isNotBlank()) {
                Text(sub, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = subColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // The time, small, for anyone who doesn't read the rail.
        Text(time, style = MaterialTheme.typography.labelSmall, color = c.faint)
    }
}

@Composable
private fun DayEventCard(event: PhoneCalendar.Event, span: String, bar: Color, modifier: Modifier) {
    val c = Tracker.colors
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bar.copy(alpha = 0.10f))
            .clickable(onClickLabel = "Open in calendar") { PhoneCalendar.open(context, event) },
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(bar))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(event.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(span, event.location?.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Icon(Icons.Rounded.CalendarMonth, contentDescription = "From your calendar", tint = c.faint, modifier = Modifier.padding(10.dp).size(16.dp))
    }
}
