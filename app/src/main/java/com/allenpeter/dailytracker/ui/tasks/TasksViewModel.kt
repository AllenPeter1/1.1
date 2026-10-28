package com.allenpeter.dailytracker.ui.tasks

import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.data.db.inMainTotals
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.data.SettingsRepository
import com.allenpeter.dailytracker.data.TrackerRepository
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.BudgetStatus
import com.allenpeter.dailytracker.domain.Motivation
import com.allenpeter.dailytracker.domain.MotivationTier
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TaskTab(val label: String) { TODAY("Today"), UPCOMING("Upcoming"), DONE("Done") }

data class HomeUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val tab: TaskTab = TaskTab.TODAY,
    val tasks: List<TaskEntity> = emptyList(),
    val todayDone: Int = 0,
    val todayTotal: Int = 0,
    val overdue: Int = 0,
    val message: String = "",
    val currencyCode: String = "USD",
    val spentToday: Long = 0,
    val budget: BudgetStatus? = null,
    val counts: Map<TaskTab, Int> = emptyMap(),
    /** Lists used by tasks ("Work", "Home" …) for the filter chips; empty hides the row. */
    val lists: List<String> = emptyList(),
    /** Every list name ever used, for picking a tag when adding or editing a task. */
    val allLists: List<String> = emptyList(),
    /** Selected list filter; null = all tasks. */
    val list: String? = null,
    /** For the bell: overdue tasks first, then today's reminders still to come or just missed. */
    val alerts: List<TaskAlert> = emptyList(),
    /** Every task by id — to tell a repeating task's future copy (Upcoming) from the task itself. */
    val real: Map<Long, TaskEntity> = emptyMap(),
    /** Money at a glance for the hero card: the last 7 days and this month. */
    val glance: MoneyGlance = MoneyGlance(),
)

/** The hero card's money page and sparkline. [week] = spending per day, oldest first, today last. */
data class MoneyGlance(
    val week: List<Long> = emptyList(),
    val monthIn: Long = 0,
    val monthOut: Long = 0,
    val topCategory: String? = null,
)

/** One line in the bell / island: an overdue task or a reminder set for today. */
data class TaskAlert(val task: TaskEntity, val overdue: Boolean)

/** How far ahead Upcoming lists the later dates of repeating tasks. */
private const val UPCOMING_DAYS = 14L

@OptIn(ExperimentalCoroutinesApi::class)
class TasksViewModel(
    private val repository: TrackerRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private val tab = MutableStateFlow(TaskTab.TODAY)
    private val listFilter = MutableStateFlow<String?>(null)
    private val filters = combine(tab, listFilter, repository.taskLists()) { t, l, all -> Triple(t, l?.takeIf { it in all }, all) }
    private val today = MutableStateFlow(LocalDate.now())

    // The encouragement line only changes when the tier changes, so it doesn't flicker.
    private var lastTier: MotivationTier? = null
    private var lastMessage = ""

    private val money = today.flatMapLatest { d ->
        val e = d.toEpochDay()
        val m0 = d.withDayOfMonth(1).toEpochDay()
        combine(
            repository.spent(e..e),
            repository.spent(m0..e),
            repository.txBetween(minOf(m0, e - 6)..e),
        ) { day, month, txs ->
            val main = txs.filter { it.inMainTotals }
            val spend = main.filter { it.type == TxType.EXPENSE.name }
            val week = (6 downTo 0).map { k -> spend.filter { it.epochDay == e - k }.sumOf { it.amountCents } }
            val monthTx = main.filter { it.epochDay >= m0 }
            val monthSpend = monthTx.filter { it.type == TxType.EXPENSE.name }
            Triple(
                day,
                month,
                MoneyGlance(
                    week = week,
                    monthIn = monthTx.filter { it.type == TxType.INCOME.name }.sumOf { it.amountCents },
                    monthOut = monthSpend.sumOf { it.amountCents },
                    topCategory = monthSpend.groupBy { it.category }.maxByOrNull { (_, l) -> l.sumOf { it.amountCents } }?.key,
                ),
            )
        }
    }

    val state: StateFlow<HomeUiState> = combine(
        repository.allTasks(),
        filters,
        today,
        money,
        settingsRepository.settings,
    ) { everything, (t, chosenList, _), day, (spentDay, spentMonth, glance), settings ->
        val e = day.toEpochDay()
        fun inToday(task: TaskEntity): Boolean {
            val d = task.epochDay
            return d == e || (!task.done && (d == null || d < e))
        }
        // List chips (Personal, Work …) only for lists that have tasks in the tab being shown:
        // Today shows lists with something still to do today, Upcoming the lists of later tasks,
        // Done the lists of finished ones. A "Shopping" task next Saturday doesn't add a chip to Today.
        val inTab = when (t) {
            // Today: only lists with something still to do; once a list's tasks are done its chip goes.
            TaskTab.TODAY -> everything.filter { inToday(it) && !it.done }
            TaskTab.UPCOMING -> everything.filter { !it.done && (it.epochDay ?: Long.MIN_VALUE) > e }
            TaskTab.DONE -> everything.filter { it.done }
        }
        val lists = inTab.mapNotNull { it.listName?.takeIf { n -> n.isNotBlank() } }.distinct().sorted()
        val selectedList = chosenList?.takeIf { it in lists }
        val all = if (selectedList == null) everything else everything.filter { it.listName == selectedList }
        val todayList = all.filter(::inToday)
        val upcomingReal = all.filter { !it.done && (it.epochDay ?: Long.MIN_VALUE) > e }
        // Weekly / monthly / yearly tasks also show their next dates in the coming two weeks
        // ("Internal CCB Meeting" tomorrow, then again Tue 3 Nov). Daily ones would fill the list,
        // so they show once.
        val horizon = day.plusDays(UPCOMING_DAYS)
        val copies = all.filter { !it.done && it.epochDay != null }
            .filterNot { com.allenpeter.dailytracker.domain.RepeatRule.parse(it.repeatRule).isFrequent }
            .flatMap { RepeatCopies.of(it, day.plusDays(1), horizon, max = 4) }
        val upcoming = (upcomingReal + copies).sortedWith(compareBy<TaskEntity> { it.epochDay ?: Long.MAX_VALUE }.thenBy { it.remindAt ?: Long.MAX_VALUE })
        // Most recently finished first (older tasks without a done time: by their day).
        val done = all.filter { it.done }
            .sortedWith(compareBy<TaskEntity> { it.doneAt == null }.thenByDescending { it.doneAt ?: ((it.epochDay ?: 0L) * 86_400_000L) })
        val dueToday = everything.filter { it.epochDay == e }
        val doneToday = dueToday.count { it.done }
        val tier = Motivation.tier(doneToday, dueToday.size)
        if (tier != lastTier) {
            lastTier = tier
            lastMessage = tier?.let { Motivation.message(it) } ?: ""
        }
        HomeUiState(
            loading = false,
            today = day,
            tab = t,
            tasks = when (t) {
                TaskTab.TODAY -> todayList
                TaskTab.UPCOMING -> upcoming
                TaskTab.DONE -> done
            },
            todayDone = doneToday,
            todayTotal = dueToday.size,
            overdue = everything.count { !it.done && it.epochDay != null && it.epochDay < e },
            message = lastMessage,
            currencyCode = settings.currencyCode,
            spentToday = spentDay,
            budget = BudgetStatus.of(settings.budgetCents, spentMonth, day),
            lists = lists,
            allLists = everything.mapNotNull { it.listName?.takeIf { n -> n.isNotBlank() } }.distinct().sorted(),
            list = selectedList,
            alerts = alertsFor(everything, day),
            real = everything.associateBy { it.id },
            glance = glance,
            counts = mapOf(
                TaskTab.TODAY to todayList.count { !it.done },
                TaskTab.UPCOMING to upcomingReal.size,
                TaskTab.DONE to done.size,
            ),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private fun alertsFor(tasks: List<TaskEntity>, day: LocalDate): List<TaskAlert> {
        val e = day.toEpochDay()
        val zone = java.time.ZoneId.systemDefault()
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val open = tasks.filter { !it.done }
        val overdue = open.filter { it.epochDay != null && it.epochDay < e }.sortedBy { it.epochDay }
        // Reminders for today and tomorrow — "Needs your attention" is about now, not next week.
        val weekEnd = day.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val reminders = open.filter { t -> t !in overdue && t.remindAt != null && t.remindAt in start until weekEnd }
            .sortedBy { it.remindAt }
        return overdue.map { TaskAlert(it, overdue = true) } + reminders.map { TaskAlert(it, overdue = false) }
    }

    /** Alerts the user has already been told about (null = not loaded yet), so only new ones ring. */
    var seenAlerts: Set<Long>? = null

    fun refreshDate() {
        today.value = LocalDate.now()
    }

    fun setTab(t: TaskTab) {
        tab.value = t
    }

    fun setList(name: String?) {
        listFilter.value = name
    }

    fun quickAdd(text: String) {
        if (text.isBlank()) return
        val day = if (tab.value == TaskTab.UPCOMING) LocalDate.now().plusDays(1) else LocalDate.now()
        viewModelScope.launch { repository.addTask(text, day.toEpochDay()) }
    }

    /** [onMoved] gets the next date when a repeating task rolls forward. */
    fun toggle(task: TaskEntity, onMoved: (LocalDate) -> Unit = {}) {
        viewModelScope.launch { repository.toggleTask(task)?.let(onMoved) }
    }

    fun undoRepeat(task: TaskEntity) {
        viewModelScope.launch { repository.undoRepeatTick(task) }
    }

    fun save(task: TaskEntity) {
        if (task.text.isBlank()) return
        viewModelScope.launch { if (task.id > 0) repository.updateTask(task) else repository.addTask(task) }
    }

    fun delete(task: TaskEntity) {
        viewModelScope.launch { repository.deleteTask(task) }
    }

    fun restore(task: TaskEntity) {
        viewModelScope.launch { repository.restoreTasks(listOf(task)) }
    }
}
