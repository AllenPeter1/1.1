package com.allenpeter.dailytracker.ui.daybook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.data.SettingsRepository
import com.allenpeter.dailytracker.data.TrackerRepository
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.BudgetStatus
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Category
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.Insights
import com.allenpeter.dailytracker.domain.MonthTotal
import com.allenpeter.dailytracker.domain.MonthlyTrend
import com.allenpeter.dailytracker.domain.MoneyInsights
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
import com.allenpeter.dailytracker.data.db.inMainTotals

data class CategoryBar(
    val category: Category,
    val totalCents: Long,
    /** Share of all spending in the period (for the "34%" label). */
    val share: Float,
    /** The top shops / people in this category ("Metro Restaurant · 2×"), up to 3. */
    val places: List<MoneyInsights.Place> = emptyList(),
)

/** One day's spending this month, for the daily bars. [top] is the biggest category that day. */
data class DayBar(val day: LocalDate, val cents: Long, val top: String?)

data class TxDay(val day: LocalDate, val label: String, val netCents: Long, val items: List<TxEntity>)

data class MonthInsight(val budget: BudgetStatus?, val compare: String?, val dailyAverageCents: Long, val spentCents: Long)

data class DaybookUiState(
    val loading: Boolean = true,
    val currencyCode: String = "USD",
    val period: Period = Period.THIS_MONTH,
    val totals: Totals = Totals.ZERO,
    val bars: List<CategoryBar> = emptyList(),
    val days: List<TxDay> = emptyList(),
    val count: Int = 0,
    val insight: MonthInsight = MonthInsight(null, null, 0, 0),
    /** Last 6 months, oldest first, for the trend chart. */
    val trend: List<MonthTotal> = emptyList(),
    /** This month's spending against each category's limit. */
    val categoryBudgets: List<com.allenpeter.dailytracker.domain.CategoryBudgets.Status> = emptyList(),
    val goals: List<com.allenpeter.dailytracker.domain.Goal> = emptyList(),
    /** In / out / transfers per currency, when more than the main currency is used. */
    val byCurrency: List<com.allenpeter.dailytracker.data.db.CurrencyTotals> = emptyList(),
    /** Every day of the current month (future days are 0), for the daily bars. */
    val daily: List<DayBar> = emptyList(),
    val today: LocalDate = LocalDate.now(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class DaybookViewModel(
    private val repository: TrackerRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val today = MutableStateFlow(LocalDate.now())

    private val periodItems = combine(settingsRepository.settings.map { it.period }.distinctUntilChanged(), today) { p, d -> p to d }
        .flatMapLatest { (p, d) -> repository.txBetween(p.range(d)) }

    private val month = combine(settingsRepository.settings.map { it.budgetCents }.distinctUntilChanged(), today) { b, d -> b to d }
        .flatMapLatest { (budget, d) ->
            val e = d.toEpochDay()
            combine(
                repository.spent(d.withDayOfMonth(1).toEpochDay()..e),
                repository.spent(Insights.sameDaysLastMonth(d)),
            ) { now, before ->
                MonthInsight(
                    budget = BudgetStatus.of(budget, now, d),
                    compare = Insights.compareMessage(now, before),
                    dailyAverageCents = Insights.dailyAverage(now, d),
                    spentCents = now,
                )
            }
        }

    private val trend = today.flatMapLatest { d ->
        repository.txBetween(d.minusMonths(5).withDayOfMonth(1).toEpochDay()..d.toEpochDay())
            .map { all -> all.filter { it.inMainTotals } }
            .map { list -> MonthlyTrend.of(list, d, 6, { it.epochDay }, { TxType.fromName(it.type) }, { it.amountCents }) }
    }

    /** This month's spending per category, for the category budgets. */
    private val monthByCategory = today.flatMapLatest { d ->
        repository.txBetween(d.withDayOfMonth(1).toEpochDay()..d.toEpochDay()).map { list ->
            list.filter { it.type == TxType.EXPENSE.name && it.inMainTotals }.groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.amountCents } }
        }
    }

    private val byCurrency = combine(settingsRepository.settings.map { it.period }.distinctUntilChanged(), today) { p, d -> p to d }
        .flatMapLatest { (p, d) -> repository.byCurrency(p.range(d)) }

    /** Spending per day this month, for the "Daily" chart. */
    private val daily = today.flatMapLatest { d ->
        repository.txBetween(d.withDayOfMonth(1).toEpochDay()..d.withDayOfMonth(d.lengthOfMonth()).toEpochDay()).map { list ->
            val byDay = list.filter { it.type == TxType.EXPENSE.name && it.inMainTotals }.groupBy { it.epochDay }
            (1..d.lengthOfMonth()).map { n ->
                val day = d.withDayOfMonth(n)
                val items = byDay[day.toEpochDay()].orEmpty()
                DayBar(day, items.sumOf { it.amountCents }, items.groupBy { it.category }.maxByOrNull { e -> e.value.sumOf { it.amountCents } }?.key)
            }
        }
    }

    private val trendAndCats = combine(trend, monthByCategory, byCurrency, daily) { t, c, fx, dl -> Quad(t, c, fx, dl) }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun spends(list: List<TxEntity>): List<MoneyInsights.Spend> =
        list.filter { it.type == TxType.EXPENSE.name && it.inMainTotals }
            .map { MoneyInsights.Spend(LocalDate.ofEpochDay(it.epochDay), it.category, it.amountCents, it.note) }



    val state: StateFlow<DaybookUiState> = combine(
        settingsRepository.settings,
        periodItems,
        month,
        today,
        trendAndCats,
    ) { settings, items, insight, day, (months, cats, fx, dailyBars) ->
        val main = items.filter { it.inMainTotals }
        DaybookUiState(
            loading = false,
            currencyCode = settings.currencyCode,
            period = settings.period,
            // Totals, bars and the trend are in the main currency only, without transfers.
            totals = Totals.of(main, { TxType.fromName(it.type) }, { it.amountCents }),
            bars = bars(main),
            days = items.groupBy { it.epochDay }
                .map { (epochDay, list) ->
                    val d = LocalDate.ofEpochDay(epochDay)
                    TxDay(
                        day = d,
                        label = Dates.relativeDayLabel(d, day),
                        netCents = Totals.of(list.filter { it.inMainTotals }, { TxType.fromName(it.type) }, { it.amountCents }).netCents,
                        items = list,
                    )
                }
                .sortedByDescending { it.day },
            count = items.size,
            insight = insight,
            trend = months,
            categoryBudgets = com.allenpeter.dailytracker.domain.CategoryBudgets.statuses(settings.categoryBudgets, cats),
            goals = settings.goals,
            byCurrency = fx.takeIf { list -> list.any { it.currency.isNotEmpty() || it.transferIn > 0 || it.transferOut > 0 } }.orEmpty(),
            daily = dailyBars,
            today = day,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DaybookUiState())

    private fun bars(items: List<TxEntity>): List<CategoryBar> {
        val byCat = items.filter { it.type == TxType.EXPENSE.name }.groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }
        if (byCat.isEmpty()) return emptyList()
        val total = byCat.values.sum().toFloat()
        val spendsByCat = spends(items).groupBy { it.category }
        return byCat.entries
            .sortedByDescending { it.value }
            .map { (name, cents) ->
                // Places named in the notes only — a category with no shop names shows none.
                val places = MoneyInsights.topPlaces(spendsByCat[name].orEmpty(), limit = 3).filter { it.name != name }
                CategoryBar(Categories.find(TxType.EXPENSE, name), cents, cents / total, places)
            }
    }

    fun refreshDate() {
        today.value = LocalDate.now()
    }

    fun setPeriod(period: Period) {
        viewModelScope.launch { settingsRepository.setPeriod(period) }
    }

    fun setBudget(cents: Long) {
        viewModelScope.launch { settingsRepository.setBudget(cents) }
    }

    fun setCategoryBudget(category: String, cents: Long) {
        viewModelScope.launch { settingsRepository.setCategoryBudget(category, cents) }
    }

    fun saveGoal(goal: com.allenpeter.dailytracker.domain.Goal) {
        viewModelScope.launch { settingsRepository.saveGoal(goal) }
    }

    fun deleteGoal(id: Long) {
        viewModelScope.launch { settingsRepository.deleteGoal(id) }
    }

    fun delete(tx: TxEntity) {
        viewModelScope.launch { repository.deleteTx(tx) }
    }

    fun restore(tx: TxEntity) {
        viewModelScope.launch { repository.restoreTx(tx) }
    }
}
