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
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.ReminderTimes
import com.allenpeter.dailytracker.domain.Repeat
import com.allenpeter.dailytracker.domain.SmartInput
import com.allenpeter.dailytracker.domain.SmartResult
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.assistant.LocalAssistant
import java.time.LocalDate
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.isSpecified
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
val NavClearance = 168.dp

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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
        val repeating = com.allenpeter.dailytracker.domain.RepeatRule.parse(task.repeatRule).repeats
        vm.toggle(task) { next ->
            messenger.show("Done for today. Next one: ${Dates.relativeDayLabel(next, state.today)}", "Undo") { vm.undoRepeat(task) }
        }
        // Ticked by mistake? One tap puts it back.
        if (!task.done && !repeating) messenger.show("Done: ${task.text}", "Undo") { vm.save(task) }
    }
    val assistant = LocalAssistant.current

    // The bell's island: a short peek when the app opens with something overdue, and the full list on tap.
    // Shared with sheets that open over Home (the assistant), so the island shows on top of them.
    var island by IslandModeRef
    androidx.compose.runtime.DisposableEffect(Unit) {
        IslandHost.homeShowing = true
        onDispose {
            IslandHost.homeShowing = false
            IslandHost.mode = IslandMode.HIDDEN
        }
    }
    LaunchedEffect(state.loading, state.alerts.isNotEmpty()) {
        if (!state.loading && state.alerts.isNotEmpty() && !peekedThisLaunch) {
            peekedThisLaunch = true
            kotlinx.coroutines.delay(600)
            if (island == IslandMode.HIDDEN) island = IslandMode.PEEK
        }
    }
    // A new reminder or overdue task: the bell rings, the phone buzzes and the island peeks.
    val haptics = com.allenpeter.dailytracker.ui.rememberHaptics()
    var ringKey by remember { mutableStateOf(0) }
    val alertIds = state.alerts.map { it.task.id }
    LaunchedEffect(state.loading, alertIds) {
        if (state.loading) return@LaunchedEffect
        val ids = alertIds.toSet()
        val seen = vm.seenAlerts
        if (seen != null && (ids - seen).isNotEmpty()) {
            ringKey++
            haptics.alert()
            if (island == IslandMode.HIDDEN) island = IslandMode.PEEK
        }
        vm.seenAlerts = ids
    }
    LaunchedEffect(island) {
        if (island == IslandMode.SETTLE) {
            // Just closed: show the pill briefly, then tuck it away.
            kotlinx.coroutines.delay(1_300)
            island = IslandMode.HIDDEN
        }
        if (island == IslandMode.PEEK) {
            kotlinx.coroutines.delay(4_500)
            island = IslandMode.HIDDEN
        }
    }

    // Today is one view (missed → now → still to come → anytime → done), with the phone's meetings.
    var doneOpen by rememberSaveable { mutableStateOf(false) }
    val calendar = com.allenpeter.dailytracker.ui.components.rememberPhoneCalendar()
    val todayEvents by com.allenpeter.dailytracker.ui.components.phoneEventsOn(state.today, calendar)
    // Today as a plain list (default) or a timeline; and whether done tasks show tracking details.
    val prefsCtx = androidx.compose.ui.platform.LocalContext.current
    remember { ViewPrefs.load(prefsCtx) }
    val todayAsList = ViewPrefs.todayAsList
    val tracking = ViewPrefs.tracking
    val showTimeline = state.tab == TaskTab.TODAY && !todayAsList
    // A clock for the countdowns ("in 14 min"): moves every 30 seconds while the screen is open.
    val nowMillis by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    // The next task today with a time still to come — its card gets the soft fill.
    val nextTimedId = remember(state.tasks, nowMillis) {
        state.tasks.filter { !it.done && it.remindAt != null && it.remindAt > nowMillis && it.epochDay == state.today.toEpochDay() }
            .minByOrNull { it.remindAt!! }?.id
    }
    fun countdownOf(t: TaskEntity) = com.allenpeter.dailytracker.domain.Countdown.of(t.remindAt, t.epochDay, t.done, nowMillis)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(ctx) }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Ignoring visibility: the content stays put while the island briefly hides the status bar.
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            HomeHeader(
                state = state,
                onSearch = onSearch,
                ringKey = ringKey,
                onBell = { island = if (island == IslandMode.OPEN) IslandMode.SETTLE else IslandMode.OPEN },
                nowMillis = nowMillis,
            )
        }
        item(key = "hero") { LiveHeroCard(state, nowMillis, onOpenDaybook) }
        item(key = "add") {
            QuickAddField(
                requestFocus = focusAddField,
                onFocusHandled = onFocusHandled,
                placeholder = "Task, \u201ccoffee 15\u201d or a question…",
                currencyCode = state.currencyCode,
                onMic = assistant.listen,
                onAdd = { text ->
                    val day = if (state.tab == TaskTab.UPCOMING) state.today.plusDays(1) else state.today
                    assistant.submit(text, day)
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
        if (state.tab == TaskTab.TODAY) {
            item(key = "viewSwitch") {
                TodayViewSwitch(asList = todayAsList) { ViewPrefs.setTodayAsList(prefsCtx, it) }
            }
        }
        if (showTimeline && !calendar.allowed && !calendar.dismissed) {
            item(key = "calInvite") { com.allenpeter.dailytracker.ui.components.CalendarInviteCard(calendar) }
        }
        if (state.lists.isNotEmpty()) {
            item(key = "lists") {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ListChip("All", state.list == null) { vm.setList(null) }
                    state.lists.forEach { l -> ListChip(l, state.list == l) { vm.setList(if (state.list == l) null else l) } }
                }
            }
        }
        if (showTimeline && (state.tasks.isNotEmpty() || todayEvents.isNotEmpty())) {
            timelineItems(
                tasks = state.tasks,
                events = todayEvents,
                today = state.today,
                now = java.time.Instant.ofEpochMilli(nowMillis).atZone(java.time.ZoneId.systemDefault()).toLocalTime(),
                nowMillis = nowMillis,
                is24 = is24,
                onToggle = { toggle(it) },
                onEdit = { editing = it },
                onDelete = { deleteWithUndo(it) },
                tracking = tracking,
            )
        } else if (!state.loading && state.tasks.isEmpty()) {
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
            if (state.tab == TaskTab.UPCOMING) {
                // Upcoming, grouped by day: "Tomorrow", "Fri 16 Oct" …
                state.tasks.groupBy { it.epochDay }.forEach { (day, tasks) ->
                    item(key = "day-$day") {
                        Text(
                            day?.let { Dates.relativeDayLabel(LocalDate.ofEpochDay(it), state.today) } ?: "Someday",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 6.dp).animateItem(),
                        )
                    }
                    // A repeating task can show on several days here: the task itself and its later dates.
                    items(tasks, key = { "${it.id}-${it.epochDay}" }) { task ->
                        val real = state.real[task.id] ?: task
                        val copy = RepeatCopies.isCopy(task, state.real)
                        TaskRow(
                            task = task,
                            today = state.today,
                            onToggle = {
                                if (copy) {
                                    messenger.show(
                                        "This one is for ${Dates.relativeDayLabel(LocalDate.ofEpochDay(task.epochDay!!), state.today)} — tick it off on the day. " +
                                            "Next due: ${real.epochDay?.let { Dates.relativeDayLabel(LocalDate.ofEpochDay(it), state.today) } ?: "today"}.",
                                    )
                                } else {
                                    toggle(task)
                                }
                            },
                            onEdit = { editing = real },
                            onDelete = { deleteWithUndo(real) },
                            modifier = Modifier.animateItem(),
                            showDate = false,
                            countdown = countdownOf(task),
                        )
                    }
                }
            } else if (state.tab == TaskTab.DONE) {
                if (tracking) {
                    // Task tracking on: added date on the left, completed time and how long it took on the card.
                    val firsts = firstOfAddedDay(state.tasks)
                    items(state.tasks, key = { it.id }) { task ->
                        DoneRow(
                            task = task,
                            today = state.today,
                            onToggle = { toggle(task) },
                            onEdit = { editing = task },
                            onDelete = { deleteWithUndo(task) },
                            modifier = Modifier.animateItem(),
                            showAdded = task.id in firsts,
                        )
                    }
                } else {
                    // Simple, like Upcoming: grouped by the day each task was finished.
                    val zone = java.time.ZoneId.systemDefault()
                    state.tasks.groupBy { t ->
                        (t.doneAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                            ?: t.epochDay?.let(LocalDate::ofEpochDay))
                    }.forEach { (day, tasks) ->
                        item(key = "done-$day") {
                            Text(
                                day?.let { Dates.relativeDayLabel(it, state.today) } ?: "Earlier",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 6.dp).animateItem(),
                            )
                        }
                        items(tasks, key = { it.id }) { task ->
                            TaskRow(
                                task = task,
                                today = state.today,
                                onToggle = { toggle(task) },
                                onEdit = { editing = task },
                                onDelete = { deleteWithUndo(task) },
                                modifier = Modifier.animateItem(),
                                showDate = false,
                            )
                        }
                    }
                }
            } else {
                // Today as a list: by time, earliest first; tasks with no time after them; done last.
                val ordered = if (state.tab == TaskTab.TODAY) {
                    state.tasks.sortedWith(compareBy<TaskEntity>({ it.done }, { it.remindAt == null }, { it.remindAt ?: 0L }))
                } else state.tasks
                items(ordered, key = { it.id }) { task ->
                    TaskRow(
                        task = task,
                        today = state.today,
                        onToggle = { toggle(task) },
                        onEdit = { editing = task },
                        onDelete = { deleteWithUndo(task) },
                        modifier = Modifier.animateItem(),
                        // Today's List stays plain: no countdown chip, no filling card (the Timeline has those).
                        countdown = if (state.tab != TaskTab.UPCOMING || task.done) null else countdownOf(task),
                        fillCard = false,
                        compactDone = true,
                        doneLabel = if (task.done && tracking) doneLabelOf(task, state.today, is24) else null,
                    )
                }
            }
        }
    }

    androidx.compose.runtime.SideEffect {
        IslandHost.alerts = state.alerts
        IslandHost.today = state.today
        IslandHost.onToggle = { toggle(it) }
        IslandHost.onOpen = {
            island = IslandMode.SETTLE
            editing = it
        }
    }
    // While the assistant (or another sheet) is open, it draws the island itself, above its backdrop.
    if (IslandHost.sheets == 0) AlertIsland(
        mode = island,
        alerts = state.alerts,
        today = state.today,
        onMode = { island = it },
        onToggle = { toggle(it) },
        onOpen = {
            island = IslandMode.SETTLE
            editing = it
        },
    )
    }

    editing?.let { task ->
        TaskSheet(
            initial = task,
            defaultDay = null,
            knownLists = state.allLists,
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
private fun HomeHeader(state: HomeUiState, onSearch: () -> Unit, ringKey: Int, onBell: () -> Unit, nowMillis: Long = System.currentTimeMillis()) {
    val nowTime = java.time.Instant.ofEpochMilli(nowMillis).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    val hour = nowTime.hour // follows the clock (the screen ticks every 30 s)
    val locale = java.util.Locale.getDefault()
    val weekday = state.today.format(java.time.format.DateTimeFormatter.ofPattern("EEEE", locale))
    val dayMonth = state.today.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", locale))
    // A gentle welcome the first time Home appears after opening the app.
    val enter = remember { androidx.compose.animation.core.Animatable(if (greetedThisLaunch) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!greetedThisLaunch) {
            greetedThisLaunch = true
            enter.animateTo(1f, androidx.compose.animation.core.tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
    }
    val e = enter.value
    Column(
        Modifier.graphicsLayer {
            alpha = e
            translationY = (1f - e) * 24.dp.toPx()
        },
    ) {
        // Top row: the date, set out like a calendar page, with the bell and search.
        Row(verticalAlignment = Alignment.CenterVertically) {
            SkyIcon(hour = hour, size = 56.dp, minuteOfDay = nowTime.hour * 60 + nowTime.minute)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "$weekday, $dayMonth" }) {
                Text(
                    weekday,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    dayMonth,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            BellButton(count = state.alerts.size, overdue = state.alerts.any { it.overdue }, ringKey = ringKey, onClick = onBell)
            Spacer(Modifier.width(8.dp))
            HeaderIconButton(Icons.Rounded.Search, "Search tasks and entries", onSearch)
        }
        Spacer(Modifier.height(14.dp))
        // The greeting gets the full width, so it always fits on one line.
        OneLineText(
            Dates.greeting(hour),
            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** The welcome animation plays once per app start, not every time Home scrolls back into view. */
private var greetedThisLaunch = false

/** The previous, still accent card (replaced by [LiveHeroCard]). */
@Suppress("unused")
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
    currencyCode: String,
    onMic: () -> Unit,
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
    Column {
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
        // Empty: a mic for the voice assistant. Typing: + to add.
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .clickable(onClickLabel = if (text.isBlank()) "Speak" else "Add") {
                    if (text.isBlank()) {
                        haptic.click()
                        onMic()
                    } else {
                        submit()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (text.isBlank()) Icons.Rounded.Mic else Icons.Rounded.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
    // Live preview of what Daysum understood, so there are no surprises.
    val preview = remember(text, currencyCode) { if (text.isBlank()) null else previewOf(text, currencyCode) }
    if (preview != null) {
        Row(
            Modifier.padding(start = 20.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(preview, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
    }
}

/** "Expense · AED 15.00 · Food" / "Task · Tomorrow · 10:00 AM" / "Question". */
private fun previewOf(text: String, currencyCode: String): String? {
    val today = LocalDate.now()
    val parsed = SmartInput.parse(text, today)
    if (com.allenpeter.dailytracker.domain.Knowledge.understand(text, parsed, today) != null) return "Question — tap + to ask"
    val all = com.allenpeter.dailytracker.domain.SmartSplit.parseAll(text, today)
    if (all.size > 1) return "${all.size} items — tap + to add them all"
    return when (val r = parsed) {
        is SmartResult.AddMoney -> listOfNotNull(
            if (r.type == TxType.INCOME) "Income" else "Expense",
            Money.format(r.amountCents, currencyCode),
            Categories.find(r.type, r.category).short,
            r.payment.takeIf { it != com.allenpeter.dailytracker.domain.Payment.UNSET }?.label,
            r.day.takeIf { it != today }?.let { Dates.relativeDayLabel(it, today) },
            r.repeat.takeIf { it != Repeat.NONE }?.label,
        ).joinToString(" · ")
        is SmartResult.AddTask -> listOfNotNull(
            "Task",
            r.day?.let { Dates.relativeDayLabel(it, today) },
            r.time?.let { ReminderTimes.timeLabel(it, false) },
            r.repeat.takeIf { it != Repeat.NONE }?.label,
            r.list?.let { "#$it" },
            if (r.important) "Important" else null,
        ).joinToString(" · ")
        is SmartResult.Ask -> "Question — tap + to ask"
        SmartResult.Empty -> null
    }
}

/** Keeps a heading on one line: the text shrinks a little on narrow phones instead of wrapping. */
@Composable
private fun OneLineText(text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier) {
    var scale by remember(text) { mutableStateOf(1f) }
    Text(
        text,
        style = style.copy(
            fontSize = if (style.fontSize.isSpecified) style.fontSize * scale else style.fontSize,
            lineHeight = if (style.lineHeight.isSpecified) style.lineHeight * scale else style.lineHeight,
        ),
        maxLines = 1,
        softWrap = false,
        modifier = modifier,
        onTextLayout = { r -> if (r.hasVisualOverflow && scale > 0.6f) scale *= 0.92f },
    )
}

@Composable
private fun ListChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    )
}
