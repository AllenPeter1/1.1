package com.allenpeter.dailytracker.ui.tasks

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.ReminderTimes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A finished task, kept simple: when it was created sits on the left ("Added 19 Oct"),
 * and the card holds the title, "Done today · 4:52 pm" and its tag.
 */
@Composable
fun DoneRow(
    task: TaskEntity,
    today: LocalDate,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    /** False when the row above was added the same day, so each date shows once. */
    showAdded: Boolean = true,
) {
    val context = LocalContext.current
    val is24 = DateFormat.is24HourFormat(context)
    val zone = ZoneId.systemDefault()
    val created = if (task.createdAt > 0) Instant.ofEpochMilli(task.createdAt).atZone(zone) else null
    val doneAt = task.doneAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
    val doneLabel = doneLabelOf(task, today, is24)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (created == null || !showAdded) {
            // Keep the cards lined up under the date shown above.
            androidx.compose.foundation.layout.Spacer(Modifier.width(CREATED_COL))
        } else {
            val day = Dates.shortBadge(created.toLocalDate(), today)
            Column(
                Modifier
                    .width(CREATED_COL)
                    .padding(end = 6.dp)
                    .semantics { contentDescription = "Added $day" },
            ) {
                Text("Added", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    day,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }
        TaskRow(
            task = task,
            today = today,
            onToggle = onToggle,
            onEdit = onEdit,
            onDelete = onDelete,
            modifier = Modifier.weight(1f),
            showDate = false,
            compactDone = true,
            doneLabel = doneLabel,
            // The time it was added sits on the card's right; the date is on the left.
            trailingNote = created?.let { ReminderTimes.timeLabel(it.toLocalTime(), is24) },
            // The gap between added and done.
            tookLabel = com.allenpeter.dailytracker.domain.DoneInfo.of(
                task.createdAt, task.doneAt, task.remindAt, task.epochDay, System.currentTimeMillis(),
            ).took,
        )
    }
}

private val CREATED_COL = 76.dp

/** Ids of the done tasks whose added date differs from the row above: only those show the date. */
fun firstOfAddedDay(tasks: List<TaskEntity>): Set<Long> {
    val zone = ZoneId.systemDefault()
    var last: LocalDate? = null
    val out = HashSet<Long>()
    for (t in tasks) {
        val day = Instant.ofEpochMilli(t.createdAt).atZone(zone).toLocalDate()
        if (day != last) out += t.id
        last = day
    }
    return out
}

/** "Done 4:30 pm" today, "Done yesterday, 6:15 pm", "Done 25 Oct, 3:05 pm"; just "Done" if the time isn't known. */
fun doneLabelOf(task: TaskEntity, today: LocalDate, is24: Boolean): String {
    val at = task.doneAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) } ?: return "Done"
    val time = ReminderTimes.timeLabel(at.toLocalTime(), is24)
    val day = at.toLocalDate()
    return if (day == today) "Done $time"
    else "Done " + Dates.shortBadge(day, today).replaceFirstChar { it.lowercase() } + ", " + time
}
