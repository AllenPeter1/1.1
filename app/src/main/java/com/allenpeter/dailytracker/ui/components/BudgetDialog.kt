package com.allenpeter.dailytracker.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.domain.Money

/** Turns typed text like "3,000" or "2500.50" into cents; null when it isn't a valid amount. */
fun parseBudget(text: String): Long? {
    val clean = text.replace(",", "").replace(" ", "").trim()
    if (clean.isEmpty()) return 0L
    return Money.parseToCents(clean)?.takeIf { it >= 0 }
}

/** Set, change or remove the monthly spending budget. */
@Composable
fun BudgetDialog(
    currencyCode: String,
    currentCents: Long,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit,
    title: String = "Monthly budget",
    message: String = "How much do you want to spend each month at most? You'll see what's left, and a daily allowance, on Home and Daybook.",
    removeLabel: String = "Remove budget",
    fieldLabel: String = "Budget",
) {
    var text by rememberSaveable { mutableStateOf(if (currentCents > 0) Money.plain(currentCents).removeSuffix(".00") else "") }
    val parsed = parseBudget(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { new -> text = new.filter { it.isDigit() || it == '.' || it == ',' }.take(12) },
                    label = { Text("$fieldLabel (${Money.symbol(currencyCode)})") },
                    singleLine = true,
                    isError = parsed == null,
                    supportingText = { if (parsed == null) Text("Enter a number, like 3000") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = { parsed?.let(onSave) }) { Text("Save") }
        },
        dismissButton = {
            if (currentCents > 0) {
                TextButton(onClick = { onSave(0) }) { Text(removeLabel, color = MaterialTheme.colorScheme.error) }
            } else {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
