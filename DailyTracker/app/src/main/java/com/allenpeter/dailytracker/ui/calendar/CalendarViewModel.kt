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

/** What the month grid shows under each day number. */
data class DayMarks(val taskCount: Int, val hasIncome: Boolean, val hasExpense: Boolean)

data class CalendarUiState(
    val loading: Boolean = true,
    val currencyCode: String = "USD",
    val month: YearMonth = YearMonth.now(),
    val today: LocalDate = LocalDate.now(),
    val selected: LocalDate = LocalDate.now(),
    val marks: Map<LocalDate, DayMarks> = emptyMap(),
    val dayTasks: List<TaskEntity> = emptyList(),
    val dayTx: List<TxEntity> = emptyList(),
    val dayTotals: Totals = Totals.ZERO,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(
    private val repository: TrackerRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private val month = MutableStateFlow(YearMonth.now())
    private val selected = MutableStateFlow(LocalDate.now())

    private val monthMarks = month.flatMapLatest { m ->
        val range = Dates.monthRange(m)
        combine(repository.tasksBetween(range), repository.txBetween(range)) { tasks, txs ->
            val byDayTasks = tasks.groupBy { it.epochDay }
            val byDayTx = txs.groupBy { it.epochDay }
            (byDayTasks.keys.filterNotNull() + byDayTx.keys).toSet().associate { day ->
                val t = byDayTx[day].orEmpty()
                LocalDate.ofEpochDay(day) to DayMarks(
                    taskCount = byDayTasks[day]?.size ?: 0,
                    hasIncome = t.any { it.type == TxType.INCOME.name },
                    hasExpense = t.any { it.type == TxType.EXPENSE.name },
                )
            }
        }
    }

    private val dayData = selected.flatMapLatest { day ->
        val e = day.toEpochDay()
        combine(repository.tasksBetween(e..e), repository.txBetween(e..e)) { tasks, txs -> tasks to txs }
    }

    val state: StateFlow<CalendarUiState> = combine(
        month,
        selected,
        monthMarks,
        dayData,
        settingsRepository.settings,
    ) { m, sel, marks, (tasks, txs), settings ->
        CalendarUiState(
            loading = false,
            currencyCode = settings.currencyCode,
            month = m,
            today = LocalDate.now(),
            selected = sel,
            marks = marks,
            dayTasks = tasks,
            dayTx = txs,
            dayTotals = Totals.of(txs, { TxType.fromName(it.type) }, { it.amountCents }),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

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

    fun select(day: LocalDate) {
        selected.value = day
    }

    fun addTask(text: String) {
        if (text.isBlank()) return
        val day = selected.value
        viewModelScope.launch { repository.addTask(text, day.toEpochDay()) }
    }

    fun toggle(task: TaskEntity) {
        viewModelScope.launch { repository.updateTask(task.copy(done = !task.done)) }
    }

    fun update(task: TaskEntity) {
        viewModelScope.launch { repository.updateTask(task) }
    }

    fun delete(task: TaskEntity) {
        viewModelScope.launch { repository.deleteTask(task) }
    }

    fun restore(task: TaskEntity) {
        viewModelScope.launch { repository.restoreTasks(listOf(task)) }
    }
}
