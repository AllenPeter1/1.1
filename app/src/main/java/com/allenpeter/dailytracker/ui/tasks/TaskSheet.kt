package com.allenpeter.dailytracker.ui.tasks

import android.Manifest
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.text.style.TextDecoration
import com.allenpeter.dailytracker.domain.Checklist
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.ReminderTimes
import com.allenpeter.dailytracker.domain.Repeat
import com.allenpeter.dailytracker.reminders.Notifications
import com.allenpeter.dailytracker.ui.components.ChoiceDialog
import com.allenpeter.dailytracker.ui.components.DatePickerSheet
import com.allenpeter.dailytracker.ui.components.PrimaryButton
import com.allenpeter.dailytracker.ui.components.TimePickerSheet
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalDate
import java.time.LocalTime

const val MAX_TASK_LENGTH = 200
const val MAX_NOTES_LENGTH = 2000

/** Lists offered on every task, before the user's own. */
val DEFAULT_LISTS = listOf("Personal", "Work", "Home", "Shopping")

/**
 * Bottom sheet to create or edit a task: text, when it's due (Today / Tomorrow / a date / none),
 * a reminder time, how it repeats, and whether it's important.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskSheet(
    initial: TaskEntity?,
    defaultDay: LocalDate?,
    onDismiss: () -> Unit,
    onSave: (TaskEntity) -> Unit,
    onDelete: (() -> Unit)? = null,
    knownLists: List<String> = emptyList(),
) {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }
    val key = initial?.id ?: -1L
    var text by rememberSaveable(key) { mutableStateOf(initial?.text ?: "") }
    var epochDay by rememberSaveable(key) {
        mutableStateOf(if (initial != null) initial.epochDay else (defaultDay ?: today).toEpochDay())
    }
    var remindMinutes by rememberSaveable(key) {
        mutableStateOf(initial?.remindAt?.let { ReminderTimes.fromMillis(it).toLocalTime() }?.let { it.hour * 60 + it.minute })
    }
    // Kept as its stored text ("WEEKLY", "DAYS:1,5", "DATES:20,26") so it survives rotation.
    var repeatRaw by rememberSaveable(key) { mutableStateOf(com.allenpeter.dailytracker.domain.RepeatRule.parse(initial?.repeatRule).encode()) }
    val repeat = com.allenpeter.dailytracker.domain.RepeatRule.parse(repeatRaw)
    var important by rememberSaveable(key) { mutableStateOf(initial?.important ?: false) }
    var notes by rememberSaveable(key) { mutableStateOf(initial?.notes ?: "") }
    /** Checklist kept encoded (one String) so it survives rotation. */
    var checklistRaw by rememberSaveable(key) { mutableStateOf(initial?.checklist ?: "") }
    var listName by rememberSaveable(key) { mutableStateOf(initial?.listName) }
    var newStep by rememberSaveable(key) { mutableStateOf("") }
    var newListOpen by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(SheetPicker.NONE) }
    var notificationsBlocked by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = com.allenpeter.dailytracker.ui.rememberHaptics()
    val focus = remember { FocusRequester() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsBlocked = !granted
        picker = SheetPicker.TIME
    }
    LaunchedEffect(Unit) { if (initial == null) runCatching { focus.requestFocus() } }

    fun askForReminder() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifications.canPost(context)) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            notificationsBlocked = !Notifications.canPost(context)
            picker = SheetPicker.TIME
        }
    }

    fun save() {
        if (text.isBlank()) return
        haptic.success()
        val minutes = remindMinutes
        // "Every Mon & Fri" set on a Wednesday starts on the next chosen day.
        val day = (epochDay ?: if (minutes != null || repeat.repeats) today.toEpochDay() else null)
            ?.let { repeat.firstOnOrAfter(LocalDate.ofEpochDay(it)).toEpochDay() }
        val remindAt = if (minutes != null && day != null) {
            ReminderTimes.toMillis(LocalDate.ofEpochDay(day).atTime(minutes / 60, minutes % 60))
        } else {
            null
        }
        val base = initial ?: TaskEntity(text = "", epochDay = null)
        onSave(
            base.copy(
                text = text.trim(),
                epochDay = day,
                remindAt = remindAt,
                repeatRule = repeat.encode(),
                important = important,
                notes = notes.trim().ifBlank { null },
                checklist = Checklist.encode(
                    Checklist.parse(checklistRaw) + listOfNotNull(newStep.trim().takeIf { it.isNotEmpty() }?.let { Checklist.Item(it, false) }),
                ),
                listName = listName?.trim()?.ifBlank { null },
            ),
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Tracker.colors.card,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (initial == null) "New task" else "Edit task",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete task", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_TASK_LENGTH) },
                label = { Text("What needs doing?") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )

            Text("When", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val t = today.toEpochDay()
                OptionChip("Today", epochDay == t) { epochDay = t }
                OptionChip("Tomorrow", epochDay == t + 1) { epochDay = t + 1 }
                val custom = epochDay != null && epochDay != t && epochDay != t + 1
                OptionChip(
                    if (custom) Dates.shortBadge(LocalDate.ofEpochDay(epochDay!!), today) else "Pick a date",
                    custom,
                    icon = Icons.Rounded.CalendarMonth,
                ) { picker = SheetPicker.DATE }
                OptionChip("No date", epochDay == null && remindMinutes == null) {
                    epochDay = null
                    remindMinutes = null
                }
            }

            Text("Extras", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val minutes = remindMinutes
                if (minutes == null) {
                    OptionChip("Reminder", false, icon = Icons.Rounded.NotificationsNone) { askForReminder() }
                } else {
                    val label = ReminderTimes.timeLabel(LocalTime.of(minutes / 60, minutes % 60), DateFormat.is24HourFormat(context))
                    OptionChip(label, true, icon = Icons.Rounded.NotificationsActive, onClear = { remindMinutes = null }) {
                        askForReminder()
                    }
                }
                OptionChip(
                    if (!repeat.repeats) "Repeat" else repeat.label,
                    repeat.repeats,
                    icon = Icons.Rounded.Repeat,
                ) { picker = SheetPicker.REPEAT }
                OptionChip(
                    "Important",
                    important,
                    icon = if (important) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                ) { important = !important }
            }
            // ---- List ----
            Text("List", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = (DEFAULT_LISTS + knownLists + listOfNotNull(listName)).distinctBy { it.lowercase() }
                OptionChip("None", listName == null) { listName = null }
                all.forEach { l ->
                    OptionChip(l, listName.equals(l, ignoreCase = true), icon = Icons.AutoMirrored.Rounded.Label) {
                        listName = if (listName.equals(l, ignoreCase = true)) null else l
                    }
                }
                OptionChip("New list", false, icon = Icons.Rounded.Add) { newListOpen = true }
            }

            // ---- Checklist ----
            val steps = Checklist.parse(checklistRaw)
            Text(
                if (steps.isEmpty()) "Checklist" else "Checklist · ${steps.count { it.done }}/${steps.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            steps.forEachIndexed { i, step ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        haptic.tick()
                        checklistRaw = Checklist.encode(steps.mapIndexed { j, it -> if (j == i) it.copy(done = !it.done) else it }) ?: ""
                    }) {
                        Icon(
                            if (step.done) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                            contentDescription = if (step.done) "Mark not done" else "Mark done",
                            tint = if (step.done) MaterialTheme.colorScheme.primary else Tracker.colors.faint,
                        )
                    }
                    Text(
                        step.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            textDecoration = if (step.done) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                        color = if (step.done) Tracker.colors.faint else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { checklistRaw = Checklist.encode(steps.filterIndexed { j, _ -> j != i }) ?: "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove step", tint = Tracker.colors.faint, modifier = Modifier.size(18.dp))
                    }
                }
            }
            fun addStep() {
                val t = newStep.trim()
                if (t.isEmpty()) return
                checklistRaw = Checklist.encode(steps + Checklist.Item(t.take(120), false)) ?: ""
                newStep = ""
            }
            OutlinedTextField(
                value = newStep,
                onValueChange = { newStep = it.take(120) },
                placeholder = { Text("Add a step") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                trailingIcon = if (newStep.isNotBlank()) {
                    { TextButton(onClick = { addStep() }) { Text("Add") } }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { addStep() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            )

            // ---- Notes ----
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it.take(MAX_NOTES_LENGTH) },
                label = { Text("Notes") },
                minLines = 2,
                maxLines = 6,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            )

            if (remindMinutes != null && notificationsBlocked) {
                Text(
                    "Notifications are off for Daysum, so this reminder can't ring. Turn them on in your phone's settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (repeat.repeats) {
                Text(
                    "When you tick it off, it moves to the next date instead of disappearing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PrimaryButton(
                text = if (initial == null) "Add task" else "Save changes",
                onClick = { save() },
                enabled = text.isNotBlank(),
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    if (newListOpen) {
        var name by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newListOpen = false },
            title = { Text("New list") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    placeholder = { Text("e.g. Gym, Kids, Office") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    shape = RoundedCornerShape(14.dp),
                )
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    listName = name.trim().replaceFirstChar { it.uppercase() }
                    newListOpen = false
                }) { Text("Use") }
            },
            dismissButton = { TextButton(onClick = { newListOpen = false }) { Text("Cancel") } },
        )
    }

    when (picker) {
        SheetPicker.DATE -> DatePickerSheet(
            initial = epochDay?.let(LocalDate::ofEpochDay) ?: today,
            allowFuture = true,
            onDismiss = { picker = SheetPicker.NONE },
            onPicked = {
                epochDay = it.toEpochDay()
                picker = SheetPicker.NONE
            },
        )
        SheetPicker.TIME -> TimePickerSheet(
            initial = remindMinutes?.let { LocalTime.of(it / 60, it % 60) } ?: LocalTime.of(9, 0),
            onDismiss = { picker = SheetPicker.NONE },
            onPicked = {
                remindMinutes = it.hour * 60 + it.minute
                if (epochDay == null) epochDay = today.toEpochDay()
                // Android 14+ only rings at the exact minute if the user allows "Alarms & reminders".
                picker = if (com.allenpeter.dailytracker.reminders.ReminderScheduler(context).canUseExactTiming()) {
                    SheetPicker.NONE
                } else {
                    SheetPicker.EXACT
                }
            },
            extraAction = if (remindMinutes != null) {
                {
                    TextButton(onClick = {
                        remindMinutes = null
                        picker = SheetPicker.NONE
                    }) { Text("Remove") }
                }
            } else {
                null
            },
        )
        SheetPicker.REPEAT -> RepeatDialog(
            current = repeat,
            start = epochDay?.let(LocalDate::ofEpochDay) ?: today,
            onDismiss = { picker = SheetPicker.NONE },
            onPick = {
                repeatRaw = it.encode()
                if (it.repeats && epochDay == null) epochDay = today.toEpochDay()
                picker = SheetPicker.NONE
            },
        )
        SheetPicker.EXACT -> androidx.compose.material3.AlertDialog(
            onDismissRequest = { picker = SheetPicker.NONE },
            title = { Text("Ring on time?") },
            text = {
                Text(
                    "Your phone only lets reminders ring at the exact minute if you allow " +
                        "\"Alarms & reminders\" for Daysum. Without it, Android may deliver them late.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    picker = SheetPicker.NONE
                    runCatching {
                        context.startActivity(
                            android.content.Intent(
                                android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                android.net.Uri.parse("package:" + context.packageName),
                            ),
                        )
                    }
                }) { Text("Allow") }
            },
            dismissButton = { TextButton(onClick = { picker = SheetPicker.NONE }) { Text("Not now") } },
        )
        SheetPicker.NONE -> Unit
    }
}

private enum class SheetPicker { NONE, DATE, TIME, REPEAT, EXACT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClear: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (icon != null) {
            { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        },
        trailingIcon = if (onClear != null) {
            {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Remove",
                    modifier = Modifier.size(18.dp).clickable(onClick = onClear),
                )
            }
        } else {
            null
        },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
        ),
    )
}
