package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.Period
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.CategoryAvatar
import com.allenpeter.dailytracker.ui.components.ChartSlice
import com.allenpeter.dailytracker.ui.components.DonutChart
import com.allenpeter.dailytracker.ui.components.EmptyState
import com.allenpeter.dailytracker.ui.components.GreetingHeader
import com.allenpeter.dailytracker.ui.components.MonoLabel
import com.allenpeter.dailytracker.ui.components.SectionCard
import com.allenpeter.dailytracker.ui.components.netAmount
import com.allenpeter.dailytracker.ui.components.signedAmount
import com.allenpeter.dailytracker.ui.components.toColor
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker

@Composable
fun DaybookScreen(
    onAddEntry: () -> Unit,
    onOpenEntry: (Long) -> Unit,
) {
    val vm = appViewModel { c, _ -> DaybookViewModel(c.repository, c.settingsRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex < 2 } }

    LifecycleResumeEffect(Unit) {
        vm.refreshDate()
        onPauseOrDispose { }
    }

    fun deleteWithUndo(tx: TxEntity) {
        vm.delete(tx)
        messenger.show("Entry deleted", "Undo") { vm.restore(tx) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(messenger.host) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text("Add entry") },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                onClick = onAddEntry,
                expanded = fabExpanded,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") { GreetingHeader() }
            item(key = "title") {
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Daybook", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                        Text(
                            "Your daily income & expense ledger",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    PeriodPicker(state.period, vm::setPeriod)
                }
            }
            item(key = "balance") { BalanceCard(state, Modifier.padding(horizontal = 16.dp)) }
            item(key = "tiles") {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile("Income", Money.format(state.totals.incomeCents, state.currencyCode), Tracker.colors.income, Modifier.weight(1f))
                    StatTile("Expense", Money.format(state.totals.expenseCents, state.currencyCode), Tracker.colors.expense, Modifier.weight(1f))
                }
            }
            item(key = "pie") { IncomeVsExpense(state, Modifier.padding(horizontal = 16.dp)) }
            item(key = "bars") { CategoryBreakdown(state, vm::setBreakdown, Modifier.padding(horizontal = 16.dp)) }
            item(key = "history-title") {
                Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Transaction history",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    Text(
                        "${state.count} ${if (state.count == 1) "entry" else "entries"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            if (!state.loading && state.days.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        title = "No entries yet",
                        message = "Nothing logged for ${state.period.label.lowercase()}. Tap “Add entry” to record income or an expense.",
                    )
                }
            }
            state.days.forEach { day ->
                item(key = "d-${day.day}") {
                    val (net, color) = netAmount(day.netCents, state.currencyCode)
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MonoLabel(day.label, Modifier.weight(1f))
                        Text(net, style = NumberStyles.amountSmall, color = color)
                    }
                }
                items(day.items, key = { it.id }) { tx ->
                    TxRow(
                        tx = tx,
                        currency = state.currencyCode,
                        onClick = { onOpenEntry(tx.id) },
                        onDelete = { deleteWithUndo(tx) },
                        modifier = Modifier.animateItem().padding(horizontal = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodPicker(period: Period, onPick: (Period) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, contentPadding = PaddingValues(start = 12.dp, end = 6.dp)) {
            Text(period.label)
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Period.entries.forEach { p ->
                DropdownMenuItem(
                    text = { Text(p.label) },
                    onClick = {
                        onPick(p)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun BalanceCard(state: DaybookUiState, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .background(Tracker.colors.gradient, MaterialTheme.shapes.large)
            .padding(20.dp),
    ) {
        Column {
            Text("CURRENT BALANCE", style = NumberStyles.label, color = Color.White.copy(alpha = 0.8f))
            Spacer(Modifier.height(6.dp))
            val sign = if (state.balanceCents < 0) "−" else ""
            Text(
                sign + Money.format(kotlin.math.abs(state.balanceCents), state.currencyCode),
                style = NumberStyles.amountLarge,
                color = Color.White,
                maxLines = 1,
            )
            Spacer(Modifier.height(4.dp))
            Text("Across all entries, all time", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(accent, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(label.uppercase(), style = NumberStyles.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
            Text(value, style = NumberStyles.amount, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun IncomeVsExpense(state: DaybookUiState, modifier: Modifier = Modifier) {
    val colors = Tracker.colors
    val t = state.totals
    SectionCard(modifier = modifier, title = "Income vs expense") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DonutChart(
                slices = listOf(
                    ChartSlice(t.incomeCents.toFloat(), colors.income),
                    ChartSlice(t.expenseCents.toFloat(), colors.expense),
                ),
                size = 132.dp,
                thickness = 18.dp,
                description = "Income ${Money.format(t.incomeCents, state.currencyCode)}, expense ${Money.format(t.expenseCents, state.currencyCode)}",
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("NET", style = NumberStyles.label, color = MaterialTheme.colorScheme.outline)
                    val sign = if (t.netCents < 0) "−" else ""
                    Text(sign + Money.compact(kotlin.math.abs(t.netCents)), style = NumberStyles.amount)
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (t.totalCents == 0L) {
                    Text(
                        "No income or expense logged for this period yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                } else {
                    LegendRow("Income", t.incomeCents, t.totalCents, colors.income, state.currencyCode)
                    LegendRow("Expense", t.expenseCents, t.totalCents, colors.expense, state.currencyCode)
                    val (net, netColor) = netAmount(t.netCents, state.currencyCode)
                    Column {
                        Text("Net", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(net, style = NumberStyles.amountSmall, color = netColor, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendRow(label: String, cents: Long, total: Long, color: Color, currency: String) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(color, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text("${Math.round(cents * 100.0 / total)}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
        }
        Text(Money.format(cents, currency), style = NumberStyles.amountSmall, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryBreakdown(state: DaybookUiState, onType: (TxType) -> Unit, modifier: Modifier = Modifier) {
    SectionCard(
        modifier = modifier,
        title = if (state.breakdown == TxType.EXPENSE) "Spending by category" else "Income by category",
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            TxType.entries.reversed().forEachIndexed { index, type ->
                SegmentedButton(
                    selected = state.breakdown == type,
                    onClick = { onType(type) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                ) { Text(type.label) }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (state.bars.isEmpty()) {
            Text(
                "No ${state.breakdown.label.lowercase()} entries logged for this period yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.bars.forEach { bar ->
                    val color = bar.category.colorArgb.toColor()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryAvatar(bar.category.iconKey, color, size = 32.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row {
                                Text(
                                    bar.category.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "${Money.format(bar.totalCents, state.currencyCode)} · ${Math.round(bar.share * 100)}%",
                                    style = NumberStyles.amountSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(5.dp))
                            LinearProgressIndicator(
                                progress = { bar.barFraction },
                                modifier = Modifier.fillMaxWidth().height(7.dp),
                                color = color,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                strokeCap = StrokeCap.Round,
                                gapSize = 0.dp,
                                drawStopIndicator = {},
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TxRow(
    tx: TxEntity,
    currency: String,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val type = TxType.fromName(tx.type)
    val cat = Categories.find(type, tx.category)
    val (amount, color) = signedAmount(type, tx.amountCents, currency)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        },
        positionalThreshold = { distance -> distance * 0.4f },
    )
    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier.semantics {
            customActions = listOf(CustomAccessibilityAction("Delete") { onDelete(); true })
        },
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.small)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .clickable(onClickLabel = "Edit entry", onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryAvatar(cat.iconKey, cat.colorArgb.toColor())
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(tx.category, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (tx.note.isBlank()) type.label else tx.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(amount, style = NumberStyles.amountSmall, color = color)
        }
    }
}
