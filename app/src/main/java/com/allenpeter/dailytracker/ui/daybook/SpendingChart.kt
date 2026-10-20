package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.domain.ChartScale
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.MonthTotal
import com.allenpeter.dailytracker.ui.components.AppCard
import com.allenpeter.dailytracker.ui.components.DonutChart
import com.allenpeter.dailytracker.ui.components.Slice
import com.allenpeter.dailytracker.ui.components.SegmentedTabs
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * One chart card with two tabs:
 *  - Monthly: money in (green) and out (purple) for each month — tap a month for its numbers.
 *  - Daily: a bar for each day this month — tap a day; a very big day (a loan, rent) is capped
 *    and labelled so it doesn't flatten every other day.
 * Replaces the in-vs-out donut and the line chart.
 */
@Composable
fun SpendingChartCard(
    months: List<MonthTotal>,
    daily: List<DayBar>,
    today: LocalDate,
    currency: String,
    categories: List<CategoryBar> = emptyList(),
    periodLabel: String = "",
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    AppCard {
        Text("Where your money went", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))
        // Spending by category (the big circle) and day by day. The money in/out view lives in the
        // Balance card above, so it isn't repeated here.
        SegmentedTabs(options = listOf("Categories", "Daily"), selectedIndex = tab, onSelect = { tab = it })
        Spacer(Modifier.height(16.dp))
        when (tab) {
            0 -> CategoryPie(categories, periodLabel, currency)
            else -> DailyBars(daily, today, currency)
        }
    }
}

/**
 * Spending by category as a circle: one coloured slice per category (the top 5, the rest as
 * "Everything else"), total spent in the middle, and a list with amount and share under it.
 */
@Composable
private fun CategoryPie(bars: List<CategoryBar>, periodLabel: String, currency: String) {
    if (bars.isEmpty()) {
        Text("Nothing spent yet in this period.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val total = bars.sumOf { it.totalCents }.coerceAtLeast(1)
    var showAll by rememberSaveable { mutableStateOf(false) }
    val shown = if (bars.size > 6 && !showAll) bars.take(5) else bars
    val rest = if (bars.size > 6 && !showAll) bars.drop(5).sumOf { it.totalCents } else 0L
    val restColor = Tracker.colors.faint
    data class Part(val name: String, val cents: Long, val color: Color, val bar: CategoryBar?)
    val parts = shown.map { Part(it.category.name, it.totalCents, com.allenpeter.dailytracker.ui.components.categoryColor(it.category), it) } +
        (if (rest > 0) listOf(Part("Everything else", rest, restColor, null)) else emptyList())
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val pick = parts.firstOrNull { it.name == picked }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        DonutChart(
            // The tapped category stays bright; the others fade a little.
            slices = parts.map { Slice(it.cents.toFloat(), if (pick == null || pick == it) it.color else it.color.copy(alpha = 0.3f)) },
            size = 220.dp,
            thickness = 30.dp,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 36.dp)) {
                Text(pick?.name ?: "Spent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                // Exact, like Money out — never rounded. Long amounts get a slightly smaller size to fit.
                val centre = Money.format(pick?.cents ?: total, currency)
                Text(
                    centre,
                    style = if (centre.length > 11) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                )
                Text(
                    if (pick != null) "${pct(pick.cents, total)}% of spending" else periodLabel.lowercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Tracker.colors.faint,
                    maxLines = 1,
                )
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    parts.forEachIndexed { i, p ->
        if (i > 0) Spacer(Modifier.height(4.dp))
        val on = picked == p.name
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (on) p.color.copy(alpha = 0.12f) else Color.Transparent)
                .clickable(onClickLabel = "Show ${p.name}") { picked = if (on) null else p.name }
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p.bar != null) {
                    com.allenpeter.dailytracker.ui.components.CategoryAvatar(p.bar.category, size = 32.dp)
                } else {
                    Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(p.color.copy(alpha = 0.18f)))
                }
                Spacer(Modifier.width(10.dp))
                Text(p.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                Text(Money.format(p.cents, currency), style = MaterialTheme.typography.titleSmall)
                Text(
                    "${pct(p.cents, total)}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(44.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            // Share bar in the category's colour, like the old "Where your money went" list.
            Box(Modifier.padding(start = 42.dp)) {
                com.allenpeter.dailytracker.ui.components.ProgressBar(p.cents.toFloat() / total, p.color, height = 6.dp)
            }
            // Where in this category: shops and people from the notes.
            p.bar?.places?.forEach { place ->
                Spacer(Modifier.height(6.dp))
                Row(Modifier.padding(start = 42.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        place.name + if (place.count > 1) "  ·  ${place.count}×" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(Money.format(place.cents, currency), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (bars.size > 6) {
        androidx.compose.material3.TextButton(onClick = { showAll = !showAll }) {
            Text(if (showAll) "Show fewer categories" else "Show all ${bars.size} categories")
        }
    }
    Spacer(Modifier.height(6.dp))
    Text("Tap a category to highlight it in the circle.", style = MaterialTheme.typography.labelSmall, color = Tracker.colors.faint)
}

private fun pct(part: Long, total: Long): Int = Math.round(part * 100.0 / total.coerceAtLeast(1)).toInt()

private val ChartHeight: Dp = 128.dp

@Suppress("unused")
@Composable
private fun MonthlyBars(all: List<MonthTotal>, currency: String) {
    val c = Tracker.colors
    val out = MaterialTheme.colorScheme.primary
    // Months before the first entry are left out.
    val months = all.dropWhile { it.incomeCents == 0L && it.expenseCents == 0L }.ifEmpty { all.takeLast(1) }
    var selected by rememberSaveable(months.size) { mutableIntStateOf(months.lastIndex) }
    val sel = months[selected.coerceIn(0, months.lastIndex)]
    val saved = sel.incomeCents - sel.expenseCents
    val name = sel.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())

    // Month chips — pick any month to see its circle.
    if (months.size > 1) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            months.forEachIndexed { i, m ->
                val on = i == selected
                Text(
                    m.month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (on) out else c.card2)
                        .clickable { selected = i }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
    }

    val total = (sel.incomeCents + sel.expenseCents).coerceAtLeast(1)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        DonutChart(
            slices = listOf(Slice(sel.incomeCents.toFloat(), c.income), Slice(sel.expenseCents.toFloat(), out)),
            size = 220.dp,
            thickness = 30.dp,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (saved >= 0) "Saved" else "Overspent", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    Money.format(kotlin.math.abs(saved), currency, showDecimals = false),
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (saved >= 0) c.income else c.expense,
                    maxLines = 1,
                )
                Text(name, style = MaterialTheme.typography.labelMedium, color = c.faint)
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    // Shares that always add up to 100%.
    val inPct = pct(sel.incomeCents, total).toLong()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) { Legend(c.income, "Money in", Money.format(sel.incomeCents, currency), inPct) }
        Box(Modifier.weight(1f)) { Legend(out, "Money out", Money.format(sel.expenseCents, currency), if (sel.incomeCents + sel.expenseCents == 0L) 0 else 100 - inPct) }
    }
    // One plain sentence comparing with the month before.
    val prev = months.getOrNull(selected - 1)
    Spacer(Modifier.height(12.dp))
    Text(
        when {
            prev != null && (prev.incomeCents > 0 || prev.expenseCents > 0) -> {
                val prevName = prev.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
                val before = prev.incomeCents - prev.expenseCents
                when {
                    saved > before -> "You kept more in $name than in $prevName."
                    saved < before -> "You kept less in $name than in $prevName."
                    else -> "About the same as $prevName."
                }
            }
            months.size == 1 -> "Earlier months appear here as you keep using Daysum."
            else -> ""
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Legend(color: Color, label: String, amount: String, percent: Long) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 4.dp).size(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("$label · $percent%", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(amount, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}

@Composable
private fun DailyBars(days: List<DayBar>, today: LocalDate, currency: String) {
    val c = Tracker.colors
    val bar = MaterialTheme.colorScheme.primary
    if (days.isEmpty()) return
    val past = days.filter { !it.day.isAfter(today) }
    val month = today.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
    var selectedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val sel = days.firstOrNull { it.day.toEpochDay() == selectedDay }
    // A day far bigger than the rest (loan, rent) is capped, so the other days stay readable.
    val scale = ChartScale.capped(past.map { it.cents })
    val fmt = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())

    if (sel == null) {
        Text("$month so far", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Money.format(past.sumOf { it.cents }, currency) + " spent", style = MaterialTheme.typography.titleLarge)
        val spendingDays = past.count { it.cents > 0 }
        Text(
            if (spendingDays == 0) "Nothing spent yet this month." else "On $spendingDays of ${past.size} days · tap a bar for that day",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Text(sel.day.format(fmt), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Money.format(sel.cents, currency) + " spent", style = MaterialTheme.typography.titleLarge)
        Text(
            sel.top?.let { "Mostly $it" } ?: "Nothing spent that day",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(10.dp))

    // Label for the biggest capped day, e.g. "1 Oct · Loan AED3,500 ↑".
    val capped = past.filter { it.cents > scale }.maxByOrNull { it.cents }
    if (capped != null) {
        Text(
            "${capped.day.dayOfMonth} ${capped.day.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())} · " +
                (capped.top?.let { "$it " } ?: "") + Money.format(capped.cents, currency) + " ↑",
            style = MaterialTheme.typography.labelSmall,
            color = Tracker.colors.expense,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c.expenseSoft).padding(horizontal = 6.dp, vertical = 2.dp),
        )
        Spacer(Modifier.height(4.dp))
    }
    // Wide enough bars that every date fits underneath; scrolls sideways and opens at today.
    val scroll = rememberScrollState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.LaunchedEffect(days.size) {
        val dayWidth = with(density) { 30.dp.toPx() }
        scroll.scrollTo(((today.dayOfMonth - 6) * dayWidth).toInt().coerceAtLeast(0))
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        days.forEach { d ->
            val future = d.day.isAfter(today)
            val isToday = d.day == today
            val isSel = d.day.toEpochDay() == selectedDay
            val color = when {
                future -> c.card2
                isSel || isToday -> bar
                d.cents > scale -> c.expense
                d.cents > 0 -> bar.copy(alpha = 0.45f)
                else -> c.card2
            }
            val fraction = if (future || d.cents <= 0) 0f else (d.cents.toFloat() / scale).coerceAtMost(1f)
            Column(
                Modifier
                    .width(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSel) bar.copy(alpha = 0.1f) else Color.Transparent)
                    .clickable(enabled = !future, onClickLabel = d.day.format(fmt)) {
                        selectedDay = if (isSel) null else d.day.toEpochDay()
                    }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(ChartHeight).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .width(16.dp)
                            .height((ChartHeight - 4.dp) * fraction + 4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(color),
                    )
                }
                Spacer(Modifier.height(4.dp))
                // The date under every bar; today and the tapped day stand out.
                Text(
                    "${d.day.dayOfMonth}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isToday || isSel) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isToday || isSel -> bar
                        future -> c.faint.copy(alpha = 0.5f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Text(
                    d.day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.faint,
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Text(
        "Swipe for more days · tap a day to see it",
        style = MaterialTheme.typography.labelSmall,
        color = c.faint,
    )
}

@Composable
private fun Bar(cents: Long, top: Long, color: Color, width: Dp) {
    val fraction = (cents.toFloat() / top).coerceIn(0f, 1f)
    Box(
        Modifier
            .width(width)
            .height(if (cents <= 0) 3.dp else (ChartHeight - 4.dp) * fraction + 4.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (cents <= 0) Tracker.colors.card2 else color),
    )
}

@Composable
private fun Dot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
