package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.PaymentSpotter
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.components.AppCard
import com.allenpeter.dailytracker.ui.rememberHaptics
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "3 payments to review": bank alerts Daysum spotted, waiting for a yes. Everything is ticked;
 * untick what isn't yours (or was already added), then "Add 3" — or Dismiss.
 */
@Composable
fun PaymentsReviewCard(items: List<PaymentSpotter.Pending>, currency: String) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val haptic = rememberHaptics()
    val scope = rememberCoroutineScope()
    val c = Tracker.colors
    var unticked by remember { mutableStateOf(setOf<String>()) }
    var showAll by remember { mutableStateOf(false) }
    // Foreign-currency payments: converted with the remembered (or estimated) rate; tap to change it.
    var fxVersion by remember { mutableStateOf(0) }
    var rateFor by remember { mutableStateOf<PaymentSpotter.Pending?>(null) }
    val chosen = items.filter { it.id !in unticked }
    val shown = if (showAll) items else items.take(5)
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    val dayFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Sms, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (items.size == 1) "1 payment to review" else "${items.size} payments to review",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Text("Spotted from your bank alerts", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = c.line)
        shown.forEach { p ->
            val on = p.id !in unticked
            val at = Instant.ofEpochMilli(p.at).atZone(zone)
            val whenText = when (at.toLocalDate()) {
                today -> at.toLocalTime().format(timeFmt).lowercase()
                today.minusDays(1) -> "yesterday"
                else -> at.toLocalDate().format(dayFmt)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = if (on) "Leave out" else "Include") {
                        haptic.tick()
                        unticked = if (on) unticked + p.id else unticked - p.id
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = on, onCheckedChange = { unticked = if (it) unticked - p.id else unticked + p.id })
                Column(Modifier.weight(1f)) {
                    Text(
                        p.merchant ?: if (p.type == TxType.INCOME) "Money received" else "Payment",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOf(PaymentSpotter.detailText(p), whenText).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (PaymentSpotter.isForeign(p, currency, context)) {
                        val rate = remember(p.id, fxVersion) { com.allenpeter.dailytracker.data.FxStore.rate(context, p.currency!!, currency) }
                        Text(
                            PaymentSpotter.originalText(p) + " · " +
                                (rate?.let { "1 ${p.currency} = ${com.allenpeter.dailytracker.domain.Money.symbol(currency)}" + com.allenpeter.dailytracker.domain.FxRates.rateText(it.value) + if (it.sure) "" else " (estimate)" } ?: "set rate") +
                                " · Change",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClickLabel = "Change exchange rate") { rateFor = p }
                                .padding(vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    remember(p.id, fxVersion) { PaymentSpotter.amountText(context, p, currency) },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (p.type == TxType.INCOME) c.income else c.expense,
                )
            }
        }
        if (items.size > shown.size) {
            Text(
                "Show ${items.size - shown.size} more",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showAll = true }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = {
                    val ids = chosen.map { it.id }
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { PaymentSpotter.add(context, ids) }
                        haptic.success()
                        unticked = emptySet()
                        messenger.show(if (n == 1) "Added to your Daybook" else "Added $n entries to your Daybook")
                    }
                },
                enabled = chosen.isNotEmpty(),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    when {
                        chosen.isEmpty() -> "Add"
                        chosen.size == items.size && items.size > 1 -> "Add all ${items.size}"
                        else -> "Add ${chosen.size}"
                    },
                )
            }
            OutlinedButton(
                onClick = {
                    val ids = chosen.ifEmpty { items }.map { it.id }
                    PaymentSpotter.dismiss(context, ids)
                    haptic.tick()
                    unticked = emptySet()
                    messenger.show(if (ids.size == 1) "Dismissed" else "Dismissed ${ids.size}")
                },
            ) { Text("Dismiss") }
        }
    }
    rateFor?.let { p ->
        val from = p.currency ?: return@let
        val r = com.allenpeter.dailytracker.data.FxStore.rate(context, from, currency)
        com.allenpeter.dailytracker.ui.components.RateDialog(
            from = from,
            to = currency,
            initial = r?.value ?: java.math.BigDecimal.ONE,
            sure = r?.sure == true,
            foreignCents = p.amountCents,
            onDismiss = { rateFor = null },
            onSave = {
                com.allenpeter.dailytracker.data.FxStore.set(context, from, currency, it)
                fxVersion++
                rateFor = null
            },
        )
    }
}
