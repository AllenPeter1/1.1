package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.material.icons.rounded.Timer
import androidx.compose.ui.draw.drawBehind
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import com.allenpeter.dailytracker.domain.Checklist
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.ReminderTimes
import com.allenpeter.dailytracker.domain.Repeat
import com.allenpeter.dailytracker.ui.components.Chip
import com.allenpeter.dailytracker.ui.components.SwipeToDelete
import com.allenpeter.dailytracker.ui.rememberHaptics
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalDate

/** Round tick box: an empty ring that fills with the accent colour and a check when done. */
@Composable
fun RoundCheck(checked: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = rememberHaptics()
    val fill by animateColorAsState(if (checked) MaterialTheme.colorScheme.primary else Color.Transparent, tween(180), label = "check")
    Box(
        modifier
            .size(44.dp)
            .toggleable(value = checked, role = Role.Checkbox) {
                if (checked) haptic.tick() else haptic.success()
                onToggle()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(fill)
                .then(if (checked) Modifier else Modifier.border(2.dp, Tracker.colors.faint, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
        }
    }
}

/**
 * One task as a card: tick box, text, and small chips for due date (red when overdue),
 * reminder time, repeat and importance. Tap to edit, swipe left to delete.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskRow(
    task: TaskEntity,
    today: LocalDate,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    showDate: Boolean = true,
    /** "in 14 min" pill for a task still to come; [Countdown.Info.fill] tints the card during its last hour. */
    countdown: com.allenpeter.dailytracker.domain.Countdown.Info? = null,
    /** Only the next task's card fills up, so the eye goes straight to it. */
    fillCard: Boolean = false,
    /** For a finished task: "Done 2:41 pm · Added 24 Oct · Took 3 days · On time". */
    doneInfo: com.allenpeter.dailytracker.domain.DoneInfo.Info? = null,
    /** On Home, a finished task shows just "Done 4:30 pm" and its tag; the Done tab shows the full story. */
    compactDone: Boolean = false,
    /** "Done today · 4:52 pm" on a finished task, shown first, before its tag. */
    doneLabel: String? = null,
    /** Small grey text at the card's right edge, e.g. the time the task was added. */
    trailingNote: String? = null,
    /** "Took 7 h 37 min": how long from added to done. */
    tookLabel: String? = null,
) {
    val colors = Tracker.colors
    val context = LocalContext.current
    val shape = RoundedCornerShape(18.dp)
    val fillTarget = if (fillCard && !task.done) countdown?.fill ?: 0f else 0f
    val fill by androidx.compose.animation.core.animateFloatAsState(fillTarget, androidx.compose.animation.core.tween(900), label = "fill")
    val fillColor = if (countdown?.soon == true) colors.warning.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primaryContainer
    SwipeToDelete(onDelete = onDelete, shape = shape, modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.card)
                // The next task's card slowly fills from the left during its last hour.
                .drawBehind { if (fill > 0f) drawRect(fillColor, size = androidx.compose.ui.geometry.Size(size.width * fill, size.height)) }
                .border(1.dp, colors.line, shape)
                .clickable(onClickLabel = "Edit task", onClick = onEdit)
                .padding(start = 4.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundCheck(checked = task.done, onToggle = onToggle)
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(
                    task.text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    color = if (task.done) colors.faint else MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val day = task.epochDay?.let(LocalDate::ofEpochDay)
                val repeat = com.allenpeter.dailytracker.domain.RepeatRule.parse(task.repeatRule)
                val remind = task.remindAt
                val steps = Checklist.progress(task.checklist)
                val list = task.listName
                val hasNotes = !task.notes.isNullOrBlank()
                val hasMeta = (showDate && day != null) || remind != null || repeat.repeats || countdown != null ||
                    steps != null || list != null || hasNotes
                if (task.done && (doneInfo != null || list != null || doneLabel != null || tookLabel != null)) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (doneLabel != null) {
                            Chip(doneLabel, colors.income, colors.income.copy(alpha = 0.12f), icon = Icons.Rounded.Check)
                        } else if (doneInfo != null) {
                            Chip(doneInfo.done, colors.income, colors.income.copy(alpha = 0.12f), icon = Icons.Rounded.Check)
                        }
                        if (tookLabel != null) {
                            Chip(tookLabel, MaterialTheme.colorScheme.onSurfaceVariant, colors.card2, icon = Icons.Rounded.Timer)
                        }
                        // The tag stays visible after the task is ticked off.
                        if (list != null) {
                            Chip(list, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, icon = Icons.AutoMirrored.Rounded.Label)
                        }
                        if (doneInfo != null && !compactDone) {
                            Chip(doneInfo.added, MaterialTheme.colorScheme.onSurfaceVariant, colors.card2)
                            doneInfo.took?.let { Chip(it, MaterialTheme.colorScheme.onSurfaceVariant, colors.card2, icon = Icons.Rounded.Timer) }
                            doneInfo.late?.let {
                                if (doneInfo.onTime) Chip(it, colors.income, colors.income.copy(alpha = 0.12f))
                                else Chip(it, colors.warning, colors.warning.copy(alpha = 0.14f))
                            }
                        }
                    }
                }
                if (hasMeta && !task.done) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (showDate && day != null) {
                            val overdue = day.isBefore(today)
                            when {
                                overdue -> Chip("Overdue · " + Dates.shortBadge(day, today), colors.expense, colors.expenseSoft)
                                day == today -> Chip("Today", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                                else -> Chip(Dates.shortBadge(day, today), MaterialTheme.colorScheme.onSurfaceVariant, colors.card2)
                            }
                        }
                        if (remind != null) {
                            val time = ReminderTimes.fromMillis(remind).toLocalTime()
                            Chip(
                                ReminderTimes.timeLabel(time, DateFormat.is24HourFormat(context)),
                                MaterialTheme.colorScheme.onSurfaceVariant,
                                colors.card2,
                                icon = Icons.Rounded.NotificationsActive,
                            )
                        }
                        if (countdown != null) {
                            Chip(
                                countdown.text,
                                if (countdown.soon) colors.warning else MaterialTheme.colorScheme.primary,
                                if (countdown.soon) colors.warning.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer,
                                icon = Icons.Rounded.Timer,
                            )
                        }
                        if (repeat.repeats) {
                            Chip(repeat.chip, MaterialTheme.colorScheme.onSurfaceVariant, colors.card2, icon = Icons.Rounded.Repeat)
                        }
                        if (steps != null) {
                            Chip(steps, MaterialTheme.colorScheme.onSurfaceVariant, colors.card2, icon = Icons.Rounded.Checklist)
                        }
                        if (list != null) {
                            Chip(list, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, icon = Icons.AutoMirrored.Rounded.Label)
                        }
                        if (hasNotes) {
                            Chip("Note", MaterialTheme.colorScheme.onSurfaceVariant, colors.card2, icon = Icons.Rounded.Description)
                        }
                    }
                }
            }
            if (trailingNote != null) {
                Spacer(Modifier.width(8.dp))
                Text(trailingNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (task.important && !task.done) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.Star, contentDescription = "Important", tint = colors.warning, modifier = Modifier.size(20.dp))
            }
        }
    }
}
