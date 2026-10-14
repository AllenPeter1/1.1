package com.allenpeter.dailytracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.FxStore
import com.allenpeter.dailytracker.domain.FxRates
import com.allenpeter.dailytracker.domain.Money
import java.math.BigDecimal

/** "1 USD = [88.20] INR", with a live preview of what the payment becomes. */
@Composable
fun RateDialog(
    from: String,
    to: String,
    initial: BigDecimal,
    sure: Boolean,
    foreignCents: Long?,
    onDismiss: () -> Unit,
    onSave: (BigDecimal) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(FxRates.rateText(initial)) }
    val rate = FxRates.parseRate(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exchange rate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("1 $from =", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(10.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { v -> text = v.filter { it.isDigit() || it == '.' }.take(12) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                        suffix = { Text(to) },
                    )
                }
                if (foreignCents != null && rate != null) {
                    Text(
                        "$from ${Money.plain(foreignCents)} = ${Money.format(FxRates.convert(foreignCents, rate), to)}",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
                Text(
                    if (sure) "Daysum remembers this rate for your next $from payment."
                    else "This is an estimate. For the exact amount, use the rate on your bank app or statement — Daysum remembers it for next time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(enabled = rate != null, onClick = { rate?.let(onSave) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * On an entry saved from a foreign-currency payment ("GOOGLEPlay · USD 25.00"), offers to convert
 * it: "Paid USD 25.00 · 1 USD = ₹88 (estimate) · Convert to ₹2,200.00".
 */
@Composable
fun ForeignAmountCard(
    from: String,
    foreignCents: Long,
    to: String,
    currentCents: Long,
    onConvert: (cents: Long, rate: BigDecimal) -> Unit,
) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val rate = remember(from, to, version) { FxStore.rate(context, from, to) }
    var editing by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Paid in $from ${Money.plain(foreignCents)}",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Text(
            if (rate == null) "Set the exchange rate to convert it to $to."
            else "1 $from = ${Money.symbol(to)}${FxRates.rateText(rate.value)}" + if (rate.sure) "" else " (estimate)",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { editing = true },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (rate != null) {
                val converted = FxRates.convert(foreignCents, rate.value)
                if (converted == currentCents) {
                    Text(
                        "✓ Converted: ${Money.format(converted, to)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Button(onClick = { onConvert(converted, rate.value) }, modifier = Modifier.weight(1f)) {
                        Text("Convert to ${Money.format(converted, to)}")
                    }
                }
            }
            TextButton(onClick = { editing = true }) { Text(if (rate == null) "Set rate" else "Change rate") }
        }
        Spacer(Modifier.height(0.dp))
    }
    if (editing) {
        RateDialog(
            from = from,
            to = to,
            initial = rate?.value ?: BigDecimal.ONE,
            sure = rate?.sure == true,
            foreignCents = foreignCents,
            onDismiss = { editing = false },
            onSave = {
                FxStore.set(context, from, to, it)
                version++
                editing = false
            },
        )
    }
}
