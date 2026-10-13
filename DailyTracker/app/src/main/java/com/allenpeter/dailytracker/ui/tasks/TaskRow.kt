package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.ui.components.DatePickerSheet
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalDate

/**
 * One task: checkbox, text (green with ✓ when done), date badge (red when overdue).
 * Tap to edit, swipe left to delete. Completing a task gives the row a short green pulse.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskRow(
    task: TaskEntity,
    today: LocalDate,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    showDate: Boolean = true,
) {
    val colors = Tracker.colors
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val flash = remember { Animatable(0f) }
    var previousDone by remember { mutableStateOf(task.done) }
    LaunchedEffect(task.done) {
        if (task.done && !previousDone) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(700))
        }
        previousDone = task.done
    }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        },
        positionalThreshold = { distance -> distance * 0.4f },
    )
    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier.semantics {
            customActions = listOf(CustomAccessibilityAction("Delete") { onDelete(); true })
        },
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.income.copy(alpha = 0.22f * flash.value).compositeOver(surface))
                .clickable(onClickLabel = "Edit task", onClick = onEdit)
                .padding(start = 4.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = task.done,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.tertiary),
            )
            Text(
                task.text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (task.done) colors.success else MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (task.done) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colors.success,
                    modifier = Modifier.padding(start = 6.dp).size(16.dp),
                )
            }
            val day = task.epochDay?.let(LocalDate::ofEpochDay)
            if (showDate && day != null) {
                val overdue = !task.done && day.isBefore(today)
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (overdue) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        Dates.shortBadge(day, today),
                        style = NumberStyles.label,
                        color = if (overdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

/** Edit a task's text and due date, or delete it. */
@Composable
fun TaskEditDialog(
    task: TaskEntity,
    onDismiss: () -> Unit,
    onSave: (TaskEntity) -> Unit,
    onDelete: () -> Unit,
) {
    var text by rememberSaveable(task.id) { mutableStateOf(task.text) }
    var epochDay by rememberSaveable(task.id) { mutableStateOf(task.epochDay) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    val today = remember { LocalDate.now() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(MAX_TASK_LENGTH) },
                    label = { Text("Task") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssistChip(
                        onClick = { pickDate = true },
                        label = { Text(epochDay?.let { Dates.shortBadge(LocalDate.ofEpochDay(it), today) } ?: "No date") },
                        leadingIcon = {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                        },
                    )
                    if (epochDay != null) {
                        TextButton(onClick = { epochDay = null }) { Text("Remove date") }
                    }
                }
                TextButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete task", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = { onSave(task.copy(text = text.trim(), epochDay = epochDay)) },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (pickDate) {
        DatePickerSheet(
            initial = epochDay?.let(LocalDate::ofEpochDay) ?: today,
            allowFuture = true,
            onDismiss = { pickDate = false },
            onPicked = {
                epochDay = it.toEpochDay()
                pickDate = false
            },
        )
    }
}

const val MAX_TASK_LENGTH = 200

/** Thin rounded progress bar in the V1 gradient. */
@Composable
fun GradientProgress(fraction: Float, modifier: Modifier = Modifier) {
    val gradient = Tracker.colors.gradient
    Box(
        modifier
            .height(6.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.extraLarge),
    ) {
        if (fraction > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(6.dp)
                    .background(gradient, MaterialTheme.shapes.extraLarge),
            )
        }
    }
}
