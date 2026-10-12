package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.BudgetLevel
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.EmptyState
import com.allenpeter.dailytracker.ui.components.HeaderIconButton
import com.allenpeter.dailytracker.ui.components.ProgressBar
import com.allenpeter.dailytracker.ui.components.ProgressRing
import com.allenpeter.dailytracker.ui.components.SegmentedTabs
import com.allenpeter.dailytracker.ui.components.SkyIcon
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalTime

/** Bottom padding so the last item clears the floating navigation bar. */
val NavClearance = 120.dp

@Composable
fun TasksScreen(
    focusAddField: Boolean,
    onFocusHandled: () -> Unit,
    onSearch: () -> Unit,
    onOpenDaybook: () -> Unit,
) {
    val vm = appViewModel { c, _ -> TasksViewModel(c.repository, c.settingsRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    var editing by remember { mutableStateOf<TaskEntity?>(null) }

    LifecycleResumeEffect(Unit) {
        vm.refreshDate()
        onPauseOrDispose { }
    }

    // Confetti the moment the last task due today is ticked off (not when the screen just opens).
    val celebrate = com.allenpeter.dailytracker.ui.LocalCelebrate.current
    val allDone = !state.loading && state.todayTotal > 0 && state.todayDone == state.todayTotal
    var wasAllDone by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(allDone, state.loading) {
        if (state.loading) return@LaunchedEffect
        if (wasAllDone == false && allDone) celebrate(com.allenpeter.dailytracker.ui.Celebration.AllDone())
        wasAllDone = allDone
    }

    fun deleteWithUndo(task: TaskEntity) {
        vm.delete(task)
        messenger.show("Task deleted", "Undo") { vm.restore(task) }
    }

    fun toggle(task: TaskEntity) {
        vm.toggle(task) { next ->
            messenger.show("Nice! Next one: ${Dates.relativeDayLabel(next, state.today)}", "Undo") { vm.save(task) }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") { HomeHeader(state, onSearch) }
        item(key = "hero") { HeroCard(state, onOpenDaybook) }
        item(key = "add") {
            QuickAddField(
                requestFocus = focusAddField,
                onFocusHandled = onFocusHandled,
                placeholder = if (state.tab == TaskTab.UPCOMING) "Add a task for tomorrow…" else "Add a task for today…",
                onAdd = {
                    vm.quickAdd(it)
                    celebrate(com.allenpeter.dailytracker.ui.Celebration.Saved("Task added"))
                },
            )
        }
        item(key = "tabs") {
            SegmentedTabs(
                options = TaskTab.entries.map { t ->
                    val n = state.counts[t] ?: 0
                    if (n > 0 && t != TaskTab.DONE) "${t.label} · $n" else t.label
                },
                selectedIndex = state.tab.ordinal,
                onSelect = { vm.setTab(TaskTab.entries[it]) },
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (!state.loading && state.tasks.isEmpty()) {
            item(key = "empty") {
                when (state.tab) {
                    TaskTab.TODAY -> EmptyState(
                        icon = Icons.Rounded.WbSunny,
                        title = if (state.todayTotal > 0) "All clear for today" else "A fresh day",
                        message = if (state.todayTotal > 0) "Everything due today is done. Enjoy it."
                        else "Type a task above, or tap + to add one with a reminder.",
                    )
                    TaskTab.UPCOMING -> EmptyState(
                        icon = Icons.Rounded.EventAvailable,
                        title = "Nothing planned yet",
                        message = "Tasks with a future date show up here.",
                    )
                    TaskTab.DONE -> EmptyState(
                        icon = Icons.Rounded.TaskAlt,
                        title = "No finished tasks",
                        message = "Tick a task and it lands here.",
                    )
                }
            }
        } else {
            items(state.tasks, key = { it.id }) { task ->
                TaskRow(
                    task = task,
                    today = state.today,
                    onToggle = { toggle(task) },
                    onEdit = { editing = task },
                    onDelete = { deleteWithUndo(task) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    editing?.let { task ->
        TaskSheet(
            initial = task,
            defaultDay = null,
            onDismiss = { editing = null },
            onSave = {
                vm.save(it)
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
private fun HomeHeader(state: HomeUiState, onSearch: () -> Unit) {
    val hour = LocalTime.now().hour // read on every redraw, so it follows the clock
    Row(verticalAlignment = Alignment.CenterVertically) {
        SkyIcon(hour = hour)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                Dates.headerDate(state.today),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                Dates.greeting(hour),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
        }
        HeaderIconButton(Icons.Rounded.Search, "Search tasks and entries", onSearch)
    }
}

/** The accent card: today's task progress, today's spending and the budget. */
@Composable
private fun HeroCard(state: HomeUiState, onOpenDaybook: () -> Unit) {
    val c = Tracker.colors
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.hero)
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Today's tasks", style = MaterialTheme.typography.labelLarge, color = c.onHeroMuted)
                Text(
                    if (state.todayTotal == 0) "Nothing due" else "${state.todayDone} of ${state.todayTotal} done",
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.onHero,
                )
                val sub = when {
                    state.overdue > 0 -> "${state.overdue} overdue — worth a look"
                    state.message.isNotBlank() -> state.message
                    else -> "Plan your day with a task or two."
                }
                Text(sub, style = MaterialTheme.typography.bodySmall, color = c.onHeroMuted, modifier = Modifier.padding(top = 2.dp))
            }
            val fraction = if (state.todayTotal == 0) 0f else state.todayDone.toFloat() / state.todayTotal
            ProgressRing(
                fraction = fraction,
                size = 64.dp,
                color = c.onHero,
                track = c.onHero.copy(alpha = 0.25f),
                modifier = Modifier.semantics { contentDescription = "${(fraction * 100).toInt()} percent of today's tasks done" },
            ) {
                Text("${(fraction * 100).toInt()}%", style = NumberStyles.small, color = c.onHero)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 14.dp), color = c.onHero.copy(alpha = 0.2f))
        Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Open Daybook", onClick = onOpenDaybook)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Spent today", style = MaterialTheme.typography.labelLarge, color = c.onHeroMuted, modifier = Modifier.weight(1f))
                Text(Money.format(state.spentToday, state.currencyCode), style = NumberStyles.amountLarge, color = c.onHero)
            }
            val b = state.budget
            if (b != null) {
                Spacer(Modifier.height(10.dp))
                ProgressBar(
                    fraction = b.fraction,
                    color = when (b.level) {
                        BudgetLevel.OK -> c.onHero
                        BudgetLevel.WARNING -> Tracker.colors.warning
                        BudgetLevel.OVER -> Tracker.colors.expense
                    },
                    track = c.onHero.copy(alpha = 0.25f),
                    height = 6.dp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (b.leftCents >= 0) {
                        "${Money.format(b.leftCents, state.currencyCode)} left this month · " +
                            "${Money.format(b.perDayCents, state.currencyCode)}/day"
                    } else {
                        "Over budget by ${Money.format(-b.leftCents, state.currencyCode)} this month"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = c.onHeroMuted,
                )
            }
        }
    }
}

/** Pill input: type and press + (or Enter) to add a task straight away. */
@Composable
private fun QuickAddField(
    requestFocus: Boolean,
    onFocusHandled: () -> Unit,
    placeholder: String,
    onAdd: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            runCatching { focus.requestFocus() }
            onFocusHandled()
        }
    }
    val haptic = com.allenpeter.dailytracker.ui.rememberHaptics()
    fun submit() {
        if (text.isNotBlank()) {
            haptic.success()
            onAdd(text.take(MAX_TASK_LENGTH))
            text = ""
        }
    }
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(Tracker.colors.card)
            .border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
            .padding(start = 20.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) {
                Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = Tracker.colors.faint)
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it.take(MAX_TASK_LENGTH) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .semantics { contentDescription = "New task" },
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (text.isBlank()) Tracker.colors.card2 else MaterialTheme.colorScheme.primary)
                .clickable(enabled = text.isNotBlank(), onClickLabel = "Add task") { submit() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = null,
                tint = if (text.isBlank()) Tracker.colors.faint else MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}
