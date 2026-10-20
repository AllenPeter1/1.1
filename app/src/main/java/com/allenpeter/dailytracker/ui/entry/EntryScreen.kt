package com.allenpeter.dailytracker.ui.entry

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.Payment
import com.allenpeter.dailytracker.domain.Repeat
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.ChoiceDialog
import com.allenpeter.dailytracker.ui.components.ConfirmDialog
import com.allenpeter.dailytracker.ui.components.DatePickerSheet
import com.allenpeter.dailytracker.ui.components.HeaderIconButton
import com.allenpeter.dailytracker.ui.components.NumberPad
import com.allenpeter.dailytracker.ui.components.PickerField
import com.allenpeter.dailytracker.ui.components.PrimaryButton
import com.allenpeter.dailytracker.ui.components.categoryColor
import com.allenpeter.dailytracker.ui.components.categoryInk
import com.allenpeter.dailytracker.ui.components.categoryIcon
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.text.DecimalFormatSymbols
import java.time.LocalDate

private enum class EntryPicker { NONE, DATE, PAYMENT, REPEAT, DELETE }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryScreen(onDone: () -> Unit) {
    val vm = appViewModel { c, saved -> EntryViewModel(saved, c.repository, c.settingsRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    var picker by rememberSaveable { mutableStateOf(EntryPicker.NONE) }
    var noteFocused by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible
    val focusManager = LocalFocusManager.current
    val colors = Tracker.colors
    val isIncome = state.type == TxType.INCOME
    val accent = if (isIncome) colors.income else colors.expense

    val haptic = com.allenpeter.dailytracker.ui.rememberHaptics()
    val celebrate = com.allenpeter.dailytracker.ui.LocalCelebrate.current
    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is EntryEvent.Saved -> {
                    haptic.success()
                    celebrate(
                        com.allenpeter.dailytracker.ui.Celebration.Saved(
                            when {
                                state.isEditing -> "Updated"
                                state.type == TxType.INCOME -> "Income saved"
                                else -> "Expense saved"
                            },
                        ),
                    )
                    messenger.show(event.message)
                }
                is EntryEvent.Deleted -> {
                    haptic.heavy()
                    messenger.show("Entry deleted", "Undo") { vm.restore(event.tx) }
                }
            }
            onDone()
        }
    }
    // The back gesture hides the keyboard but keeps focus; drop it so the number pad comes back.
    LaunchedEffect(imeVisible) { if (!imeVisible) focusManager.clearFocus() }
    val showPad = !(noteFocused && imeVisible)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp),
    ) {
        // Header
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderIconButton(Icons.Rounded.Close, "Close", onDone)
            Spacer(Modifier.width(12.dp))
            Text(
                if (state.isEditing) "Edit entry" else "New entry",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (state.isEditing) HeaderIconButton(Icons.Rounded.DeleteOutline, "Delete entry", { picker = EntryPicker.DELETE })
        }
        Spacer(Modifier.height(14.dp))

        // Expense / Income switch
        TypeSwitch(state.type) {
            if (it != state.type) haptic.tick()
            focusManager.clearFocus()
            vm.onType(it)
        }

        // Scrollable middle: amount and details
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(2.dp))
            AmountDisplay(state, accent)
            // Paid in another currency (₹100 on an AED app): type it in that currency — Daysum converts it
            // to the main one at the exchange rate, so there's still one simple book.
            val fxContext = androidx.compose.ui.platform.LocalContext.current
            val currencies = remember(state.currencyCode) {
                com.allenpeter.dailytracker.data.MyCurrencies.all(fxContext, state.currencyCode)
            }
            var fxVersion by remember { mutableStateOf(0) }
            var editRate by remember { mutableStateOf(false) }
            if (currencies.size > 1) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    currencies.forEach { code ->
                        androidx.compose.material3.FilterChip(
                            selected = state.shownCurrency == code,
                            onClick = {
                                vm.onCurrency(code, com.allenpeter.dailytracker.data.FxStore.rate(fxContext, code, state.currencyCode)?.value)
                            },
                            label = { Text(code, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) },
                        )
                    }
                }
            }
            val typedIn = state.entryCurrency
            if (typedIn != null) {
                val sure = remember(typedIn, fxVersion) {
                    com.allenpeter.dailytracker.data.FxStore.rate(fxContext, typedIn, state.currencyCode)?.sure == true
                }
                val rate = state.entryRate
                Text(
                    if (rate == null) "Tap to set the exchange rate for $typedIn"
                    else "= " + Money.format(com.allenpeter.dailytracker.domain.FxRates.convert(state.amount.cents, rate), state.currencyCode) +
                        "  ·  1 $typedIn = ${Money.symbol(state.currencyCode)}${com.allenpeter.dailytracker.domain.FxRates.rateText(rate)}" +
                        (if (sure) "" else " (estimate)") + "  ·  Change",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClickLabel = "Change exchange rate") { editRate = true }
                        .padding(vertical = 6.dp),
                )
                if (editRate) {
                    com.allenpeter.dailytracker.ui.components.RateDialog(
                        from = typedIn,
                        to = state.currencyCode,
                        initial = rate ?: java.math.BigDecimal.ONE,
                        sure = sure,
                        foreignCents = state.amount.cents.takeIf { it > 0 },
                        onDismiss = { editRate = false },
                        onSave = {
                            com.allenpeter.dailytracker.data.FxStore.set(fxContext, typedIn, state.currencyCode, it)
                            vm.onCurrency(typedIn, it)
                            fxVersion++
                            editRate = false
                        },
                    )
                }
            }
            // Paid in another currency (from a bank alert): one tap converts it with a rate the user can set.
            // Read from the note only while it isn't being typed in — otherwise this box would appear and
            // disappear on every keystroke ("INR 12930.00 @ …" breaking and re-forming) and the screen jumps.
            var settledNote by remember { mutableStateOf(state.note) }
            LaunchedEffect(state.note, noteFocused, state.loading) {
                if (!noteFocused) settledNote = state.note
            }
            val foreign = remember(settledNote, state.currencyCode) {
                com.allenpeter.dailytracker.domain.FxRates.foreignInNote(settledNote, state.currencyCode)
            }
            if (foreign != null && typedIn == null && !state.loading) {
                com.allenpeter.dailytracker.ui.components.ForeignAmountCard(
                    from = foreign.first,
                    foreignCents = foreign.second,
                    to = state.currencyCode,
                    currentCents = state.amount.cents,
                    onConvert = { cents, rate ->
                        vm.applyConversion(cents, com.allenpeter.dailytracker.domain.FxRates.noteWithRate(state.note, rate))
                        com.allenpeter.dailytracker.data.FxStore.set(fxContext, foreign.first, state.currencyCode, rate)
                    },
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.card)
                    .border(1.dp, colors.line, RoundedCornerShape(22.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Category", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                CategoryChips(state.type, state.category) {
                    haptic.tick()
                    focusManager.clearFocus()
                    vm.onCategory(it)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PickerField(
                        label = "Date",
                        value = Dates.relativeDayLabel(state.date, LocalDate.now()),
                        icon = Icons.Rounded.CalendarMonth,
                        onClick = { picker = EntryPicker.DATE },
                        modifier = Modifier.weight(1f),
                    )
                    PickerField(
                        label = if (isIncome) "Received in" else "Paid with",
                        value = state.payment.label,
                        icon = Icons.Rounded.CreditCard,
                        onClick = { picker = EntryPicker.PAYMENT },
                        modifier = Modifier.weight(1f),
                    )
                }
                PickerField(
                    label = "Repeats",
                    value = if (state.repeat == Repeat.NONE) "Just once" else state.repeat.label + " (added automatically)",
                    icon = Icons.Rounded.Repeat,
                    onClick = { picker = EntryPicker.REPEAT },
                )
                Column {
                    Text("Note (optional)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = state.note,
                        onValueChange = vm::onNote,
                        placeholder = { Text(if (isIncome) "e.g. October salary" else "e.g. Carrefour weekly shop") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyLarge,
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedContainerColor = colors.card,
                            focusedContainerColor = colors.card,
                        ),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().onFocusChanged { noteFocused = it.isFocused },
                    )
                }
            }
            state.error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }

        AnimatedVisibility(visible = showPad, enter = expandVertically(), exit = shrinkVertically()) {
            NumberPad(
                allowDecimal = state.amount.maxFractionDigits > 0,
                onDigit = vm::onDigit,
                onDecimal = vm::onDecimal,
                onBackspace = vm::onBackspace,
                onClear = vm::onClear,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        PrimaryButton(
            text = when {
                state.isEditing -> "Save changes"
                isIncome -> "Save income"
                else -> "Save expense"
            },
            icon = Icons.Rounded.Check,
            enabled = !state.saving && !state.loading,
            onClick = {
                focusManager.clearFocus()
                vm.save()
            },
            modifier = Modifier.padding(top = 10.dp, bottom = 10.dp),
        )
    }

    when (picker) {
        EntryPicker.DATE -> DatePickerSheet(
            initial = state.date,
            allowFuture = false,
            onDismiss = { picker = EntryPicker.NONE },
            onPicked = {
                vm.onDate(it)
                picker = EntryPicker.NONE
            },
        )
        EntryPicker.PAYMENT -> ChoiceDialog(
            title = if (isIncome) "Received in" else "Paid with",
            options = Payment.choices,
            selected = state.payment,
            label = { it.label },
            onDismiss = { picker = EntryPicker.NONE },
            onPick = {
                vm.onPayment(it)
                picker = EntryPicker.NONE
            },
        )
        EntryPicker.REPEAT -> ChoiceDialog(
            title = "Repeats",
            options = Repeat.forMoney,
            selected = state.repeat,
            label = { if (it == Repeat.NONE) "Just once" else it.label },
            onDismiss = { picker = EntryPicker.NONE },
            onPick = {
                vm.onRepeat(it)
                picker = EntryPicker.NONE
            },
        )
        EntryPicker.DELETE -> ConfirmDialog(
            title = "Delete this entry?",
            message = if (state.repeat != Repeat.NONE) "It will also stop repeating. Copies already added stay." else "You can undo right after.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { picker = EntryPicker.NONE },
            onConfirm = {
                picker = EntryPicker.NONE
                vm.delete()
            },
        )
        EntryPicker.NONE -> Unit
    }
}

@Composable
private fun TypeSwitch(type: TxType, onType: (TxType) -> Unit) {
    val colors = Tracker.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.card2)
            .padding(4.dp),
    ) {
        listOf(TxType.EXPENSE, TxType.INCOME).forEach { t ->
            val selected = t == type
            val fill = if (t == TxType.INCOME) colors.income else colors.expense
            Row(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) fill else colors.card2)
                    .selectable(selected = selected, role = Role.Tab) { onType(t) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (t == TxType.INCOME) "+ Income" else "− Expense",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) (if (colors.isDark) MaterialTheme.colorScheme.background else androidx.compose.ui.graphics.Color.White)
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AmountDisplay(state: EntryUiState, accent: androidx.compose.ui.graphics.Color) {
    val symbols = remember { DecimalFormatSymbols.getInstance() }
    val text = state.amount.display(symbols.groupingSeparator, symbols.decimalSeparator)
    val symbol = Money.symbol(state.shownCurrency)
    Column(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Amount ${if (state.amount.isEmpty) "empty" else "$text $symbol"}" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Amount", style = MaterialTheme.typography.labelMedium, color = Tracker.colors.faint)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "$symbol ",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Text(
                if (state.amount.isEmpty) "0" else text,
                style = NumberStyles.entry,
                color = if (state.amount.isEmpty) Tracker.colors.faint else accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CategoryChips(type: TxType, selected: String, onPick: (String) -> Unit) {
    val list = Categories.forType(type)
    val listState = rememberLazyListState()
    LaunchedEffect(type, selected) {
        val i = list.indexOfFirst { it.name == selected }
        if (i > 1) listState.animateScrollToItem(i - 1)
    }
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 8.dp),
    ) {
        items(list, key = { it.name }) { c ->
            val isSel = c.name == selected
            val color = categoryColor(c)
            val ink = categoryInk(c)
            val shape = RoundedCornerShape(20.dp)
            Row(
                Modifier
                    .height(40.dp)
                    .clip(shape)
                    .background(if (isSel) color.copy(alpha = if (Tracker.colors.isDark) 0.25f else 0.12f) else Tracker.colors.card)
                    .border(if (isSel) 2.dp else 1.5.dp, if (isSel) color else Tracker.colors.line, shape)
                    .selectable(selected = isSel, role = Role.RadioButton) { onPick(c.name) }
                    .padding(start = 10.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(categoryIcon(c.iconKey), contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(c.short, style = MaterialTheme.typography.labelLarge, color = if (isSel) ink else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
