package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
fun SpendingChartCard(months: List<MonthTotal>, daily: List<DayBar>, today: LocalDate, currency: String) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    AppCard {
        Text("Spending chart", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))
        SegmentedTabs(options = listOf("Monthly", "Daily"), selectedIndex = tab, onSelect = { tab = it })
        Spacer(Modifier.height(14.dp))
        if (tab == 0) MonthlyBars(months, currency) else DailyBars(daily, today, currency)
    }
}

private val ChartHeight: Dp = 128.dp

@Composable
private fun MonthlyBars(all: List<MonthTotal>, currency: String) {
    val c = Tracker.colors
    val out = MaterialTheme.colorScheme.primary
    // Months before the first entry are left out, so a new user doesn't see a row of empty months.
    val months = all.dropWhile { it.incomeCents == 0L && it.expenseCents == 0L }.ifEmpty { all.takeLast(1) }
    var selected by rememberSaveable(months.size) { mutableIntStateOf(months.lastIndex) }
    val sel = months[selected.coerceIn(0, months.lastIndex)]
    val saved = sel.incomeCents - sel.expenseCents
    val name = sel.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())

    Text(name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        (if (saved >= 0) "Saved " else "Overspent ") + Money.format(kotlin.math.abs(saved), currency),
        style = MaterialTheme.typography.titleLarge,
        color = if (saved >= 0) c.income else c.expense,
    )
    Text(
        "In ${Money.format(sel.incomeCents, currency)} · Out ${Money.format(sel.expenseCents, currency)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(14.dp))

    val top = months.maxOf { maxOf(it.incomeCents, it.expenseCents) }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        months.forEachIndexed { i, m ->
            val isSel = i == selected
            val label = m.month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSel) out.copy(alpha = 0.08f) else Color.Transparent)
                    .clickable(onClickLabel = "Show $label") { selected = i }
                    .padding(vertical = 6.dp)
                    .semantics { contentDescription = "$label: in ${Money.format(m.incomeCents, currency)}, out ${Money.format(m.expenseCents, currency)}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.height(ChartHeight), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Bar(m.incomeCents, top, c.income, width = 12.dp)
                    Bar(m.expenseCents, top, out, width = 12.dp)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSel) MaterialTheme.colorScheme.onSurface else c.faint,
                )
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(c.income, "Money in")
        Spacer(Modifier.width(14.dp))
        Dot(out, "Money out")
    }
    // One plain sentence comparing with the month before.
    val prev = months.getOrNull(selected - 1)
    if (prev != null && (prev.incomeCents > 0 || prev.expenseCents > 0)) {
        val prevName = prev.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
        val before = prev.incomeCents - prev.expenseCents
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                saved > before -> "You kept more in $name than in $prevName."
                saved < before -> "You kept less in $name than in $prevName."
                else -> "About the same as $prevName."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else if (months.size == 1) {
        Spacer(Modifier.height(8.dp))
        Text(
            "More months appear here as you keep using Daysum.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
                (capped.top?.let { "$it " } ?: "") + Money.format(capped.cents, currency, showDecimals = false) + " ↑",
            style = MaterialTheme.typography.labelSmall,
            color = Tracker.colors.expense,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c.expenseSoft).padding(horizontal = 6.dp, vertical = 2.dp),
        )
        Spacer(Modifier.height(4.dp))
    }
    Row(Modifier.fillMaxWidth().height(ChartHeight), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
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
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(enabled = !future, onClickLabel = d.day.format(fmt)) {
                        selectedDay = if (isSel) null else d.day.toEpochDay()
                    },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height((ChartHeight - 4.dp) * fraction + 4.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(color),
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Box(Modifier.fillMaxWidth()) {
        Text("1", style = MaterialTheme.typography.labelSmall, color = c.faint, modifier = Modifier.align(Alignment.CenterStart))
        Text("${days.size}", style = MaterialTheme.typography.labelSmall, color = c.faint, modifier = Modifier.align(Alignment.CenterEnd))
        // "Today" sits under today's bar.
        val before = (today.dayOfMonth - 1).toFloat()
        val after = (days.size - today.dayOfMonth).toFloat()
        Row(Modifier.fillMaxWidth()) {
            if (before > 0f) Spacer(Modifier.weight(before))
            Text("Today", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = bar, textAlign = TextAlign.Center)
            if (after > 0f) Spacer(Modifier.weight(after))
        }
    }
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
