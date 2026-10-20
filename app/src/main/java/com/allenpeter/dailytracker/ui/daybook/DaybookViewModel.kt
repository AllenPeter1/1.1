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
)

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
    /** Fixed payments vs everyday spending in the chosen period. */
    val split: MoneyInsights.Split = MoneyInsights.Split(0, 0, emptyList()),
    /** This month: everyday spending split out, safe-to-spend and where the month ends. */
    val monthSplit: MoneyInsights.Split = MoneyInsights.Split(0, 0, emptyList()),
    val safe: MoneyInsights.Safe? = null,
    val places: List<MoneyInsights.Place> = emptyList(),
    val comparison: MoneyInsights.Comparison? = null,
    val pattern: MoneyInsights.Pattern? = null,
    /** The usual monthly leftover, for goal forecasts (average of positive months). */
    val monthlyLeftovers: List<Long> = emptyList(),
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

    private val trendAndCats = combine(trend, monthByCategory, byCurrency) { t, c, fx -> Triple(t, c, fx) }

    private fun spends(list: List<TxEntity>): List<MoneyInsights.Spend> =
        list.filter { it.type == TxType.EXPENSE.name && it.inMainTotals }
            .map { MoneyInsights.Spend(LocalDate.ofEpochDay(it.epochDay), it.category, it.amountCents, it.note) }

    /** This month, the same days last month, and the last 8 weeks — for the insight cards. */
    private val insightData = today.flatMapLatest { d ->
        combine(
            repository.txBetween(d.withDayOfMonth(1).toEpochDay()..d.toEpochDay()),
            repository.txBetween(Insights.sameDaysLastMonth(d)),
            repository.txBetween(d.minusDays(55).toEpochDay()..d.toEpochDay()),
        ) { month, before, weeks ->
            val monthMain = month.filter { it.inMainTotals }
            val income = monthMain.filter { it.type == TxType.INCOME.name }.sumOf { it.amountCents }
            val expense = monthMain.filter { it.type == TxType.EXPENSE.name }.sumOf { it.amountCents }
            val todaySpent = monthMain.filter { it.type == TxType.EXPENSE.name && it.epochDay == d.toEpochDay() }.sumOf { it.amountCents }
            val monthSpends = spends(month)
            InsightData(
                monthSplit = MoneyInsights.split(monthSpends),
                safe = MoneyInsights.safeToSpend(income, expense, todaySpent, d),
                comparison = MoneyInsights.compare(monthSpends, spends(before)),
                pattern = MoneyInsights.pattern(spends(weeks), d.minusDays(55), d),
            )
        }
    }

    private data class InsightData(
        val monthSplit: MoneyInsights.Split,
        val safe: MoneyInsights.Safe?,
        val comparison: MoneyInsights.Comparison?,
        val pattern: MoneyInsights.Pattern?,
    )

    private val trendCatsInsights = combine(trendAndCats, insightData) { a, b -> a to b }

    val state: StateFlow<DaybookUiState> = combine(
        settingsRepository.settings,
        periodItems,
        month,
        today,
        trendCatsInsights,
    ) { settings, items, insight, day, (tc, extra) ->
        val (months, cats, fx) = tc
        val main = items.filter { it.inMainTotals }
        val periodSpends = spends(items)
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
            split = MoneyInsights.split(periodSpends),
            monthSplit = extra.monthSplit,
            safe = extra.safe,
            places = MoneyInsights.topPlaces(periodSpends),
            comparison = extra.comparison,
            pattern = extra.pattern,
            monthlyLeftovers = months.filter { it.incomeCents > 0 }.map { it.incomeCents - it.expenseCents },
            today = day,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DaybookUiState())

    private fun bars(items: List<TxEntity>): List<CategoryBar> {
        val byCat = items.filter { it.type == TxType.EXPENSE.name }.groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }
        if (byCat.isEmpty()) return emptyList()
        val total = byCat.values.sum().toFloat()
        return byCat.entries
            .sortedByDescending { it.value }
            .map { (name, cents) -> CategoryBar(Categories.find(TxType.EXPENSE, name), cents, cents / total) }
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
