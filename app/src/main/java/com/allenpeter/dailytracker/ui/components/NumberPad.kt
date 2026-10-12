package com.allenpeter.dailytracker.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.text.DecimalFormatSymbols

/** On-screen keypad for amounts: no system keyboard needed. Long-press ⌫ clears. */
@Composable
fun NumberPad(
    allowDecimal: Boolean,
    onDigit: (Char) -> Unit,
    onDecimal: () -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val decimalLabel = remember { DecimalFormatSymbols.getInstance().decimalSeparator.toString() }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("123", "456", "789").forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { ch ->
                    PadKey(description = ch.toString(), onClick = { onDigit(ch) }, modifier = Modifier.weight(1f)) {
                        PadLabel(ch.toString())
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PadKey(description = "Decimal point", enabled = allowDecimal, onClick = onDecimal, modifier = Modifier.weight(1f)) {
                PadLabel(decimalLabel, enabled = allowDecimal)
            }
            PadKey(description = "0", onClick = { onDigit('0') }, modifier = Modifier.weight(1f)) {
                PadLabel("0")
            }
            PadKey(
                description = "Delete digit. Long press to clear.",
                onClick = onBackspace,
                onLongClick = onClear,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = null)
            }
        }
    }
}

@Composable
private fun PadLabel(text: String, enabled: Boolean = true) {
    Text(
        text,
        style = NumberStyles.key,
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PadKey(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Tracker.colors.card)
            .combinedClickable(
                enabled = enabled,
                onClickLabel = description,
                onLongClick = if (onLongClick == null) null else {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    }
                },
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
