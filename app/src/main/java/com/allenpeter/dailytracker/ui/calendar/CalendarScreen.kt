package com.allenpeter.dailytracker.ui.calendar

import androidx.compose.ui.unit.isSpecified
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import com.allenpeter.dailytracker.ui.tour.tourTarget
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.EmptyState
import com.allenpeter.dailytracker.ui.components.TxRow
import com.allenpeter.dailytracker.ui.components.netAmount
import com.allenpeter.dailytracker.ui.tasks.NavClearance
import com.allenpeter.dailytracker.ui.tasks.TaskRow
import com.allenpeter.dailytracker.ui.tasks.TaskSheet
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CalendarMonth
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun CalendarScreen(
    onSelectedDay: (LocalDate) -> Unit,
    onOpenEntry: (Long) -> Unit,
) {
    val vm = appViewModel { c, _ -> CalendarViewModel(c.repository, c.settingsRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    var editing by remember { mutableStateOf<TaskEntity?>(null) }
    // Month grid by default. A day with a lot on it (tasks, money, calendar events) switches to the
    // week strip on its own so the list has room. Picking Month or Week by hand overrides that.
    var viewChoice by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Boolean?>(null) } // true = month
    var doneOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var moneyOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.selected) { onSelectedDay(state.selected) }
    val calendar = com.allenpeter.dailytracker.ui.components.rememberPhoneCalendar()
    val calContext = androidx.compose.ui.platform.LocalContext.current
    // "Google Calendar" switch: on = Daysum + phone calendar, off = Daysum only.
    var showCal by remember { mutableStateOf(com.allenpeter.dailytracker.data.PhoneCalendar.showing(calContext)) }
    val allEvents by com.allenpeter.dailytracker.ui.components.phoneEventsOn(state.selected, calendar)
    val events = if (showCal) allEvents else emptyList()
    // Days with calendar events get a dot on the month grid too.
    val eventDays by androidx.compose.runtime.produceState(emptySet<LocalDate>(), state.month, calendar.allowed, calendar.version, showCal) {
        value = if (!calendar.allowed || !showCal) emptySet() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.allenpeter.dailytracker.data.PhoneCalendar.eventDays(calContext, state.month.atDay(1).minusDays(7), state.month.atEndOfMonth().plusDays(7))
                .filter { !it.isBefore(state.today) }.toSet()
        }
    }

    val dayItems = state.dayTasks.size + state.dayTx.size + events.size
    // Month by default, always; Week only when chosen with the switch.
    val monthOpen = viewChoice ?: true

    fun deleteWithUndo(task: TaskEntity) {
        vm.delete(task)
        messenger.show("Task deleted", "Undo") { vm.restore(task) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "month") {
            MonthHeader(
                month = if (monthOpen) state.month else YearMonth.from(state.selected),
                showToday = state.selected != state.today,
                monthOpen = monthOpen,
                onToggle = { viewChoice = !monthOpen },
                onPrev = { if (monthOpen) vm.previousMonth() else vm.previousWeek() },
                onNext = { if (monthOpen) vm.nextMonth() else vm.nextWeek() },
                onToday = vm::goToday,
                summary = listOfNotNull(
                    if (state.monthTasks > 0) "${state.monthTasks} task" + (if (state.monthTasks == 1) "" else "s") else null,
                    if (state.monthSpentCents > 0) "spent " + com.allenpeter.dailytracker.domain.Money.format(state.monthSpentCents, state.currencyCode) else null,
                ).joinToString(" · ").takeIf { monthOpen && it.isNotEmpty() },
            )
        }
        item(key = "grid") {
            Box(Modifier.tourTarget(com.allenpeter.dailytracker.ui.tour.TourIds.GRID)) {
                if (monthOpen) {
                    MonthGrid(
                        month = state.month,
                        today = state.today,
                        selected = state.selected,
                        tasks = state.dayTaskCount,
                        events = eventDays,
                        spent = state.daySpent,
                        onSelect = vm::select,
                        onMonth = vm::showMonth,
                    )
                } else {
                    WeekStrip(
                        selected = state.selected,
                        today = state.today,
                        busy = state.busyDays + eventDays,
                        onSelect = vm::select,
                        onSwipe = { forward -> if (forward) vm.nextWeek() else vm.previousWeek() },
                    )
                }
            }
        }
        // The day: its name and one short summary line.
        val openTasks = state.dayTasks.filter { !it.done }
            .sortedWith(compareBy<TaskEntity>({ it.remindAt == null }, { it.remindAt ?: 0L }))
        val doneTasks = state.dayTasks.filter { it.done }
            .sortedWith(compareBy<TaskEntity>({ it.remindAt == null }, { it.remindAt ?: 0L }))
        val allDay = events.filter { it.allDay }
        val timedEvents = events.filter { !it.allDay }
        item(key = "dayTitle") {
            Text(
                dayTitle(state.selected, state.today),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                modifier = Modifier.padding(top = 6.dp).semantics { heading() },
            )
        }
        item(key = "tiles") {
            DaySummaryTiles(
                toDo = openTasks.size,
                done = doneTasks.size,
                spentCents = state.dayTotals.expenseCents,
                inCents = state.dayTotals.incomeCents,
                currency = state.currencyCode,
            )
        }
        if (!calendar.allowed && !calendar.dismissed) {
            item(key = "calInvite") { com.allenpeter.dailytracker.ui.components.CalendarInviteCard(calendar) }
        }
        if (state.dayTasks.isEmpty() && state.dayTx.isEmpty() && events.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.AutoMirrored.Rounded.EventNote,
                    title = "Free day",
                    message = "Nothing planned or spent. Tap + to add a task or money for this day.",
                )
            }
        }
        // Schedule: all-day events, then events and tasks by time, tasks with no time, done at the bottom.
        val zone = java.time.ZoneId.systemDefault()
        data class Entry(val sort: Long, val row: @Composable () -> Unit)
        val timed = ArrayList<Entry>()
        allDay.forEach { e -> timed += Entry(Long.MIN_VALUE, { ScheduleEventRow(e) }) }
        timedEvents.forEach { e -> timed += Entry(e.start, { ScheduleEventRow(e) }) }
        openTasks.forEach { t ->
            timed += Entry(t.remindAt ?: Long.MAX_VALUE - 1, { CalendarScheduleTask(t, state, vm, messenger, onEdit = { editing = it }) })
        }
        val schedule = timed.sortedBy { it.sort }.map { it.row } +
            doneTasks.map { t -> @Composable { CalendarScheduleTask(t, state, vm, messenger, onEdit = { editing = it }) } }
        if (schedule.isNotEmpty()) {
            item(key = "schedHead") { SectionHeader("Schedule", "${schedule.size}") }
            item(key = "sched") { GroupCard(schedule) }
        }
        if (state.dayTx.isNotEmpty()) {
            val t = state.dayTotals
            val net = t.incomeCents - t.expenseCents
            item(key = "moneyHead") {
                SectionHeader(
                    "Money",
                    "net " + (if (net >= 0) "+" else "−") + com.allenpeter.dailytracker.domain.Money.format(kotlin.math.abs(net), state.currencyCode),
                    if (net >= 0) Tracker.colors.income else Tracker.colors.expense,
                )
            }
            item(key = "money") {
                GroupCard(state.dayTx.map { tx -> @Composable { MoneyRow(tx, state.currencyCode) { onOpenEntry(tx.id) } } })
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

private fun dayTitle(day: LocalDate, today: LocalDate): String {
    val short = day.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
    return when (day) {
        today -> "Today, $short"
        today.plusDays(1) -> "Tomorrow, $short"
        today.minusDays(1) -> "Yesterday, $short"
        else -> Dates.longDay(day)
    }
}

@Composable
private fun MonthHeader(
    month: YearMonth,
    showToday: Boolean,
    monthOpen: Boolean,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    summary: String? = null,
) {
    val name = month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
        .replaceFirstChar { it.titlecase(Locale.getDefault()) }
    val title = if (month.year == LocalDate.now().year) name else "$name ${month.year}"
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Always one line: long names ("September 2027") shrink a little instead of breaking.
            var scale by remember(title) { mutableStateOf(1f) }
            val base = MaterialTheme.typography.headlineMedium
            Text(
                title,
                style = base.copy(
                    fontSize = if (base.fontSize.isSpecified) base.fontSize * scale else base.fontSize,
                    lineHeight = if (base.lineHeight.isSpecified) base.lineHeight * scale else base.lineHeight,
                ),
                maxLines = 1,
                softWrap = false,
                onTextLayout = { r -> if (r.hasVisualOverflow && scale > 0.6f) scale *= 0.9f },
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            IconButton(onClick = onPrev, modifier = Modifier.size(36.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = if (monthOpen) "Previous month" else "Previous week") }
            IconButton(onClick = onNext, modifier = Modifier.size(36.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = if (monthOpen) "Next month" else "Next week") }
            Spacer(Modifier.width(4.dp))
            // A clear two-way switch: the filled side is the view you're in.
            Row(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Tracker.colors.card2)
                    .padding(3.dp),
            ) {
                listOf(true to "Month", false to "Week").forEach { (isMonth, label) ->
                    val on = monthOpen == isMonth
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (on) Tracker.colors.card else Color.Transparent)
                            .selectable(selected = on, role = Role.Tab) { if (!on) onToggle() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (summary != null) {
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (showToday) TextButton(onClick = onToday, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Today") }
        }
    }
}

/**
 * One week in a card: day letter, date, and a dot when something is still to do. It slides
 * smoothly from week to week (a pager that follows the finger and snaps), and slides by itself
 * when the arrows or "Today" change the week. Landing on a week selects the same weekday there.
 */
@Composable
private fun WeekStrip(
    selected: LocalDate,
    today: LocalDate,
    busy: Set<LocalDate>,
    onSelect: (LocalDate) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSwipe: (forward: Boolean) -> Unit = {},
) {
    val first = remember { Dates.firstDayOfWeek() }
    val anchor = remember(first) { today.with(java.time.temporal.TemporalAdjusters.previousOrSame(first)) }
    val center = 1_000
    fun weekStart(page: Int): LocalDate = anchor.plusWeeks((page - center).toLong())
    fun pageOf(d: LocalDate): Int =
        center + java.time.temporal.ChronoUnit.WEEKS.between(anchor, d.with(java.time.temporal.TemporalAdjusters.previousOrSame(first))).toInt()

    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = pageOf(selected)) { center * 2 }
    val currentSelected by androidx.compose.runtime.rememberUpdatedState(selected)
    val currentOnSelect by androidx.compose.runtime.rememberUpdatedState(onSelect)
    // Arrows / Today / a tap in the month grid changed the week: slide there.
    LaunchedEffect(selected) {
        val p = pageOf(selected)
        if (p != pager.currentPage) pager.animateScrollToPage(p)
    }
    // A swipe settled on another week: select the same weekday in it.
    LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { p ->
            val sel = currentSelected
            if (p != pageOf(sel)) {
                val offset = java.time.temporal.ChronoUnit.DAYS.between(sel.with(java.time.temporal.TemporalAdjusters.previousOrSame(first)), sel)
                currentOnSelect(weekStart(p).plusDays(offset))
            }
        }
    }

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val c = Tracker.colors
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(c.card)
            .border(1.dp, c.line, RoundedCornerShape(20.dp)),
    ) {
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth(),
            beyondViewportPageCount = 1,
        ) { page ->
            val start = weekStart(page)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                (0L until 7L).forEach { i ->
                    val day = start.plusDays(i)
                    val isSel = day == selected
                    val isToday = day == today
                    val bg by androidx.compose.animation.animateColorAsState(if (isSel) primary else Color.Transparent, label = "day")
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bg)
                            .selectable(selected = isSel, role = Role.Button) { onSelect(day) }
                            .semantics { contentDescription = Dates.longDay(day) + (if (day in busy) ", has things to do" else "") }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) onPrimary else c.faint,
                        )
                        Text(
                            day.dayOfMonth.toString(),
                            style = NumberStyles.small.copy(fontWeight = FontWeight.ExtraBold),
                            color = when {
                                isSel -> onPrimary
                                isToday -> primary
                                day.isBefore(today) -> c.faint
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                        )
                        Box(
                            Modifier
                                .padding(top = 3.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (day in busy) (if (isSel) onPrimary else primary) else Color.Transparent),
                        )
                    }
                }
            }
        }
    }
}

/** A plain small label over a group ("All day", "Meetings", "To do"). */
@Composable
private fun SmallLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

/** "✓ Done · 5   Show ▾" — a folded group; tap to open or close it. */
@Composable
private fun FoldRow(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, text: String, open: Boolean, onClick: () -> Unit) {
    val c = Tracker.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.card)
            .border(1.dp, c.line, RoundedCornerShape(18.dp))
            .clickable(onClickLabel = if (open) "Hide" else "Show", onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
        Text(if (open) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(
            if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A task in the Schedule card; a repeating task's later date is a read-only copy. */
@Composable
private fun CalendarScheduleTask(
    task: TaskEntity,
    state: CalendarUiState,
    vm: CalendarViewModel,
    messenger: com.allenpeter.dailytracker.ui.Messenger,
    onEdit: (TaskEntity) -> Unit,
) {
    val real = state.real[task.id] ?: task
    val copy = com.allenpeter.dailytracker.ui.tasks.RepeatCopies.isCopy(task, state.real)
    ScheduleTaskRow(
        task = task,
        onToggle = {
            if (copy) {
                messenger.show(
                    "This repeat is for ${Dates.relativeDayLabel(state.selected, state.today)} — tick it off on the day. " +
                        "Next due: ${real.epochDay?.let { Dates.relativeDayLabel(LocalDate.ofEpochDay(it), state.today) } ?: "today"}.",
                )
            } else {
                vm.toggle(task)
            }
        },
        onEdit = { onEdit(real) },
    )
}

/** A task on the selected day; a repeating task's later date is a read-only copy. */
@Composable
private fun CalendarTaskRow(
    task: TaskEntity,
    state: CalendarUiState,
    vm: CalendarViewModel,
    messenger: com.allenpeter.dailytracker.ui.Messenger,
    onEdit: (TaskEntity) -> Unit,
    onDelete: (TaskEntity) -> Unit,
) {
    val real = state.real[task.id] ?: task
    val copy = com.allenpeter.dailytracker.ui.tasks.RepeatCopies.isCopy(task, state.real)
    val now = System.currentTimeMillis()
    TaskRow(
        task = task,
        today = state.today,
        showDate = false,
        onToggle = {
            if (copy) {
                messenger.show(
                    "This repeat is for ${Dates.relativeDayLabel(state.selected, state.today)} — tick it off on the day. " +
                        "Next due: ${real.epochDay?.let { Dates.relativeDayLabel(LocalDate.ofEpochDay(it), state.today) } ?: "today"}.",
                )
            } else {
                vm.toggle(task)
            }
        },
        onEdit = { onEdit(real) },
        onDelete = { onDelete(real) },
        countdown = com.allenpeter.dailytracker.domain.Countdown.late(task.remindAt, task.epochDay, task.done, now)
            ?: com.allenpeter.dailytracker.domain.Countdown.of(task.remindAt, task.epochDay, task.done, now),
    )
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    today: LocalDate,
    selected: LocalDate,
    tasks: Map<LocalDate, Int>,
    events: Set<LocalDate>,
    spent: Map<LocalDate, Long>,
    onSelect: (LocalDate) -> Unit,
    onMonth: (YearMonth) -> Unit,
) {
    val first = remember { Dates.firstDayOfWeek() }
    val labels = remember(first) { Dates.weekdayLabels(first).map { it.take(1).uppercase() } }
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val c = Tracker.colors
    val ink = MaterialTheme.colorScheme.onSurface
    val eventColor = c.income
    // The spending bar grows with the day's spend, relative to the month's biggest day.
    val maxSpent = remember(spent, month) { spent.filterKeys { YearMonth.from(it) == month }.values.maxOrNull() ?: 0L }
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .clip(shape)
            .background(c.card)
            .border(1.dp, c.line, shape)
            .padding(horizontal = 6.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            labels.forEach {
                Text(it, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = c.faint)
            }
        }
        // Months slide smoothly under the finger (a pager), like the week strip.
        val center = 1_200
        val anchor = remember { YearMonth.now() }
        fun monthOf(page: Int): YearMonth = anchor.plusMonths((page - center).toLong())
        fun pageOf(m: YearMonth): Int = center + java.time.temporal.ChronoUnit.MONTHS.between(anchor, m).toInt()
        val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = pageOf(month)) { center * 2 }
        val currentMonth by androidx.compose.runtime.rememberUpdatedState(month)
        val currentOnMonth by androidx.compose.runtime.rememberUpdatedState(onMonth)
        // Arrows or "Today" changed the month: slide there.
        LaunchedEffect(month) {
            val p = pageOf(month)
            if (p != pager.currentPage) pager.animateScrollToPage(p)
        }
        // A swipe settled on another month: show it.
        LaunchedEffect(pager) {
            androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { p ->
                if (monthOf(p) != currentMonth) currentOnMonth(monthOf(p))
            }
        }
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth(),
            beyondViewportPageCount = 1,
            verticalAlignment = Alignment.Top,
        ) { page ->
          val pageMonth = monthOf(page)
          val cells = remember(pageMonth, first) { Dates.monthGrid(pageMonth, first) }
          Column {
            Spacer(Modifier.height(6.dp))
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        Box(Modifier.weight(1f).padding(2.dp).height(52.dp)) {
                            if (day != null) {
                                val isSel = day == selected
                                val isToday = day == today
                                val past = day.isBefore(today)
                                val weekend = day.dayOfWeek == java.time.DayOfWeek.SATURDAY || day.dayOfWeek == java.time.DayOfWeek.SUNDAY
                                val nTasks = tasks[day] ?: 0
                                val hasEvent = day in events
                                val spend = spent[day] ?: 0L
                                val label = Dates.longDay(day) + listOfNotNull(
                                    if (nTasks > 0) "$nTasks to do" else null,
                                    if (hasEvent) "calendar events" else null,
                                    if (spend > 0) "money spent" else null,
                                ).joinToString(", ", prefix = if (nTasks > 0 || hasEvent || spend > 0) ", " else "")
                                Column(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            when {
                                                isSel -> primary
                                                weekend -> c.card2.copy(alpha = 0.7f)
                                                else -> Color.Transparent
                                            },
                                        )
                                        .then(if (isToday && !isSel) Modifier.border(1.5.dp, primary, RoundedCornerShape(12.dp)) else Modifier)
                                        .selectable(selected = isSel, role = Role.Button) { onSelect(day) }
                                        .semantics { contentDescription = label }
                                        .padding(top = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        day.dayOfMonth.toString(),
                                        style = NumberStyles.small.copy(fontWeight = if (isSel || isToday) FontWeight.ExtraBold else FontWeight.SemiBold),
                                        color = when {
                                            isSel -> onPrimary
                                            isToday -> primary
                                            past -> c.faint
                                            else -> ink
                                        },
                                    )
                                    // Dots: one per task (up to 3), plus a green one for calendar events.
                                    Row(Modifier.padding(top = 3.dp).height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        repeat(nTasks.coerceAtMost(3)) {
                                            Box(Modifier.size(5.dp).clip(CircleShape).background(if (isSel) onPrimary else primary.copy(alpha = if (past) 0.5f else 1f)))
                                        }
                                        if (hasEvent) Box(Modifier.size(5.dp).clip(CircleShape).background(if (isSel) onPrimary else eventColor))
                                    }
                                    // Spending: a short red bar that grows with the amount.
                                    if (spend > 0 && maxSpent > 0) {
                                        val w = (6f + 20f * (spend.toFloat() / maxSpent)).dp
                                        Box(
                                            Modifier
                                                .padding(top = 3.dp)
                                                .width(w)
                                                .height(3.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(if (isSel) onPrimary else c.expense.copy(alpha = if (past) 0.6f else 1f)),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
          }
        }
        // Key: what the marks mean.
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            LegendMark(primary, "Tasks", bar = false)
            LegendMark(eventColor, "Events", bar = false)
            LegendMark(c.expense, "Spent", bar = true)
        }
    }
}

@Composable
private fun LegendMark(color: Color, text: String, bar: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = if (bar) 12.dp else 6.dp, height = if (bar) 3.dp else 6.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = Tracker.colors.faint)
    }
}

/** A group header on the selected day: coloured icon, name, and a short count ("4 to do · 3 done"). */
@Composable
private fun DaySection(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String, tint: Color) {
    Row(
        Modifier.fillMaxWidth().padding(start = 2.dp, top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text(detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Suppress("unused")
@Composable
private fun DaySectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

/** A day with this many things on it gets the week strip, so its list has room. */
private const val BUSY_DAY = 6
