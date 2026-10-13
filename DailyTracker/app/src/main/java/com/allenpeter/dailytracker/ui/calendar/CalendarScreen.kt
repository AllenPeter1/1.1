package com.allenpeter.dailytracker.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.CategoryAvatar
import com.allenpeter.dailytracker.ui.components.GreetingHeader
import com.allenpeter.dailytracker.ui.components.InlineEmpty
import com.allenpeter.dailytracker.ui.components.MonoLabel
import com.allenpeter.dailytracker.ui.components.SectionCard
import com.allenpeter.dailytracker.ui.components.netAmount
import com.allenpeter.dailytracker.ui.components.signedAmount
import com.allenpeter.dailytracker.ui.components.toColor
import com.allenpeter.dailytracker.ui.tasks.GradientProgress
import com.allenpeter.dailytracker.ui.tasks.MAX_TASK_LENGTH
import com.allenpeter.dailytracker.ui.tasks.TaskEditDialog
import com.allenpeter.dailytracker.ui.tasks.TaskRow
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun CalendarScreen(
    onAddEntry: (LocalDate) -> Unit,
    onOpenEntry: (Long) -> Unit,
) {
    val vm = appViewModel { c, _ -> CalendarViewModel(c.repository, c.settingsRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    var editing by remember { mutableStateOf<TaskEntity?>(null) }

    fun deleteWithUndo(task: TaskEntity) {
        vm.delete(task)
        messenger.show("Task deleted", "Undo") { vm.restore(task) }
    }

    Scaffold(snackbarHost = { SnackbarHost(messenger.host) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item(key = "header") { GreetingHeader() }
            item(key = "month") {
                SectionCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    MonthHeader(
                        title = Dates.monthYear(state.month),
                        onPrevious = vm::previousMonth,
                        onNext = vm::nextMonth,
                        onToday = vm::goToday,
                    )
                    Spacer(Modifier.height(10.dp))
                    MonthGrid(state, onSelect = vm::select, onSwipePrevious = vm::previousMonth, onSwipeNext = vm::nextMonth)
                    Spacer(Modifier.height(10.dp))
                    Legend()
                }
            }
            item(key = "day") {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    title = Dates.longDay(state.selected),
                ) {
                    MonoLabel("Tasks due")
                    Spacer(Modifier.height(8.dp))
                    if (state.dayTasks.isEmpty()) {
                        InlineEmpty("No tasks due this day.")
                    } else {
                        state.dayTasks.forEach { task ->
                            TaskRow(
                                task = task,
                                today = state.today,
                                onToggle = { vm.toggle(task) },
                                onEdit = { editing = task },
                                onDelete = { deleteWithUndo(task) },
                                showDate = false,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    DayTaskInput(dayKey = state.selected.toEpochDay(), onAdd = vm::addTask)

                    Spacer(Modifier.height(18.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(14.dp))
                    MonoLabel("Day summary")
                    Spacer(Modifier.height(8.dp))
                    DaySummary(state)

                    Spacer(Modifier.height(18.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MonoLabel("Daybook activity", Modifier.weight(1f))
                        if (!state.selected.isAfter(state.today)) {
                            TextButton(onClick = { onAddEntry(state.selected) }) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add entry")
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    if (state.dayTx.isEmpty()) {
                        InlineEmpty("No Daybook entries for this day.")
                    } else {
                        state.dayTx.forEach { tx ->
                            ActivityRow(tx, state.currencyCode, onClick = { onOpenEntry(tx.id) })
                        }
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
private fun MonthHeader(title: String, onPrevious: () -> Unit, onNext: () -> Unit, onToday: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous month")
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        IconButton(onClick = onNext) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next month")
        }
        OutlinedButton(onClick = onToday, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Today") }
    }
}

@Composable
private fun MonthGrid(
    state: CalendarUiState,
    onSelect: (LocalDate) -> Unit,
    onSwipePrevious: () -> Unit,
    onSwipeNext: () -> Unit,
) {
    val first = remember { Dates.firstDayOfWeek() }
    val labels = remember(first) { Dates.weekdayLabels(first) }
    val cells = remember(state.month, first) { Dates.monthGrid(state.month, first) }
    var drag by remember { mutableFloatStateOf(0f) }

    Column(
        Modifier.pointerInput(state.month) {
            detectHorizontalDragGestures(
                onDragStart = { drag = 0f },
                onDragEnd = {
                    if (abs(drag) > 120f) { if (drag > 0) onSwipePrevious() else onSwipeNext() }
                    drag = 0f
                },
                onHorizontalDrag = { _, amount -> drag += amount },
            )
        },
    ) {
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { label ->
                Text(
                    label.uppercase(),
                    style = NumberStyles.label,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { day ->
                    Box(Modifier.weight(1f)) {
                        if (day != null) {
                            DayCell(
                                day = day,
                                marks = state.marks[day],
                                isToday = day == state.today,
                                isSelected = day == state.selected,
                                onClick = { onSelect(day) },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    marks: DayMarks?,
    isToday: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val colors = Tracker.colors
    val shape = MaterialTheme.shapes.small
    val base = Modifier
        .fillMaxWidth()
        .aspectRatio(1f)
        .clip(shape)
    val styled = when {
        isSelected -> base.background(colors.gradient)
        isToday -> base
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
        else -> base
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    }
    val description = buildString {
        append(Dates.longDay(day))
        if (isToday) append(", today")
        marks?.let {
            if (it.taskCount > 0) append(", ${it.taskCount} ${if (it.taskCount == 1) "task" else "tasks"}")
            if (it.hasIncome) append(", income")
            if (it.hasExpense) append(", expense")
        }
    }
    Column(
        modifier = styled
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                selected = isSelected
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            day.dayOfMonth.toString(),
            style = NumberStyles.amountSmall,
            fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
        )
        if (marks != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(12.dp),
            ) {
                if (marks.taskCount > 0) {
                    Box(
                        Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(if (isSelected) Color.White.copy(alpha = 0.28f) else MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(horizontal = 3.dp),
                    ) {
                        Text(
                            marks.taskCount.toString(),
                            style = NumberStyles.label.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize * 0.85f),
                            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (marks.hasIncome) Dot(colors.income)
                if (marks.hasExpense) Dot(colors.expense)
            }
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(5.dp).clip(CircleShape).background(color))
}

@Composable
private fun Legend() {
    val colors = Tracker.colors
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendItem(colors.income, "Income")
        LegendItem(colors.expense, "Expense")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 4.dp),
            ) { Text("2", style = NumberStyles.label, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.width(5.dp))
            Text("Tasks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(color)
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DayTaskInput(dayKey: Long, onAdd: (String) -> Unit) {
    var text by rememberSaveable(dayKey) { mutableStateOf("") }
    fun submit() {
        if (text.isNotBlank()) {
            onAdd(text.trim())
            text = ""
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(MAX_TASK_LENGTH) },
            placeholder = { Text("Add a task for this day") },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(onClick = { submit() }, enabled = text.isNotBlank(), modifier = Modifier.size(52.dp)) {
            Icon(Icons.Rounded.Add, contentDescription = "Add task")
        }
    }
}

@Composable
private fun DaySummary(state: CalendarUiState) {
    val done = state.dayTasks.count { it.done }
    val total = state.dayTasks.size
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text("Tasks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("$done of $total done", style = NumberStyles.amount)
        }
        Column(Modifier.weight(1f)) {
            Text("Daybook net", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.dayTx.isEmpty()) {
                Text("—", style = NumberStyles.amount)
            } else {
                val (text, color) = netAmount(state.dayTotals.netCents, state.currencyCode)
                Text(text, style = NumberStyles.amount, color = color, maxLines = 1)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    GradientProgress(if (total == 0) 0f else done.toFloat() / total, Modifier.fillMaxWidth())
}

@Composable
private fun ActivityRow(tx: TxEntity, currency: String, onClick: () -> Unit) {
    val type = TxType.fromName(tx.type)
    val cat = Categories.find(type, tx.category)
    val (amount, color) = signedAmount(type, tx.amountCents, currency)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = "Edit entry", onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(cat.iconKey, cat.colorArgb.toColor(), size = 34.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tx.category, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            if (tx.note.isNotBlank()) {
                Text(tx.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        Text(amount, style = NumberStyles.amountSmall, color = color)
    }
}
