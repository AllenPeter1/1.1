package com.allenpeter.dailytracker.ui.entry

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.LocalMessenger
import com.allenpeter.dailytracker.ui.appViewModel
import com.allenpeter.dailytracker.ui.components.ConfirmDialog
import com.allenpeter.dailytracker.ui.components.DatePickerSheet
import com.allenpeter.dailytracker.ui.components.NumberPad
import com.allenpeter.dailytracker.ui.components.categoryIcon
import com.allenpeter.dailytracker.ui.components.toColor
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.text.DecimalFormatSymbols
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntryScreen(onDone: () -> Unit) {
    val vm = appViewModel { c, saved -> EntryViewModel(saved, c.repository, c.settingsRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var noteFocused by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible
    val focusManager = LocalFocusManager.current
    val colors = Tracker.colors
    val accent = if (state.type == TxType.INCOME) colors.income else colors.expense

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is EntryEvent.Saved -> messenger.show(event.message)
                is EntryEvent.Deleted -> messenger.show("Entry deleted", "Undo") { vm.restore(event.tx) }
            }
            onDone()
        }
    }
    // The back gesture hides the keyboard but keeps focus; drop it so the number pad returns.
    LaunchedEffect(imeVisible) { if (!imeVisible) focusManager.clearFocus() }
    val showPad = !(noteFocused && imeVisible)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .imePadding()
            .navigationBarsPadding(),
    ) {
        TopAppBar(
            title = { Text(if (state.isEditing) "Edit entry" else "Add an entry") },
            navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.Rounded.Close, contentDescription = "Close") } },
            actions = {
                if (state.isEditing) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete entry")
                    }
                }
            },
        )

        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            listOf(TxType.INCOME, TxType.EXPENSE).forEachIndexed { index, type ->
                val typeColor = if (type == TxType.INCOME) colors.income else colors.expense
                SegmentedButton(
                    selected = state.type == type,
                    onClick = { vm.onType(type) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = typeColor.copy(alpha = 0.14f),
                        activeContentColor = typeColor,
                        activeBorderColor = typeColor,
                    ),
                ) { Text(if (type == TxType.INCOME) "+ Income" else "− Expense", fontWeight = FontWeight.Bold) }
            }
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AmountDisplay(state, accent)
            Spacer(Modifier.height(14.dp))
            AssistChip(
                onClick = { pickDate = true },
                label = { Text(Dates.relativeDayLabel(state.date, LocalDate.now())) },
                leadingIcon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = state.note,
                onValueChange = vm::onNote,
                placeholder = { Text("Note (optional), e.g. groceries at the market") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Notes, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { noteFocused = it.isFocused },
            )
        }

        CategoryPicker(state.type, state.category) {
            focusManager.clearFocus()
            vm.onCategory(it)
        }

        AnimatedVisibility(visible = showPad, enter = expandVertically(), exit = shrinkVertically()) {
            NumberPad(
                allowDecimal = state.amount.maxFractionDigits > 0,
                onDigit = vm::onDigit,
                onDecimal = vm::onDecimal,
                onBackspace = vm::onBackspace,
                onClear = vm::onClear,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        state.error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Button(
            onClick = vm::save,
            enabled = !state.loading && !state.saving,
            shape = MaterialTheme.shapes.medium,
            contentPadding = PaddingValues(vertical = 16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                when {
                    state.isEditing -> "Save changes"
                    state.type == TxType.INCOME -> "Add income"
                    else -> "Add expense"
                },
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }

    if (pickDate) {
        DatePickerSheet(
            initial = state.date,
            allowFuture = false,
            onDismiss = { pickDate = false },
            onPicked = {
                vm.onDate(it)
                pickDate = false
            },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this entry?",
            message = "You can undo this right after.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                vm.delete()
            },
        )
    }
}

@Composable
private fun AmountDisplay(state: EntryUiState, accent: Color) {
    val symbols = remember { DecimalFormatSymbols.getInstance() }
    val text = state.amount.display(symbols.groupingSeparator, symbols.decimalSeparator)
    val style = when {
        text.length > 12 -> MaterialTheme.typography.headlineMedium
        text.length > 9 -> MaterialTheme.typography.displaySmall
        else -> MaterialTheme.typography.displayMedium
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = "Amount ${Money.format(state.amount.cents, state.currencyCode)}"
        },
    ) {
        Text(
            (if (state.type == TxType.INCOME) "+" else "−") + Money.symbol(state.currencyCode),
            style = MaterialTheme.typography.headlineSmall,
            color = accent.copy(alpha = 0.8f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = style.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
            color = if (state.amount.isEmpty) MaterialTheme.colorScheme.outline else accent,
            maxLines = 1,
        )
    }
}

@Composable
private fun CategoryPicker(type: TxType, selected: String, onSelect: (String) -> Unit) {
    val categories = Categories.forType(type)
    val listState = rememberLazyListState()
    LaunchedEffect(type, selected) {
        val index = categories.indexOfFirst { it.name == selected }
        if (index > 1) listState.animateScrollToItem(index - 1)
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        items(categories, key = { type.name + it.name }) { c ->
            val isSelected = c.name == selected
            val color = c.colorArgb.toColor()
            Column(
                modifier = Modifier
                    .width(78.dp)
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.RadioButton) { onSelect(c.name) }
                    .semantics { this.selected = isSelected }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) color else color.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        categoryIcon(c.iconKey),
                        contentDescription = null,
                        tint = if (isSelected) Color.White else color,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    c.name,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
