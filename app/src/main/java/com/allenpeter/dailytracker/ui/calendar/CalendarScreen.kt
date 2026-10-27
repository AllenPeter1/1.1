package com.allenpeter.dailytracker.ui.calendar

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
            com.allenpeter.dailytracker.data.PhoneCalendar.eventDays(calContext, state.month.atDay(1), state.month.atEndOfMonth())
        }
    }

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
                month = state.month,
                showToday = state.month != YearMonth.from(state.today) || state.selected != state.today,
                onPrev = vm::previousMonth,
                onNext = vm::nextMonth,
                onToday = vm::goToday,
            )
        }
        item(key = "grid") {
            Box(Modifier.tourTarget(com.allenpeter.dailytracker.ui.tour.TourIds.GRID)) {
            MonthGrid(
                month = state.month,
                today = state.today,
                selected = state.selected,
                busy = state.busyDays + eventDays,
                onSelect = vm::select,
                onSwipe = { forward -> if (forward) vm.nextMonth() else vm.previousMonth() },
            )
            }
        }
        item(key = "divider") { HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Tracker.colors.line) }
        item(key = "dayTitle") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    dayTitle(state.selected, state.today),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (state.dayTx.isNotEmpty()) {
                    val (text, color) = netAmount(state.dayTotals.netCents, state.currencyCode)
                    Text(text, style = NumberStyles.small, color = color)
                }
            }
        }
        if (calendar.allowed || calendar.dismissed) {
            item(key = "calSwitch") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.FilterChip(
                        selected = true,
                        onClick = {},
                        label = { Text("Daysum") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.EventNote, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                    androidx.compose.material3.FilterChip(
                        selected = calendar.allowed && showCal,
                        onClick = {
                            if (!calendar.allowed) {
                                // Said no before: ask again (or open Android settings if it won't ask).
                                showCal = true
                                calendar.request()
                            } else {
                                showCal = !showCal
                                com.allenpeter.dailytracker.data.PhoneCalendar.setShowing(calContext, showCal)
                            }
                        },
                        label = { Text(if (calendar.allowed && showCal) "Google Calendar: On" else "Google Calendar: Off") },
                        leadingIcon = {
                            Icon(
                                if (calendar.allowed && showCal) Icons.Rounded.CheckCircle else Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }
        }
        if (!calendar.allowed && !calendar.dismissed) {
            item(key = "calInvite") { com.allenpeter.dailytracker.ui.components.CalendarInviteCard(calendar) }
        }
        // Three clear groups, each with its own header: meetings from the phone's calendar,
        // Daysum tasks (to do first, by time; done at the bottom), and money for the day.
        if (events.isNotEmpty()) {
            item(key = "calLabel") {
                DaySection(
                    icon = Icons.Rounded.CalendarMonth,
                    title = "Meetings & events",
                    detail = "${events.size} from Google Calendar",
                    tint = Color(0xFF0B6BCB),
                )
            }
        }
        items(events, key = { "e${it.id}-${it.start}" }) { e ->
            com.allenpeter.dailytracker.ui.components.PhoneEventRow(e, Modifier.animateItem())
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
        val sortedTasks = state.dayTasks.sortedWith(
            compareBy<TaskEntity>({ it.done }, { it.remindAt == null }, { it.remindAt ?: 0L }),
        )
        if (sortedTasks.isNotEmpty()) {
            item(key = "taskLabel") {
                val open = sortedTasks.count { !it.done }
                val finished = sortedTasks.size - open
                DaySection(
                    icon = Icons.Rounded.CheckCircle,
                    title = "Tasks",
                    detail = listOfNotNull(
                        if (open > 0) "$open to do" else null,
                        if (finished > 0) "$finished done" else null,
                    ).joinToString(" · "),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        items(sortedTasks, key = { "t" + it.id }) { task ->
            // A repeating task's later date shows as a copy: edit/delete change the real task,
            // and it can be ticked off once that day comes.
            val real = state.real[task.id] ?: task
            val copy = com.allenpeter.dailytracker.ui.tasks.RepeatCopies.isCopy(task, state.real)
            TaskRow(
                task = task,
                today = state.today,
                showDate = false,
                onToggle = {
                    if (copy) {
                        messenger.show(
                            "This repeat is for ${com.allenpeter.dailytracker.domain.Dates.relativeDayLabel(state.selected, state.today)} — tick it off on the day. " +
                                "Next due: ${real.epochDay?.let { com.allenpeter.dailytracker.domain.Dates.relativeDayLabel(LocalDate.ofEpochDay(it), state.today) } ?: "today"}.",
                        )
                    } else {
                        vm.toggle(task)
                    }
                },
                onEdit = { editing = real },
                onDelete = { deleteWithUndo(real) },
                modifier = Modifier.animateItem(),
                countdown = com.allenpeter.dailytracker.domain.Countdown.of(task.remindAt, task.epochDay, task.done, System.currentTimeMillis()),
            )
        }
        if (state.dayTx.isNotEmpty()) {
            item(key = "moneyLabel") {
                val t = state.dayTotals
                DaySection(
                    icon = Icons.Rounded.AccountBalanceWallet,
                    title = "Money",
                    detail = listOfNotNull(
                        if (t.expenseCents > 0) "Spent " + com.allenpeter.dailytracker.domain.Money.format(t.expenseCents, state.currencyCode) else null,
                        if (t.incomeCents > 0) "In " + com.allenpeter.dailytracker.domain.Money.format(t.incomeCents, state.currencyCode) else null,
                    ).joinToString(" · ").ifEmpty { "${state.dayTx.size} entries" },
                    tint = Tracker.colors.expense,
                )
            }
        }
        items(state.dayTx, key = { "x" + it.id }) { tx ->
            TxRow(tx = tx, currencyCode = state.currencyCode, onOpen = { onOpenEntry(tx.id) }, modifier = Modifier.animateItem())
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
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
) {
    val name = month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
        .replaceFirstChar { it.titlecase(Locale.getDefault()) }
    val title = if (month.year == LocalDate.now().year) name else "$name ${month.year}"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (showToday) TextButton(onClick = onToday) { Text("Today") }
        IconButton(onClick = onPrev) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous month") }
        IconButton(onClick = onNext) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next month") }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    today: LocalDate,
    selected: LocalDate,
    busy: Set<LocalDate>,
    onSelect: (LocalDate) -> Unit,
    onSwipe: (forward: Boolean) -> Unit,
) {
    val first = remember { Dates.firstDayOfWeek() }
    val labels = remember(first) { Dates.weekdayLabels(first).map { it.take(1).uppercase() } }
    val cells = remember(month, first) { Dates.monthGrid(month, first) }
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val faint = Tracker.colors.faint
    val ink = MaterialTheme.colorScheme.onSurface

    Column(
        Modifier.pointerInput(month) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = { if (total < -80f) onSwipe(true) else if (total > 80f) onSwipe(false) },
            ) { _, amount -> total += amount }
        },
    ) {
        Row(Modifier.fillMaxWidth()) {
            labels.forEach {
                Text(
                    it,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    color = faint,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.TopCenter) {
                        if (day != null) {
                            val isSel = day == selected
                            val isToday = day == today
                            val label = Dates.longDay(day) + (if (day in busy) ", has items" else "")
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .selectable(selected = isSel, role = Role.Button) { onSelect(day) }
                                    .semantics { contentDescription = label },
                            ) {
                                Box(
                                    Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(if (isSel) primary else Color.Transparent)
                                        .then(if (isToday && !isSel) Modifier.border(1.5.dp, primary, CircleShape) else Modifier),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        day.dayOfMonth.toString(),
                                        style = NumberStyles.small.copy(
                                            fontWeight = if (isSel || isToday) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        ),
                                        color = when {
                                            isSel -> onPrimary
                                            isToday -> primary
                                            day.isBefore(today) -> faint
                                            else -> ink
                                        },
                                    )
                                }
                                Box(
                                    Modifier
                                        .padding(top = 2.dp)
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(if (day in busy && !isSel) primary else Color.Transparent),
                                )
                            }
                        }
                    }
                }
            }
        }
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
