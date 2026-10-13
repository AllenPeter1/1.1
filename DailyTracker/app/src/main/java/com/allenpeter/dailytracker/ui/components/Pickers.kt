package com.allenpeter.dailytracker.ui.components

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Material date picker for a [LocalDate]. Daybook entries can't be in the future
 * ([allowFuture] = false), tasks can.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerSheet(
    initial: LocalDate,
    allowFuture: Boolean,
    onDismiss: () -> Unit,
    onPicked: (LocalDate) -> Unit,
) {
    val today = remember { LocalDate.now() }
    val todayEndUtc = remember { today.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() - 1 }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = allowFuture || utcTimeMillis <= todayEndUtc
            override fun isSelectableYear(year: Int): Boolean = allowFuture || year <= today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val millis = state.selectedDateMillis
                if (millis != null) onPicked(LocalDate.ofEpochDay(Math.floorDiv(millis, 86_400_000L))) else onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state = state, showModeToggle = true)
    }
}
