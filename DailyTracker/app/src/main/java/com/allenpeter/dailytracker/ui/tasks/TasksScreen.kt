package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.MotivationTier
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.DatePickerSheet
import com.allenpeter.dailytracker.ui.components.EmptyState
import com.allenpeter.dailytracker.ui.components.GreetingHeader
import com.allenpeter.dailytracker.ui.components.SectionCard
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalDate

@Composable
fun TasksScreen(focusAddField: Boolean, onFocusHandled: () -> Unit) {
    val vm = appViewModel { c, _ -> TasksViewModel(c.repository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    var editing by remember { mutableStateOf<TaskEntity?>(null) }

    LifecycleResumeEffect(Unit) {
        vm.refreshDate()
        onPauseOrDispose { }
    }

    fun deleteWithUndo(task: TaskEntity) {
        vm.delete(task)
        messenger.show("Task deleted", "Undo") { vm.restore(listOf(task)) }
    }

    Scaffold(snackbarHost = { SnackbarHost(messenger.host) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item(key = "header") { GreetingHeader() }
            item(key = "card") {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    title = "Task list",
                    hint = "Everything that needs doing.",
                ) {
                    MotivationBanner(state.tier, state.message)
                    AddTaskRow(
                        requestFocus = focusAddField,
                        onFocusHandled = onFocusHandled,
                        onAdd = { text, date -> vm.add(text, date) },
                    )
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(TaskFilter.entries, key = { it.name }) { f ->
                            FilterChip(selected = state.filter == f, onClick = { vm.setFilter(f) }, label = { Text(f.label) })
                        }
                    }
                    if (state.total > 0 && state.filter != TaskFilter.DONE) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GradientProgress(state.done.toFloat() / state.total, Modifier.weight(1f))
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "${state.done} of ${state.total} done",
                                style = NumberStyles.amountSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (state.anyCompleted) {
                        TextButton(
                            onClick = {
                                vm.clearCompleted { removed ->
                                    if (removed.isNotEmpty()) {
                                        messenger.show(
                                            "Cleared ${removed.size} completed ${if (removed.size == 1) "task" else "tasks"}",
                                            "Undo",
                                        ) { vm.restore(removed) }
                                    }
                                }
                            },
                            modifier = Modifier.align(Alignment.End),
                        ) { Text("Clear completed") }
                    }
                }
            }

            if (!state.loading && state.tasks.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Rounded.TaskAlt,
                        title = when (state.filter) {
                            TaskFilter.ALL -> "Nothing here yet"
                            TaskFilter.TODAY -> "Nothing due today"
                            TaskFilter.UPCOMING -> "Nothing upcoming"
                            TaskFilter.DONE -> "No completed tasks"
                        },
                        message = if (state.filter == TaskFilter.DONE) "Tick a task and it will show up here."
                        else "Add your first task above and press Enter.",
                    )
                }
            } else {
                items(state.tasks, key = { it.id }) { task ->
                    Column(Modifier.animateItem().padding(horizontal = 12.dp)) {
                        TaskRow(
                            task = task,
                            today = state.today,
                            onToggle = { vm.toggle(task) },
                            onEdit = { editing = task },
                            onDelete = { deleteWithUndo(task) },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }

    editing?.let { task ->
        TaskEditDialog(
            task = task,
            onDismiss = { editing = null },
            onSave = {
                vm.update(it)
                editing = null
            },
            onDelete = {
                editing = null
                deleteWithUndo(task)
            },
        )
    }
}

@Composable
private fun MotivationBanner(tier: MotivationTier?, message: String) {
    AnimatedVisibility(visible = tier != null) {
        val colors = Tracker.colors
        val all = tier == MotivationTier.ALL
        val progress = tier == MotivationTier.SOME || tier == MotivationTier.HALF
        val content by animateColorAsState(
            when {
                all -> Color.White
                progress -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            label = "motivation",
        )
        val shape = MaterialTheme.shapes.small
        val base = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .clip(shape)
        val background = when {
            all -> base.background(colors.gradient)
            progress -> base.background(MaterialTheme.colorScheme.primaryContainer)
            else -> base.background(MaterialTheme.colorScheme.surfaceContainerHigh)
        }
        Row(
            modifier = background
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(20.dp).clip(CircleShape).background(content.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = content, modifier = Modifier.size(13.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = content)
        }
    }
}

@Composable
private fun AddTaskRow(
    requestFocus: Boolean,
    onFocusHandled: () -> Unit,
    onAdd: (String, LocalDate) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var epochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val today = LocalDate.now()

    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            runCatching { focus.requestFocus() }
            onFocusHandled()
        }
    }

    fun submit() {
        if (text.isNotBlank()) {
            onAdd(text, LocalDate.ofEpochDay(epochDay))
            text = ""
        }
    }

    AssistChip(
        onClick = { pickDate = true },
        label = { Text("Due " + Dates.shortBadge(LocalDate.ofEpochDay(epochDay), today)) },
        leadingIcon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(MAX_TASK_LENGTH) },
            placeholder = { Text("Add a task and press Enter") },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(
            onClick = { submit() },
            enabled = text.isNotBlank(),
            modifier = Modifier.size(52.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add task")
        }
    }

    if (pickDate) {
        DatePickerSheet(
            initial = LocalDate.ofEpochDay(epochDay),
            allowFuture = true,
            onDismiss = { pickDate = false },
            onPicked = {
                epochDay = it.toEpochDay()
                pickDate = false
            },
        )
    }
}
