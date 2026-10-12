package com.allenpeter.dailytracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Payment
import com.allenpeter.dailytracker.domain.Repeat
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker

/** One Daybook entry: category icon, name and note, amount in green/red. Tap to edit; swipe left to delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TxRow(
    tx: TxEntity,
    currencyCode: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
    subtitleOverride: String? = null,
) {
    val type = TxType.fromName(tx.type)
    val cat = Categories.find(type, tx.category)
    val (amount, color) = signedAmount(type, tx.amountCents, currencyCode)
    val colors = Tracker.colors
    val shape = RoundedCornerShape(18.dp)
    val subtitle = subtitleOverride ?: listOfNotNull(
        tx.note.takeIf { it.isNotBlank() },
        Payment.fromName(tx.payment).takeIf { it != Payment.UNSET }?.label,
    ).joinToString(" · ")

    val row: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.card)
                .border(1.dp, colors.line, shape)
                .clickable(onClickLabel = "Edit entry", onClick = onOpen)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryAvatar(cat)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(cat.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (Repeat.fromName(tx.repeatRule) != Repeat.NONE) {
                        Icon(Icons.Rounded.Repeat, contentDescription = "Repeats", tint = colors.faint, modifier = Modifier.size(14.dp))
                    }
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(amount, style = NumberStyles.amount, color = color)
        }
    }

    if (onDelete == null) {
        Box(modifier) { row() }
    } else {
        SwipeRow(modifier, onDelete, shape, row)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeRow(
    modifier: Modifier,
    onDelete: () -> Unit,
    shape: RoundedCornerShape,
    row: @Composable () -> Unit,
) {
    val colors = Tracker.colors
    val haptic = com.allenpeter.dailytracker.ui.rememberHaptics()
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                haptic.heavy()
                onDelete()
                true
            } else {
                false
            }
        },
        positionalThreshold = { distance -> distance * 0.4f },
    )
    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier.semantics { customActions = listOf(CustomAccessibilityAction("Delete") { onDelete(); true }) },
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().clip(shape).background(colors.expenseSoft).padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = colors.expense)
            }
        },
    ) { row() }
}
