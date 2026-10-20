package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.MoneyInsights
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.components.AppCard
import com.allenpeter.dailytracker.ui.components.CategoryAvatar
import com.allenpeter.dailytracker.ui.components.ProgressBar
import com.allenpeter.dailytracker.ui.components.categoryColor
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
private fun fixedColor(): Color = categoryColor(Categories.find(TxType.EXPENSE, "Loan"))

/** 1 · "Today you can spend about AED166" — what's left this month, shared over the days left. */
@Composable
fun SafeToSpendCard(safe: MoneyInsights.Safe, today: LocalDate, currency: String) {
    val month = today.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    AppCard(color = if (safe.perDayCents > 0) primary else Tracker.colors.expenseSoft) {
        val ink = if (safe.perDayCents > 0) onPrimary else MaterialTheme.colorScheme.onSurface
        if (safe.perDayCents > 0) {
            Text("Today you can spend about", style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = 0.85f))
            Text(Money.format(safe.perDayCents, currency, showDecimals = false), style = NumberStyles.hero, color = ink)
            Text(
                "${Money.format(safe.leftCents, currency, showDecimals = false)} left for the ${safe.daysLeft} " +
                    (if (safe.daysLeft == 1) "day" else "days") + " remaining in $month.",
                style = MaterialTheme.typography.bodySmall,
                color = ink.copy(alpha = 0.88f),
            )
            Spacer(Modifier.height(10.dp))
            val used = (safe.spentTodayCents.toFloat() / safe.perDayCents).coerceIn(0f, 1f)
            ProgressBar(used, onPrimary, track = onPrimary.copy(alpha = 0.25f), height = 7.dp)
            Spacer(Modifier.height(6.dp))
            val leftToday = (safe.perDayCents - safe.spentTodayCents)
            Text(
                "Spent today: ${Money.format(safe.spentTodayCents, currency, showDecimals = false)} · " +
                    if (leftToday >= 0) "${Money.format(leftToday, currency, showDecimals = false)} to go" else "${Money.format(-leftToday, currency, showDecimals = false)} over",
                style = MaterialTheme.typography.labelMedium,
                color = ink.copy(alpha = 0.85f),
            )
        } else {
            Text("Nothing left to spend this month", style = MaterialTheme.typography.titleSmall, color = Tracker.colors.expense)
            Text(
                "You've spent ${Money.format(-safe.leftCents, currency)} more than came in this $month. Try to keep the rest of the month light.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 9 · Fixed payments vs everyday spending, so a loan or rent never hides the daily picture. */
@Composable
fun FixedEverydayCard(split: MoneyInsights.Split, periodLabel: String, everydayPerDay: Long?, monthEnd: Long?, currency: String) {
    val fixed = fixedColor()
    val everyday = Tracker.colors.expense
    AppCard {
        Text("$periodLabel · ${Money.format(split.totalCents, currency)} out", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        val total = split.totalCents.coerceAtLeast(1)
        val fixedShare = split.fixedCents.toFloat() / total
        Row(
            Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))
                .semantics { contentDescription = "Fixed ${(fixedShare * 100).toInt()} percent, everyday ${100 - (fixedShare * 100).toInt()} percent" },
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (split.fixedCents > 0) Box(Modifier.weight(fixedShare.coerceAtLeast(0.02f)).fillMaxHeight().background(fixed))
            if (split.everydayCents > 0) Box(Modifier.weight((1 - fixedShare).coerceAtLeast(0.02f)).fillMaxHeight().background(everyday))
        }
        Spacer(Modifier.height(12.dp))
        SplitRow(fixed, "Fixed payments", split.fixedNames.take(3).joinToString(", ").ifEmpty { "Loan, rent, bills, subscriptions" }, Money.format(split.fixedCents, currency))
        Spacer(Modifier.height(8.dp))
        SplitRow(
            everyday,
            "Everyday spending",
            everydayPerDay?.let { "About ${Money.format(it, currency, showDecimals = false)} a day" } ?: "Food, shopping, transport …",
            Money.format(split.everydayCents, currency),
        )
        if (monthEnd != null && monthEnd > split.totalCents) {
            Spacer(Modifier.height(10.dp))
            Text(
                "At this pace the month ends at about ${Money.format(monthEnd, currency, showDecimals = false)} spent — " +
                    "${Money.format(split.fixedCents, currency, showDecimals = false)} fixed + ${Money.format(monthEnd - split.fixedCents, currency, showDecimals = false)} everyday.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SplitRow(color: Color, title: String, sub: String, amount: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(amount, style = NumberStyles.amount)
    }
}

/** 4 · Top shops and people the money went to. */
@Composable
fun TopPlacesCard(places: List<MoneyInsights.Place>, currency: String) {
    AppCard {
        places.forEachIndexed { i, p ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryAvatar(Categories.find(TxType.EXPENSE, p.category), size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        (if (p.count == 1) "1 time" else "${p.count} times") + " · " + p.category,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(Money.format(p.cents, currency), style = NumberStyles.amount)
            }
        }
    }
}

/** 5 · This month vs the same days last month, everyday spending only. */
@Composable
fun CompareCard(cmp: MoneyInsights.Comparison, today: LocalDate, currency: String) {
    val c = Tracker.colors
    val primary = MaterialTheme.colorScheme.primary
    val last = today.minusMonths(1).month.getDisplayName(TextStyle.FULL, Locale.getDefault())
    AppCard {
        Text("Compared with $last (same days)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val pct = cmp.percent
        Text(
            when {
                pct == null -> "Everyday spending ${Money.format(cmp.everydayNow, currency, showDecimals = false)}"
                pct < 0 -> "Everyday spending ${-pct}% less"
                pct > 0 -> "Everyday spending $pct% more"
                else -> "Everyday spending about the same"
            },
            style = MaterialTheme.typography.titleMedium,
            color = when {
                pct == null -> MaterialTheme.colorScheme.onSurface
                pct <= 0 -> c.income
                else -> c.expense
            },
        )
        Spacer(Modifier.height(10.dp))
        val top = cmp.changes.maxOfOrNull { maxOf(it.nowCents, it.beforeCents) }?.coerceAtLeast(1) ?: 1
        cmp.changes.forEachIndexed { i, ch ->
            if (i > 0) Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ch.category, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1)
                val down = ch.nowCents <= ch.beforeCents
                Icon(
                    if (down) Icons.AutoMirrored.Rounded.TrendingDown else Icons.AutoMirrored.Rounded.TrendingUp,
                    contentDescription = null,
                    tint = if (down) c.income else c.expense,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    ch.percent?.let { "${kotlin.math.abs(it)}%" } ?: "new",
                    style = NumberStyles.small,
                    color = if (down) c.income else c.expense,
                )
            }
            Spacer(Modifier.height(4.dp))
            ProgressBar(ch.nowCents.toFloat() / top, primary, height = 7.dp)
            Spacer(Modifier.height(3.dp))
            ProgressBar(ch.beforeCents.toFloat() / top, c.faint.copy(alpha = 0.6f), height = 7.dp)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(primary))
            Text(" " + today.month.getDisplayName(TextStyle.FULL, Locale.getDefault()), style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.width(14.dp))
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(c.faint.copy(alpha = 0.6f)))
            Text(" $last", style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** 6 · "You spend most on Fridays and Saturdays", with a tiny weekday chart. */
@Composable
fun PatternCard(pattern: MoneyInsights.Pattern) {
    val primary = MaterialTheme.colorScheme.primary
    AppCard {
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(pattern.sentence, style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(12.dp))
        val top = pattern.averages.values.maxOrNull()?.coerceAtLeast(1) ?: 1
        // Week starts on the user's usual first day (Monday in most places).
        val first = java.time.temporal.WeekFields.of(Locale.getDefault()).firstDayOfWeek
        val days = (0 until 7).map { first.plus(it.toLong()) }
        Row(Modifier.fillMaxWidth().height(96.dp), verticalAlignment = Alignment.Bottom) {
            days.forEach { d ->
                val v = pattern.averages[d] ?: 0
                val hot = d in pattern.top
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.width(20.dp).height((6 + 66 * v / top).toInt().dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (hot) primary else primary.copy(alpha = 0.3f)),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        d.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (hot) FontWeight.Bold else FontWeight.Normal,
                        color = if (hot) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            "Average everyday spending per weekday over the last 8 weeks.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
