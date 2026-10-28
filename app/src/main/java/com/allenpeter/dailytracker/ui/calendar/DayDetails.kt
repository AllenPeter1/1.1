package com.allenpeter.dailytracker.ui.calendar

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.PhoneCalendar
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Countdown
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.Payment
import com.allenpeter.dailytracker.domain.ReminderTimes
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.components.CategoryAvatar
import com.allenpeter.dailytracker.ui.components.Chip
import com.allenpeter.dailytracker.ui.components.signedAmount
import com.allenpeter.dailytracker.ui.tasks.RoundCheck
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.Instant
import java.time.ZoneId

/*
 * The selected day under the calendar (Month or Week, the same):
 *   three small tiles — To do · Done · Money
 *   "Schedule": events and tasks in one white card, time on the left; done ones at the bottom
 *   "Money": the day's entries in one white card, with the net at the top
 */

/** To do · Done · Money (−spent / +in). */
@Composable
internal fun DaySummaryTiles(toDo: Int, done: Int, spentCents: Long, inCents: Long, currency: String) {
    val c = Tracker.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile("To do", Modifier.weight(1f)) {
            Text("$toDo", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold))
        }
        Tile("Done", Modifier.weight(1f)) {
            Text("$done", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold), color = c.income)
        }
        Tile("Money", Modifier.weight(1.5f)) {
            if (spentCents == 0L && inCents == 0L) {
                Text("—", style = MaterialTheme.typography.headlineSmall, color = c.faint)
            } else {
                if (spentCents > 0) Text("−" + Money.format(spentCents, currency), style = NumberStyles.small.copy(fontWeight = FontWeight.ExtraBold), color = c.expense, maxLines = 1)
                if (inCents > 0) Text("+" + Money.format(inCents, currency), style = NumberStyles.small.copy(fontWeight = FontWeight.ExtraBold), color = c.income, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Tile(label: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Tracker.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(c.card)
            .border(1.dp, c.line, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

/** "Schedule        3" — a section title with something on the right. */
@Composable
internal fun SectionHeader(title: String, right: String? = null, rightColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (right != null) {
            Text(
                right,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (rightColor == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else rightColor,
            )
        }
    }
}

/** One white card holding several rows, with thin lines between them. */
@Composable
internal fun GroupCard(rows: List<@Composable () -> Unit>) {
    val c = Tracker.colors
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(c.card).border(1.dp, c.line, shape)) {
        rows.forEachIndexed { i, row ->
            row()
            if (i < rows.lastIndex) HorizontalDivider(Modifier.padding(start = 14.dp), color = c.line)
        }
    }
}

/** A task in the Schedule card: time | colour bar | tick | title, countdown and tag. */
@Composable
internal fun ScheduleTaskRow(task: TaskEntity, onToggle: () -> Unit, onEdit: () -> Unit) {
    val c = Tracker.colors
    val context = LocalContext.current
    val is24 = remember { DateFormat.is24HourFormat(context) }
    val time = task.remindAt?.let { ReminderTimes.timeLabel(ReminderTimes.fromMillis(it).toLocalTime(), is24) } ?: "Anytime"
    val now = System.currentTimeMillis()
    val count = if (task.done) null else Countdown.late(task.remindAt, task.epochDay, false, now) ?: Countdown.of(task.remindAt, task.epochDay, false, now)
    val bar = if (task.important && !task.done) c.warning else MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(onClickLabel = "Edit task", onClick = onEdit)
            .padding(start = 14.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimeCell(time, faded = task.done)
        Box(Modifier.padding(vertical = 8.dp).width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(if (task.done) bar.copy(alpha = 0.35f) else bar))
        RoundCheck(checked = task.done, onToggle = onToggle)
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                task.text,
                style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None),
                color = if (task.done) c.faint else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val tag = task.listName
            if (count != null || tag != null) {
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (count != null) {
                        Chip(
                            count.text,
                            if (count.soon) c.warning else MaterialTheme.colorScheme.primary,
                            if (count.soon) c.warning.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer,
                            icon = Icons.Rounded.Timer,
                        )
                    }
                    if (tag != null) Chip(tag, MaterialTheme.colorScheme.onSurfaceVariant, c.card2)
                }
            }
        }
    }
}

/** A phone-calendar event in the Schedule card, with its own colour bar. */
@Composable
internal fun ScheduleEventRow(e: PhoneCalendar.Event) {
    val c = Tracker.colors
    val context = LocalContext.current
    val is24 = remember { DateFormat.is24HourFormat(context) }
    val zone = ZoneId.systemDefault()
    val time = if (e.allDay) "All day" else ReminderTimes.timeLabel(Instant.ofEpochMilli(e.start).atZone(zone).toLocalTime(), is24)
    val bar = if (e.color != 0) Color(e.color) else MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(onClickLabel = "Open in calendar") { PhoneCalendar.open(context, e) }
            .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimeCell(time, faded = false)
        Box(Modifier.padding(vertical = 8.dp).width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(bar))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(e.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            e.location?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        Icon(Icons.Rounded.CalendarMonth, contentDescription = "From your calendar", tint = c.faint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun TimeCell(time: String, faded: Boolean) {
    Text(
        time,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = if (faded) Tracker.colors.faint else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = Modifier.width(70.dp),
    )
}

/** A money entry in the Money card: icon, category, "Card · 1:05 pm", amount. */
@Composable
internal fun MoneyRow(tx: TxEntity, currencyCode: String, onOpen: () -> Unit) {
    val context = LocalContext.current
    val is24 = remember { DateFormat.is24HourFormat(context) }
    val type = TxType.fromName(tx.type)
    val cat = Categories.find(type, tx.category)
    val (amount, color) = signedAmount(type, tx.amountCents, tx.currency ?: currencyCode)
    val time = ReminderTimes.timeLabel(Instant.ofEpochMilli(tx.createdAt).atZone(ZoneId.systemDefault()).toLocalTime(), is24)
    val sub = listOfNotNull(
        tx.note.takeIf { it.isNotBlank() },
        Payment.fromName(tx.payment).takeIf { it != Payment.UNSET }?.label,
        time,
    ).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Edit entry", onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(cat, size = 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(cat.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(amount, style = NumberStyles.amount, color = color)
    }
}
