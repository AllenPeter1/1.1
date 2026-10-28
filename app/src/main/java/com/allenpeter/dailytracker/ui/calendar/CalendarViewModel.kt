package com.allenpeter.dailytracker.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.data.SettingsRepository
import com.allenpeter.dailytracker.data.TrackerRepository
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.Totals
import com.allenpeter.dailytracker.domain.TxType
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CalendarUiState(
    val loading: Boolean = true,
    val currencyCode: String = "USD",
    val month: YearMonth = YearMonth.now(),
    val today: LocalDate = LocalDate.now(),
    val selected: LocalDate = LocalDate.now(),
    /** Days that have anything on them get one small dot. */
    val busyDays: Set<LocalDate> = emptySet(),
    /** How much is on each day (tasks, done or not, plus money entries) — for the month heatmap. */
    val dayLoad: Map<LocalDate, Int> = emptyMap(),
    /** Open tasks per day (incl. repeat dates) and money spent per day, for the rich day cells. */
    val dayTaskCount: Map<LocalDate, Int> = emptyMap(),
    val daySpent: Map<LocalDate, Long> = emptyMap(),
    /** The month at a glance: "14 tasks · spent AED 1,240". */
    val monthTasks: Int = 0,
    val monthSpentCents: Long = 0,
    val dayTasks: List<TaskEntity> = emptyList(),
    val dayTx: List<TxEntity> = emptyList(),
    val dayTotals: Totals = Totals.ZERO,
    /** Every task by id — to tell a repeating task's future copy from the task itself. */
    val real: Map<Long, TaskEntity> = emptyMap(),
)

private data class CalLoad(
    val counts: Map<LocalDate, Int>,
    val taskCount: Map<LocalDate, Int>,
    val spent: Map<LocalDate, Long>,
    val monthTasks: Int,
    val monthSpent: Long,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(
    private val repository: TrackerRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private val month = MutableStateFlow(YearMonth.now())
    private val selected = MutableStateFlow(LocalDate.now())

    private val allTasks = repository.allTasks()

    /**
     * Days that get a dot: something still TO DO (an open task, or a repeating task's later date).
     * Money and finished tasks don't add dots, so the dots actually mean something.
     * The range reaches a week past each end of the month, for the week strip.
     */
    private val busy = month.flatMapLatest { m ->
        val monthRange = Dates.monthRange(m)
        val range = (monthRange.first - 7)..(monthRange.last + 7)
        combine(repository.tasksBetween(range), allTasks) { tasks, all ->
            val from = LocalDate.ofEpochDay(range.first)
            val to = LocalDate.ofEpochDay(range.last)
            val repeats = all.flatMap { com.allenpeter.dailytracker.ui.tasks.RepeatCopies.of(it, from, to) }.mapNotNull { it.epochDay }
            (tasks.filter { !it.done }.mapNotNull { it.epochDay } + repeats).toSet().map(LocalDate::ofEpochDay).toSet()
        }
    }

    /** Per-day load for the heatmap, and the month's totals. */
    private val load = month.flatMapLatest { m ->
        val monthRange = Dates.monthRange(m)
        val range = (monthRange.first - 7)..(monthRange.last + 7)
        combine(repository.tasksBetween(range), repository.txBetween(range), allTasks) { tasks, txs, all ->
            val from = LocalDate.ofEpochDay(range.first)
            val to = LocalDate.ofEpochDay(range.last)
            val copies = all.flatMap { com.allenpeter.dailytracker.ui.tasks.RepeatCopies.of(it, from, to) }
                .filter { c -> tasks.none { it.id == c.id && it.epochDay == c.epochDay } }
            val days = (tasks + copies).mapNotNull { it.epochDay } + txs.map { it.epochDay }
            val counts = days.groupingBy { LocalDate.ofEpochDay(it) }.eachCount()
            val inMonth = monthRange
            val spending = txs.filter { it.currency == null && it.category != "Transfer" && TxType.fromName(it.type) == TxType.EXPENSE }
            CalLoad(
                counts = counts,
                taskCount = (tasks.filter { !it.done } + copies).mapNotNull { it.epochDay }.groupingBy { LocalDate.ofEpochDay(it) }.eachCount(),
                spent = spending.groupBy { LocalDate.ofEpochDay(it.epochDay) }.mapValues { (_, l) -> l.sumOf { it.amountCents } },
                monthTasks = tasks.count { (it.epochDay ?: Long.MIN_VALUE) in inMonth },
                monthSpent = spending.filter { it.epochDay in inMonth }.sumOf { it.amountCents },
            )
        }
    }

    private val dayData = selected.flatMapLatest { day ->
        val e = day.toEpochDay()
        combine(repository.tasksBetween(e..e), repository.txBetween(e..e), allTasks) { tasks, txs, all ->
            // Plus repeating tasks that come back on this day (a read-only copy of each).
            val copies = all.flatMap { com.allenpeter.dailytracker.ui.tasks.RepeatCopies.of(it, day, day, max = 1) }
                .filter { c -> tasks.none { it.id == c.id } }
            Triple(tasks + copies, txs, all.associateBy { it.id })
        }
    }

    val state: StateFlow<CalendarUiState> = combine(
        combine(month, selected, ::Pair),
        busy,
        dayData,
        settingsRepository.settings,
        load,
    ) { (m, sel), busyDays, (tasks, txs, real), settings, ld ->
        CalendarUiState(
            dayLoad = ld.counts,
            dayTaskCount = ld.taskCount,
            daySpent = ld.spent,
            monthTasks = ld.monthTasks,
            monthSpentCents = ld.monthSpent,
            loading = false,
            currencyCode = settings.currencyCode,
            month = m,
            today = LocalDate.now(),
            selected = sel,
            busyDays = busyDays,
            dayTasks = tasks,
            dayTx = txs,
            real = real,
            dayTotals = Totals.of(txs.filter { it.currency == null && it.category != "Transfer" }, { TxType.fromName(it.type) }, { it.amountCents }),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    /** A swipe landed on another month. */
    fun showMonth(m: YearMonth) {
        month.value = m
    }

    fun previousMonth() {
        month.value = month.value.minusMonths(1)
    }

    fun nextMonth() {
        month.value = month.value.plusMonths(1)
    }

    fun goToday() {
        month.value = YearMonth.now()
        selected.value = LocalDate.now()
    }

    fun previousWeek() = select(selected.value.minusWeeks(1))

    fun nextWeek() = select(selected.value.plusWeeks(1))

    fun select(day: LocalDate) {
        selected.value = day
        if (YearMonth.from(day) != month.value) month.value = YearMonth.from(day)
    }

    fun toggle(task: TaskEntity) {
        viewModelScope.launch { repository.toggleTask(task) }
    }

    fun save(task: TaskEntity) {
        viewModelScope.launch { if (task.id > 0) repository.updateTask(task) else repository.addTask(task) }
    }

    fun delete(task: TaskEntity) {
        viewModelScope.launch { repository.deleteTask(task) }
    }

    fun restore(task: TaskEntity) {
        viewModelScope.launch { repository.restoreTasks(listOf(task)) }
    }
}
