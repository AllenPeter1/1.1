package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.foundation.layout.heightIn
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
import com.allenpeter.dailytracker.ui.tour.tourTarget
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NotificationsActive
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
import kotlinx.coroutines.launch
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
    // Bank payments spotted from notifications, waiting for a yes.
    val spottedContext = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.allenpeter.dailytracker.data.PaymentSpotter.load(spottedContext)
        }
    }
    val spotted by com.allenpeter.dailytracker.data.PaymentSpotter.items.collectAsStateWithLifecycle()
    var spotterResumes by remember { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) {
        spotterResumes++
        onPauseOrDispose { }
    }
    val spotterOn = remember(spotterResumes) { com.allenpeter.dailytracker.data.PaymentSpotter.active(spottedContext) }
    // The "to review" card shows unless the user chose notifications only (or adding automatically).
    // After "Check notifications" the found payments always show here, whatever the setting.
    var scannedNow by remember { mutableStateOf(false) }
    val reviewShown = scannedNow || remember(spotterResumes) {
        com.allenpeter.dailytracker.data.PaymentSpotter.reviewOn(spottedContext) ||
            !com.allenpeter.dailytracker.data.PaymentSpotter.notifyOn(spottedContext)
    }
    /** Payments spotted earlier but not in the Daybook (ignored or deleted) — offered to bring back. */
    var missed by remember { mutableStateOf<List<com.allenpeter.dailytracker.data.PaymentSpotter.Pending>?>(null) }
    /** Alerts that looked like payments but weren't offered — with the reason, and "Add anyway". */
    var skippedAlerts by remember { mutableStateOf<List<com.allenpeter.dailytracker.data.PaymentSpotter.Skipped>>(emptyList()) }
    var scanMessage by remember { mutableStateOf("") }
    val autoAdd = remember(spotterResumes) { com.allenpeter.dailytracker.data.PaymentSpotter.autoAddOn(spottedContext) }
    var checking by remember { mutableStateOf(false) }
    val scanScope = androidx.compose.runtime.rememberCoroutineScope()

    missed?.let { list ->
        BringBackDialog(
            message = scanMessage,
            payments = list,
            skipped = skippedAlerts,
            currency = state.currencyCode,
            onAddAnyway = { sk ->
                skippedAlerts = skippedAlerts - sk
                scanScope.launch {
                    val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.allenpeter.dailytracker.data.PaymentSpotter.addAnyway(spottedContext, sk, state.currencyCode)
                    }
                    messenger.show(if (ok) "Added to your Daybook" else "Couldn't read the amount — add it with +")
                }
                if (list.isEmpty() && skippedAlerts.isEmpty()) missed = null
            },
            onBringBack = { p ->
                missed = list - p
                scanScope.launch {
                    val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.allenpeter.dailytracker.data.PaymentSpotter.bringBack(spottedContext, p)
                    }
                    messenger.show(if (ok) "Added back to your Daybook" else "It's already in your Daybook")
                }
                if (list.size == 1 && skippedAlerts.isEmpty()) missed = null
            },
            onDismiss = { missed = null },
        )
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
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    "Daybook",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                // Pull payments from the notifications already on the phone (bank apps, wallets, bank SMS).
                if (spotterOn) {
                    androidx.compose.material3.TextButton(
                        enabled = !checking,
                        onClick = {
                            checking = true
                            scanScope.launch {
                                val n = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    com.allenpeter.dailytracker.data.PaymentSpotter.scanNow(spottedContext)
                                }
                                val gone = if (n < 0) emptyList() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    com.allenpeter.dailytracker.data.PaymentSpotter.notInDaybook(spottedContext)
                                }
                                skippedAlerts = if (n < 0) emptyList() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    com.allenpeter.dailytracker.data.PaymentSpotter.skippedNotInDaybook(spottedContext, state.currencyCode)
                                }
                                checking = false
                                if (n > 0) scannedNow = true
                                val text = when {
                                    n < 0 -> "Daysum can't read notifications yet — open Settings → Spot bank payments"
                                    n == 0 -> "No new payments in your notifications"
                                    autoAdd && n == 1 -> "Added 1 payment to your Daybook"
                                    autoAdd -> "Added $n payments to your Daybook"
                                    n == 1 -> "Found 1 payment — review it below"
                                    else -> "Found $n payments — review them below"
                                }
                                if (gone.isNotEmpty() || skippedAlerts.isNotEmpty()) {
                                    scanMessage = text
                                    missed = gone
                                } else {
                                    messenger.show(text)
                                }
                            }
                        },
                    ) {
                        androidx.compose.material3.Icon(
                            androidx.compose.material.icons.Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (checking) "Checking…" else "Check notifications")
                    }
                }
            }
        }
        item(key = "period") {
            SegmentedTabs(
                options = PeriodTabs.map { it.label },
                selectedIndex = PeriodTabs.indexOf(state.period).let { if (it < 0) 1 else it },
                onSelect = { vm.setPeriod(PeriodTabs[it]) },
            )
        }
        if (spotted.isNotEmpty() && reviewShown) {
            item(key = "review") { PaymentsReviewCard(spotted, state.currencyCode) }
        }
        item(key = "balance") { Box(Modifier.tourTarget(com.allenpeter.dailytracker.ui.tour.TourIds.BALANCE)) { BalanceCard(state) } }
        // Monthly in/out bars and daily spending bars, in one card (replaces the donut and the line chart).
        if (state.bars.isNotEmpty() || state.daily.any { it.cents > 0 }) {
            item(key = "chart") {
                SpendingChartCard(state.trend, state.daily, state.today, state.currencyCode, categories = state.bars, periodLabel = state.period.label)
            }
        }
        item(key = "goals") {
            GoalsCard(
                goals = state.goals,
                currency = state.currencyCode,
                onSave = vm::saveGoal,
                onDelete = { g ->
                    vm.deleteGoal(g.id)
                    messenger.show("Goal deleted", "Undo") { vm.saveGoal(g) }
                },
            )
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

/**
 * Spending trend for the last 6 months: a smooth line with a soft fill, a dashed average line,
 * and a dotted projection of where this month will land at the current pace. Tap a month to
 * see its money in, money out and what was saved.
 */
@Composable
private fun TrendCard(months: List<MonthTotal>, currency: String) {
    val c = Tracker.colors
    val today = remember { java.time.LocalDate.now() }
    val current = months.last()
    // Where this month ends if spending continues at the same pace.
    val projected = if (today.dayOfMonth >= 3 && current.expenseCents > 0) {
        current.expenseCents * today.lengthOfMonth() / today.dayOfMonth
    } else {
        current.expenseCents
    }
    val avg = MonthlyTrend.averageSpend(months)
    val top = maxOf(months.maxOf { maxOf(it.expenseCents, it.incomeCents) }, projected, avg ?: 0L).coerceAtLeast(1)
    var selected by rememberSaveable { mutableStateOf(months.lastIndex) }
    val sel = months[selected.coerceIn(0, months.lastIndex)]
    val saved = sel.incomeCents - sel.expenseCents
    val line = MaterialTheme.colorScheme.primary
    val incomeColor = c.income
    val grid = c.line
    val faint = c.faint
    val surface = c.card

    AppCard {
        // Headline: the selected month's result, in one glance.
        val monthName = sel.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
        Text(
            if (selected == months.lastIndex) "This month" else monthName,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                (if (saved >= 0) "Saved " else "Overspent ") + Money.format(kotlin.math.abs(saved), currency),
                style = MaterialTheme.typography.titleLarge,
                color = if (saved >= 0) c.income else c.expense,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            "In ${Money.format(sel.incomeCents, currency)} · Out ${Money.format(sel.expenseCents, currency)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))

        val summary = months.joinToString("; ") {
            "${it.month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}: in ${Money.format(it.incomeCents, currency)}, out ${Money.format(it.expenseCents, currency)}"
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .semantics { contentDescription = summary }
                .pointerInput(months.size) {
                    detectTapGestures { pos ->
                        val slot = size.width / months.size.toFloat()
                        selected = (pos.x / slot).toInt().coerceIn(0, months.lastIndex)
                    }
                },
        ) {
            val slot = size.width / months.size
            val padTop = 10.dp.toPx()
            val h = size.height - padTop
            fun x(i: Int) = slot * i + slot / 2
            fun y(cents: Long) = padTop + h - (cents.toFloat() / top) * h

            // Soft horizontal guides.
            for (g in 1..3) {
                val gy = padTop + h * g / 4f
                drawLine(grid, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
            }

            // Selected month highlight.
            drawRoundRect(line.copy(alpha = 0.08f), Offset(slot * selected + 4.dp.toPx(), 0f), Size(slot - 8.dp.toPx(), size.height), CornerRadius(12.dp.toPx()))

            // Smooth spending curve (Catmull-Rom style through each month).
            val pts = months.mapIndexed { i, m -> Offset(x(i), y(m.expenseCents)) }
            fun smooth(points: List<Offset>): Path = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    val p0 = points[maxOf(i - 2, 0)]
                    val p1 = points[i - 1]
                    val p2 = points[i]
                    val p3 = points[minOf(i + 1, points.lastIndex)]
                    // Control points never go below the zero line, so the curve can't show "negative" spending.
                    val floor = y(0)
                    cubicTo(
                        p1.x + (p2.x - p0.x) / 6f, minOf(floor, p1.y + (p2.y - p0.y) / 6f),
                        p2.x - (p3.x - p1.x) / 6f, minOf(floor, p2.y - (p3.y - p1.y) / 6f),
                        p2.x, p2.y,
                    )
                }
            }
            val curve = smooth(pts)
            val fill = Path().apply {
                addPath(curve)
                lineTo(pts.last().x, size.height)
                lineTo(pts.first().x, size.height)
                close()
            }
            drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.28f), line.copy(alpha = 0f))))
            drawPath(curve, line, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))

            // Income as a light dotted line, for context.
            val inPts = months.mapIndexed { i, m -> Offset(x(i), y(m.incomeCents)) }
            if (months.any { it.incomeCents > 0 }) {
                drawPath(
                    smooth(inPts),
                    incomeColor.copy(alpha = 0.7f),
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx())), cap = StrokeCap.Round),
                )
            }

            // Average monthly spend.
            if (avg != null) {
                val ay = y(avg)
                drawLine(faint, Offset(0f, ay), Offset(size.width, ay), strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))
            }

            // This month's projection: dotted from today's spend up to the expected month-end.
            if (projected > current.expenseCents) {
                val cx = x(months.lastIndex)
                drawLine(
                    line.copy(alpha = 0.6f),
                    Offset(cx, y(current.expenseCents)),
                    Offset(cx, y(projected)),
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx())),
                )
                drawCircle(line.copy(alpha = 0.35f), radius = 4.dp.toPx(), center = Offset(cx, y(projected)))
            }

            // Points; the selected one is larger.
            pts.forEachIndexed { i, p ->
                val r = if (i == selected) 6.dp.toPx() else 3.5.dp.toPx()
                drawCircle(surface, radius = r + 2.dp.toPx(), center = p)
                drawCircle(line, radius = r, center = p)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            months.forEachIndexed { i, m ->
                Text(
                    m.month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == selected) MaterialTheme.colorScheme.primary else c.faint,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LegendDot(line, "Spending")
            Spacer(Modifier.width(12.dp))
            LegendDot(incomeColor, "Income")
            if (avg != null) {
                Spacer(Modifier.width(12.dp))
                LegendDot(faint, "Average")
            }
        }
        if (avg != null || projected > current.expenseCents) {
            Spacer(Modifier.height(8.dp))
            Text(
                buildString {
                    if (projected > current.expenseCents) append("At this pace you'll spend about ${Money.format(projected, currency)} this month")
                    if (avg != null) {
                        if (isNotEmpty()) append(" — ")
                        val diff = projected - avg
                        append(
                            when {
                                diff > avg / 20 -> "${Money.format(diff, currency)} more than usual."
                                diff < -avg / 20 -> "${Money.format(-diff, currency)} less than usual."
                                else -> "about your usual."
                            },
                        )
                    } else {
                        append(".")
                    }
                }.replaceFirstChar { it.uppercase() },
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


/** "Check notifications" also lists payments spotted in the last 30 days that aren't in the Daybook. */
@Composable
private fun BringBackDialog(
    message: String,
    payments: List<com.allenpeter.dailytracker.data.PaymentSpotter.Pending>,
    skipped: List<com.allenpeter.dailytracker.data.PaymentSpotter.Skipped>,
    currency: String,
    onBringBack: (com.allenpeter.dailytracker.data.PaymentSpotter.Pending) -> Unit,
    onAddAnyway: (com.allenpeter.dailytracker.data.PaymentSpotter.Skipped) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val dayFmt = remember { java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, h:mm a") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bring back a payment?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "$message." + if (payments.isNotEmpty()) "\n\nThese bank payments were spotted in the last 30 days but aren't in your Daybook — ignored or deleted. Add any of them back:" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                androidx.compose.foundation.lazy.LazyColumn(
                    Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (skipped.isNotEmpty()) {
                        item(key = "skippedTitle") {
                            Text("Alerts Daysum skipped", style = MaterialTheme.typography.titleSmall)
                        }
                        items(skipped, key = { "s" + it.key }) { sk ->
                            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(sk.text, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text(
                                        "Why: " + sk.reason + " · " + java.time.Instant.ofEpochMilli(sk.at).atZone(java.time.ZoneId.systemDefault()).format(dayFmt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Tracker.colors.faint,
                                    )
                                }
                                androidx.compose.material3.TextButton(onClick = { onAddAnyway(sk) }) { Text("Add anyway") }
                            }
                        }
                        if (payments.isNotEmpty()) item(key = "removedTitle") {
                            Text("Ignored or deleted", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                    items(payments, key = { it.id }) { p ->
                        val income = p.type == com.allenpeter.dailytracker.domain.TxType.INCOME
                        androidx.compose.foundation.layout.Row(
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    com.allenpeter.dailytracker.data.PaymentSpotter.amountText(context, p, currency) +
                                        (if (com.allenpeter.dailytracker.data.PaymentSpotter.isForeign(p, currency, context)) " (" + com.allenpeter.dailytracker.data.PaymentSpotter.originalText(p) + ")" else ""),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (income) Tracker.colors.income else Tracker.colors.expense,
                                )
                                Text(
                                    listOfNotNull(p.merchant, p.category).joinToString(" · ") + " · " +
                                        java.time.Instant.ofEpochMilli(p.at).atZone(java.time.ZoneId.systemDefault()).format(dayFmt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            androidx.compose.material3.TextButton(onClick = { onBringBack(p) }) { Text("Add back") }
                        }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
