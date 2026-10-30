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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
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

private val HOUR: Dp = 56.dp
private val LABEL_COL: Dp = 46.dp
private val RAIL_X: Dp = 60.dp
private val CARD_X: Dp = 80.dp
private val MIN_CARD: Dp = 54.dp
private val TALL_CARD: Dp = 76.dp
/** Titles longer than this need two lines on a phone. */
private const val LONG_TITLE = 24
private val CARD_GAP: Dp = 6.dp
private val FOLD: Dp = 34.dp
/** Room above the first hour, so the Now line and label never hit the top edge. */
private val TOP_PAD: Dp = 12.dp

/** A stretch of the day: drawn hour by hour, or folded when nothing is in it. */
private data class Seg(val start: Long, val end: Long, val folded: Boolean)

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
    // Only the hours that have something in them are drawn at full height; a stretch of an hour or
    // more with nothing in it folds into one short "— 3 h free —" strip, so there's no empty scrolling.
    val hr = 3_600_000L
    fun floorH(ms: Long) = dayStart + ((ms - dayStart) / hr) * hr
    fun ceilH(ms: Long) = dayStart + ((ms - dayStart + hr - 1) / hr) * hr
    // Each item keeps as much of the day open as its card is tall, so a card never runs into a
    // folded "free" strip (a two-line card needs about 80 minutes of room, a one-line card about 60).
    fun cardMs(it: DayItem): Long {
        val h = when (it) {
            is DayItem.Task -> if (it.task.text.length > LONG_TITLE) TALL_CARD else MIN_CARD
            is DayItem.Event -> MIN_CARD
        }
        return ((h.value + CARD_GAP.value) / HOUR.value * hr).toLong()
    }
    val wins = (items.map { floorH(it.start) to ceilH(maxOf(it.end, it.start + cardMs(it))) } +
        (floorH(nowMillis) to floorH(nowMillis) + hr)).sortedBy { it.first }
    val merged = ArrayList<Pair<Long, Long>>()
    for (w in wins) {
        val last = merged.lastOrNull()
        if (last != null && w.first <= last.second) merged[merged.lastIndex] = last.first to maxOf(last.second, w.second)
        else merged += w
    }
    val segs = ArrayList<Seg>()
    merged.forEachIndexed { i, w ->
        if (i > 0) segs += Seg(merged[i - 1].second, w.first, folded = true)
        segs += Seg(w.first, w.second, folded = false)
    }
    fun segHeight(sg: Seg): Dp = if (sg.folded) FOLD else HOUR * ((sg.end - sg.start).toFloat() / hr)
    fun yOf(ms: Long): Dp {
        var acc = TOP_PAD
        for (sg in segs) {
            if (ms <= sg.start) return acc
            if (ms < sg.end) return acc + segHeight(sg) * ((ms - sg.start).toFloat() / (sg.end - sg.start))
            acc += segHeight(sg)
        }
        return acc
    }
    val segTops = segs.map { yOf(it.start) }

    // Place the cards: at their real time, pushed down only if they'd overlap the one above.
    val placed = ArrayList<Placed>()
    var floor = 0.dp
    for (it in items) {
        val y = yOf(it.start)
        val natural = when (it) {
            is DayItem.Event -> max(MIN_CARD, yOf(it.end) - y)
            is DayItem.Task -> if (it.task.text.length > LONG_TITLE) TALL_CARD else MIN_CARD
        }
        val top = if (y < floor) floor else y
        placed += Placed(it, top, natural, top + 18.dp)
        floor = top + natural + CARD_GAP
    }
    val totalHeight = max(segs.fold(TOP_PAD) { acc, sg -> acc + segHeight(sg) }, floor) + 8.dp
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
                // Morning / afternoon / evening bands, hour lines; folded stretches get a soft strip.
                segs.forEachIndexed { i, sg ->
                    val top = segTops[i].toPx()
                    if (sg.folded) {
                        drawRect(c.card2, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(size.width, FOLD.toPx()))
                    } else {
                        var t = sg.start
                        while (t < sg.end) {
                            val h = ((t - dayStart) / hr).toInt()
                            val y0 = yOf(t).toPx()
                            // A soft sky in the theme colour: light in the morning, clearest at
                            // midday, deepening towards evening and night.
                            drawRect(
                                Brush.verticalGradient(listOf(sky(h, c.card, primary), sky(h + 1, c.card, primary)), startY = y0, endY = y0 + HOUR.toPx()),
                                topLeft = Offset(0f, y0),
                                size = androidx.compose.ui.geometry.Size(size.width, HOUR.toPx()),
                            )
                            drawLine(c.line, Offset(RAIL_X.toPx() + 10.dp.toPx(), y0), Offset(size.width, y0), strokeWidth = 1f)
                            t += hr
                        }
                    }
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
        // Hour labels for the drawn hours; each folded stretch says how much free time it hides.
        segs.forEachIndexed { i, sg ->
            // Skip the label if a card (pushed down by a busy stretch) still reaches into the strip.
            val covered = placed.any { p -> p.top < segTops[i] + FOLD && p.top + p.height > segTops[i] }
            if (sg.folded) {
              if (!covered) {
                val before = items.filter { it.end <= sg.start }.maxOfOrNull { it.end } ?: sg.start
                val after = items.filter { it.start >= sg.end }.minOfOrNull { it.start } ?: sg.end
                val free = (after - before) / 60_000
                Text(
                    "— ${freeText(free)} free —",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.faint,
                    modifier = Modifier.offset(x = CARD_X + 8.dp, y = segTops[i] + (FOLD - 16.dp) / 2),
                )
              }
            } else {
                var t = sg.start
                while (t < sg.end) {
                    Text(
                        Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalTime().format(hourFmt).lowercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.faint,
                        modifier = Modifier.offset(x = 8.dp, y = yOf(t) + 4.dp).width(LABEL_COL),
                    )
                    t += hr
                }
            }
        }

        // Now: a red line with a glowing dot that slides down by itself. Drawn under the cards, so
        // it never covers a task; the time sits in the hour column on the left (like a phone calendar).
        Box(Modifier.offset(y = nowY - 1.dp).padding(start = RAIL_X, end = 10.dp).fillMaxWidth().height(2.dp).background(nowRed.copy(alpha = 0.6f)))
        // The Now dot is a little sun that glows (from 6 am to 6 pm), and a moon after sunset.
        val hourNow = Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).hour
        SunOrMoon(day = hourNow in 6..17, glow = halo, modifier = Modifier.offset(x = RAIL_X - 19.dp, y = nowY - 19.dp))
        // The time in the left column: "12:44" with a small "am" under it, so it always fits.
        val nowT = Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).toLocalTime()
        val is12 = !is24
        Column(
            Modifier
                .offset(x = 4.dp, y = nowY - if (is12) 15.dp else 8.dp)
                .width(RAIL_X - 22.dp)
                .background(c.card, RoundedCornerShape(5.dp))
                .padding(horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                nowT.format(DateTimeFormatter.ofPattern(if (is12) "h:mm" else "HH:mm", Locale.getDefault())),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = nowRed,
                maxLines = 1,
                softWrap = false,
            )
            if (is12) {
                Text(
                    nowT.format(DateTimeFormatter.ofPattern("a", Locale.getDefault())).lowercase(Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = nowRed,
                    maxLines = 1,
                )
            }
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
                // Long titles get a second line (and a taller card) instead of being cut off.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (sub.isNotBlank()) {
                Text(sub, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = subColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // The time is on the rail (hour labels), so the card gives the full width to the title.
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

/** The sky colour for an hour of the day: the card colour with a touch of the theme colour. */
private fun sky(hour: Int, card: Color, theme: Color): Color {
    val a = when (hour.coerceIn(0, 24)) {
        in 0..5 -> 0.16f
        6 -> 0.12f
        7 -> 0.09f
        8, 9 -> 0.06f
        10, 11 -> 0.035f
        12, 13, 14 -> 0.02f
        15, 16 -> 0.04f
        17 -> 0.07f
        18 -> 0.10f
        19, 20 -> 0.13f
        else -> 0.16f
    }
    return lerp(card, theme, a)
}

/**
 * The "now" on the rail, drawn to look real: by day a sun with a warm glowing core and slowly
 * turning rays; by night a full moon with soft craters and a cool halo.
 */
@Composable
private fun SunOrMoon(day: Boolean, glow: Float, modifier: Modifier) {
    val spin = rememberInfiniteTransition(label = "sun")
    val turn by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = androidx.compose.animation.core.LinearEasing)), label = "turn")
    Box(
        modifier.size(38.dp).drawBehind {
            val ctr = Offset(size.width / 2, size.height / 2)
            val r = 9.dp.toPx()
            if (day) {
                // Warm halo that breathes.
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFFFC93C).copy(alpha = 0.30f + glow * 0.6f), Color(0xFFFFC93C).copy(alpha = 0f)), ctr, size.minDimension / 2),
                    radius = size.minDimension / 2,
                    center = ctr,
                )
                // Twelve tapered rays, turning slowly.
                val rays = 12
                for (i in 0 until rays) {
                    val ang = Math.toRadians((turn + i * 360.0 / rays)).toFloat()
                    val inner = r + 2.dp.toPx()
                    val outer = r + (if (i % 2 == 0) 7.dp else 5.dp).toPx()
                    drawLine(
                        Color(0xFFFFB020),
                        Offset(ctr.x + kotlin.math.cos(ang) * inner, ctr.y + kotlin.math.sin(ang) * inner),
                        Offset(ctr.x + kotlin.math.cos(ang) * outer, ctr.y + kotlin.math.sin(ang) * outer),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                // The disc: bright centre, deep orange edge.
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFFFF6C2), Color(0xFFFFD34D), Color(0xFFFF9F1C)), Offset(ctr.x - r * 0.3f, ctr.y - r * 0.3f), r * 1.4f),
                    radius = r,
                    center = ctr,
                )
            } else {
                // Cool halo.
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFB8C4F0).copy(alpha = 0.25f + glow * 0.5f), Color(0xFFB8C4F0).copy(alpha = 0f)), ctr, size.minDimension / 2),
                    radius = size.minDimension / 2,
                    center = ctr,
                )
                // The moon: pale disc, lit from the top-left, shaded at the bottom-right.
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFFDFDF7), Color(0xFFE6E4DA), Color(0xFFBDBAB0)), Offset(ctr.x - r * 0.35f, ctr.y - r * 0.35f), r * 1.6f),
                    radius = r,
                    center = ctr,
                )
                // A few soft craters.
                val crater = Color(0xFF9E9B92).copy(alpha = 0.35f)
                drawCircle(crater, radius = r * 0.28f, center = Offset(ctr.x + r * 0.25f, ctr.y - r * 0.15f))
                drawCircle(crater, radius = r * 0.18f, center = Offset(ctr.x - r * 0.35f, ctr.y + r * 0.35f))
                drawCircle(crater, radius = r * 0.12f, center = Offset(ctr.x - r * 0.1f, ctr.y - r * 0.5f))
                drawCircle(crater, radius = r * 0.10f, center = Offset(ctr.x + r * 0.45f, ctr.y + r * 0.45f))
            }
        },
    )
}
