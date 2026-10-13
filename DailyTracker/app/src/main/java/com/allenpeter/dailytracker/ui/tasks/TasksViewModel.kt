package com.allenpeter.dailytracker.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.data.TrackerRepository
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.Motivation
import com.allenpeter.dailytracker.domain.MotivationTier
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TaskFilter(val label: String) { ALL("All"), TODAY("Today"), UPCOMING("Upcoming"), DONE("Completed") }

data class TasksUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val filter: TaskFilter = TaskFilter.ALL,
    val tasks: List<TaskEntity> = emptyList(),
    val done: Int = 0,
    val total: Int = 0,
    val anyCompleted: Boolean = false,
    val tier: MotivationTier? = null,
    val message: String = "",
)

class TasksViewModel(private val repository: TrackerRepository) : ViewModel() {

    private val filter = MutableStateFlow(TaskFilter.ALL)
    private val today = MutableStateFlow(LocalDate.now())

    // The encouragement line only changes when the tier changes, like V1.
    private var lastTier: MotivationTier? = null
    private var lastMessage = ""

    val state: StateFlow<TasksUiState> = combine(repository.allTasks(), filter, today) { all, f, day ->
        val todayEpoch = day.toEpochDay()
        val visible = when (f) {
            TaskFilter.ALL -> all
            // Today also shows anything overdue and still open, so nothing slips through.
            TaskFilter.TODAY -> all.filter { t ->
                val d = t.epochDay
                d == todayEpoch || (d != null && d < todayEpoch && !t.done)
            }
            TaskFilter.UPCOMING -> all.filter { t -> (t.epochDay ?: Long.MIN_VALUE) > todayEpoch }
            TaskFilter.DONE -> all.filter { it.done }
        }
        val done = visible.count { it.done }
        val tier = if (f == TaskFilter.DONE) null else Motivation.tier(done, visible.size)
        if (tier != lastTier) {
            lastTier = tier
            lastMessage = tier?.let { Motivation.message(it) } ?: ""
        }
        TasksUiState(
            loading = false,
            today = day,
            filter = f,
            tasks = visible,
            done = done,
            total = visible.size,
            anyCompleted = all.any { it.done },
            tier = tier,
            message = lastMessage,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TasksUiState())

    fun refreshDate() {
        today.value = LocalDate.now()
    }

    fun setFilter(f: TaskFilter) = filter.update { f }

    fun add(text: String, date: LocalDate?) {
        if (text.isBlank()) return
        viewModelScope.launch { repository.addTask(text, date?.toEpochDay()) }
    }

    fun toggle(task: TaskEntity) {
        viewModelScope.launch { repository.updateTask(task.copy(done = !task.done)) }
    }

    fun update(task: TaskEntity) {
        if (task.text.isBlank()) return
        viewModelScope.launch { repository.updateTask(task) }
    }

    fun delete(task: TaskEntity) {
        viewModelScope.launch { repository.deleteTask(task) }
    }

    fun restore(tasks: List<TaskEntity>) {
        viewModelScope.launch { repository.restoreTasks(tasks) }
    }

    /** Calls [onCleared] with the removed tasks so the screen can offer Undo. */
    fun clearCompleted(onCleared: (List<TaskEntity>) -> Unit) {
        viewModelScope.launch { onCleared(repository.clearCompleted()) }
    }
}
