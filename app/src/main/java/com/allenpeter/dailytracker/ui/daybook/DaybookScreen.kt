package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import com.allenpeter.dailytracker.domain.MonthTotal
import com.allenpeter.dailytracker.domain.MonthlyTrend
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.foundation.layout.Box
import com.allenpeter.dailytracker.domain.NetSummary
import com.allenpeter.dailytracker.ui.components.DonutChart
import com.allenpeter.dailytracker.ui.components.Slice
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.BudgetLevel
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.Period
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.AppCard
import com.allenpeter.dailytracker.ui.components.BudgetDialog
import com.allenpeter.dailytracker.ui.components.CategoryAvatar
import com.allenpeter.dailytracker.ui.components.EmptyState
import com.allenpeter.dailytracker.ui.components.ProgressBar
import com.allenpeter.dailytracker.ui.components.SectionHeader
import com.allenpeter.dailytracker.ui.components.SegmentedTabs
import com.allenpeter.dailytracker.ui.components.TxRow
import com.allenpeter.dailytracker.ui.components.categoryColor
import com.allenpeter.dailytracker.ui.components.netAmount
import com.allenpeter.dailytracker.ui.tasks.NavClearance
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import kotlin.math.roundToInt

private val PeriodTabs = listOf(Period.LAST_7_DAYS, Period.THIS_MONTH, Period.ALL_TIME)

@Composable
fun DaybookScreen(
    onAddEntry: () -> Unit,
    onOpenEntry: (Long) -> Unit,
) {
    val vm = appViewModel { c, _ -> DaybookViewModel(c.repository, c.settingsRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    var editBudget by rememberSaveable { mutableStateOf(false) }
    var showAllCategories by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        vm.refreshDate()
        onPauseOrDispose { }
    }

    fun deleteWithUndo(tx: TxEntity) {
        vm.delete(tx)
        messenger.show("Entry deleted", "Undo") { vm.restore(tx) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "title") {
            Text("Daybook", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        }
        item(key = "period") {
            SegmentedTabs(
                options = PeriodTabs.map { it.label },
                selectedIndex = PeriodTabs.indexOf(state.period).let { if (it < 0) 1 else it },
                onSelect = { vm.setPeriod(PeriodTabs[it]) },
            )
        }
        item(key = "balance") { BalanceCard(state) }
        if (state.totals.totalCents > 0) {
            item(key = "split") { MoneySplitCard(state) }
        }
        item(key = "budget") {
            BudgetCard(state.insight, state.currencyCode, onEdit = { editBudget = true })
        }
        val insight = state.insight
        if (insight.spentCents > 0) {
            item(key = "insight") {
                InsightCard(
                    compare = insight.compare,
                    average = "You spend about ${Money.format(insight.dailyAverageCents, state.currencyCode)} a day this month.",
                    down = (insight.compare ?: "").contains("less"),
                )
            }
        }

        if (state.trend.any { it.expenseCents > 0 || it.incomeCents > 0 }) {
            item(key = "trend") { TrendCard(state.trend, state.currencyCode) }
        }

        if (!state.loading && state.count == 0) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Rounded.AccountBalanceWallet,
                    title = "No entries yet",
                    message = "Log what you spend and earn. It takes about five seconds.",
                    actionLabel = "Add an entry",
                    onAction = onAddEntry,
                )
            }
        }

        if (state.bars.isNotEmpty()) {
            item(key = "catTitle") {
                SectionHeader(
                    "Where your money went",
                    actionLabel = if (state.bars.size > 5) (if (showAllCategories) "Show less" else "Show all") else null,
                    onAction = { showAllCategories = !showAllCategories },
                )
            }
            item(key = "cats") {
                AppCard {
                    val shown = if (showAllCategories) state.bars else state.bars.take(5)
                    shown.forEachIndexed { i, bar ->
                        if (i > 0) Spacer(Modifier.height(14.dp))
                        CategoryBarRow(bar, state.currencyCode)
                    }
                }
            }
        }

        state.days.forEach { day ->
            item(key = "d${day.day}") {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        day.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    val (text, color) = netAmount(day.netCents, state.currencyCode)
                    Text(text, style = NumberStyles.small, color = color)
                }
            }
            items(day.items, key = { "x" + it.id }) { tx ->
                TxRow(
                    tx = tx,
                    currencyCode = state.currencyCode,
                    onOpen = { onOpenEntry(tx.id) },
                    onDelete = { deleteWithUndo(tx) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    if (editBudget) {
        BudgetDialog(
            currencyCode = state.currencyCode,
            currentCents = state.insight.budget?.limitCents ?: 0,
            onDismiss = { editBudget = false },
            onSave = {
                vm.setBudget(it)
                editBudget = false
                messenger.show(if (it > 0) "Budget set to ${Money.format(it, state.currencyCode)} a month" else "Budget removed")
            },
        )
    }
}

@Composable
private fun BalanceCard(state: DaybookUiState) {
    val c = Tracker.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(c.hero)
            .padding(20.dp),
    ) {
        Text("Balance · ${state.period.label.lowercase()}", style = MaterialTheme.typography.labelLarge, color = c.onHeroMuted)
        val net = state.totals.netCents
        Text(
            (if (net < 0) "−" else "") + Money.format(kotlin.math.abs(net), state.currencyCode),
            style = NumberStyles.hero,
            color = c.onHero,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HeroTile("Money in", Money.format(state.totals.incomeCents, state.currencyCode), Icons.AutoMirrored.Rounded.TrendingUp, Modifier.weight(1f))
            HeroTile("Money out", Money.format(state.totals.expenseCents, state.currencyCode), Icons.AutoMirrored.Rounded.TrendingDown, Modifier.weight(1f))
        }
    }
}

@Composable
private fun HeroTile(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    val c = Tracker.colors
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(c.onHero.copy(alpha = 0.14f))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = c.onHero, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = c.onHeroMuted)
        }
        Spacer(Modifier.height(4.dp))
        Text(value, style = NumberStyles.amount, color = c.onHero, maxLines = 1)
    }
}

@Composable
private fun BudgetCard(insight: MonthInsight, currency: String, onEdit: () -> Unit) {
    val c = Tracker.colors
    val b = insight.budget
    AppCard(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Savings, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Monthly budget", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onEdit) { Text(if (b == null) "Set" else "Edit") }
        }
        if (b == null) {
            Text(
                "Set a limit and see what's left to spend each day.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val color = when (b.level) {
                BudgetLevel.OK -> MaterialTheme.colorScheme.primary
                BudgetLevel.WARNING -> c.warning
                BudgetLevel.OVER -> c.expense
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(Money.format(b.spentCents, currency), style = NumberStyles.amountLarge, modifier = Modifier.weight(1f))
                Text("of ${Money.format(b.limitCents, currency)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            ProgressBar(b.fraction, color)
            Spacer(Modifier.height(8.dp))
            Text(
                when (b.level) {
                    BudgetLevel.OVER -> "Over by ${Money.format(-b.leftCents, currency)}. Try to keep the rest of the month light."
                    BudgetLevel.WARNING -> "Careful: ${Money.format(b.leftCents, currency)} left — about ${Money.format(b.perDayCents, currency)} a day for ${b.daysLeft} days."
                    BudgetLevel.OK -> "${Money.format(b.leftCents, currency)} left — about ${Money.format(b.perDayCents, currency)} a day for ${b.daysLeft} days."
                },
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (b.level == BudgetLevel.OK) MaterialTheme.colorScheme.onSurfaceVariant else color,
            )
        }
    }
}

/** Money in and out for the last 6 months, side by side; this month highlighted. */
@Composable
private fun TrendCard(months: List<MonthTotal>, currency: String) {
    val c = Tracker.colors
    val max = months.maxOf { maxOf(it.incomeCents, it.expenseCents) }.coerceAtLeast(1)
    val avg = MonthlyTrend.averageSpend(months)
    val current = months.last()
    val inColor = c.income
    val outColor = c.expense
    val track = c.card2
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Last 6 months", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            LegendDot(inColor, "In")
            Spacer(Modifier.width(12.dp))
            LegendDot(outColor, "Out")
        }
        Spacer(Modifier.height(14.dp))
        val summary = months.joinToString("; ") {
            "${it.month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}: in ${Money.format(it.incomeCents, currency)}, out ${Money.format(it.expenseCents, currency)}"
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .semantics { contentDescription = summary },
        ) {
            val slot = size.width / months.size
            val barW = (slot * 0.26f).coerceAtMost(14.dp.toPx())
            val gap = 3.dp.toPx()
            val r = CornerRadius(barW / 2, barW / 2)
            months.forEachIndexed { i, m ->
                val cx = slot * i + slot / 2
                fun bar(x: Float, cents: Long, color: androidx.compose.ui.graphics.Color) {
                    drawRoundRect(track, Offset(x, 0f), Size(barW, size.height), r)
                    val h = (cents.toFloat() / max) * size.height
                    if (h > 0f) drawRoundRect(color, Offset(x, size.height - h), Size(barW, h), r)
                }
                val alpha = if (i == months.lastIndex) 1f else 0.55f
                bar(cx - barW - gap / 2, m.incomeCents, inColor.copy(alpha = alpha))
                bar(cx + gap / 2, m.expenseCents, outColor.copy(alpha = alpha))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            months.forEachIndexed { i, m ->
                Text(
                    m.month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == months.lastIndex) MaterialTheme.colorScheme.onSurface else c.faint,
                    fontWeight = if (i == months.lastIndex) FontWeight.Bold else FontWeight.Normal,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (avg != null) {
            Spacer(Modifier.height(10.dp))
            val diff = current.expenseCents - avg
            Text(
                "You usually spend ${Money.format(avg, currency)} a month. " +
                    if (diff <= 0) "This month is ${Money.format(-diff, currency)} under that so far." else "This month is already ${Money.format(diff, currency)} over.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LegendDot(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InsightCard(compare: String?, average: String, down: Boolean) {
    val c = Tracker.colors
    AppCard(color = if (down) c.incomeSoft else MaterialTheme.colorScheme.primaryContainer) {
        Row {
            Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = if (down) c.income else MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                if (compare != null) Text(compare, style = MaterialTheme.typography.titleSmall)
                Text(average, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CategoryBarRow(bar: CategoryBar, currency: String) {
    val color = categoryColor(bar.category)
    Row(verticalAlignment = Alignment.CenterVertically) {
        CategoryAvatar(bar.category, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text(bar.category.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                Text(Money.format(bar.totalCents, currency), style = NumberStyles.small)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressBar(bar.share, color, Modifier.weight(1f), height = 6.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    "${(bar.share * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * "Where do I stand?" — a donut of money in vs money out with the net in the middle, or a donut of
 * spending by category. Works for any period, with or without a budget.
 */
@Composable
private fun MoneySplitCard(state: DaybookUiState) {
    val c = Tracker.colors
    var byCategory by rememberSaveable { mutableStateOf(false) }
    val currency = state.currencyCode
    val t = state.totals
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (byCategory) "Spending by category" else "Money in vs out",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        SegmentedTabs(
            options = listOf("In vs out", "By category"),
            selectedIndex = if (byCategory) 1 else 0,
            onSelect = { byCategory = it == 1 },
        )
        Spacer(Modifier.height(16.dp))
        if (!byCategory) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DonutChart(
                    slices = listOf(Slice(t.incomeCents.toFloat(), c.income), Slice(t.expenseCents.toFloat(), c.expense)),
                    size = 150.dp,
                    thickness = 20.dp,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Net", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val (net, netColor) = netAmount(t.netCents, currency)
                        Text(
                            net,
                            style = NumberStyles.small,
                            color = netColor,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LegendRow(c.income, "Money in", Money.format(t.incomeCents, currency), percent(t.incomeCents, t.totalCents))
                    LegendRow(c.expense, "Money out", Money.format(t.expenseCents, currency), percent(t.expenseCents, t.totalCents))
                }
            }
            NetSummary.message(t.incomeCents, t.expenseCents) { Money.format(it, currency) }?.let { msg ->
                Spacer(Modifier.height(14.dp))
                val good = t.netCents >= 0 && t.incomeCents > 0
                Text(
                    msg,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (good) c.income else if (t.incomeCents > 0) c.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (state.bars.isEmpty()) {
            Text("No spending in this period yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val top = state.bars.take(5)
            val rest = state.bars.drop(5).sumOf { it.totalCents }
            val colors = top.map { categoryColor(it.category) }
            val otherColor = c.faint
            Row(verticalAlignment = Alignment.CenterVertically) {
                DonutChart(
                    slices = top.mapIndexed { i, b -> Slice(b.totalCents.toFloat(), colors[i]) } +
                        (if (rest > 0) listOf(Slice(rest.toFloat(), otherColor)) else emptyList()),
                    size = 150.dp,
                    thickness = 20.dp,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Spent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            Money.format(t.expenseCents, currency),
                            style = NumberStyles.small,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    top.forEachIndexed { i, b ->
                        LegendRow(colors[i], b.category.short, null, "${(b.share * 100).roundToInt()}%")
                    }
                    if (rest > 0) LegendRow(otherColor, "Others", null, percent(rest, t.expenseCents))
                }
            }
        }
    }
}

private fun percent(part: Long, whole: Long): String = if (whole <= 0) "0%" else "${(part * 100.0 / whole).roundToInt()}%"

@Composable
private fun LegendRow(color: androidx.compose.ui.graphics.Color, label: String, amount: String?, pct: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            if (amount != null) Text(amount, style = NumberStyles.small, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(pct, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
