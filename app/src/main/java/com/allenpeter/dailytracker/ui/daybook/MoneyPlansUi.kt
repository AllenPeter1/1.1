package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.domain.BudgetLevel
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.CategoryBudgets
import com.allenpeter.dailytracker.domain.Goal
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.components.AppCard
import com.allenpeter.dailytracker.ui.components.BudgetDialog
import com.allenpeter.dailytracker.ui.components.CategoryAvatar
import com.allenpeter.dailytracker.ui.components.ProgressBar
import com.allenpeter.dailytracker.ui.components.parseBudget
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker

// ---------------- Budgets by category ----------------

/** "Food 820 of 1,500" bars for this month, with a simple way to add or change a limit. */
@Composable
fun CategoryBudgetsCard(
    statuses: List<CategoryBudgets.Status>,
    currency: String,
    onSet: (category: String, cents: Long) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val c = Tracker.colors
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PieChart, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Budgets by category", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { picking = true }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add")
            }
        }
        if (statuses.isEmpty()) {
            Text(
                "Give a category its own monthly limit — like Food 1,500 — and Daysum warns you at 80% and 100%.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        statuses.forEachIndexed { i, st ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            val cat = Categories.find(TxType.EXPENSE, st.category)
            val color = when (st.level) {
                BudgetLevel.OK -> MaterialTheme.colorScheme.primary
                BudgetLevel.WARNING -> c.warning
                BudgetLevel.OVER -> c.expense
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = "Change ${cat.short} budget") { editing = st.category }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryAvatar(cat, size = 34.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(cat.short, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(
                            "${Money.format(st.spentCents, currency)} of ${Money.format(st.limitCents, currency)}",
                            style = NumberStyles.small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    ProgressBar(st.fraction, color, height = 6.dp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (st.leftCents >= 0) "${Money.format(st.leftCents, currency)} left" else "Over by ${Money.format(-st.leftCents, currency)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (st.level == BudgetLevel.OK) MaterialTheme.colorScheme.onSurfaceVariant else color,
                    )
                }
            }
        }
    }

    if (picking) {
        val taken = statuses.map { it.category }.toSet()
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Which category?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Categories.expense.filter { it.name !in taken }.forEach { cat ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    picking = false
                                    editing = cat.name
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CategoryAvatar(cat, size = 32.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(cat.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }

    editing?.let { name ->
        val cat = Categories.find(TxType.EXPENSE, name)
        BudgetDialog(
            currencyCode = currency,
            currentCents = statuses.firstOrNull { it.category == name }?.limitCents ?: 0,
            onDismiss = { editing = null },
            onSave = {
                onSet(name, it)
                editing = null
            },
            title = "${cat.short} budget",
            message = "How much do you want to spend on ${cat.short.lowercase()} each month at most?",
            removeLabel = "Remove",
            fieldLabel = "Monthly limit",
        )
    }
}

// ---------------- Savings goals ----------------

/** Goals like "New phone — 1,200 of 3,000", with "Add money" right there. */
@Composable
fun GoalsCard(
    goals: List<Goal>,
    currency: String,
    onSave: (Goal) -> Unit,
    onDelete: (Goal) -> Unit,
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var addingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val celebrate = com.allenpeter.dailytracker.ui.LocalCelebrate.current
    val c = Tracker.colors
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Flag, contentDescription = null, tint = c.income, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Savings goals", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { creating = true }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("New")
            }
        }
        if (goals.isEmpty()) {
            Text(
                "Saving for something? Add a goal — a phone, a trip, an emergency fund — and watch it fill up.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        goals.forEachIndexed { i, g ->
            if (i > 0) Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = "Edit goal") { editingId = g.id }
                    .padding(vertical = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        (if (g.done) "🎉 " else "") + g.name,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    Text("${(g.fraction * 100).toInt()}%", style = NumberStyles.small, color = c.income)
                }
                Spacer(Modifier.height(6.dp))
                ProgressBar(g.fraction, c.income, height = 8.dp)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (g.done) "Reached! ${Money.format(g.savedCents, currency)} saved"
                        else "${Money.format(g.savedCents, currency)} of ${Money.format(g.targetCents, currency)} · ${Money.format(g.leftCents, currency)} to go",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = { addingId = g.id },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    ) { Text("Add money") }
                }
            }
        }
    }

    if (creating) {
        GoalDialog(
            initial = null,
            currency = currency,
            onDismiss = { creating = false },
            onSave = { name, target ->
                onSave(Goal(System.currentTimeMillis(), name, target))
                creating = false
            },
        )
    }
    goals.firstOrNull { it.id == editingId }?.let { g ->
        GoalDialog(
            initial = g,
            currency = currency,
            onDismiss = { editingId = null },
            onSave = { name, target ->
                onSave(g.copy(name = name, targetCents = target))
                editingId = null
            },
            onDelete = {
                onDelete(g)
                editingId = null
            },
        )
    }
    goals.firstOrNull { it.id == addingId }?.let { g ->
        GoalMoneyDialog(
            goal = g,
            currency = currency,
            onDismiss = { addingId = null },
            onChange = { delta ->
                val updated = g.copy(savedCents = (g.savedCents + delta).coerceAtLeast(0))
                onSave(updated)
                if (updated.done && !g.done) celebrate(com.allenpeter.dailytracker.ui.Celebration.Saved("Goal reached!"))
                addingId = null
            },
        )
    }
}

@Composable
private fun GoalDialog(
    initial: Goal?,
    currency: String,
    onDismiss: () -> Unit,
    onSave: (String, Long) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(initial?.targetCents?.let { Money.plain(it).removeSuffix(".00") }.orEmpty()) }
    val target = parseBudget(amount)
    val ok = name.isNotBlank() && target != null && target > 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New savings goal" else "Edit goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("What for? (e.g. New phone)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { new -> amount = new.filter { it.isDigit() || it == '.' || it == ',' }.take(12) },
                    label = { Text("Target (${Money.symbol(currency)})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(name.trim(), target ?: 0) }) { Text("Save") } },
        dismissButton = {
            if (onDelete != null) {
                TextButton(onClick = onDelete) { Text("Delete goal", color = MaterialTheme.colorScheme.error) }
            } else {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun GoalMoneyDialog(goal: Goal, currency: String, onDismiss: () -> Unit, onChange: (Long) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    val cents = parseBudget(amount)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(goal.name) },
        text = {
            Column {
                Text(
                    "${Money.format(goal.savedCents, currency)} saved of ${Money.format(goal.targetCents, currency)}. " +
                        "This only tracks your goal — it isn't added as spending.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = amount,
                    onValueChange = { new -> amount = new.filter { it.isDigit() || it == '.' || it == ',' }.take(12) },
                    label = { Text("Amount (${Money.symbol(currency)})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(enabled = cents != null, onClick = { cents?.let(onChange) }) { Text("Add") } },
        dismissButton = {
            Row {
                OutlinedButton(enabled = cents != null && goal.savedCents > 0, onClick = { cents?.let { onChange(-it) } }) { Text("Take out") }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
