package com.allenpeter.dailytracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.ui.theme.Tracker

data class Slice(val value: Float, val color: Color)

/**
 * Donut chart that sweeps in when shown or when its numbers change. Slices get a small gap
 * between them so neighbouring colours stay distinct. [content] sits in the hole.
 */
@Composable
fun DonutChart(
    slices: List<Slice>,
    modifier: Modifier = Modifier,
    size: Dp = 168.dp,
    thickness: Dp = 22.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val track = Tracker.colors.card2
    val sweep = remember { Animatable(0f) }
    val key = slices.joinToString { it.value.toString() }
    LaunchedEffect(key) {
        sweep.snapTo(0f)
        sweep.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = thickness.toPx()
            val d = this.size.minDimension - w
            val tl = Offset(w / 2, w / 2)
            val arc = Size(d, d)
            drawArc(track, 0f, 360f, false, tl, arc, style = Stroke(w))
            val total = slices.sumOf { it.value.toDouble() }.toFloat()
            if (total <= 0f) return@Canvas
            val visible = slices.filter { it.value > 0f }
            val gap = if (visible.size > 1) 3f else 0f
            var start = -90f
            visible.forEach { s ->
                val full = 360f * s.value / total
                val drawn = (full - gap).coerceAtLeast(0.5f) * sweep.value
                drawArc(s.color, start + gap / 2, drawn, false, tl, arc, style = Stroke(w, cap = StrokeCap.Butt))
                start += full * sweep.value
            }
        }
        content()
    }
}
