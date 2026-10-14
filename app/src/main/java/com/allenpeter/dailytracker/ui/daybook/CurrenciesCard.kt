package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.db.CurrencyTotals
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.ui.components.AppCard
import com.allenpeter.dailytracker.ui.theme.Tracker

/**
 * "By currency": money in and out for each currency kept separately — AED in Dubai, INR at home —
 * plus what was sent and received between them. Never added together, so nothing is mixed up.
 */
@Composable
fun CurrenciesCard(rows: List<CurrencyTotals>, mainCurrency: String, periodLabel: String) {
    val c = Tracker.colors
    // Main currency first, then the others alphabetically.
    val sorted = rows.sortedWith(compareBy<CurrencyTotals> { it.currency.isNotEmpty() }.thenBy { it.currency })
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("By currency", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(periodLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        sorted.forEachIndexed { i, r ->
            val code = r.currency.ifEmpty { mainCurrency }
            Spacer(Modifier.height(10.dp))
            if (i > 0) {
                HorizontalDivider(color = c.line)
                Spacer(Modifier.height(10.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    code,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (r.currency.isEmpty()) "Main currency" else java.util.Currency.getInstance(code).getDisplayName(java.util.Locale.getDefault()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Figure("Money in", Money.format(r.income, code), c.income, Modifier.weight(1f))
                Figure("Money out", Money.format(r.expense, code), c.expense, Modifier.weight(1f))
            }
            if (r.transferOut > 0 || r.transferIn > 0) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Figure("Sent (transfer)", if (r.transferOut > 0) Money.format(r.transferOut, code) else "—", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    Figure("Received (transfer)", if (r.transferIn > 0) Money.format(r.transferIn, code) else "—", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Figure(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = color, maxLines = 1)
    }
}
