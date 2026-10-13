package com.allenpeter.dailytracker.ui.daybook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.data.SettingsRepository
import com.allenpeter.dailytracker.data.TrackerRepository
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Category
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.Period
import com.allenpeter.dailytracker.domain.Totals
import com.allenpeter.dailytracker.domain.TxType
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CategoryBar(
    val category: Category,
    val totalCents: Long,
    /** Share of the type's total (for the "· 34%" label). */
    val share: Float,
    /** Length relative to the biggest category (for the bar), as in V1. */
    val barFraction: Float,
)

data class TxDay(val day: LocalDate, val label: String, val netCents: Long, val items: List<TxEntity>)

data class DaybookUiState(
    val loading: Boolean = true,
    val currencyCode: String = "USD",
    val period: Period = Period.THIS_MONTH,
    val balanceCents: Long = 0,
    val totals: Totals = Totals.ZERO,
    val breakdown: TxType = TxType.EXPENSE,
    val bars: List<CategoryBar> = emptyList(),
    val days: List<TxDay> = emptyList(),
    val count: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DaybookViewModel(
    private val repository: TrackerRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val breakdown = MutableStateFlow(TxType.EXPENSE)
    private val today = MutableStateFlow(LocalDate.now())

    private val periodItems = combine(settingsRepository.settings.map { it.period }.distinctUntilChanged(), today) { p, d -> p to d }
        .flatMapLatest { (p, d) -> repository.txBetween(p.range(d)) }

    val state: StateFlow<DaybookUiState> = combine(
        settingsRepository.settings,
        repository.balance(),
        periodItems,
        breakdown,
        today,
    ) { settings, balance, items, type, day ->
        val totals = Totals.of(items, { TxType.fromName(it.type) }, { it.amountCents })
        DaybookUiState(
            loading = false,
            currencyCode = settings.currencyCode,
            period = settings.period,
            balanceCents = balance,
            totals = totals,
            breakdown = type,
            bars = bars(items, type),
            days = items.groupBy { it.epochDay }
                .map { (epochDay, list) ->
                    val d = LocalDate.ofEpochDay(epochDay)
                    TxDay(
                        day = d,
                        label = Dates.relativeDayLabel(d, day),
                        netCents = Totals.of(list, { TxType.fromName(it.type) }, { it.amountCents }).netCents,
                        items = list,
                    )
                }
                .sortedByDescending { it.day },
            count = items.size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DaybookUiState())

    private fun bars(items: List<TxEntity>, type: TxType): List<CategoryBar> {
        val byCat = items.filter { it.type == type.name }.groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }
        if (byCat.isEmpty()) return emptyList()
        val total = byCat.values.sum().toFloat()
        val max = byCat.values.max().toFloat()
        return byCat.entries
            .sortedByDescending { it.value }
            .map { (name, cents) ->
                CategoryBar(Categories.find(type, name), cents, cents / total, cents / max)
            }
    }

    fun refreshDate() {
        today.value = LocalDate.now()
    }

    fun setPeriod(period: Period) {
        viewModelScope.launch { settingsRepository.setPeriod(period) }
    }

    fun setBreakdown(type: TxType) {
        breakdown.value = type
    }

    fun delete(tx: TxEntity) {
        viewModelScope.launch { repository.deleteTx(tx) }
    }

    fun restore(tx: TxEntity) {
        viewModelScope.launch { repository.restoreTx(tx) }
    }
}
