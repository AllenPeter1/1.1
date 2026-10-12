package com.allenpeter.dailytracker.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.data.SettingsRepository
import com.allenpeter.dailytracker.data.TrackerRepository
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.EmptyState
import com.allenpeter.dailytracker.ui.components.SectionHeader
import com.allenpeter.dailytracker.ui.components.TxRow
import com.allenpeter.dailytracker.ui.tasks.TaskRow
import com.allenpeter.dailytracker.ui.tasks.TaskSheet
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val tasks: List<TaskEntity> = emptyList(),
    val txs: List<TxEntity> = emptyList(),
    val currencyCode: String = "USD",
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SearchViewModel(private val repository: TrackerRepository, settings: SettingsRepository) : ViewModel() {
    val query = MutableStateFlow("")

    private val results = query.debounce(150).flatMapLatest { q ->
        val t = q.trim()
        if (t.length < 2) flowOf(emptyList<TaskEntity>() to emptyList<TxEntity>())
        else combine(repository.searchTasks(t), repository.searchTx(t)) { a, b -> a to b }
    }

    val state: StateFlow<SearchUiState> = combine(query, results, settings.settings.map { it.currencyCode }) { q, (tasks, txs), cur ->
        SearchUiState(q, tasks, txs, cur)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun toggle(task: TaskEntity) {
        viewModelScope.launch { repository.toggleTask(task) }
    }

    fun save(task: TaskEntity) {
        viewModelScope.launch { repository.updateTask(task) }
    }

    fun delete(task: TaskEntity) {
        viewModelScope.launch { repository.deleteTask(task) }
    }
}

/** Find any task or money entry by its words (task text, note or category). */
@Composable
fun SearchScreen(onBack: () -> Unit, onOpenEntry: (Long) -> Unit) {
    val vm = appViewModel { c, _ -> SearchViewModel(c.repository, c.settingsRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val q by vm.query.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    var editing by remember { mutableStateOf<TaskEntity?>(null) }
    val today = remember { LocalDate.now() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "bar") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                val shape = RoundedCornerShape(24.dp)
                Row(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(shape)
                        .background(Tracker.colors.card)
                        .border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
                        .padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = Tracker.colors.faint, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (q.isEmpty()) Text("Search tasks, notes, categories", color = Tracker.colors.faint, style = MaterialTheme.typography.bodyLarge)
                        BasicTextField(
                            value = q,
                            onValueChange = { vm.query.value = it.take(60) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search" },
                        )
                    }
                    if (q.isNotEmpty()) {
                        IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") }
                    }
                }
            }
        }
        val searching = q.trim().length >= 2
        if (searching && state.tasks.isEmpty() && state.txs.isEmpty()) {
            item(key = "none") {
                EmptyState(Icons.Rounded.SearchOff, "No matches", "Try another word, like a shop name or category.")
            }
        }
        if (state.tasks.isNotEmpty()) {
            item(key = "th") { SectionHeader("Tasks · ${state.tasks.size}") }
            items(state.tasks, key = { "t" + it.id }) { task ->
                TaskRow(
                    task = task,
                    today = today,
                    onToggle = { vm.toggle(task) },
                    onEdit = { editing = task },
                    onDelete = { vm.delete(task) },
                )
            }
        }
        if (state.txs.isNotEmpty()) {
            item(key = "xh") { SectionHeader("Money · ${state.txs.size}") }
            items(state.txs, key = { "x" + it.id }) { tx ->
                TxRow(
                    tx = tx,
                    currencyCode = state.currencyCode,
                    onOpen = { onOpenEntry(tx.id) },
                    subtitleOverride = listOfNotNull(
                        Dates.relativeDayLabel(LocalDate.ofEpochDay(tx.epochDay), today),
                        tx.note.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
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
                vm.delete(task)
                editing = null
            },
        )
    }
}
