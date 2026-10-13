package com.allenpeter.dailytracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.ui.rememberHaptics
import com.allenpeter.dailytracker.ui.theme.Tracker
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val RevealWidth = 96.dp

/**
 * Two-step swipe to delete, so nothing disappears by accident:
 * swipe left once → the row stops and shows a red Delete button;
 * swipe left again (or tap Delete) → it's deleted. Swipe back or tap the row to close.
 */
@Composable
fun SwipeToDelete(
    onDelete: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = Tracker.colors
    val haptic = rememberHaptics()
    val scope = rememberCoroutineScope()
    val revealPx = with(LocalDensity.current) { RevealWidth.toPx() }
    val offset = remember { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(0f) }

    fun settle(target: Float) {
        scope.launch { offset.animateTo(target, spring(stiffness = 500f)) }
    }

    fun delete() {
        scope.launch {
            haptic.heavy()
            offset.animateTo(-widthPx, tween(160))
            onDelete()
        }
    }

    Box(
        modifier
            .onSizeChanged { widthPx = it.width.toFloat() }
            .clip(shape)
            .semantics { customActions = listOf(CustomAccessibilityAction("Delete") { onDelete(); true }) },
    ) {
        // Behind the row: the red Delete button, uncovered as the row slides left.
        Row(
            Modifier.matchParentSize().background(colors.expenseSoft),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier
                    .fillMaxHeight()
                    .width(RevealWidth)
                    .clickable(onClickLabel = "Delete") { delete() },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.expense, modifier = Modifier.size(22.dp))
                Text("Delete", style = MaterialTheme.typography.labelMedium, color = colors.expense)
            }
        }

        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .pointerInput(Unit) {
                    var wasOpen = false
                    detectHorizontalDragGestures(
                        onDragStart = { wasOpen = offset.value <= -revealPx * 0.5f },
                        onDragEnd = {
                            val v = offset.value
                            when {
                                // A second swipe from the open position, or one long swipe, deletes.
                                (wasOpen && v < -revealPx * 1.3f) || v < -widthPx * 0.6f -> delete()
                                v < -revealPx * 0.5f -> {
                                    if (!wasOpen) haptic.tick()
                                    settle(-revealPx)
                                }
                                else -> settle(0f)
                            }
                        },
                        onDragCancel = { settle(if (offset.value < -revealPx * 0.5f) -revealPx else 0f) },
                    ) { change, amount ->
                        change.consume()
                        scope.launch { offset.snapTo((offset.value + amount).coerceIn(-widthPx, 0f)) }
                    }
                },
        ) {
            content()
            if (offset.value < 0f) {
                // While open, a tap on the row closes it instead of opening the editor.
                Box(
                    Modifier
                        .matchParentSize()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { settle(0f) },
                )
            }
        }
    }
}
