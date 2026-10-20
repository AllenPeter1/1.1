package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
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

// ---------------- Savings goals ----------------

/** Goals like "New phone — 1,200 of 3,000", with "Add money" right there. */
@Composable
fun GoalsCard(
    goals: List<Goal>,
    currency: String,
    onSave: (Goal) -> Unit,
    onDelete: (Goal) -> Unit,
    /** 8 · Forecast from the user's usual monthly leftover; null hides it. */
    plan: (Goal) -> com.allenpeter.dailytracker.domain.MoneyInsights.GoalPlan? = { null },
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var addingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var party by androidx.compose.runtime.remember { mutableStateOf<Party?>(null) }
    val c = Tracker.colors

    /** Adds (or takes out) money, with the piggy-bank animation. */
    fun change(g: Goal, delta: Long) {
        val updated = g.copy(savedCents = (g.savedCents + delta).coerceAtLeast(0))
        onSave(updated)
                // Money in the piggy bank: a short coin-drop animation, and a big one when the goal is reached.
                if (delta > 0) {
                    party = if (updated.done && !g.done) {
                        Party("Goal reached! 🎉", "You saved ${Money.format(updated.savedCents, currency)} for ${updated.name}. Great saving!", reached = true)
                    } else {
                        Party(
                            "+${Money.format(delta, currency)} saved",
                            "${updated.name} · ${(updated.fraction * 100).toInt()}% there" +
                                if (!updated.done) " · ${Money.format(updated.leftCents, currency)} to go" else "",
                        )
                    }
                } else if (delta < 0) {
                    val taken = g.savedCents - updated.savedCents
                    party = Party(
                        "−${Money.format(taken, currency)} taken out",
                        if (updated.savedCents == 0L) "${updated.name} · the piggy bank is empty now"
                        else "${updated.name} · ${Money.format(updated.savedCents, currency)} still saved · ${(updated.fraction * 100).toInt()}%",
                        withdraw = true,
                    )
                }
    }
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
                if (!g.done) plan(g)?.let { p ->
                    // "Put aside AED472 a month and it's yours by February."
                    val by = p.by.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()) +
                        (if (p.by.year != java.time.LocalDate.now().year) " ${p.by.year}" else "")
                    val step = minOf(p.monthlyCents, g.leftCents)
                    Spacer(Modifier.height(8.dp))
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.incomeSoft).padding(12.dp),
                    ) {
                        Text(
                            if (p.months == 1) "Your usual monthly leftover (${Money.format(p.monthlyCents, currency, showDecimals = false)}) covers it — you could have it by $by."
                            else "Put aside ${Money.format(minOf(p.monthlyCents, (g.leftCents + p.months - 1) / p.months), currency, showDecimals = false)} a month and it's yours by $by.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.income,
                        )
                        Spacer(Modifier.height(6.dp))
                        FilledTonalButton(
                            onClick = { change(g, step) },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) { Text("Put aside ${Money.format(step, currency, showDecimals = false)} now") }
                    }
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
                change(g, delta)
                addingId = null
            },
        )
    }

    party?.let { p ->
        SavingsCelebration(title = p.title, subtitle = p.subtitle, reached = p.reached, withdraw = p.withdraw, onDone = { party = null })
    }
}

private data class Party(val title: String, val subtitle: String, val reached: Boolean = false, val withdraw: Boolean = false)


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
