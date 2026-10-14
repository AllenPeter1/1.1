package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.DailyTrackerApp
import com.allenpeter.dailytracker.data.FxStore
import com.allenpeter.dailytracker.data.MyCurrencies
import com.allenpeter.dailytracker.domain.FxRates
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.ui.rememberHaptics
import com.allenpeter.dailytracker.ui.settings.CurrencyDialog
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * "Send money home": AED 1,000 out of Dubai, ₹23,000 into India. The rate and the received amount
 * stay in step (change either one), the rate is remembered, and the transfer is saved as two linked
 * entries that never count as spending or income.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferSheet(mainCurrency: String, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptics()
    val c = Tracker.colors
    var version by remember { mutableIntStateOf(0) }
    val currencies = remember(version) { MyCurrencies.all(context, mainCurrency) }
    var from by rememberSaveable { mutableStateOf(mainCurrency) }
    var to by rememberSaveable { mutableStateOf(currencies.firstOrNull { it != mainCurrency }) }
    var fromText by rememberSaveable { mutableStateOf("") }
    var toText by rememberSaveable { mutableStateOf("") }
    var rateText by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var addingCurrency by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun cents(t: String): Long? = runCatching {
        BigDecimal(t.trim().replace(",", "")).setScale(2, RoundingMode.HALF_UP).unscaledValue().longValueExact()
    }.getOrNull()?.takeIf { it > 0 }

    fun plain(c: Long) = Money.plain(c).removeSuffix(".00")

    /** Fills the remembered (or estimated) rate for the chosen pair. */
    fun loadRate() {
        val t = to ?: return
        rateText = FxStore.rate(context, from, t)?.let { FxRates.rateText(it.value) } ?: ""
        val f = cents(fromText)
        val r = FxRates.parseRate(rateText)
        toText = if (f != null && r != null) plain(FxRates.convert(f, r)) else ""
    }
    // First open: start from the stored rate.
    androidx.compose.runtime.LaunchedEffect(Unit) { if (rateText.isEmpty()) loadRate() }

    val fromCents = cents(fromText)
    val toCents = cents(toText)
    val ok = to != null && to != from && fromCents != null && toCents != null && !saving

    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.card) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Transfer between currencies", style = MaterialTheme.typography.titleLarge)
            Text(
                "Money you moved between your own accounts — not counted as spending or income.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (currencies.size < 2) {
                Text(
                    "Add the currency of your other account first (for example INR).",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Button(onClick = { addingCurrency = true }) { Text("Add a currency") }
            } else {
                // Sent
                Text("You sent", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    currencies.forEach { code ->
                        FilterChip(
                            selected = from == code,
                            onClick = {
                                if (code == to) to = from
                                from = code
                                loadRate()
                            },
                            label = { Text(code, fontWeight = FontWeight.SemiBold) },
                        )
                    }
                }
                OutlinedTextField(
                    value = fromText,
                    onValueChange = { v ->
                        fromText = v.filter { it.isDigit() || it == '.' || it == ',' }.take(14)
                        val f = cents(fromText)
                        val r = FxRates.parseRate(rateText)
                        if (f != null && r != null) toText = plain(FxRates.convert(f, r))
                    },
                    label = { Text("Amount sent (${Money.symbol(from)})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("1 $from =", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = rateText,
                        onValueChange = { v ->
                            rateText = v.filter { it.isDigit() || it == '.' }.take(12)
                            val f = cents(fromText)
                            val r = FxRates.parseRate(rateText)
                            if (f != null && r != null) toText = plain(FxRates.convert(f, r))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        suffix = { Text(to ?: "") },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Received
                Text("They received", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    currencies.filter { it != from }.forEach { code ->
                        FilterChip(
                            selected = to == code,
                            onClick = {
                                to = code
                                loadRate()
                            },
                            label = { Text(code, fontWeight = FontWeight.SemiBold) },
                        )
                    }
                    TextButton(onClick = { addingCurrency = true }) { Text("+ Currency") }
                }
                OutlinedTextField(
                    value = toText,
                    onValueChange = { v ->
                        toText = v.filter { it.isDigit() || it == '.' || it == ',' }.take(14)
                        // Typed what actually arrived: work out the real rate from it.
                        val f = cents(fromText)
                        val t = cents(toText)
                        if (f != null && t != null) {
                            rateText = FxRates.rateText(BigDecimal(t).divide(BigDecimal(f), 6, RoundingMode.HALF_UP))
                        }
                    },
                    label = { Text("Amount received (${to?.let { Money.symbol(it) } ?: ""})") },
                    supportingText = { Text("Type what actually arrived — the rate updates to match, fees included.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(60) },
                    label = { Text("Note (optional) — e.g. via Al Ansari") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    enabled = ok,
                    onClick = {
                        val t = to ?: return@Button
                        val f = fromCents ?: return@Button
                        val r = toCents ?: return@Button
                        saving = true
                        val rate = BigDecimal(r).divide(BigDecimal(f), 6, RoundingMode.HALF_UP)
                        FxStore.set(context, from, t, rate)
                        val sent = Money.format(f, from)
                        val got = Money.format(r, t)
                        scope.launch {
                            val app = context.applicationContext as DailyTrackerApp
                            app.container.repository.addTransfer(
                                fromCurrency = from.takeIf { it != mainCurrency },
                                fromCents = f,
                                toCurrency = t.takeIf { it != mainCurrency },
                                toCents = r,
                                day = LocalDate.now(),
                                fromLabel = sent,
                                toLabel = "$got @ ${FxRates.rateText(rate)}",
                                note = note,
                            )
                            haptic.success()
                            onSaved("Transfer saved: $sent → $got")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(
                        if (fromCents != null && toCents != null && to != null) "Save: ${Money.format(fromCents, from)} → ${Money.format(toCents, to!!)}"
                        else "Save transfer",
                    )
                }
            }
        }
    }

    if (addingCurrency) {
        CurrencyDialog(
            current = "",
            title = "Add a currency",
            hint = "The currency of your other account — for example INR for an account in India.",
            onDismiss = { addingCurrency = false },
            onPick = { code ->
                if (code != mainCurrency) {
                    MyCurrencies.add(context, code)
                    version++
                    to = code
                    rateText = ""
                    loadRate()
                }
                addingCurrency = false
            },
        )
    }
}
